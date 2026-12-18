package com.mxlfall.pandora

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.util.Locale

/**
 * Same formats as app/src/main/assets/pandora/formats.js.
 *
 * Gradle extracts the JSON model into assets/pandora/formats.json on every
 * Android build. Format recognition is NOT a promise of native decoding.
 */
internal data class PandoraFileModel(
    val extension: String,
    val category: String,
    val type: String,
    val viewer: String,
    val description: String
)

internal object PandoraFileExtensions {
    /** Prefer multipart suffixes such as .fb2.zip over their last component. */
    fun match(name: String, registered: Set<String>): String? {
        if ('.' !in name) return null
        val lower = name.lowercase(Locale.ROOT)
        // Same longest-first suffix order without allocating a split list and
        // rebuilding every multipart suffix.
        var dot = lower.indexOf('.')
        while (dot >= 0) {
            val candidate = lower.substring(dot + 1)
            if (candidate in registered) return candidate
            dot = lower.indexOf('.', dot + 1)
        }
        return null
    }
}

internal class PandoraFileCatalog(context: Context) {
    private val byExtension: Map<String, List<PandoraFileModel>> by lazy {
        val result = linkedMapOf<String, MutableList<PandoraFileModel>>()
        val categories = JSONArray(
            context.assets.open("pandora/formats.json").bufferedReader().use { it.readText() }
        )
        for (i in 0 until categories.length()) {
            val group = categories.getJSONObject(i)
            val category = group.getString("label")
            val type = group.getString("type")
            val viewer = group.getString("viewer")
            val formats = group.getJSONArray("formats")
            for (j in 0 until formats.length()) {
                val format = formats.getJSONObject(j)
                val ext = format.getString("ext").lowercase(Locale.ROOT)
                result.getOrPut(ext) { mutableListOf() }.add(PandoraFileModel(
                    ext, category, type, viewer, format.getString("description")
                ))
            }
        }
        result
    }

    fun recognize(name: String): List<PandoraFileModel> {
        val extension = PandoraFileExtensions.match(name, byExtension.keys)
        return extension?.let { byExtension[it] }.orEmpty()
    }

    fun type(file: File): String = type(file.name, file.isDirectory)

    fun type(name: String, directory: Boolean): String =
        if (directory) "folder"
        else recognize(name).firstOrNull()?.type ?: "file"

    fun describe(file: File): PandoraFileModel? =
        if (file.isDirectory) null else recognize(file.name).firstOrNull()

    val categoryCount: Int get() = byExtension.values.flatten().map { it.category }.distinct().size
    val extensionCount: Int get() = byExtension.size
}
