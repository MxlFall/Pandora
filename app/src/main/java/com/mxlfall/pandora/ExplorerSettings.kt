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
        val byValue: Comparator<File> = when (sort) {
            ExplorerSort.NAME -> compareBy<File> { it.name.lowercase() }
            ExplorerSort.TYPE -> compareBy<File> { it.extension.lowercase() }.thenBy { it.name.lowercase() }
            ExplorerSort.SIZE -> compareBy<File> { it.length() }.thenBy { it.name.lowercase() }
            ExplorerSort.DATE -> compareBy<File> { it.lastModified() }.thenBy { it.name.lowercase() }
        }
        val ordering = compareByDescending<File> { it.isDirectory }
            .then(if (ascending) byValue else byValue.reversed())
        return files.asSequence()
            .filter { showHidden || !it.isHidden }
            .sortedWith(ordering)
            .toList()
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
