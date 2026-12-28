package com.mxlfall.pandora

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class PandoraIpvLayersTest {
    private fun bytes(write: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().let { out -> DataOutputStream(out).use { it.write() };out.toByteArray() }
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun DataOutputStream.record(t: Int,b: ByteArray) {
        writeInt(t);writeInt(b.size);write(b);writeInt(-b.size-8)
    }
    private fun png(pixels: IntArray): ByteArray = ByteArrayOutputStream().let { out ->
        PandoraStreamingPng.write(out,2,2) { emit -> emit(0,2,pixels) }
        out.toByteArray()
    }
    private val lower = intArrayOf(0xffff0000.toInt(),0,0xff0000ff.toInt(),0)
    private val upper = intArrayOf(0,0xff000000.toInt(),0x80000000.toInt(),0)
    private val saved = IntArray(4) { i ->
        PandoraIpvLayers.over(PandoraIpvLayers.over(-1,lower[i],89),upper[i],255)
    }
    private fun image(id: Int,flag: Int,encoding: Int,body: ByteArray) = bytes {
        writeLong(0);writeInt(id);writeInt(flag);writeShort(encoding)
        writeInt(body.size);write(body)
    }
    private fun raster(pixels: IntArray) = bytes {
        writeInt(0x52504e47);writeInt(45);writeInt(0);writeByte(4)
        writeInt(2);writeInt(2);writeInt(2);writeInt(2)
        writeInt(0);writeInt(0);writeInt(2);writeInt(2);writeInt(0);writeInt(0)
        writeInt(4);writeShort(0);writeShort(4)
        val png = png(pixels);writeInt(png.size);write(png)
    }
    private fun DataOutputStream.descriptor(id: Int,visible: Boolean,opacity: Float,flags: String,name:String="") {
        val nameBytes=name.toByteArray(Charsets.UTF_8);val f=hex(flags)
        writeInt(0x03000402);writeInt(47+nameBytes.size);writeInt(id);writeByte(if(visible)1 else 0)
        writeFloat(opacity);writeInt(0);write(f,0,8);writeShort(nameBytes.size);write(nameBytes);write(f,10,24);writeInt(-55-nameBytes.size)
    }
    private val ordinary = "ffffffff800000000000ffffffff00000000fffffffb0000000080000000ffffffff"
    private val alternate = "fffffffffffffffc0000ffffffff00000000fffffffb0000000080000000ffffffff"
    private val special = "ffffffff800000000000ffffffff00000000800000000000000080000000ffffffff"
    private fun footer(named:Boolean=false) = bytes {
        writeInt(0x582);writeUTF("test");writeUTF("test")
        write(ByteArray(50));writeInt(2);writeInt(2);writeUTF("")
        write(ByteArray(6));writeInt(2);writeInt(3)
        descriptor(1,true,.35f,if(named)"ffffffff000000000000ffffffff00000000fffffffb0000000080000000ffffffff" else alternate,if(named)"Detalhes" else "");descriptor(0,true,1f,ordinary)
        descriptor(-1,true,.5f,special)
    }
    private fun fixture(folder: File, bad: Boolean = false,named:Boolean=false): File =
        File(folder,"sample.ipv").apply { writeBytes(bytes {
            record(0x01000100,byteArrayOf())
            record(0x01000500,image(1,1,0x0400,raster(lower)))
            record(0x01000500,image(0,1,0x0400,raster(upper)))
            record(0x01000500,image(-1,1,0x0400,if(named)bytes{
                writeInt(0x52504e47);writeInt(45);writeInt(0);writeByte(4);writeInt(2);writeInt(2)
                repeat(7){writeInt(0)};writeInt(0xffffff00.toInt())
            }else byteArrayOf()))
            record(0x01000500,image(-1,0,0,png(if(bad) IntArray(4){0xff00ff00.toInt()} else saved)))
            record(0x01000600,footer(named))
        }) }

    @Test fun metadataUsesSavedOrderAndOpacity() {
        val m = PandoraIpvMetadata.parseFooter(footer())
        assertEquals(listOf(1,0),m.layers.map{it.id})
        assertEquals(listOf(89,255),m.layers.map{it.opacity})
        assertTrue(m.layers.all{it.visible})
    }
    @Test fun reconstructsAndSelectsWithoutChangingSource() {
        val folder = Files.createTempDirectory("ipv-test").toFile()
        try {
            val f = fixture(folder);val original = f.readBytes()
            PandoraIpvLayers.open(f,folder).use { doc ->
                assertTrue(doc.whiteBackground)
                assertEquals(setOf(1,0),doc.original)
                assertArrayEquals(saved,PandoraIpvLayers.render(doc,doc.original,2,2))
                assertArrayEquals(IntArray(4){PandoraIpvLayers.over(-1,lower[it],89)},
                    PandoraIpvLayers.render(doc,setOf(1),2,2))
                assertArrayEquals(IntArray(4){-1},PandoraIpvLayers.render(doc,emptySet(),2,2))
                assertArrayEquals(lower,PandoraIpvLayers.thumbnail(doc,1).pixels)
                val output = ByteArrayOutputStream()
                PandoraStreamingPng.write(output,2,2){emit->
                    PandoraIpvLayers.renderBands(doc,setOf(1,0),2,2,emit)
                }
                val exported = File(folder,"export.png").apply{writeBytes(output.toByteArray())}
                val pixels = IntArray(4)
                PandoraIpvPng.read(exported,0,exported.length().toInt(),2,2){y,row->row.copyInto(pixels,y*2)}
                assertArrayEquals(saved,pixels)
                exported.delete()
            }
            assertArrayEquals(original,f.readBytes())
            assertEquals(listOf("sample.ipv"),folder.list()!!.toList())
        } finally { folder.deleteRecursively() }
    }
    @Test fun namedLayersAndEmptyRpngBackground(){
        val folder=Files.createTempDirectory("ipv-named").toFile()
        try{
            val f=fixture(folder,named=true)
            assertEquals("Detalhes",PandoraIpvMetadata.read(f).layers.first().name)
            PandoraIpvLayers.open(f,folder).use{doc->
                assertArrayEquals(saved,PandoraIpvLayers.renderRegion(doc,doc.original,0,0,2,2,1))
                assertArrayEquals(intArrayOf(saved[1],saved[3]),PandoraIpvLayers.renderRegion(doc,doc.original,1,0,2,2,1))
            }
        }finally{folder.deleteRecursively()}
    }
    @Test fun refusesIncorrectReconstructionAndRemovesCache() {
        val folder = Files.createTempDirectory("ipv-invalid").toFile()
        try {
            val file = fixture(folder,true)
            assertTrue(runCatching{PandoraIpvLayers.open(file,folder)}.isFailure)
            assertEquals(listOf("sample.ipv"),folder.list()!!.toList())
        } finally { folder.deleteRecursively() }
    }
    @Test fun crcCorruptionFails() {
        val folder = Files.createTempDirectory("ipv-crc").toFile()
        try {
            val a = png(lower)
            a[a.size-1]=(a.last().toInt() xor 1).toByte()
            val f = File(folder,"broken.png").apply{writeBytes(a)}
            assertTrue(runCatching{PandoraIpvPng.read(f,0,a.size,2,2){_,_->}}.isFailure)
        } finally { folder.deleteRecursively() }
    }
}
