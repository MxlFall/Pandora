package com.mxlfall.pandora

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.security.MessageDigest

/** Edits plain ID3v2.3/2.4 frames in a new file. Audio and unrelated frames are copied verbatim. */
internal object PandoraMusicTags {
    private const val MAX_TAG = 8 * 1024 * 1024
    private const val MAX_COVER = 2 * 1024 * 1024
    private val fields = mapOf("title" to "TIT2", "artist" to "TPE1", "album" to "TALB",
        "albumArtist" to "TPE2", "genre" to "TCON", "track" to "TRCK", "year" to "TYER")
    private val frameName = Regex("[A-Z0-9]{4}")

    private fun size(bytes:ByteArray, start:Int, sync:Boolean):Int {
        val bits = if(sync) 7 else 8
        var result = 0L
        for(i in start until start + 4) {
            val b = bytes[i].toInt() and 255
            require(!sync || b < 128) { "Tamanho ID3 inválido." }
            result = (result shl bits) or b.toLong()
        }
        require(result <= MAX_TAG) { "Metadados acima de 8 MB." }
        return result.toInt()
    }

    private fun sizeBytes(n:Int, sync:Boolean):ByteArray {
        val bits = if(sync) 7 else 8
        return ByteArray(4) { ((n ushr (bits*(3-it))) and ((1 shl bits)-1)).toByte() }
    }

    private fun header(input:RandomAccessFile, changes:Map<String,String>, cover:ByteArray?):ByteArray {
        val head=ByteArray(10)
        input.readFully(head)
        val tagged=String(head,0,3,Charsets.US_ASCII)=="ID3"
        val version=if(tagged)head[3].toInt() else 3
        require(!tagged || (version in 3..4 && head[4].toInt()==0 && head[5].toInt()==0)) {
            "Tag ID3 especial ou incompatível. O original foi preservado."
        }
        val original=if(tagged) ByteArray(size(head,6,true)).also{input.readFully(it)}
            else ByteArray(0).also{input.seek(0)}
        val start=input.filePointer
        val sync=input.read()
        val flags=input.read()
        val rate=input.read()
        require(sync==255 && flags>=0 && flags and 0xe6==0xe2 && flags and 0x18!=8 &&
            rate>=0 && rate and 0xf0!=0xf0 && rate and 0x0c!=0x0c) { "Fluxo MP3 não reconhecido." }
        input.seek(start)
        val edits=changes.mapKeys{ (key,_) ->
            if(key=="year" && version==4) "TDRC" else fields.getValue(key)
        }
        val body=ByteArrayOutputStream()
        var offset=0
        while(offset<original.size && original[offset].toInt()!=0) {
            require(offset+10<=original.size) { "Cabeçalho ID3 incompleto." }
            val id=String(original,offset,4,Charsets.US_ASCII)
            val end=offset+10+size(original,offset+4,version==4)
            require(id.matches(frameName) && end<=original.size) { "Quadro ID3 inválido." }
            if(id !in edits && !(id=="APIC" && cover!=null))body.write(original,offset,end-offset)
            offset=end
        }
        for(i in offset until original.size)require(original[i].toInt()==0){"Preenchimento ID3 inválido."}
        fun appendFrame(id:String, value:ByteArray) {
            require(body.size()+10+value.size<=MAX_TAG) { "Metadados acima de 8 MB." }
            body.write(id.toByteArray(Charsets.US_ASCII))
            body.write(sizeBytes(value.size,version==4))
            body.write(0);body.write(0);body.write(value)
        }
        for((id,raw) in edits) {
            val text=raw.trim()
            require(text.length<=512 && '\u0000' !in text){"Campo de música inválido."}
            if(text.isNotEmpty())appendFrame(id,byteArrayOf(1)+text.toByteArray(Charsets.UTF_16))
        }
        if(cover!=null && cover.isNotEmpty()) {
            require(cover.size in 8..MAX_COVER) { "Use uma capa de até 2 MB." }
            val mime=when {
                cover[0]==(-1).toByte() && cover[1]==(-40).toByte() -> "image/jpeg"
                cover.copyOfRange(0,8).contentEquals(byteArrayOf(-119,80,78,71,13,10,26,10)) -> "image/png"
                else -> error("Escolha uma capa JPEG ou PNG.")
            }
            appendFrame("APIC",byteArrayOf(0)+mime.toByteArray(Charsets.US_ASCII)+byteArrayOf(0,3,0)+cover)
        }
        return byteArrayOf(73,68,51,version.toByte(),0,0)+sizeBytes(body.size(),true)+body.toByteArray()
    }

    /** null keeps existing artwork, an empty array removes it. Never replace a user's file. */
    fun copy(source:File, folder:File, changes:Map<String,String>, cover:ByteArray?):File {
        require(source.extension.equals("mp3",true) && source.isFile && folder.isDirectory)
        require(changes.isNotEmpty() || cover!=null){"Nenhuma alteração selecionada."}
        val stamp=PandoraSourceStamp.capture(source)
        val base=source.nameWithoutExtension.take(48)
        val output=(1..999).asSequence().map { if(it==1) "$base (editada).mp3" else "$base (editada $it).mp3" }
            .firstNotNullOfOrNull { File(folder,it).takeUnless(File::exists) } ?: error("Nomes de saída esgotados.")
        val temp=File.createTempFile(".tags-", ".part",folder)
        try {
            val expected=MessageDigest.getInstance("SHA-256")
            val buffer=ByteArray(65536)
            RandomAccessFile(source,"r").use { input ->
                val tag=header(input,changes,cover)
                temp.outputStream().use { stream ->
                    stream.write(tag);expected.update(tag)
                    while(true){
                        PandoraOperation.check()
                        val n=input.read(buffer)
                        if(n<0)break
                        stream.write(buffer,0,n);expected.update(buffer,0,n);PandoraOperation.advance(n)
                    }
                    stream.fd.sync()
                }
            }
            val actual=MessageDigest.getInstance("SHA-256")
            temp.inputStream().use { stream ->
                while(true){
                    PandoraOperation.check()
                    val n=stream.read(buffer)
                    if(n<0)break
                    actual.update(buffer,0,n)
                }
            }
            check(actual.digest().contentEquals(expected.digest())){"Falha ao verificar o MP3."}
            PandoraSourceStamp.requireUnchanged(source,stamp)
            Files.move(temp.toPath(),output.toPath())
            return output
        } finally { temp.delete() }
    }
}
