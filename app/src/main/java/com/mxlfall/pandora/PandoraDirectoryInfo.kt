package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

/** One metadata query for a directory row. Fall back to File on providers
 * that cannot return BasicFileAttributes. Never modify the original. */
internal data class PandoraDirectoryInfo(
    val directory: Boolean,
    val regularFile: Boolean,
    val size: Long,
    val modified: Long
) {
    companion object {
        fun read(file: File): PandoraDirectoryInfo {
            val attrs = runCatching {
                Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
            }.getOrNull()
            if (attrs != null) return PandoraDirectoryInfo(
                attrs.isDirectory, attrs.isRegularFile,
                if (attrs.isRegularFile) attrs.size() else 0L,
                attrs.lastModifiedTime().toMillis()
            )
            val regular = file.isFile
            return PandoraDirectoryInfo(file.isDirectory, regular,
                if (regular) file.length() else 0L, file.lastModified())
        }
    }
}
