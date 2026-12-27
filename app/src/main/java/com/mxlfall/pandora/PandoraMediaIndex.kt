package com.mxlfall.pandora

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque

/**
 * A fast, two-stage MediaStore index.
 *
 * Show a small initial batch immediately, while the full catalogue loads on a
 * separate executor. Cache the full catalogue in app-private storage so opening
 * the gallery again never needs a full device scan.
 */
internal object PandoraMediaIndex {
    private const val MAX_RESULTS = 15000
    private const val PREVIEW_RESULTS = 260
    private const val MAX_AGE_MS = 10 * 60 * 1000L
    private const val CACHE_FILE = "pandora-media-index-v2.json"

    private fun cached(context: Context): JSONObject? {
        val file = File(context.cacheDir, CACHE_FILE)
        if (!file.isFile) return null
        return try {
            JSONObject(file.readText()).takeIf { it.optJSONArray("items") != null }
        } catch (_: Exception) { null }
    }

    private fun registerAll(json: JSONObject, rootFiles: Map<String, File>,
                            thumbnailUrl: (File, Long, Long) -> String): JSONObject {
        val output = JSONArray()
        val rows = json.getJSONArray("items")
        for (i in 0 until rows.length()) {
            val source = rows.getJSONArray(i)
            val parts = source.getJSONArray(0)
            val base = rootFiles[parts.getString(0)] ?: continue
            var file = base
            for (n in 1 until parts.length()) file = File(file, parts.getString(n))
            val size = source.optLong(2)
            val modified = source.optLong(3)
            output.put(JSONArray()
                .put(parts).put(source.getString(1)).put(size).put(modified)
                .put(thumbnailUrl(file, modified, size)))
        }
        return JSONObject()
            .put("ok", true)
            .put("items", output)
            .put("partial", json.optBoolean("partial"))
            .put("cached", json.optBoolean("cached"))
            .put("truncated", json.optBoolean("truncated"))
    }

    fun preview(context: Context, roots: Map<String, File>,
                thumbnailUrl: (File, Long, Long) -> String): String {
        val stored = cached(context)?.takeIf {
            it.getJSONArray("items").length() > 0
        }
        if (stored != null) {
            // A fresh complete catalogue can be displayed in one pass.
            // Sending 260 cached items followed by the same full catalogue
            // needlessly recreates the entire gallery and flashes thumbnails.
            if (System.currentTimeMillis() - stored.optLong("savedAt") < MAX_AGE_MS) {
                stored.put("partial", false).put("cached", true)
                return registerAll(stored, roots, thumbnailUrl).toString()
            }
            // Stale cache: show a small snapshot while the worker refreshes.
            val previewRows = JSONArray()
            val all = stored.getJSONArray("items")
            for (i in 0 until minOf(all.length(), PREVIEW_RESULTS)) {
                previewRows.put(all.getJSONArray(i))
            }
            val preview = JSONObject()
                .put("items", previewRows).put("partial", true)
                .put("cached", true).put("truncated", stored.optBoolean("truncated"))
            return registerAll(preview, roots, thumbnailUrl).toString()
        }
        return scan(context, roots, thumbnailUrl, PREVIEW_RESULTS, save = false)
    }

    fun full(context: Context, roots: Map<String, File>,
             thumbnailUrl: (File, Long, Long) -> String,
             forceRefresh: Boolean = false): String {
        val stored = if (forceRefresh) null else cached(context)?.takeIf {
            it.getJSONArray("items").length() > 0
        }
        if (stored != null &&
            System.currentTimeMillis() - stored.optLong("savedAt") < MAX_AGE_MS) {
            stored.put("partial", false).put("cached", true)
            return registerAll(stored, roots, thumbnailUrl).toString()
        }
        return scan(context, roots, thumbnailUrl, MAX_RESULTS, save = true)
    }

