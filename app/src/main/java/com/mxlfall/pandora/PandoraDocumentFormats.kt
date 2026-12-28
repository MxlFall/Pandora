package com.mxlfall.pandora

import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

internal object PandoraDocumentFormats {
    private val text="txt log md markdown csv tsv json jsonl xml html htm css js jsx ts tsx py lua kt kts java c h cpp hpp cs rs go rb php sh bash bat cmd ini cfg conf yaml yml toml sql srt vtt ass ssa properties gradle gitignore env rpy ks".split(' ').toSet()
    private val audio="mp3 wav flac ogg oga opus aac m4a m4b amr aiff aif wma ac3 eac3".split(' ').toSet()
    fun kind(name:String,mode:String="auto"):String? {
        if(mode!="auto")return mode.takeIf{it in setOf("text","pdf","cbz","audio","hex","docx","epub","fb2")}
        if(name.endsWith(".fb2.zip",ignoreCase=true))return "fb2"
        val ext=name.substringAfterLast('.',"").lowercase(Locale.ROOT)
        return when(ext) {
            "pdf"->"pdf";"cbz","cbr","cb7","cbt"->"cbz";"docx"->"docx";"epub"->"epub";"fb2"->"fb2"
            in text->"text";in audio->"audio"
            "bin","dat","hex","rom","rawbin","dump","prx","elf","pmf","at3","sfo","rpyc"->"hex"
            else->null
        }
    }
    const val TEXT_BYTES=32768
    const val HEX_BYTES=4096
    fun count(length:Long,size:Int):Long=if(length<=0)1 else (length-1)/size+1
    fun read(file:File,offset:Long,size:Int):ByteArray{
        require(offset>=0&&size in 1..TEXT_BYTES+4)
        return RandomAccessFile(file,"r").use{raf->
            if(offset>=raf.length())ByteArray(0)else{
                raf.seek(offset);ByteArray(minOf(size.toLong(),raf.length()-offset).toInt()).also{raf.readFully(it)}
            }
        }
    }
    fun hex(bytes:ByteArray,offset:Long):String=buildString{
        for(start in bytes.indices step 16){
            append(java.lang.Long.toHexString(offset+start).uppercase(Locale.ROOT).padStart(8,'0'));append("  ")
            for(i in 0..15){
                if(start+i<bytes.size)append((bytes[start+i].toInt() and 255).toString(16).uppercase(Locale.ROOT).padStart(2,'0'))else append("  ")
                append(' ');if(i==7)append(' ')
            }
            append(" |")
            for(i in start until minOf(start+16,bytes.size)){val n=bytes[i].toInt() and 255;append(if(n in 32..126)n.toChar()else '.')}
            append("|\n")
        }
    }
    // UTF-8 chunks align at code point boundaries. UTF-16 BOM is handled separately.
    fun textPage(file:File,page:Long):String {
        val offset=page*TEXT_BYTES
        val bom=read(file,0,3)
        if(bom.size>=2&&((bom[0].toInt() and 255)==255&&(bom[1].toInt() and 255)==254||
                (bom[0].toInt() and 255)==254&&(bom[1].toInt() and 255)==255)){
            val littleEndian=(bom[0].toInt() and 255)==255
            val charset=if(littleEndian)Charsets.UTF_16LE else Charsets.UTF_16BE
            val bytes=read(file,offset,TEXT_BYTES+2)
            fun unit(data:ByteArray,at:Int):Int {
                val a=data[at].toInt() and 255
                val b=data[at+1].toInt() and 255
                return if(littleEndian)a or (b shl 8) else (a shl 8) or b
            }
            var start=if(page==0L)minOf(2,bytes.size)else 0
            var end=minOf(TEXT_BYTES,bytes.size)
            // Keep a surrogate pair together when it crosses the fixed byte boundary.
            if(page>0&&bytes.size>=2&&unit(bytes,0) in 0xDC00..0xDFFF){
                val previous=read(file,offset-2,2)
                if(previous.size==2&&unit(previous,0) in 0xD800..0xDBFF)start=2
            }
            if(end>=2&&end+2<=bytes.size&&unit(bytes,end-2) in 0xD800..0xDBFF&&unit(bytes,end) in 0xDC00..0xDFFF)end+=2
            return String(bytes,start,(end-start).coerceAtLeast(0),charset)
        }
        val bytes=read(file,offset,TEXT_BYTES+3)
        fun continuation(v:Byte)=(v.toInt() and 0xc0)==0x80
        var start=0
        if(page==0L&&bytes.size>=3&&bytes[0]==0xef.toByte()&&bytes[1]==0xbb.toByte()&&bytes[2]==0xbf.toByte())start=3
        else if(page>0)while(start<minOf(3,bytes.size)&&continuation(bytes[start]))start++
        var end=minOf(TEXT_BYTES,bytes.size)
        while(end<bytes.size&&continuation(bytes[end]))end++
        return String(bytes,start,(end-start).coerceAtLeast(0),Charsets.UTF_8)
    }
    fun comicPage(name:String):Boolean{
        val normalized=name.replace('\\','/')
        return !normalized.startsWith("/")&&!normalized.split('/').any{it==".."||it.startsWith(".")}&&
            normalized.substringAfterLast('.',"").lowercase(Locale.ROOT) in setOf("jpg","jpeg","png","webp","bmp")
    }
    fun comparePages(left:String,right:String):Int {
        val order=naturalCompare(left.replace('\\','/'),right.replace('\\','/'))
        return if(order!=0)order else left.compareTo(right)
    }
    val pageOrder=Comparator<String>(::comparePages)
    /** Fila de arquivos do mesmo tipo na pasta, em ordem natural, para navegação
     *  entre arquivos no visualizador. Se o arquivo atual não se encaixar, mantém
     *  somente ele. */
    fun documentQueue(folder:File?,current:File,documentKind:String,limit:Int=500):List<File>{
        if(folder==null)return listOf(current)
        val siblings=folder.listFiles()?.filter{it.isFile&&it.canRead()&&kind(it.name)==documentKind}
            ?.sortedWith(Comparator{a,b->comparePages(a.name,b.name)}).orEmpty()
        return queueWindow(siblings,current,limit)
    }
    /** Retain the current volume even when it is beyond the first 500 files. */
    fun queueWindow(files:List<File>,current:File,limit:Int=500):List<File>{
        require(limit>0)
        val unique=files.distinct()
        val index=unique.indexOf(current)
        if(index<0)return listOf(current)
        val start=(index-limit/2).coerceIn(0,(unique.size-limit).coerceAtLeast(0))
        return unique.subList(start,minOf(start+limit,unique.size))
    }
    // Retained for compatibility with existing tests and callers.
    fun naturalKey(name:String)=Regex("\\d+").replace(name.lowercase(Locale.ROOT)){it.value.padStart(20,'0')}
}
