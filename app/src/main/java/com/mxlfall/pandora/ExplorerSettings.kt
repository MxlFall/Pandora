package com.mxlfall.pandora

import android.content.Context
import java.io.File

internal enum class ExplorerLayout { GRID, COMPACT, LIST }
internal enum class PreviewSize { LARGE, MEDIUM, SMALL }
internal enum class ExplorerSort { NAME, TYPE, SIZE, DATE }

internal data class ExplorerOptions(
    val layout: ExplorerLayout = ExplorerLayout.GRID,
    val previewSize: PreviewSize = PreviewSize.MEDIUM,
    val sort: ExplorerSort = ExplorerSort.NAME,
    val showHidden: Boolean = true,
    val ascending: Boolean = true
) {
    fun visibleAndSorted(files: List<File>): List<File> {
        // Capture metadata once rather than repeatedly calling the filesystem
        // from the comparator (especially expensive on removable storage).
        data class Entry(val file: File, val directory: Boolean, val name: String,
                         val extension: String, val value: Long)
        val entries = files.asSequence().filter { showHidden || !it.isHidden }.map {
            Entry(it, it.isDirectory, it.name,
                if (sort == ExplorerSort.TYPE) it.extension.lowercase() else "",
                when (sort) {
                    ExplorerSort.SIZE -> it.length()
                    ExplorerSort.DATE -> it.lastModified()
                    else -> 0L
                })
        }.toList()
        val order = Comparator<Entry> { a, b ->
            val folders = b.directory.compareTo(a.directory)
            if (folders != 0) folders else {
                val value = when (sort) {
                    ExplorerSort.TYPE -> a.extension.compareTo(b.extension)
                    ExplorerSort.SIZE, ExplorerSort.DATE -> a.value.compareTo(b.value)
                    ExplorerSort.NAME -> 0
                }
                val natural = if (value == 0) naturalCompare(a.name, b.name) else value
                val result = if (natural == 0) a.name.compareTo(b.name) else natural
                if (ascending) result else -result
            }
        }
        return entries.sortedWith(order).map { it.file }
    }

    fun serialize(): String = listOf(
        layout.name, previewSize.name, sort.name, showHidden.toString(), ascending.toString()
    ).joinToString("|")

    companion object {
        fun parse(value: String?): ExplorerOptions {
            val parts = value?.split('|') ?: return ExplorerOptions()
            if (parts.size !in 4..5) return ExplorerOptions()
            return try {
                ExplorerOptions(
                    ExplorerLayout.valueOf(parts[0]),
                    PreviewSize.valueOf(parts[1]),
                    ExplorerSort.valueOf(parts[2]),
                    parts[3].toBooleanStrict(),
                    parts.getOrNull(4)?.toBooleanStrict() ?: true
                )
            } catch (_: IllegalArgumentException) { ExplorerOptions() }
        }
    }
}

internal class ExplorerSettings(context: Context) {
    private val prefs = context.getSharedPreferences("pandora.explorer.settings", Context.MODE_PRIVATE)

    var applyToAll: Boolean
        get() = prefs.getBoolean("applyToAll", false)
        set(value) { prefs.edit().putBoolean("applyToAll", value).apply() }

    fun load(folder: File): ExplorerOptions =
        ExplorerOptions.parse(prefs.getString(
            if (applyToAll) "global" else "folder:" + folder.absolutePath, null
        ))

    fun save(folder: File, options: ExplorerOptions) {
        prefs.edit().putString(if (applyToAll) "global" else "folder:" + folder.absolutePath, options.serialize()).apply()
    }

    fun enableForAll(folder: File, current: ExplorerOptions, enabled: Boolean) {
        applyToAll = enabled
        save(folder, current)
    }
}
