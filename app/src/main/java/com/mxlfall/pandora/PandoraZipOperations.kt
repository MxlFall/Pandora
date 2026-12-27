package com.mxlfall.pandora

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Compactação e leitura local. O libarchive lê RAR tradicional/RAR5, ZIP, 7z,
 * TAR e seus filtros; nunca recebe uma instrução para gravar caminhos do arquivo.
 * A extração é intermediada por uma área temporária e não substitui arquivos.
 * O nome do objeto é mantido para compatibilidade com os testes existentes.
 */
internal object PandoraZipOperations {
    private const val MAX_ENTRIES = 25000
    private const val MAX_DEPTH = 32
    private const val MAX_BYTES = 6L * 1024 * 1024 * 1024
    private const val MAX_ONE_FILE = 2L * 1024 * 1024 * 1024
    private const val BUFFER_SIZE = 64 * 1024
    private const val PREVIEW_LIMIT = 500

    private data class Format(val name: String, val family: Int, val filter: Int = Archive.FILTER_NONE,
                              val raw: Boolean = false)

    // Order matters: multipart extensions must be recognized before their suffixes.
    private val formats = linkedMapOf(
        ".tar.gz" to Format("TAR.GZ", Archive.FORMAT_TAR, Archive.FILTER_GZIP),
        ".tar.bz2" to Format("TAR.BZ2", Archive.FORMAT_TAR, Archive.FILTER_BZIP2),
        ".tar.xz" to Format("TAR.XZ", Archive.FORMAT_TAR, Archive.FILTER_XZ),
        ".tgz" to Format("TAR.GZ", Archive.FORMAT_TAR, Archive.FILTER_GZIP),
        ".tbz2" to Format("TAR.BZ2", Archive.FORMAT_TAR, Archive.FILTER_BZIP2),
        ".txz" to Format("TAR.XZ", Archive.FORMAT_TAR, Archive.FILTER_XZ),
        ".zip" to Format("ZIP", Archive.FORMAT_ZIP),
        ".jar" to Format("ZIP", Archive.FORMAT_ZIP),
        ".war" to Format("ZIP", Archive.FORMAT_ZIP),
        ".rar" to Format("RAR", Archive.FORMAT_RAR),
        ".7z" to Format("7Z", Archive.FORMAT_7ZIP),
        ".tar" to Format("TAR", Archive.FORMAT_TAR),
        ".gz" to Format("GZIP", Archive.FORMAT_RAW, Archive.FILTER_GZIP, true),
        ".bz2" to Format("BZIP2", Archive.FORMAT_RAW, Archive.FILTER_BZIP2, true),
        ".xz" to Format("XZ", Archive.FORMAT_RAW, Archive.FILTER_XZ, true),
        ".zst" to Format("ZSTANDARD", Archive.FORMAT_RAW, Archive.FILTER_ZSTD, true),
        ".zstd" to Format("ZSTANDARD", Archive.FORMAT_RAW, Archive.FILTER_ZSTD, true),
        ".lz" to Format("LZIP", Archive.FORMAT_RAW, Archive.FILTER_LZIP, true),
        ".lzma" to Format("LZMA", Archive.FORMAT_RAW, Archive.FILTER_LZMA, true),
        ".lha" to Format("LHA", Archive.FORMAT_LHA),
        ".lzh" to Format("LHA", Archive.FORMAT_LHA),
        ".cab" to Format("CAB", Archive.FORMAT_CAB)
    )

    private fun suffix(name: String): String? =
        formats.keys.firstOrNull { name.lowercase(Locale.ROOT).endsWith(it) }

    internal fun recognizes(name: String): Boolean = suffix(name) != null || name.endsWith(".arj", true)

    internal fun directoryName(name: String): String {
        val extension = suffix(name) ?: error("Formato de arquivo não suportado.")
        return PandoraPathPolicy.validateSegment(name.dropLast(extension.length))
    }

    internal fun safeEntryParts(entry: String): List<String> {
        require(entry.isNotEmpty() && !entry.startsWith('/') &&
            '\\' !in entry && '\u0000' !in entry && ':' !in entry
        ) { "Nome perigoso dentro do arquivo compactado." }
        val parts = entry.trimEnd('/').split('/')
        require(parts.size in 1..MAX_DEPTH) { "Muitas pastas aninhadas no arquivo." }
        parts.forEach { PandoraPathPolicy.validateSegment(it) }
        return parts
    }

    private fun exists(file: File) = Files.exists(file.toPath(), NOFOLLOW_LINKS)

