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
}
