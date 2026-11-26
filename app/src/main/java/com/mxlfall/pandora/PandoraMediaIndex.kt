package com.mxlfall.pandora

import android.content.ContentResolver
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
        val stored = cached(context)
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
        return scan(context, roots, thumbnailUrl, PREVIEW_RESULTS, save = false)
    }

    fun full(context: Context, roots: Map<String, File>,
             thumbnailUrl: (File, Long, Long) -> String,
             forceRefresh: Boolean = false): String {
        val stored = if (forceRefresh) null else cached(context)
        if (stored != null &&
            System.currentTimeMillis() - stored.optLong("savedAt") < MAX_AGE_MS) {
            stored.put("partial", false).put("cached", true)
            return registerAll(stored, roots, thumbnailUrl).toString()
        }
        return scan(context, roots, thumbnailUrl, MAX_RESULTS, save = true)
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
            context.contentResolver.query(
                mediaUri, columns, "$typeColumn=? OR $typeColumn=?",
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
                ),
                MediaStore.MediaColumns.DATE_MODIFIED + " DESC"
            )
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
        val response = JSONObject().put("ok", true)
            .put("items", entries)
            .put("partial", !save)
            .put("cached", false)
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