    private fun checkNoLinks(file: File) {
        require(!Files.isSymbolicLink(file.toPath())) { "Links simbólicos não são permitidos." }
    }

    private fun checkInterrupted() {
        if (Thread.currentThread().isInterrupted) throw IOException("Operação interrompida.")
    }

    private fun checkArchive(file: File): Format {
        checkNoLinks(file)
        require(file.isFile && file.canRead()) { "Arquivo inacessível: ${file.name}" }
        require(file.length() > 0) { "Arquivo vazio ou corrompido: ${file.name}" }
        require(!Regex("\\.part\\d+\\.rar$", RegexOption.IGNORE_CASE).containsMatchIn(file.name)) {
            "RAR dividido em volumes ainda não é suportado. Não houve extração parcial."
        }
        if (file.name.endsWith(".rar", true)) {
            val firstLegacyVolume = File(file.parentFile, file.nameWithoutExtension + ".r00")
            val firstLegacyVolumeUpper = File(file.parentFile, file.nameWithoutExtension + ".R00")
            require(!exists(firstLegacyVolume) && !exists(firstLegacyVolumeUpper)) {
                "RAR dividido em volumes ainda não é suportado."
            }
        }
        val ext = suffix(file.name) ?: error("Formato não suportado para extração: ${file.name}")
        return formats.getValue(ext)
    }

    private fun <T> nativeOperation(block: () -> T): T = try {
        block()
    } catch (e: LinkageError) {
        throw IOException("O leitor de arquivos compactados não está disponível neste dispositivo.", e)
    } catch (e: ArchiveException) {
        val detail = e.message.orEmpty()
        val lower = detail.lowercase(Locale.ROOT)
        val message = when {
            "passphrase" in lower || "password" in lower ->
                "Senha ausente ou incorreta, ou criptografia não suportada."
            "encrypt" in lower -> "Criptografia não suportada para este arquivo."
            "volume" in lower -> "Arquivo dividido em volumes ou parte ausente."
            "unsupported" in lower || "not support" in lower ->
                "Método de compactação não suportado pelo leitor."
            else -> "Não foi possível processar o arquivo; ele pode estar incompleto ou corrompido."
        }
        throw IOException(message + if (detail.isNotBlank()) " (${detail.take(180)})" else "", e)
    }

    // Every regular entry is copied in bounded chunks; metadata is not trusted.
    private data class Entry(val parts: List<String>, val folder: Boolean, val size: Long,
                             val encrypted: Boolean)

    private fun <T> readArchive(
        file: File, password: String, visitor: (Entry, Long) -> Unit, result: () -> T
    ): T = nativeOperation {
        val format = checkArchive(file)
        require(password.length <= 1024 && '\u0000' !in password) { "Senha inválida." }
        val archive = Archive.readNew()
        try {
            Archive.setCharset(archive, "UTF-8".toByteArray())
            Archive.readSupportFilterNone(archive)
            if (format.filter != Archive.FILTER_NONE)
                Archive.readSupportFilterByCode(archive, format.filter)
            Archive.readSupportFormatByCode(archive, format.family)
            if (format.family == Archive.FORMAT_RAR) Archive.readSupportFormatRar5(archive)
            if (format.raw) Archive.readSupportFormatTar(archive)
            if (password.isNotEmpty()) Archive.readAddPassphrase(archive, password.toByteArray())
            Archive.readOpenFileName(archive, file.absolutePath.toByteArray(), BUFFER_SIZE.toLong())
            var handle = Archive.readNextHeader(archive)
            val family = Archive.format(archive) and Archive.FORMAT_BASE_MASK
            require(family == format.family ||
                (format.family == Archive.FORMAT_RAR && family == Archive.FORMAT_RAR_V5) ||
                (format.raw && family == Archive.FORMAT_TAR)) {
                "O conteúdo não corresponde ao formato de ${file.name}."
            }
            if (format.filter != Archive.FILTER_NONE) {
                require((0 until Archive.filterCount(archive)).any {
                    Archive.filterCode(archive, it) == format.filter
                }) { "Arquivo compactado inválido: ${file.name}" }
            }
            var count = 0
            while (handle != 0L) {
                checkInterrupted()
                require(++count <= MAX_ENTRIES) { "Arquivo contém itens demais." }
                require(!ArchiveEntry.hardlinkIsSet(handle) &&
                    ArchiveEntry.symlink(handle) == null) { "Links internos não são permitidos." }
                val type = ArchiveEntry.filetype(handle)
                require(type == ArchiveEntry.AE_IFREG || type == ArchiveEntry.AE_IFDIR) {
                    "O arquivo contém um tipo de entrada que não pode ser extraído com segurança."
                }
                val folder = type == ArchiveEntry.AE_IFDIR
                var name = if (family == Archive.FORMAT_RAW) directoryName(file.name)
                    else ArchiveEntry.pathnameUtf8(handle)
                        ?: ArchiveEntry.pathname(handle)?.let { bytes ->
                            Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                        }
                        ?: error("Nome de entrada inválido.")
                // TAR commonly uses an explicit ./ root. RAR on Windows uses backslashes.
                if (family == Archive.FORMAT_TAR) {
                    while (name.startsWith("./")) name = name.drop(2)
                    if (folder && (name.isEmpty() || name == ".")) {
                        Archive.readDataSkip(archive)
                        handle = Archive.readNextHeader(archive)
                        continue
                    }
                }
                if (family == Archive.FORMAT_RAR || family == Archive.FORMAT_RAR_V5)
                    name = name.replace('\\', '/')
                val parts = safeEntryParts(name)
                val size = if (ArchiveEntry.sizeIsSet(handle)) ArchiveEntry.size(handle) else -1L
                require(size in -1L..MAX_ONE_FILE) { "Entrada grande demais: ${parts.last()}" }
                visitor(Entry(parts, folder, size, ArchiveEntry.isEncrypted(handle)), archive)
                handle = Archive.readNextHeader(archive)
            }
            Archive.readClose(archive)
            result()
        } finally {
            // A close/free failure must not mask the original extraction error.
            runCatching { Archive.free(archive) }
        }
    }

