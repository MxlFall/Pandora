package com.mxlfall.pandora

import java.io.*
import java.util.zip.CRC32
import java.util.zip.InflaterInputStream
import org.junit.Assert.*
import org.junit.Test

class PandoraStreamingPngTest{
    @Test fun exactRgbaAcrossBands(){
        val pixels=intArrayOf(0x00abcdef,0x80442211.toInt(),0xff123456.toInt(),0xff000000.toInt())
        val bytes=ByteArrayOutputStream()
        PandoraStreamingPng.write(bytes,2,2){emit->
            emit(0,1,pixels.copyOfRange(0,2));emit(1,1,pixels.copyOfRange(2,4))
        }
        val input=DataInputStream(ByteArrayInputStream(bytes.toByteArray()))
        assertEquals(-1991225785,input.readInt());assertEquals(0x0d0a1a0a,input.readInt())
        val data=ByteArrayOutputStream()
        while(true){
            val n=input.readInt();val tag=ByteArray(4).also{input.readFully(it)}
            val payload=ByteArray(n).also{input.readFully(it)}
            val crc=CRC32();crc.update(tag);crc.update(payload)
            assertEquals(crc.value.toInt(),input.readInt())
            when(String(tag,Charsets.US_ASCII)){
                "IHDR"->{val h=DataInputStream(ByteArrayInputStream(payload));assertEquals(2,h.readInt());assertEquals(2,h.readInt());assertEquals(8,h.readUnsignedByte());assertEquals(6,h.readUnsignedByte())}
                "IDAT"->data.write(payload)
                "IEND"->break
            }
        }
        val raw=InflaterInputStream(ByteArrayInputStream(data.toByteArray())).readBytes()
        assertEquals(18,raw.size)
        for(y in 0..1){
            assertEquals(1,raw[y*9].toInt())
            val rgba=IntArray(4)
            for(x in 0..1){
                for(c in 0..3)rgba[c]=(rgba[c]+raw[y*9+1+x*4+c].toInt()) and 255
                val reconstructed=(rgba[3] shl 24) or (rgba[0] shl 16) or (rgba[1] shl 8) or rgba[2]
                assertEquals(pixels[y*2+x],reconstructed)
            }
        }
    }
    @Test fun rejectsIncompleteOrOutOfOrder(){
        assertTrue(runCatching{PandoraStreamingPng.write(ByteArrayOutputStream(),2,2){it(1,1,IntArray(2))}}.isFailure)
        assertTrue(runCatching{PandoraStreamingPng.write(ByteArrayOutputStream(),2,2){it(0,1,IntArray(2))}}.isFailure)
    }
}