    /**
     * The MediaProvider can be empty on some devices although real media is
     * readable by the file manager. Search accessible folders as a bounded
     * fallback, keeping the gallery usable without waiting for re-indexing.
     */
    private fun filesystemFallback(
        context: Context,
        roots: Map<String, File>,
        thumbnailUrl: (File, Long, Long) -> String,
        limit: Int,
        output: JSONArray,
        specialsOnly: Boolean = false
    ): Boolean {
        val catalogue = PandoraFileCatalog(context)
        val specialImageSuffixes = setOf(
            "svg", "svgz", "psd", "psb", "rpgmvp", "png_",
            "tif", "tiff", "jxl", "dng", "cr2", "cr3", "nef",
            "arw", "raf", "rw2", "orf", "heic", "heif", "avif"
        )
        val alreadyIndexed = hashSetOf<String>()
        for (i in 0 until output.length()) {
            val row = output.getJSONArray(i).getJSONArray(0)
            val base = roots[row.getString(0)] ?: continue
            var indexed = base
            for (j in 1 until row.length()) indexed = File(indexed, row.getString(j))
            alreadyIndexed.add(indexed.absolutePath)
        }
        val visited = hashSetOf<String>()
        val queue = ArrayDeque<Pair<File, Int>>()
        val prominent = listOf(
            "DCIM", "Pictures", "Movies", "Download", "Documents", "Screenshots"
        )
        for (root in roots.values) {
            prominent.forEach { queue.addLast(File(root, it) to 1) }
            queue.addLast(root to 0)
        }
        var directoriesVisited = 0
        val maxDirectories = if (limit <= PREVIEW_RESULTS) 350 else 2200
        while (queue.isNotEmpty() && output.length() < limit &&
            directoriesVisited < maxDirectories
        ) {
            val (directory, depth) = queue.removeFirst()
            if (depth > 12 || !directory.isDirectory || !directory.canRead()) continue
            val canonical = try { directory.canonicalPath } catch (_: Exception) { continue }
            if (!visited.add(canonical)) continue
            if (!roots.values.any { root ->
                    val base = runCatching { root.canonicalPath }.getOrNull()
                    base != null && PandoraPathPolicy.isInside(base, canonical)
                }) continue
            directoriesVisited++
            val children = directory.listFiles() ?: continue
            for (child in children) {
                if (output.length() >= limit) break
                if (child.isDirectory) {
                    if (child.name in setOf("data", "obb") &&
                        directory.name == "Android") continue
                    if (child.name in setOf(".thumbnails", "cache", ".cache")) continue
                    queue.addLast(child to depth + 1)
                } else if (child.isFile && child.canRead()) {
                    if (specialsOnly && child.extension.lowercase() !in specialImageSuffixes)
                        continue
                    if (!alreadyIndexed.add(child.absolutePath)) continue
                    val type = catalogue.type(child)
                    if (type != "image" && type != "video") continue
                    val filePath = runCatching { child.canonicalPath }.getOrNull()
                        ?: continue
                    val volume = roots.entries.firstOrNull { (_, root) ->
                        runCatching {
                            PandoraPathPolicy.isChild(root.canonicalPath, filePath)
                        }.getOrDefault(false)
                    } ?: continue
                    val relative = filePath.removePrefix(
                        volume.value.canonicalPath + File.separator
                    ).split(File.separatorChar)
                    if (relative.isEmpty() || relative.any {
                        it.isEmpty() || it == "." || it == ".." || '/' in it || '\\' in it
                    }) continue
                    val path = JSONArray().put(volume.key)
                    relative.forEach { path.put(it) }
                    val size = child.length().coerceAtLeast(0L)
                    val modified = child.lastModified().coerceAtLeast(0L)
                    output.put(JSONArray()
                        .put(path).put(type).put(size).put(modified)
                        .put(thumbnailUrl(child, modified, size)))
                }
            }
        }
        return queue.isNotEmpty()
    }

