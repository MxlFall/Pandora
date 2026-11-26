package com.mxlfall.pandora

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.GZIPInputStream

/** Render SVG/SVGZ as an isolated image, not as executable HTML or a document. */
internal object PandoraSvgPreview {
    private const val MAX_XML_BYTES = 6 * 1024 * 1024
    private val unsafe = listOf(
        Regex("""<!\s*(?:DOCTYPE|ENTITY)""", RegexOption.IGNORE_CASE),
        Regex("""<\s*(?:script|foreignObject|iframe|object|embed|image)\b""",
            RegexOption.IGNORE_CASE),
        Regex("""\bon[a-z]+\s*=""", RegexOption.IGNORE_CASE),
        Regex("""(?:xlink:)?href\s*=\s*['"]\s*(?:https?:|file:|data:|javascript:|//)""",
            RegexOption.IGNORE_CASE),
        Regex("""url\s*\(\s*['"]?\s*(?:https?:|file:|data:|//)""",
            RegexOption.IGNORE_CASE)
    )

    fun sanitized(file: File): ByteArray {
        require(file.extension.lowercase() in setOf("svg", "svgz")) {
            "Formato SVG inválido."
        }
        val stream = if (file.extension.equals("svgz", true)) {
            GZIPInputStream(FileInputStream(file))
        } else FileInputStream(file)
        val bytes = stream.use { input ->
            val out = ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(chunk)
                if (n < 0) break
                require(out.size() + n <= MAX_XML_BYTES) { "SVG muito grande." }
                out.write(chunk, 0, n)
            }
            out.toByteArray()
        }
        val document = bytes.toString(Charsets.UTF_8)
        require(Regex("""<svg(?:\s|>)""", RegexOption.IGNORE_CASE).containsMatchIn(document)) {
            "O arquivo não contém SVG válido."
        }
        require(unsafe.none { it.containsMatchIn(document) }) {
            "SVG contém recursos externos ou elementos não permitidos."
        }
        return bytes
    }

    fun response(file: File): WebResourceResponse {
        val bytes = sanitized(file)
        return WebResourceResponse(
            "image/svg+xml", "utf-8", 200, "OK",
            mapOf("Content-Security-Policy" to
                "default-src 'none'; img-src 'none'; style-src 'unsafe-inline'; script-src 'none'; object-src 'none'"),
            ByteArrayInputStream(bytes)
        )
    }
}
