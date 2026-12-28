package com.mxlfall.pandora

import java.io.*
import org.junit.Assert.*
import org.junit.Test

class PandoraPsdLayersTest {
    private fun block(write:DataOutputStream.()->Unit):ByteArray{
        val b=ByteArrayOutputStream();DataOutputStream(b).use{it.write()};return b.toByteArray()
    }
    private fun fixture(version:Int=1,rle:Boolean=false):File{
        val info=block{
            writeShort(2)
            for(i in 0..1){
                writeInt(0);writeInt(0);writeInt(1);writeInt(1);writeShort(4)
                for(id in listOf(-1,0,1,2)){writeShort(id);val n=if(rle)(if(version==2)8 else 6)else 3;if(version==2)writeLong(n.toLong())else writeInt(n)}
                writeBytes("8BIMnorm");writeByte(255);writeByte(0);writeByte(if(i==0)0 else 2);writeByte(0)
                val extra=block{writeInt(0);writeInt(0);writeByte(1);writeByte(65+i);writeShort(0)}
                writeInt(extra.size);write(extra)
            }
            for(i in 0..1)for(v in listOf(255,if(i==0)255 else 0,0,if(i==1)255 else 0)){
                writeShort(if(rle)1 else 0)
                if(rle){if(version==2)writeInt(2)else writeShort(2);writeByte(0)}
                writeByte(v)
            }
        }
        val section=block{if(version==2)writeLong(info.size.toLong())else writeInt(info.size);write(info)}
        return File.createTempFile("layers",".psd").apply{writeBytes(block{
            writeBytes("8BPS");writeShort(version);write(ByteArray(6));writeShort(4);writeInt(1);writeInt(1);writeShort(8);writeShort(3)
            writeInt(0);writeInt(0);if(version==2)writeLong(section.size.toLong())else writeInt(section.size);write(section)
        })}
    }
    @Test fun rawAndRlePsdAndPsb(){
        for(version in 1..2)for(rle in listOf(false,true)){
            val f=fixture(version,rle)
            try{
                val d=PandoraPsdLayers.read(f)
                assertEquals(listOf("A","B"),d.layers.map{it.name})
                assertEquals(listOf(true,false),d.layers.map{it.visible})
                assertEquals(0xffff0000.toInt(),PandoraPsdLayers.render(d,setOf(0),true,1,1)[0])
                assertEquals(0xff0000ff.toInt(),PandoraPsdLayers.render(d,setOf(0,1),true,1,1)[0])
                assertEquals(0xffff0000.toInt(),PandoraPsdLayers.render(d,setOf(0,1),false,1,1)[0])
                assertEquals(0,PandoraPsdLayers.render(d,emptySet(),true,1,1)[0])
                val bands=mutableListOf<Int>()
                PandoraPsdLayers.renderBands(d,setOf(0,1),true,1,1,1){y,n,p->assertEquals(0,y);assertEquals(1,n);bands.addAll(p.toList())}
                assertEquals(listOf(0xff0000ff.toInt()),bands)
                val thumb=PandoraPsdLayers.thumbnail(d,1)
                assertEquals(1,thumb.width);assertEquals(1,thumb.height)
                assertEquals(0xff0000ff.toInt(),thumb.pixels[0])
                assertTrue(runCatching{PandoraPsdLayers.thumbnail(d,2)}.isFailure)
                assertTrue(runCatching{PandoraPsdLayers.chooseOrder(d,intArrayOf(0xff00ff00.toInt()),1,1)}.isFailure)
                f.appendBytes(byteArrayOf(0))
                assertTrue(runCatching{PandoraPsdLayers.render(d,setOf(0),true,1,1)}.isFailure)
            }finally{f.delete()}
        }
    }
    @Test fun blendingAndOpacity(){
        assertEquals(.25,PandoraPsdLayers.blendChannel(.5,.5,"mul "),.0001)
        assertEquals(.25,PandoraPsdLayers.blendChannel(.75,.5,"lbrn"),.0001)
        assertEquals(.75,PandoraPsdLayers.blendChannel(.5,.75,"hLit"),.0001)
        assertEquals(.5,PandoraPsdLayers.blendChannel(.5,.5,"sLit"),.0001)
        assertEquals(0x80ff0000.toInt(),PandoraPsdLayers.blend(0,0xffff0000.toInt(),128,"norm"))
    }

