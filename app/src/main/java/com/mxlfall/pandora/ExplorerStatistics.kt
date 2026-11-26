package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files

/** File counts and sizes include descendants, not just items visible in the current folder. */
internal data class ExplorerStatistics(
    val selectedItems: Int,
    val files: Long,
    val folders: Long,
    val bytes: Long,
    val inaccessible: Int,
    val truncated: Boolean
)

internal object FileStatistics {
    fun calculate(sources: List<File>, limit: Int = 100_000): ExplorerStatistics {
        val pending = ArrayDeque<Pair<File, Int>>()
        sources.forEach { pending.addLast(it to 0) }
        val visited = HashSet<String>()
        var files = 0L
        var folders = 0L
        var bytes = 0L
        var inaccessible = 0
        var scanned = 0
        while (pending.isNotEmpty() && scanned < limit) {
            val (node, depth) = pending.removeLast()
            scanned++
            if (!node.exists() || !node.canRead()) {
                inaccessible++
                continue
            }
            if (Files.isSymbolicLink(node.toPath())) {
                inaccessible++
                continue
            }
            val canonical = try { node.canonicalPath } catch (_: Exception) {
                inaccessible++
                continue
            }
            if (!visited.add(canonical)) continue
            if (node.isFile) {
                files++
                val len = node.length()
                bytes = if (Long.MAX_VALUE - bytes < len) Long.MAX_VALUE else bytes + len
            } else if (node.isDirectory) {
                folders++
                if (depth >= 64) {
                    inaccessible++
                } else {
                    val children = node.listFiles()
                    if (children == null) inaccessible++
                    else children.forEach { pending.addLast(it to depth + 1) }
                }
            }
        }
        val roots = sources.count { it.isDirectory }
        return ExplorerStatistics(
            sources.size, files, (folders - roots).coerceAtLeast(0), bytes, inaccessible,
            pending.isNotEmpty()
        )
    }
}
