package com.mxlfall.pandora

/** Avoid expensive recompression of already compressed payloads in fast and
 * normal ZIP mode. Max compression remains the user's explicit request. */
internal object PandoraArchiveCompression {
    private val packed = setOf("jpg","jpeg","png","webp","gif","heic","heif","avif","jxl",
        "mp3","aac","m4a","flac","ogg","opus","mp4","mkv","webm","mov",
        "zip","rar","7z","gz","xz","bz2","zst","apk","xapk","apks","docx","xlsx","pptx","epub","cbz","cbr")
    fun zipLevel(name:String, requested:Int):Int =
        if (requested in 1..6 && name.substringAfterLast('.', "").lowercase() in packed) 0 else requested
}
