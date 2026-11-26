package com.mxlfall.pandora

import android.content.Context
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Read the system's existing media index once, off the WebView UI thread.
 * Never recursively traverse each folder while rendering the Gallery.
 */
internal object PandoraMediaIndex {
    private const val MAX_RESULTS = 12000

    fun query(
        context: Context,
        roots: Map<String, File>,
        registerThumbnail: (File) -> String
    ): String {
        val response = JSONObject()
        val items = JSONArray()
        val locations = roots.map { (name, directory) -> name to directory.canonicalPath }
            .sortedByDescending { it.second.length }

        val uri = MediaStore.Files.getContentUri("external")
        val columns = arrayOf(
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.MEDIA_TYPE
        )
        val predicate = MediaStore.Files.FileColumns.MEDIA_TYPE + "=? OR " +
            MediaStore.Files.FileColumns.MEDIA_TYPE + "=?"
        val values = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        var truncated = false

        context.contentResolver.query(uri, columns, predicate, values, null)?.use { cursor ->
            val pathIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val sizeIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val dateIndex = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val typeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            while (cursor.moveToNext()) {
                val filePath = cursor.getString(pathIndex) ?: continue
                val root = locations.firstOrNull { (_, base) ->
                    filePath.startsWith(base + File.separator)
                } ?: continue
                val file = File(filePath)
                if (!file.isFile || !file.canRead()) continue
                if (items.length() >= MAX_RESULTS) { truncated = true; break }

                val relative = filePath.removePrefix(root.second + File.separator)
                    .split(File.separatorChar)
                if (relative.isEmpty() || relative.any {
                    it.isEmpty() || it == "." || it == ".." || '/' in it || '\\' in it
                }) continue
                val path = JSONArray().put(root.first)
                relative.forEach { path.put(it) }
                val kind = if (cursor.getInt(typeIndex) ==
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) "video" else "image"
                items.put(JSONArray()
                    .put(path)
                    .put(kind)
                    .put(cursor.getLong(sizeIndex).coerceAtLeast(0L))
                    .put(cursor.getLong(dateIndex).coerceAtLeast(0L) * 1000L)
                    .put(registerThumbnail(file)))
            }
        }
        return response.put("ok", true)
            .put("items", items)
            .put("truncated", truncated)
            .toString()
    }
}
