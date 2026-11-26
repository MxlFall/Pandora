package com.mxlfall.pandora

import android.content.Context
import org.json.JSONArray
import java.io.File
import java.util.Locale

/**
 * Same formats as web-preview/hatchable/formats.js.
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
        val lower = name.lowercase(Locale.ROOT)
        if (lower == ".nomedia") return byExtension["nomedia"].orEmpty()
        // .fb2.zip and future multipart suffixes must outrank .zip.
        val extension = byExtension.keys.asSequence()
            .filter { lower.endsWith(".$it") && lower.length > it.length + 1 }
            .maxByOrNull { it.length }
        return extension?.let { byExtension[it] }.orEmpty()
    }

    fun type(file: File): String =
        if (file.isDirectory) "folder"
        else recognize(file.name).firstOrNull()?.type ?: "file"

    fun describe(file: File): PandoraFileModel? =
        if (file.isDirectory) null else recognize(file.name).firstOrNull()

    val categoryCount: Int get() = 20
    val extensionCount: Int get() = byExtension.size
}
