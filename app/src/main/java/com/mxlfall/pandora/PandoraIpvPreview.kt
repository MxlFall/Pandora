package com.mxlfall.pandora

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32

/** Conservative embedded PNG preview only. Not a decoder for ibisPaint layers. */
internal object PandoraIpvPreview {
    private const val LIMIT=48*1024*1024
    private val signature=byteArrayOf(0x89.toByte(),80,78,71,13,10,26,10)
    private const val MAX_RECORDS=2_000_000
    private const val MAX_PNG_BYTES=96*1024*1024
    private const val HEADER=0x01000100
    private const val IMAGE=0x01000500
    private const val END=0x01000600
    data class Preview(val offset:Long,val size:Int,val width:Int,val height:Int)
    /** Recognize the saved composite candidate from the observed record format,
     * never mistake arbitrary PNG data in drawing history or layer records for it.
     * All records must be framed correctly; no assumption about editable layers. */
    fun savedPreview(file:File):Preview?=java.io.RandomAccessFile(file,"r").use{r->
        if(r.length()<12||r.readInt()!=HEADER)return@use null
        var at=0L;var count=0;var candidate:Pair<Long,Int>?=null;var lastType=0
        while(at<r.length()){
            if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
            require(++count<=MAX_RECORDS&&r.length()-at>=12){"Estrutura IPV inválida."}
            r.seek(at)
            val type=r.readInt();val n=r.readInt()
            require(type ushr 24 in 1..3&&type and 255==0&&n>=0&&n.toLong()<=r.length()-at-12&&n<=Int.MAX_VALUE-8){"Registro IPV inválido."}
            val payload=at+8;val end=payload+n
            if(type==IMAGE&&n>=22){
                r.seek(payload+8)
                val id=r.readInt();val flag=r.readInt();val encoding=r.readUnsignedShort();val size=r.readInt()
                if(id==-1&&flag==0&&encoding==0){
                    require(size in 33..MAX_PNG_BYTES&&size.toLong()==n.toLong()-22){"Imagem IPV inválida ou grande demais."}
                    candidate=(payload+22) to size
                }
            }
            r.seek(end);require(r.readInt()==-(n+8)){"Registro IPV truncado."}
            at=end+4;lastType=type
        }
        require(lastType==END){"Projeto IPV incompleto."}
        val (offset,size)=candidate?:return@use null
        validatePng(r,offset,size)
    }
    private fun validatePng(r:java.io.RandomAccessFile,offset:Long,size:Int):Preview{
        val end=offset+size
        r.seek(offset);require(ByteArray(8).also{r.readFully(it)}.contentEquals(signature)){"PNG IPV inválido."}
        var width=0;var height=0;var idat=false;var chunks=0
        val block=ByteArray(32768)
        while(r.filePointer<=end-12){
            if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
            val n=r.readInt();val tag=ByteArray(4).also{r.readFully(it)}
            val type=String(tag,Charsets.US_ASCII)
            require(n>=0&&n.toLong()<=end-r.filePointer-4&&++chunks<=500_000){"Chunk PNG inválido."}
            val crc=CRC32().apply{update(tag)}
            if(chunks==1){
                require(type=="IHDR"&&n==13)
                r.readFully(block,0,13);crc.update(block,0,13)
                val header=ByteBuffer.wrap(block);width=header.int;height=header.int
                require(width in 1..32768&&height in 1..32768&&width.toLong()*height<=300_000_000L){"Dimensões PNG inválidas."}
            }else{
                require(type!="IHDR")
                var remaining=n
                while(remaining>0){
                    val len=minOf(remaining,block.size);r.readFully(block,0,len);crc.update(block,0,len);remaining-=len
                }
            }
            require(crc.value==(r.readInt().toLong() and 0xffffffffL)){"CRC PNG inválido."}
            if(type=="IDAT")idat=true
            if(type=="IEND"){
                require(n==0&&idat&&r.filePointer==end)
                return Preview(offset,size,width,height)
            }
        }
        error("PNG IPV incompleto.")
    }
    fun copySavedPreview(file:File,output:java.io.OutputStream):Preview{
        val length=file.length();val modified=file.lastModified()
        val preview=savedPreview(file)?:error("Prévia final IPV não reconhecida; exportação integral indisponível.")
        java.io.RandomAccessFile(file,"r").use{r->
            r.seek(preview.offset);val block=ByteArray(65536);var remaining=preview.size
            while(remaining>0){
                if(Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException()
                val n=minOf(remaining,block.size);r.readFully(block,0,n);output.write(block,0,n);remaining-=n
            }
        }
        require(file.length()==length&&file.lastModified()==modified){"Projeto IPV alterado durante a leitura."}
        return preview
    }
    fun read(file:File):ByteArray{
        require(file.extension.equals("ipv",true)&&file.length()>=8){"Arquivo IPV indisponível."}
        val structured=java.io.RandomAccessFile(file,"r").use{it.readInt()==HEADER}
        if(structured){
            val length=file.length();val modified=file.lastModified()
            val preview=savedPreview(file)?:error("Prévia final IPV não reconhecida.")
            val result=java.io.RandomAccessFile(file,"r").use{r->
                r.seek(preview.offset);ByteArray(preview.size).also{r.readFully(it)}
            }
            require(file.length()==length&&file.lastModified()==modified){"Projeto IPV alterado durante a leitura."}
            return result
        }
        require(file.length()<=LIMIT){"Formato IPV não reconhecido ou grande demais."}
        return embeddedPng(file.readBytes())?:error("Este IPV não contém uma prévia PNG reconhecida. Abra com ibisPaint para visualizar o projeto.")
    }
    fun embeddedPng(bytes:ByteArray):ByteArray?{
        if(bytes.size>LIMIT)return null
        var bestStart=-1;var bestEnd=-1;var bestArea=0L
        val buffer=ByteBuffer.wrap(bytes)
        var offset=0
        var attempts=0
        while(offset<=bytes.size-33&&attempts<64){
            if(bytes[offset]!=signature[0]||!signature.indices.all{bytes[offset+it]==signature[it]}){offset++;continue}
            attempts++
            var pos=offset+8
            var area=0L;var idat=false
            while(pos<=bytes.size-12){
                val n=buffer.getInt(pos)
                if(n<0||n>bytes.size-pos-12)break
                val type=String(bytes,pos+4,4,Charsets.US_ASCII)
                val crc=CRC32().apply{update(bytes,pos+4,n+4)}
                if(crc.value!=(buffer.getInt(pos+8+n).toLong() and 0xffffffffL))break
                if(pos==offset+8){
                    if(type!="IHDR"||n!=13)break
                    val w=buffer.getInt(pos+8);val h=buffer.getInt(pos+12)
                    if(w !in 1..32768||h !in 1..32768||w.toLong()*h>100_000_000L)break
                    area=w.toLong()*h
                }
                if(type=="IDAT")idat=true
                val end=pos+12+n
                if(type=="IEND"){
                    if(n==0&&idat&&area>bestArea){bestArea=area;bestStart=offset;bestEnd=end}
                    break
                }
                pos=end
            }
            offset=maxOf(offset+1,pos)
        }
        return if(bestStart>=0)bytes.copyOfRange(bestStart,bestEnd)else null
    }
}
