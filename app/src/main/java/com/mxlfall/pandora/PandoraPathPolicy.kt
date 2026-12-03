package com.mxlfall.pandora

import java.io.File

/** Pure path checks shared by the JavaScript bridge and JVM tests. */
internal object PandoraPathPolicy {
    fun validateSegment(value: String): String {
        require(value.isNotEmpty() && value != "." && value != ".." &&
            value.length <= 255 && '/' !in value && '\\' !in value &&
            '\u0000' !in value && '\n' !in value && '\r' !in value
        ) { "Nome inválido." }
        return value
    }

    /** Common index rules: never expose private app trash/cache or restricted Android trees. */
    fun excludedIndexSegment(name: String, parent: String? = null): Boolean =
        name in setOf("cache", ".cache", ".thumbnails", "pandora-trash") ||
            (parent == "Android" && name in setOf("data", "obb"))

    fun indexRelative(rootCanonicalPath: String, candidateCanonicalPath: String): List<String>? {
        if (!isChild(rootCanonicalPath, candidateCanonicalPath)) return null
        val prefix = if (rootCanonicalPath.endsWith(File.separator)) rootCanonicalPath else rootCanonicalPath + File.separator
        val parts = candidateCanonicalPath.removePrefix(prefix).split(File.separatorChar)
        if (parts.any { runCatching { validateSegment(it) }.isFailure }) return null
        if (parts.indices.any { excludedIndexSegment(parts[it], parts.getOrNull(it - 1)) }) return null
        return parts
    }

    fun isInside(rootCanonicalPath: String, candidateCanonicalPath: String): Boolean =
        candidateCanonicalPath == rootCanonicalPath ||
            isChild(rootCanonicalPath,candidateCanonicalPath)

    fun isChild(folderCanonicalPath: String, candidateCanonicalPath: String): Boolean =
        candidateCanonicalPath != folderCanonicalPath &&
            candidateCanonicalPath.startsWith(if(folderCanonicalPath.endsWith(File.separator))folderCanonicalPath else folderCanonicalPath + File.separator)
}
