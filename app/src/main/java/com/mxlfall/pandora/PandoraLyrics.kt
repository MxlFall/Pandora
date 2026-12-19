package com.mxlfall.pandora

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.util.Locale

/** Local lyrics only; no network access or writes to audio/sidecar files. */
internal object PandoraLyrics {
    private const val MAX_BYTES = 256 * 1024
    private const val MAX_LINES = 5000
    private val timestamp = Regex("\\[([0-9]{1,5}):([0-5][0-9])(?:[.:]([0-9]{1,3}))?\\]")
    private val metadata = Regex("^\\[([a-zA-Z]+):(.*)]$")
    data class Cue(val timeMs: Long, val text: String)
    data class Document(val text: String, val cues: List<Cue>, val starts: List<Int>) {
        fun activeAt(positionMs: Long): Int {
            var low = 0
            var high = cues.size
            while (low < high) {
                val mid = (low + high) ushr 1
                if (cues[mid].timeMs <= positionMs) low = mid + 1 else high = mid
            }
            return low - 1
        }
    }

    fun plain(text: String): Document? {
        require(text.length <= MAX_BYTES) { "Letra muito grande." }
        val clean = text.removePrefix("\uFEFF").trim()
        return if (clean.isBlank()) null else Document(clean, emptyList(), emptyList())
    }

    fun parse(text: String): Document? {
        require(text.length <= MAX_BYTES) { "Letra muito grande." }
        val raw = mutableListOf<Cue>()
        val untimed = mutableListOf<String>()
        var offset = 0L
        var expanded = 0L
        for (line in text.removePrefix("\uFEFF").lineSequence()) {
            val value = line.trim()
            val tag = metadata.matchEntire(value)
            if (tag != null) {
                val key = tag.groupValues[1].lowercase(Locale.ROOT)
                if (key == "offset") {
                    offset = tag.groupValues[2].trim().toLongOrNull()?.coerceIn(-86_400_000L, 86_400_000L) ?: 0L
                }
                if (key in setOf("ar","al","ti","au","by","re","ve","length","offset","id","tool")) continue
            }
            var at = 0
            val times = mutableListOf<Long>()
            while (at < value.length && value[at] == '[') {
                val match = timestamp.find(value, at) ?: break
                if (match.range.first != at) break
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3].padEnd(3, '0').toLong()
                times.add(minutes * 60_000L + seconds * 1000L + fraction)
                require(raw.size + times.size <= MAX_LINES) { "Letra com marcações demais." }
                at = match.range.last + 1
            }
            if (times.isEmpty()) {
                untimed.add(line)
            } else {
                val lyric = value.substring(at).trimStart()
                expanded += (lyric.length + 1L) * times.size
                require(expanded <= MAX_BYTES) { "Letra muito grande." }
                times.forEach { raw.add(Cue(it, lyric)) }
            }
        }
        if (raw.isEmpty()) return plain(untimed.joinToString("\n"))
        val cues = raw.map { it.copy(timeMs = (it.timeMs + offset).coerceAtLeast(0)) }
            .sortedBy { it.timeMs }.groupBy { it.timeMs }
            .map { (time, entries) -> Cue(time, entries.map { it.text }.distinct().joinToString("\n")) }
        if (cues.none { it.text.isNotBlank() }) return null
        val starts = mutableListOf<Int>()
        val display = buildString {
            cues.forEachIndexed { index, cue ->
                if (index > 0) append('\n')
                starts.add(length)
                append(cue.text)
            }
        }
        return Document(display, cues, starts)
    }

    private fun readBounded(file: File): String {
        require(file.length() in 1L..MAX_BYTES.toLong()) { "Arquivo LRC vazio ou muito grande." }
        return file.inputStream().use(::readText)
    }

    fun readText(input: InputStream): String {
        val bytes = run {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                if (Thread.currentThread().isInterrupted) throw java.io.IOException("Leitura interrompida.")
                val n = input.read(buffer)
                if (n < 0) break
                require(n <= MAX_BYTES - out.size()) { "Arquivo LRC muito grande." }
                out.write(buffer, 0, n)
            }
            out.toByteArray()
        }
        val charset = when {
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString()
    }

    private fun sidecarText(audio: File): String? {
        val folder = audio.parentFile ?: return null
        val file = listOf("lrc", "LRC").asSequence()
            .map { File(folder, audio.nameWithoutExtension + "." + it) }
            .firstOrNull { it.isFile && it.canRead() && !Files.isSymbolicLink(it.toPath()) }
            ?: return null
        return readBounded(file)
    }

    fun sidecar(audio: File): Document? = sidecarText(audio)?.let(::parse)

    private fun importedFile(directory:File,audio:File):File {
        return importedPath(directory,audio.canonicalPath)
    }

    private fun importedPath(directory:File,path:String):File {
        val key=MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
            .joinToString(""){ "%02x".format(Locale.ROOT,it.toInt() and 255) }
        return File(directory,key+".lrc")
    }

    fun hasImported(directory:File,audio:File)=importedFile(directory,audio).isFile

    /** Called after successful rename/move operations, individually or in batch. Never overwrite another imported lyric. */
    fun relocateImported(directory:File,oldCanonicalPath:String,target:File){
        val from=importedPath(directory,oldCanonicalPath)
        val to=importedFile(directory,target)
        if(from==to||!from.isFile)return
        require(!to.exists()){"Já existe letra vinculada ao destino."}
        Files.move(from.toPath(),to.toPath())
    }

    /** Validate before replacing the private copy. The audio and external LRC remain untouched. */
    fun import(directory:File,audio:File,input:InputStream) {
        val text=readText(input).removePrefix("\uFEFF")
        require(parse(text)!=null){"Letra vazia ou inválida."}
        val bytes=text.toByteArray(Charsets.UTF_8)
        require(bytes.size in 1..MAX_BYTES){"Letra muito grande."}
        require(directory.isDirectory||directory.mkdirs()){"Pasta de letras indisponível."}
        val target=importedFile(directory,audio)
        val temporary=File.createTempFile(".lyrics-", ".tmp",directory)
        try {
            temporary.outputStream().use{it.write(bytes);it.fd.sync()}
            Files.move(temporary.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
        }finally{temporary.delete()}
    }

    fun removeImported(directory:File,audio:File) {
        val target=importedFile(directory,audio)
        require(!target.exists()||target.delete()){"Não foi possível remover a letra importada."}
    }

    private fun localText(audio:File,directory:File?):String? {
        if(directory!=null){
            val imported=importedFile(directory,audio)
            if(imported.isFile)return readBounded(imported)
        }
        return sidecarText(audio)
    }

    private fun embeddedText(audio:File):String? =
        if(audio.extension.equals("mp3",true))runCatching{PandoraMusicTags.editableFields(audio)["lyrics"]}.getOrNull()else null

    fun load(audio: File,directory:File?=null): Document? {
        localText(audio,directory)?.let{parse(it)?.let{return it}}
        return embeddedText(audio)?.let(::plain)
    }

    /** Preserve local timestamps, metadata and offset. Embedded plain lyrics export as untimed LRC. */
    fun export(audio:File,directory:File):ByteArray {
        val raw=localText(audio,directory)
        val text=raw?.takeIf{parse(it)!=null}?:embeddedText(audio)?.takeIf{plain(it)!=null}
            ?:error("Nenhuma letra disponível.")
        return text.removePrefix("\uFEFF").toByteArray(Charsets.UTF_8).also{
            require(it.size in 1..MAX_BYTES){"Letra muito grande para exportar."}
        }
    }
}
