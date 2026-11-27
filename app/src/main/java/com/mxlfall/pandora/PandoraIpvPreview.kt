package com.mxlfall.pandora

import java.io.File
import java.nio.ByteBuffer
import java.util.zip.CRC32

/** Conservative embedded PNG preview only. Not a decoder for ibisPaint layers. */
internal object PandoraIpvPreview {
    private const val LIMIT=48*1024*1024
    private val signature=byteArrayOf(0x89.toByte(),80,78,71,13,10,26,10)
    fun read(file:File):ByteArray{
        require(file.extension.equals("ipv",true)&&file.length() in 8L..LIMIT.toLong()){"Arquivo IPV indisponível ou grande demais."}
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
