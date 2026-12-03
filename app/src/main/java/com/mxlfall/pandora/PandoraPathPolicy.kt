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
            isChild(rootCanonicalPath,candidateCanonicalPath)

    fun isChild(folderCanonicalPath: String, candidateCanonicalPath: String): Boolean =
        candidateCanonicalPath != folderCanonicalPath &&
            candidateCanonicalPath.startsWith(if(folderCanonicalPath.endsWith(File.separator))folderCanonicalPath else folderCanonicalPath + File.separator)
}
