package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PandoraArchiveWriterTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun allFormatsRoundTrip(){
        val root=temp.newFolder("source")
        File(root,"café.txt").writeText("conteúdo")
        File(root,"empty").mkdir()
        val dest=temp.newFolder("dest")
        for(format in listOf("ZIP","7Z","TAR","TAR.GZ")){
            val file=PandoraArchiveWriter.create(listOf(root),dest,"test"+PandoraArchiveWriter.extension(format),format,1,rootContents=true)
            val staged=temp.newFolder("stage-"+format)
            val files=PandoraArchiveAccess.stageSelection(file,"",listOf("café.txt","empty"),staged)
            assertEquals("conteúdo",files.first().readText())
            assertTrue(files.last().isDirectory)
            assertEquals(1,PandoraArchiveEditor.verify(file).files)
        }
    }
    @Test fun passwordAndComment(){
        val source=temp.newFile("data.txt").apply{writeText("secret")}
        val file=PandoraArchiveWriter.create(listOf(source),temp.root,"protected.zip","ZIP",0,"correct".toCharArray(),"Comentário")
        assertTrue(PandoraArchiveFormats.encrypted(file))
        assertTrue(runCatching{PandoraArchiveFormats.unlock(file,"wrong".toCharArray())}.isFailure)
        PandoraArchiveFormats.unlock(file,"correct".toCharArray())
        assertEquals("secret",String(PandoraArchiveFormats.bytes(file,"data.txt",128)))
        net.lingala.zip4j.ZipFile(file).use{assertEquals("Comentário",it.comment)}
        PandoraArchiveFormats.clear(temp.root)
    }
    @Test fun collisionDoesNotOverwrite(){
        val source=temp.newFile("data.txt").apply{writeText("new")}
        val existing=temp.newFile("same.zip").apply{writeText("original")}
        assertTrue(runCatching{PandoraArchiveWriter.create(listOf(source),temp.root,"same.zip","ZIP",6)}.isFailure)
        assertEquals("original",existing.readText())
    }
    @Test fun thousandEntriesRoundTripWithFastCompression(){
        val root=temp.newFolder("many")
        val packed=ByteArray(4096).also{java.util.Random(17).nextBytes(it)}
        val text="repetitive content ".repeat(128)
        repeat(1024){i->if(i%2==0)File(root,"media-$i.png").writeBytes(packed)else File(root,"data-$i.txt").writeText(text)}
        val start=System.nanoTime()
        val archive=PandoraArchiveWriter.create(listOf(root),temp.root,"many.zip","ZIP",6)
        val stage=temp.newFolder("many-stage")
        val outputs=PandoraArchiveAccess.stageSelection(archive,"",listOf("many"),stage)
        repeat(1024){i->if(i%2==0)assertArrayEquals(packed,File(outputs.single(),"media-$i.png").readBytes())
            else assertEquals(text,File(outputs.single(),"data-$i.txt").readText())}
        assertEquals(0,PandoraArchiveCompression.zipLevel("a.jpg",6))
        assertEquals(9,PandoraArchiveCompression.zipLevel("a.jpg",9))
        assertEquals(6,PandoraArchiveCompression.zipLevel("a.txt",6))
        println("PANDORA 1024 archive entries roundtrip: "+(System.nanoTime()-start)/1_000_000+" ms")
    }
}