    private fun scan(context: Context, roots: Map<String, File>,
                     thumbnailUrl: (File, Long, Long) -> String,
                     limit: Int, save: Boolean): String {
        val locations = roots.map { (alias, dir) -> alias to dir.canonicalPath }
            .sortedByDescending { it.second.length }
        val entries = JSONArray()
        val mediaUri = MediaStore.Files.getContentUri("external")
        val typeColumn = MediaStore.Files.FileColumns.MEDIA_TYPE
        val columns = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            typeColumn
        )
        val args = Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, "$typeColumn=? OR $typeColumn=?")
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, arrayOf(
                MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
            ))
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS,
                arrayOf(MediaStore.MediaColumns.DATE_MODIFIED))
            putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION,
                ContentResolver.QUERY_SORT_DIRECTION_DESCENDING)
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
        }
        var truncated = false
        // Some OEM MediaProviders reject the structured query arguments.
        // Fall back to an ordinary sorted query without losing the Gallery.
        val cursorResult = try {
            context.contentResolver.query(mediaUri, columns, args, null)
        } catch (_: Exception) {
            try {
                context.contentResolver.query(
                    mediaUri, columns, "$typeColumn=? OR $typeColumn=?",
                    arrayOf(
                        MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                        MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
                    ),
                    MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
                )
            } catch (_: Exception) {
                null // Retry by inspecting readable folders below.
            }
        }
        cursorResult?.use { cursor ->
            val pi = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val si = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val di = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val ti = cursor.getColumnIndexOrThrow(typeColumn)
            while (cursor.moveToNext()) {
                if (entries.length() >= limit) { truncated = true; break }
                val path = cursor.getString(pi) ?: continue
                val volume = locations.firstOrNull { (_, root) ->
                    path.startsWith(root + File.separator)
                } ?: continue
                val relative = path.removePrefix(volume.second + File.separator)
                    .split(File.separatorChar)
                if (relative.isEmpty() || relative.any {
                    it.isEmpty() || it == "." || it == ".." || '/' in it || '\\' in it
                }) continue

                val segments = JSONArray().put(volume.first)
                relative.forEach { segments.put(it) }
                val size = cursor.getLong(si).coerceAtLeast(0L)
                val modified = cursor.getLong(di).coerceAtLeast(0L) * 1000L
                val type = if (cursor.getInt(ti) ==
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video" else "image"
                val file = File(path)
                entries.put(JSONArray()
                    .put(segments).put(type).put(size).put(modified)
                    .put(thumbnailUrl(file, modified, size)))
            }
        }
        // No MediaStore matches is not proof of an empty Gallery. It may be
        // an OEM index issue or an unindexed user folder.
        val fallbackUsed = entries.length() == 0 && roots.isNotEmpty()
        if (fallbackUsed) {
            truncated = filesystemFallback(context, roots, thumbnailUrl, limit, entries) ||
                truncated
        } else if (save && roots.isNotEmpty() && entries.length() < limit) {
            // MediaStore does not index Photoshop, SVG or encrypted game graphics
            // consistently. Enrich the full index on the worker, never on the UI.
            truncated = filesystemFallback(
                context, roots, thumbnailUrl, limit, entries, specialsOnly = true
            ) || truncated
        }
        val response = JSONObject().put("ok", true)
            .put("items", entries)
            .put("partial", !save)
            .put("cached", false)
            .put("source", if (fallbackUsed) "filesystem" else "mediastore")
            .put("truncated", truncated)
        if (save) {
            try {
                // The saved index does not need live /thumb token registrations.
                val stored = JSONObject(response.toString())
                    .put("savedAt", System.currentTimeMillis())
                val tmp = File(context.cacheDir, "$CACHE_FILE.tmp")
                tmp.writeText(stored.toString())
                val dest = File(context.cacheDir, CACHE_FILE)
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
            } catch (_: Exception) {
                // A cache failure should never stop the Gallery from opening.
            }
        }
        return response.toString()
    }
}
