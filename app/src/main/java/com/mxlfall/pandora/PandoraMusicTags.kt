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
        "albumArtist" to "TPE2", "genre" to "TCON", "track" to "TRCK", "year" to "TYER",
        "disc" to "TPOS", "composer" to "TCOM", "copyright" to "TCOP", "comment" to "COMM", "lyrics" to "USLT")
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

    private fun readTag(input:RandomAccessFile):Pair<Int,ByteArray> {
        val head=ByteArray(10)
        input.readFully(head)
        val tagged=String(head,0,3,Charsets.US_ASCII)=="ID3"
        val version=if(tagged)head[3].toInt() else 3
        require(!tagged || (version in 3..4 && head[4].toInt()==0 && head[5].toInt()==0)) {
            "Tag ID3 especial ou incompatível. O original foi preservado."
        }
        val original=if(tagged) ByteArray(size(head,6,true)).also{input.readFully(it)}
            else ByteArray(0).also{input.seek(0)}
        return version to original
    }

    private fun frameId(key:String,version:Int):String =
        if(key=="year" && version==4) "TDRC" else fields[key]?:error("Campo de música não suportado.")

    private fun decodeText(bytes:ByteArray,start:Int,end:Int,encoding:Int):String {
        require(start<=end)
        val charset=when(encoding){
            0->Charsets.ISO_8859_1
            1->Charsets.UTF_16
            2->Charsets.UTF_16BE
            3->Charsets.UTF_8
            else->error("Codificação ID3 não suportada.")
        }
        return String(bytes,start,end-start,charset).trimEnd('\u0000')
    }

    private fun decodeField(bytes:ByteArray,start:Int,end:Int,id:String):String? {
        if(start>=end)return null
        val encoding=bytes[start].toInt() and 255
        if(encoding !in 0..3)return null
        var from=start+1
        if(id=="COMM"||id=="USLT"){
            if(end-from<3)return null
            from+=3 // language; skip the terminated description
            val wide=encoding==1||encoding==2
            val step=if(wide)2 else 1
            while(from+step<=end){
                if(bytes[from].toInt()==0&&(!wide||bytes[from+1].toInt()==0)){
                    from+=step
                    return decodeText(bytes,from,end,encoding)
                }
                from+=step
            }
            return null
        }
        return decodeText(bytes,from,end,encoding).substringBefore('\u0000')
    }

    /** Read supported plain ID3 frames without reading or decoding the audio. */
    fun editableFields(source:File):Map<String,String> = RandomAccessFile(source,"r").use { input ->
        val (version,body)=readTag(input)
        val keys=fields.keys.associateBy{frameId(it,version)}
        val result=linkedMapOf<String,String>()
        var offset=0
        while(offset<body.size&&body[offset].toInt()!=0){
            require(offset+10<=body.size){"Cabeçalho ID3 incompleto."}
            val id=String(body,offset,4,Charsets.US_ASCII)
            val end=offset+10+size(body,offset+4,version==4)
            require(id.matches(frameName)&&end<=body.size){"Quadro ID3 inválido."}
            val key=keys[id]
            if(key!=null&&key !in result&&body[offset+8].toInt()==0&&body[offset+9].toInt()==0){
                decodeField(body,offset+10,end,id)?.let{result[key]=it}
            }
            offset=end
        }
        for(i in offset until body.size)require(body[i].toInt()==0){"Preenchimento ID3 inválido."}
        result
    }

    private fun header(input:RandomAccessFile, changes:Map<String,String>, cover:ByteArray?):ByteArray {
        val (version,original)=readTag(input)
        val start=input.filePointer
        val sync=input.read()
        val flags=input.read()
        val rate=input.read()
        require(sync==255 && flags>=0 && flags and 0xe6==0xe2 && flags and 0x18!=8 &&
            rate>=0 && rate and 0xf0!=0xf0 && rate and 0x0c!=0x0c) { "Fluxo MP3 não reconhecido." }
        input.seek(start)
        val edits=changes.mapKeys{ (key,_) -> frameId(key,version) }
        val body=ByteArrayOutputStream()
        var offset=0
        while(offset<original.size && original[offset].toInt()!=0) {
            require(offset+10<=original.size) { "Cabeçalho ID3 incompleto." }
            val id=String(original,offset,4,Charsets.US_ASCII)
            val end=offset+10+size(original,offset+4,version==4)
            require(id.matches(frameName) && end<=original.size) { "Quadro ID3 inválido." }
            if(id !in edits && !(id=="APIC" && cover!=null))body.write(original,offset,end-offset)
            else require(original[offset+8].toInt()==0&&original[offset+9].toInt()==0){
                "Quadro ID3 protegido ou especial. O original foi preservado."
            }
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
            val maxLength=when(id){"USLT"->32768;"COMM"->2048;else->512}
            require(text.length<=maxLength && '\u0000' !in text){"Campo de música inválido."}
            if(text.isNotEmpty()){
                val encoded=text.toByteArray(Charsets.UTF_16)
                val value=if(id=="COMM"||id=="USLT")
                    byteArrayOf(1,117,110,100,-2,-1,0,0)+encoded // UTF-16, und, empty description
                else byteArrayOf(1)+encoded
                appendFrame(id,value)
            }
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

    private val commonFields=setOf("artist","album","albumArtist","genre","year","disc","composer","copyright","comment")
    /** Only explicitly selected shared fields change. Numbering follows the submitted order,
     * including positions whose files fail, so subsequent tracks do not shift. */
    fun batchFields(common:Map<String,String>,first:Int?,index:Int):Map<String,String>{
        require(common.keys.all{it in commonFields}){"Campo não permitido em lote."}
        require(index in 0..99&&(first==null||first in 1..9999)){"Numeração inválida."}
        return common.toMutableMap().apply{
            if(first!=null)put("track",(first+index).toString())
        }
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
            PandoraOperation.check()
            Files.move(temp.toPath(),output.toPath())
            return output
        } finally { temp.delete() }
    }
}