    @Test fun nestedPassThroughVisibilityAndModes(){
        val f=fixture()
        try{
            val base=PandoraPsdLayers.read(f)
            val a=base.layers[0];val b=base.layers[1]
            val group=a.copy(name="Grupo",right=0,bottom=0,channels=emptyList(),section=1)
            val end=group.copy(section=3)
            val d=base.copy(layers=listOf(group,a,b,end))
            assertEquals(listOf(0,1,2),PandoraPsdLayers.hierarchy(d,false).map{it.index})
            assertEquals(listOf(0,1,1),PandoraPsdLayers.hierarchy(d,false).map{it.depth})
            assertEquals(setOf(1,2),PandoraPsdLayers.effective(d,setOf(0,1,2),false))
            assertTrue(PandoraPsdLayers.effective(d,setOf(1,2),false).isEmpty())
            assertTrue(runCatching{PandoraPsdLayers.hierarchy(d,true)}.isFailure)
            assertEquals(0xffff0000.toInt(),PandoraPsdLayers.render(d,setOf(0,1,2),false,1,1)[0])
            assertEquals(.5,PandoraPsdLayers.blendChannel(.5,.5,"smud"),.0001)
            assertEquals(.5,PandoraPsdLayers.blendChannel(.5,.5,"lLit"),.0001)
        }finally{f.delete()}
    }

    @Test fun rasterMaskAffectsAlphaAndCanBeDisabled(){
        val f=fixture()
        try{
            val base=PandoraPsdLayers.read(f)
            val at=f.length()
            f.appendBytes(byteArrayOf(128.toByte()))
            val layer=base.layers[0]
            val mask=PandoraPsdLayers.Mask(0,0,1,1,0,false)
            val masked=layer.copy(mask=mask,channels=layer.channels+PandoraPsdLayers.Channel(-2,at,at+1,0))
            val d=base.copy(length=f.length(),modified=f.lastModified(),layers=listOf(masked))
            assertEquals(0x80ff0000.toInt(),PandoraPsdLayers.render(d,setOf(0),true,1,1)[0])
            val disabled=d.copy(layers=listOf(masked.copy(mask=mask.copy(disabled=true))))
            assertEquals(0xffff0000.toInt(),PandoraPsdLayers.render(disabled,setOf(0),true,1,1)[0])
            val outside=d.copy(layers=listOf(masked.copy(mask=mask.copy(left=1,right=2))))
            assertEquals(0,PandoraPsdLayers.render(outside,setOf(0),true,1,1)[0])
        }finally{f.delete()}
    }

    @Test fun bandsMatchFullCanvasWithOffsetAndMask(){
        val f=fixture()
        try{
            val base=PandoraPsdLayers.read(f)
            val start=f.length()
            val planes=listOf(byteArrayOf(-1,-1,-1,-1),byteArrayOf(-1,0,0,-1),byteArrayOf(0,-1,0,-1),byteArrayOf(0,0,-1,-1),byteArrayOf(-1,0,64,127))
            planes.forEach{f.appendBytes(it)}
            val channels=listOf(-1,0,1,2,-2).mapIndexed{i,id->PandoraPsdLayers.Channel(id,start+i*4,start+i*4+4,0)}
            val layer=base.layers[0].copy(left=1,top=1,right=3,bottom=3,channels=channels,mask=PandoraPsdLayers.Mask(1,1,3,3,0,false))
            val doc=base.copy(length=f.length(),modified=f.lastModified(),width=4,height=4,layers=listOf(layer))
            val full=PandoraPsdLayers.render(doc,setOf(0),true,4,4)
            val strips=mutableListOf<Int>()
            PandoraPsdLayers.renderBands(doc,setOf(0),true,4,4,4){_,_,pixels->strips.addAll(pixels.toList())}
            assertArrayEquals(full,strips.toIntArray())
            assertArrayEquals(intArrayOf(full[5],full[6],full[9],full[10]),PandoraPsdLayers.renderRegion(doc,setOf(0),true,1,1,3,3,1))
            assertArrayEquals(intArrayOf(full[0],full[2],full[8],full[10]),PandoraPsdLayers.renderRegion(doc,setOf(0),true,0,0,4,4,2))
            assertEquals(0xffff0000.toInt(),full[5]);assertEquals(0,full[6])
            assertEquals(0x400000ff,full[9]);assertEquals(0x7fffffff,full[10]);assertEquals(0,full[0])
        }finally{f.delete()}
    }
}
