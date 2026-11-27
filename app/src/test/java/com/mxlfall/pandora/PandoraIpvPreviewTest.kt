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
}