    private fun copyEntry(archive: Long, output: OutputStream, entry: Entry,
                          onBytes: (Long) -> Unit) {
        val bytes = ByteArray(BUFFER_SIZE)
        val buffer = ByteBuffer.wrap(bytes)
        var size = 0L
        while (true) {
            checkInterrupted()
            buffer.clear()
            Archive.readData(archive, buffer)
            val read = buffer.position()
            if (read == 0) break
            size += read
            require(size <= MAX_ONE_FILE) { "Entrada ultrapassa o limite de segurança." }
            onBytes(read.toLong())
            output.write(bytes, 0, read)
        }
        require(entry.size < 0 || size == entry.size) { "Entrada incompleta: ${entry.parts.last()}" }
    }

    fun list(archive: File, password: String = ""): JSONObject {
        val format = checkArchive(archive)
        val entries = JSONArray()
        var count = 0
        var encrypted = false
        var declared = 0L
        return readArchive(archive, password, { entry, reader ->
            count++
            encrypted = encrypted || entry.encrypted
            if (entry.size >= 0) {
                declared += entry.size
                require(declared <= MAX_BYTES) { "Arquivo ultrapassa o limite de segurança." }
            }
            if (entries.length() < PREVIEW_LIMIT) entries.put(
                JSONObject().put("name", entry.parts.joinToString("/") + if (entry.folder) "/" else "")
                    .put("folder", entry.folder).put("size", entry.size)
                    .put("encrypted", entry.encrypted)
            )
            Archive.readDataSkip(reader)
        }) {
            JSONObject().put("ok", true).put("count", count).put("entries", entries)
                .put("format", format.name).put("encrypted", encrypted)
                .put("message", "Conteúdo do arquivo compactado.")
        }
    }

