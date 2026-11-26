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
    val showHidden: Boolean = true
) {
    fun visibleAndSorted(files: List<File>): List<File> {
        val comparator = when (sort) {
            ExplorerSort.NAME -> compareBy<File> { it.name.lowercase() }
            ExplorerSort.TYPE -> compareBy<File> { it.extension.lowercase() }.thenBy { it.name.lowercase() }
            ExplorerSort.SIZE -> compareBy<File> { it.length() }.thenBy { it.name.lowercase() }
            ExplorerSort.DATE -> compareByDescending<File> { it.lastModified() }.thenBy { it.name.lowercase() }
        }
        return files.asSequence()
            .filter { showHidden || !it.isHidden }
            .sortedWith(compareByDescending<File> { it.isDirectory }.then(comparator))
            .toList()
    }

    fun serialize(): String =
        listOf(layout.name, previewSize.name, sort.name, showHidden.toString()).joinToString("|")

    companion object {
        fun parse(value: String?): ExplorerOptions {
            val parts = value?.split('|') ?: return ExplorerOptions()
            if (parts.size != 4) return ExplorerOptions()
            return try {
                ExplorerOptions(
                    ExplorerLayout.valueOf(parts[0]),
                    PreviewSize.valueOf(parts[1]),
                    ExplorerSort.valueOf(parts[2]),
                    parts[3].toBooleanStrict()
                )
            } catch (_: IllegalArgumentException) { ExplorerOptions() }
        }
    }
}

/** Options are per-folder by default; "apply to all" stores one global preference. */
internal class ExplorerSettings(context: Context) {
    private val prefs = context.getSharedPreferences("pandora.explorer.settings", Context.MODE_PRIVATE)

    var applyToAll: Boolean
        get() = prefs.getBoolean("applyToAll", false)
        set(value) { prefs.edit().putBoolean("applyToAll", value).apply() }

    fun load(folder: File): ExplorerOptions {
        val key = if (applyToAll) "global" else "folder:\${folder.absolutePath}"
        return ExplorerOptions.parse(prefs.getString(key, null))
    }

    fun save(folder: File, options: ExplorerOptions) {
        val key = if (applyToAll) "global" else "folder:\${folder.absolutePath}"
        prefs.edit().putString(key, options.serialize()).apply()
    }

    fun enableForAll(folder: File, current: ExplorerOptions, enabled: Boolean) {
        applyToAll = enabled
        // Keep current folder's appearance as the chosen global baseline.
        save(folder, current)
    }
}
