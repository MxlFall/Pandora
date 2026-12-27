package com.mxlfall.pandora

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.Base64
import java.util.UUID

/** Streaming copy export. No source file is modified, and only validated image
 * bytes are committed to the user-visible destination. All calls are serialized
 * on the native file worker; synchronization also protects activity shutdown. */
internal class PandoraImageExport {
    companion object {
        private const val MAX_BYTES = 64L * 1024 * 1024
        private const val MAX_CHUNK = 256 * 1024
        private const val MAX_SIDE = 8192
        private const val MAX_PIXELS = 16_000_000L
        private val formats = mapOf(
            "image/png" to setOf("png"),
            "image/jpeg" to setOf("jpg", "jpeg"),
            "image/webp" to setOf("webp")
        )
    }

    private data class Pending(
        val id: String, val temp: File, val destination: File, val mime: String,
        val total: Long, val width: Int, val height: Int, var written: Long = 0
    )
    private var pending: Pending? = null
    private var closed = false

    @Synchronized
    fun begin(folder: File, name: String, mime: String, total: Long, width: Int, height: Int): String {
        require(!closed) { "Editor encerrado." }
        require(pending == null) { "Já existe uma exportação em andamento." }
        val validName = PandoraPathPolicy.validateSegment(name)
        require(!validName.startsWith('.') && ':' !in validName) { "Nome inválido." }
        val extensions = formats[mime] ?: error("Formato de saída não suportado.")
        require(validName.substringAfterLast('.', "").lowercase() in extensions) { "Extensão não corresponde ao formato." }
        require(total in 1..MAX_BYTES) { "Cópia vazia ou maior que 64 MiB." }
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE && width.toLong() * height <= MAX_PIXELS) {
            "Resolução acima do limite do editor."
        }
        val directory = folder.canonicalFile
        require(directory.isDirectory && directory.canWrite()) { "Pasta sem acesso para gravação." }
        val destination = File(directory, validName)
        require(!Files.exists(destination.toPath(), NOFOLLOW_LINKS)) { "Já existe um arquivo com esse nome. Escolha outro." }
        require(destination.canonicalFile.parentFile == directory) { "Destino inválido." }
        val temporary = Files.createTempFile(directory.toPath(), ".pandora-edit-", ".part").toFile()
        val id = UUID.randomUUID().toString()
        pending = Pending(id, temporary, destination, mime, total, width, height)
        return id
    }

    private fun session(id: String): Pending =
        pending?.takeIf { it.id == id } ?: error("Exportação inválida ou expirada.")

    @Synchronized
    fun append(id: String, offset: Long, encoded: String): Long {
        val p = session(id)
        require(offset == p.written) { "Trecho da imagem fora de ordem." }
        require(encoded.length in 4..((MAX_CHUNK + 2) / 3 * 4)) { "Trecho da imagem inválido." }
        val bytes = Base64.getDecoder().decode(encoded)
        require(bytes.isNotEmpty() && bytes.size <= MAX_CHUNK && p.written + bytes.size <= p.total) {
            "Trecho excede o tamanho da imagem."
        }
        try {
            FileOutputStream(p.temp, true).use { it.write(bytes) }
            p.written += bytes.size
            return p.written
        } catch (e: Exception) {
            abort(id)
            throw e
        }
    }

    @Synchronized
    fun finish(id: String, validate: (File, String, Int, Int) -> Boolean): File {
        val p = session(id)
        try {
            require(p.written == p.total && p.temp.length() == p.total) { "Cópia incompleta." }
            require(hasImageSignature(p.temp, p.mime) && validate(p.temp, p.mime, p.width, p.height)) {
                "A cópia não é uma imagem válida ou possui resolução divergente."
            }
            require(!Files.exists(p.destination.toPath(), NOFOLLOW_LINKS)) {
                "Já existe um arquivo com esse nome. Nenhum arquivo foi substituído."
            }
            // Same-directory move without REPLACE_EXISTING. No partial output is
            // visible before this point; collision keeps the previous file intact.
            Files.move(p.temp.toPath(), p.destination.toPath())
            return p.destination
        } finally {
            pending = null
            p.temp.delete()
        }
    }

    @Synchronized
    fun abort(id: String) {
        val p = pending?.takeIf { it.id == id } ?: return
        pending = null
        p.temp.delete()
    }

    @Synchronized
    fun close() {
        closed = true
        pending?.temp?.delete()
        pending = null
    }

    private fun hasImageSignature(file: File, mime: String): Boolean {
        val head = ByteArray(12)
        val n = file.inputStream().use { input ->
            var read = 0
            while (read < head.size) {
                val count = input.read(head, read, head.size - read)
                if (count < 0) break
                read += count
            }
            read
        }
        return when (mime) {
            "image/png" -> n >= 8 && head.copyOfRange(0, 8).contentEquals(
                byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
            )
            "image/jpeg" -> n >= 3 && head[0] == 0xff.toByte() && head[1] == 0xd8.toByte() && head[2] == 0xff.toByte()
            "image/webp" -> n >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(head, 8, 4, Charsets.US_ASCII) == "WEBP"
            else -> false
        }
    }
}