    fun extract(files: List<File>, target: File, separate: Boolean, password: String = ""): JSONObject {
        checkNoLinks(target)
        require(target.isDirectory && target.canWrite()) { "Destino indisponível." }
        require(files.isNotEmpty() && files.size <= 100) { "Seleção inválida." }
        val prefixes = if (separate) files.map { directoryName(it.name) } else files.map { "" }
        if (separate) require(prefixes.distinct().size == prefixes.size) {
            "Dois arquivos gerariam a mesma pasta de destino."
        }
        files.forEach { checkArchive(it) }
        val staging = Files.createTempDirectory(target.toPath(), ".pandora-unpack-").toFile()
        val committed = mutableListOf<File>()
        val seen = hashSetOf<String>()
        var writtenBytes = 0L
        var declared = 0L
        var extracted = 0
        try {
            files.forEachIndexed { index, file ->
                val root = if (separate) File(staging, prefixes[index]) else staging
                if (separate) require(root.mkdir()) { "Não foi possível criar pasta temporária." }
                val format = checkArchive(file)
                readArchive(file, password, { entry, reader ->
                    require(++extracted <= MAX_ENTRIES) { "Seleção contém itens demais." }
                    if (entry.size >= 0) {
                        declared += entry.size
                        require(declared <= MAX_BYTES) { "Seleção ultrapassa o limite de segurança." }
                    }
                    val destination = entry.parts.fold(root) { dir, part -> File(dir, part) }
                    require(PandoraPathPolicy.isChild(staging.canonicalPath, destination.canonicalPath)) {
                        "Entrada fora da pasta de destino."
                    }
                    val relative = destination.relativeTo(staging).path
                    if (!entry.folder) require(seen.add(relative)) { "Nome repetido na extração: $relative" }
                    checkNoLinks(destination)
                    if (entry.folder) {
                        require(destination.isDirectory || destination.mkdirs()) {
                            "Não foi possível criar pasta: $relative"
                        }
                        Archive.readDataSkip(reader)
                    } else {
                        if (entry.encrypted) {
                            require(password.isNotEmpty()) { "Este arquivo exige uma senha." }
                            require(format.family == Archive.FORMAT_ZIP) {
                                "RAR/7Z criptografados ainda não são suportados."
                            }
                        }
                        require(!exists(destination)) { "Nome duplicado na extração: $relative" }
                        val parent = destination.parentFile ?: error("Pasta inválida.")
                        require(parent.isDirectory || parent.mkdirs()) { "Não foi possível criar pasta." }
                        require(destination.createNewFile()) { "Nome duplicado na extração: $relative" }
                        BufferedOutputStream(FileOutputStream(destination)).use { output ->
                            copyEntry(reader, output, entry) { bytes ->
                                writtenBytes += bytes
                                require(writtenBytes <= MAX_BYTES) { "Seleção ultrapassa o limite de segurança." }
                            }
                        }
                    }
                }) { Unit }
            }
            val top = staging.listFiles() ?: error("Não foi possível ler o resultado.")
            require(top.isNotEmpty()) { "Arquivo compactado vazio." }
            top.forEach {
                require(!exists(File(target, it.name))) {
                    "Já existe ${it.name} no destino. Nenhum arquivo foi substituído."
                }
            }
            try {
                top.forEach {
                    checkInterrupted()
                    val destination = File(target, it.name)
                    Files.move(it.toPath(), destination.toPath())
                    committed.add(destination)
                }
            } catch (e: Exception) {
                committed.asReversed().forEach { it.deleteRecursively() }
                throw e
            }
            return JSONObject().put("ok", true).put("completed", files.size)
                .put("entries", extracted).put("bytes", writtenBytes)
                .put("message", "Extração concluída: $extracted item(ns).")
        } finally {
            staging.deleteRecursively()
        }
    }

    // Validate every source before opening the output, then enforce limits while reading.
    private data class Source(val file: File, val relative: String, val folder: Boolean, val size: Long)

    private fun sources(files: List<File>, folder: File): List<Source> {
        require(files.isNotEmpty()) { "Selecione ao menos um arquivo." }
        val result = mutableListOf<Source>()
        val names = hashSetOf<String>()
        var total = 0L
        val destination = folder.canonicalPath
        fun add(file: File, name: String) {
            checkInterrupted()
            checkNoLinks(file)
            require(result.size < MAX_ENTRIES) { "Muitos itens para compactar." }
            safeEntryParts(name)
            require(names.add(name)) { "Arquivo repetido na seleção." }
            require(file.canRead() && (file.isFile || file.isDirectory)) { "Arquivo inacessível: ${file.name}" }
            val directory = file.isDirectory
            val size = if (directory) 0L else file.length()
            if (directory) require(!PandoraPathPolicy.isInside(file.canonicalPath, destination)) {
                "Não é possível criar o arquivo compactado dentro de uma pasta que está sendo compactada."
            }
            total += size
            require(size <= MAX_ONE_FILE && total <= MAX_BYTES) { "A seleção ultrapassa o limite de segurança." }
            result.add(Source(file, name, directory, size))
            if (directory) (file.listFiles() ?: error("Não foi possível ler a pasta ${file.name}"))
                .forEach { add(it, "$name/${it.name}") }
        }
        files.forEach { add(it, it.name) }
        return result
    }

