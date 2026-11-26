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

    fun isInside(rootCanonicalPath: String, candidateCanonicalPath: String): Boolean =
        candidateCanonicalPath == rootCanonicalPath ||
            candidateCanonicalPath.startsWith(rootCanonicalPath + File.separator)

    fun isChild(folderCanonicalPath: String, candidateCanonicalPath: String): Boolean =
        candidateCanonicalPath.startsWith(folderCanonicalPath + File.separator)
}
