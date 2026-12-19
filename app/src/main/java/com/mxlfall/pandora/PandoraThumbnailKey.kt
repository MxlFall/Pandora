package com.mxlfall.pandora

import java.io.File
import java.util.UUID

/** Chave canônica de miniatura compartilhada pelo explorador Compose e pelo bridge nativo. */
internal fun pandoraThumbnailKey(file: File, modified: Long, size: Long): String {
    val base = file.absolutePath + ":" + modified + ":" + size +
        if (file.extension.equals("xapk", true)) ":xapk-icon-v2" else ""
    return UUID.nameUUIDFromBytes(base.toByteArray(Charsets.UTF_8)).toString()
}
