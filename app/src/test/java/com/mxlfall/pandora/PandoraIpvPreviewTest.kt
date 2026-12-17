package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraIpvPreviewTest {
    @Test fun embeddedPngIsValidated(){
        val out=java.io.ByteArrayOutputStream()
        val data=java.io.DataOutputStream(out)
        data.write(byteArrayOf(0x89.toByte(),80,78,71,13,10,26,10))
        fun chunk(type:String,bytes:ByteArray){
            val name=type.toByteArray()
            val crc=java.util.zip.CRC32().apply{update(name);update(bytes)}
            data.writeInt(bytes.size);data.write(name);data.write(bytes);data.writeInt(crc.value.toInt())
        }
        chunk("IHDR",byteArrayOf(0,0,0,1,0,0,0,1,8,0,0,0,0))
        val compressed=java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(compressed).use{it.write(byteArrayOf(0,0))}
        chunk("IDAT",compressed.toByteArray());chunk("IEND",byteArrayOf())
        val png=out.toByteArray()
        val wrapper="fixture".toByteArray()+png+byteArrayOf(9,8,7)
        assertArrayEquals(png,PandoraIpvPreview.embeddedPng(wrapper))
        wrapper[30]=(wrapper[30].toInt() xor 1).toByte()
        assertNull(PandoraIpvPreview.embeddedPng(wrapper))
        assertNull(PandoraIpvPreview.embeddedPng(ByteArray(100)))
    }

    private fun record(out:java.io.DataOutputStream,type:Int,payload:ByteArray){
        out.writeInt(type);out.writeInt(payload.size);out.write(payload);out.writeInt(-(payload.size+8))
    }
    private fun bytes(write:java.io.DataOutputStream.()->Unit):ByteArray{
        val out=java.io.ByteArrayOutputStream();java.io.DataOutputStream(out).use{it.write()};return out.toByteArray()
    }
    @Test fun savedCompositeWinsOverLargerHistoryImage(){
        fun png(w:Int,h:Int):ByteArray{
            val out=java.io.ByteArrayOutputStream()
            PandoraStreamingPng.write(out,w,h){emit->emit(0,h,IntArray(w*h){0xff123456.toInt()})}
            return out.toByteArray()
        }
        val history=png(3,3);val saved=png(2,2)
        val fixture=java.io.File.createTempFile("records",".ipv")
        try{
            fixture.writeBytes(bytes{
                record(this,0x01000100,ByteArray(29))
                record(this,0x03000600,history)
                record(this,0x01000500,bytes{writeDouble(0.0);writeInt(-1);writeInt(0);writeShort(0);writeInt(saved.size);write(saved)})
                record(this,0x01000600,ByteArray(4))
            })
            val info=PandoraIpvPreview.savedPreview(fixture)!!
            assertEquals(2,info.width);assertEquals(2,info.height)
            assertArrayEquals(saved,PandoraIpvPreview.read(fixture))
            val out=java.io.ByteArrayOutputStream()
            PandoraIpvPreview.copySavedPreview(fixture,out);assertArrayEquals(saved,out.toByteArray())
            fixture.appendBytes(byteArrayOf(0))
            assertTrue(runCatching{PandoraIpvPreview.savedPreview(fixture)}.isFailure)
        }finally{fixture.delete()}
    }
}