    private fun writeSource(source: Source, consumer: (ByteArray, Int) -> Unit) {
        checkNoLinks(source.file)
        require(source.file.isFile && source.file.length() == source.size) {
            "O arquivo foi alterado durante a compactação: ${source.file.name}"
        }
        BufferedInputStream(FileInputStream(source.file)).use { input ->
            var size = 0L
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                checkInterrupted()
                val read = input.read(buffer)
                if (read < 0) break
                size += read
                require(size <= source.size) { "O arquivo foi alterado durante a compactação." }
                consumer(buffer, read)
            }
            require(size == source.size) { "O arquivo foi alterado durante a compactação." }
        }
    }

    private fun writeZip(temp: File, sources: List<Source>, level: Int) {
        ZipOutputStream(BufferedOutputStream(FileOutputStream(temp)), Charsets.UTF_8).use { zip ->
            zip.setLevel(level)
            sources.forEach { source ->
                checkInterrupted()
                val entry = ZipEntry(source.relative + if (source.folder) "/" else "")
                entry.time = source.file.lastModified()
                zip.putNextEntry(entry)
                if (!source.folder) writeSource(source) { data, count -> zip.write(data, 0, count) }
                zip.closeEntry()
            }
        }
    }

    private fun writeNative(temp: File, sources: List<Source>, level: Int, type: String) = nativeOperation {
        val writer = Archive.writeNew()
        try {
            Archive.setCharset(writer, "UTF-8".toByteArray())
            if (type == "7Z") {
                Archive.writeSetFormat7zip(writer)
                if (level == 0) Archive.writeSetFormatOption(writer, null, "compression".toByteArray(), "store".toByteArray())
                Archive.writeSetFormatOption(writer, null, "compression-level".toByteArray(), level.toString().toByteArray())
            } else {
                Archive.writeSetFormatPaxRestricted(writer)
                Archive.writeAddFilterGzip(writer)
                Archive.writeSetFilterOption(writer, null, "compression-level".toByteArray(), level.toString().toByteArray())
            }
            Archive.writeOpenFileName(writer, temp.absolutePath.toByteArray())
            for (source in sources) {
                checkInterrupted()
                val entry = ArchiveEntry.new1()
                require(entry != 0L) { "Não foi possível preparar entrada." }
                try {
                    ArchiveEntry.setPathname(entry, source.relative.toByteArray())
                    ArchiveEntry.setFiletype(entry, if (source.folder) ArchiveEntry.AE_IFDIR else ArchiveEntry.AE_IFREG)
                    ArchiveEntry.setPerm(entry, if (source.folder) 493 else 420)
                    ArchiveEntry.setSize(entry, source.size)
                    ArchiveEntry.setMtime(entry, source.file.lastModified() / 1000, 0)
                    Archive.writeHeader(writer, entry)
                    if (!source.folder) writeSource(source) { bytes, count ->
                        val buffer = ByteBuffer.wrap(bytes, 0, count)
                        while (buffer.hasRemaining()) {
                            val before = buffer.position()
                            Archive.writeData(writer, buffer)
                            require(buffer.position() > before) { "Não foi possível gravar o arquivo compactado." }
                        }
                    }
                    Archive.writeFinishEntry(writer)
                } finally { ArchiveEntry.free(entry) }
            }
            Archive.writeClose(writer)
        } finally { runCatching { Archive.free(writer) } }
    }

    fun create(files: List<File>, folder: File, name: String, level: Int): JSONObject {
        PandoraPathPolicy.validateSegment(name)
        checkNoLinks(folder)
        require(folder.isDirectory && folder.canWrite()) { "Destino indisponível." }
        require(level in 0..9) { "Nível de compactação inválido." }
        val type = when {
            name.endsWith(".zip", true) -> "ZIP"
            name.endsWith(".7z", true) -> "7Z"
            name.endsWith(".tar.gz", true) -> "TAR.GZ"
            else -> error("Criação disponível para ZIP, 7Z e TAR.GZ. RAR é somente leitura.")
        }
        val output = File(folder, name)
        require(!exists(output)) { "Já existe um arquivo com esse nome." }
        val sources = sources(files, folder)
        val temp = Files.createTempFile(folder.toPath(), ".pandora-archive-", ".part").toFile()
        try {
            if (type == "ZIP") writeZip(temp, sources, level) else writeNative(temp, sources, level, type)
            require(temp.length() > 0) { "O compactador não produziu um arquivo válido." }
            Files.move(temp.toPath(), output.toPath())
            return JSONObject().put("ok", true).put("completed", files.size)
                .put("bytes", output.length()).put("message", "$type criado: ${output.name}")
        } finally {
            temp.delete()
        }
    }
}
