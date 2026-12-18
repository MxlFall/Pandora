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
    private const val MAX_RESULTS = 50000
    private const val PREVIEW_RESULTS = 260
    private const val MAX_AGE_MS = 10 * 60 * 1000L
    private const val CACHE_FILE = "pandora-media-index-v4.json"

    private fun cached(context: Context): JSONObject? {
        val file = File(context.cacheDir, CACHE_FILE)
        if (!file.isFile) return null
        return try {
            JSONObject(file.readText()).takeIf { it.optJSONArray("items") != null }
        } catch (_: Exception) { null }
    }

    private fun registerAll(json: JSONObject, rootFiles: Map<String, File>,
                            thumbnailUrl: (File, Long, Long) -> String,
                            publish: (JSONArray) -> Unit = {}): JSONObject {
        val output = JSONArray()
        val rows = json.getJSONArray("items")
        val canonicalRoots = rootFiles.mapValues { (_, root) -> runCatching { root.canonicalPath }.getOrNull() }
        for (i in 0 until rows.length()) {
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            val source = rows.getJSONArray(i)
            val parts = source.getJSONArray(0)
            val base = rootFiles[parts.getString(0)] ?: continue
            var file = base
            val segments = (1 until parts.length()).map { parts.getString(it) }
            if (segments.isEmpty() || segments.any { runCatching { PandoraPathPolicy.validateSegment(it) }.isFailure }) continue
            for (segment in segments) file = File(file, segment)
            val basePath = canonicalRoots[parts.getString(0)] ?: continue
            val filePath = runCatching { file.canonicalPath }.getOrNull() ?: continue
            if (PandoraPathPolicy.indexRelative(basePath, filePath) != segments ||
                !file.canRead() || java.nio.file.Files.isSymbolicLink(file.toPath())) continue
            val info = PandoraDirectoryInfo.read(file)
            if (!info.regularFile) continue
            val size = info.size.coerceAtLeast(0L)
            val modified = info.modified.coerceAtLeast(0L)
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            val row=JSONArray().put(parts).put(source.getString(1)).put(size).put(modified)
                .put(thumbnailUrl(file, modified, size))
            output.put(row);publish(row)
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
        return scan(context, roots, thumbnailUrl, PREVIEW_RESULTS, save = false).toString()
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
        return scan(context, roots, thumbnailUrl, MAX_RESULTS, save = true).toString()
    }

    fun progressive(context: Context, roots: Map<String,File>,
                    thumbnailUrl: (File,Long,Long)->String, publish:(JSONArray)->Unit):String {
        // Always reconcile actual readable storage. The first small filesystem
        // batch is published even if the MediaProvider is slow.
        val result=scan(context,roots,thumbnailUrl,MAX_RESULTS,save=true,publish=publish,quick=true)
        return JSONObject().put("ok",true).put("count",result.getJSONArray("items").length())
            .put("truncated",result.optBoolean("truncated")).toString()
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
        specialsOnly: Boolean = false,
        publish: (JSONArray)->Unit = {},
        quick: Boolean = false
    ): Boolean {
        val catalogue = PandoraFileCatalog(context)
        val locations=roots.entries.mapNotNull{(alias,root)->runCatching{alias to root.canonicalPath}.getOrNull()}.sortedByDescending{it.second.length}
        val specialImageSuffixes = setOf(
            "svg", "svgz", "psd", "psb", "rpgmvp", "png_", "ipv",
            "tif", "tiff", "jxl", "dng", "cr2", "cr3", "nef",
            "arw", "raf", "rw2", "orf", "heic", "heif", "avif"
        )
        val alreadyIndexed = hashSetOf<String>()
        for (i in 0 until output.length()) {
            val row = output.getJSONArray(i).getJSONArray(0)
            val base = roots[row.getString(0)] ?: continue
            var indexed = base
            for (j in 1 until row.length()) indexed = File(indexed, row.getString(j))
            runCatching { indexed.canonicalPath }.getOrNull()?.let { alreadyIndexed.add(it) }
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
        val maxDirectories = if (quick) 40 else if (limit <= PREVIEW_RESULTS) 350 else 16000
        val deadline = android.os.SystemClock.elapsedRealtime() + if(quick) 900L else 30000L
        while (queue.isNotEmpty() && output.length() < limit &&
            directoriesVisited < maxDirectories
        ) {
            if(Thread.currentThread().isInterrupted)throw InterruptedException()
            if(android.os.SystemClock.elapsedRealtime()>=deadline)return true
            val (directory, depth) = queue.removeFirst()
            if (depth > 32 || !directory.isDirectory || !directory.canRead()) continue
            val canonical = try { directory.canonicalPath } catch (_: Exception) { continue }
            if (!visited.add(canonical)) continue
            if (!locations.any { (_,base)->PandoraPathPolicy.isInside(base,canonical) }) continue
            directoriesVisited++
            val children = directory.listFiles() ?: continue
            for (child in children) {
                if (output.length() >= limit || android.os.SystemClock.elapsedRealtime()>=deadline) return true
                if(Thread.currentThread().isInterrupted)throw InterruptedException()
                if(quick&&child.name.startsWith("."))continue
                if (java.nio.file.Files.isSymbolicLink(child.toPath())) continue
                if (child.isDirectory) {
                    if (PandoraPathPolicy.excludedIndexSegment(child.name, directory.name)) continue
                    queue.addLast(child to depth + 1)
                } else {
                    if (specialsOnly && child.extension.lowercase() !in specialImageSuffixes)
                        continue
                    val type = catalogue.recognize(child.name).firstOrNull()?.type
                    if (type != "image" && type != "video") continue
                    if (!child.canRead()) continue
                    val info = PandoraDirectoryInfo.read(child)
                    if (!info.regularFile) continue
                    val filePath = runCatching { child.canonicalPath }.getOrNull()
                        ?: continue
                    val volume = locations.firstOrNull { (_, base)->PandoraPathPolicy.isChild(base,filePath) }?:continue
                    if(!alreadyIndexed.add(filePath))continue
                    val relative = PandoraPathPolicy.indexRelative(volume.second, filePath) ?: continue
                    val path = JSONArray().put(volume.first)
                    relative.forEach { path.put(it) }
                    val size = info.size.coerceAtLeast(0L)
                    val modified = info.modified.coerceAtLeast(0L)
                    val row=JSONArray().put(path).put(type).put(size).put(modified)
                        .put(thumbnailUrl(child, modified, size))
                    output.put(row);publish(row)
                }
            }
        }
        return queue.isNotEmpty()||output.length()>=limit
    }

    private fun scan(context: Context, roots: Map<String, File>,
                     thumbnailUrl: (File, Long, Long) -> String,
                     limit: Int, save: Boolean,
                     publish:(JSONArray)->Unit = {}, quick:Boolean=false): JSONObject {
        val locations = roots.map { (alias, dir) -> alias to dir.canonicalPath }
            .sortedByDescending { it.second.length }
        val entries = JSONArray()
        if(quick&&roots.isNotEmpty()) filesystemFallback(context,roots,thumbnailUrl,minOf(80,limit),entries,publish=publish,quick=true)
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
        val seen = hashSetOf<String>()
        for(i in 0 until entries.length()){
            val parts=entries.getJSONArray(i).getJSONArray(0)
            var file=roots[parts.getString(0)]?:continue
            for(j in 1 until parts.length())file=File(file,parts.getString(j))
            runCatching{file.canonicalPath}.getOrNull()?.let{seen.add(it)}
        }
        val providerDeadline=android.os.SystemClock.elapsedRealtime()+30000L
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
            val ti = cursor.getColumnIndexOrThrow(typeColumn)
            while (cursor.moveToNext()) {
                if(Thread.currentThread().isInterrupted)throw InterruptedException()
                if (entries.length() >= limit || android.os.SystemClock.elapsedRealtime()>=providerDeadline) { truncated = true; break }
                val path = cursor.getString(pi) ?: continue
                val file = File(path)
                if (!file.canRead() || java.nio.file.Files.isSymbolicLink(file.toPath())) continue
                val info = PandoraDirectoryInfo.read(file)
                if (!info.regularFile) continue
                val canonical = runCatching { file.canonicalPath }.getOrNull() ?: continue
                val volume = locations.firstOrNull { (_, root) -> PandoraPathPolicy.isChild(root, canonical) } ?: continue
                val relative = PandoraPathPolicy.indexRelative(volume.second, canonical) ?: continue
                if (!seen.add(canonical)) continue
                val segments = JSONArray().put(volume.first)
                relative.forEach { segments.put(it) }
                val size = info.size.coerceAtLeast(0L)
                val modified = info.modified.coerceAtLeast(0L)
                val type = if (cursor.getInt(ti) ==
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video" else "image"
                val row=JSONArray().put(segments).put(type).put(size).put(modified)
                    .put(thumbnailUrl(file, modified, size))
                entries.put(row);publish(row)
            }
        }
        // No MediaStore matches is not proof of an empty Gallery. It may be
        // an OEM index issue or an unindexed user folder.
        val fallbackUsed = entries.length() == 0 && roots.isNotEmpty()
        if (fallbackUsed) {
            truncated = filesystemFallback(context, roots, thumbnailUrl, limit, entries,publish=publish) ||
                truncated
        } else if (save && roots.isNotEmpty() && entries.length() < limit) {
            // MediaStore does not index Photoshop, SVG or encrypted game graphics
            // consistently. Enrich the full index on the worker, never on the UI.
            truncated = filesystemFallback(
                context, roots, thumbnailUrl, limit, entries, specialsOnly = false,publish=publish
            ) || truncated
        }
        val response = JSONObject().put("ok", true)
            .put("items", entries)
            .put("partial", !save)
            .put("cached", false)
            .put("source", if (fallbackUsed) "filesystem" else "mediastore")
            .put("truncated", truncated)
        if (save && !quick) {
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
        return response
    }
}
