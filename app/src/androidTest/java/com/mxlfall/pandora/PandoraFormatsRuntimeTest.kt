package com.mxlfall.pandora

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PandoraFormatsRuntimeTest {
    private fun exercise(block:(File)->Unit){
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val dir=File(instrumentation.targetContext.cacheDir,"format-test-"+UUID.randomUUID())
        check(dir.mkdir())
        try{
            for(name in instrumentation.context.assets.list("format-fixtures").orEmpty()){
                instrumentation.context.assets.open("format-fixtures/"+name).use{input->
                    File(dir,name).outputStream().use{input.copyTo(it)}
                }
            }
            check(File(dir,"psp.iso").isFile){"Fixture ISO ausente"}
            block(dir)
        }finally{dir.deleteRecursively()}
    }
    @Test fun rpaExtractsThroughAndroidArchiveAccess()=exercise{root->
        for(v in 2..3){
            val input=File(root,"fixture$v.rpa")
            val contents=PandoraArchiveBrowser.directory(input,"script",0)
            assertEquals("test.txt",contents.getJSONArray("items").getJSONArray(0).getString(0))
            val result=PandoraArchiveAccess.materialize(root,input,"script/test.txt")
            assertEquals(if(v==2)"ello Pandora!"else "Hello Pandora!",result.readText())
        }
    }
    @Test fun isoJolietRockRidgeReadOriginalContent()=exercise{root->
        for(name in listOf("psp.iso","joliet.iso","rock-ridge.iso")){
            val iso=File(root,name)
            val rows=PandoraArchiveBrowser.directory(iso,"PSP_GAME",0).getJSONArray("items")
            assertTrue((0 until rows.length()).any{rows.getJSONArray(it).getString(0)=="PARAM.SFO"})
            val sfo=PandoraArchiveAccess.materialize(root,iso,"PSP_GAME/PARAM.SFO")
            assertTrue(PandoraGameMetadata.describe(sfo).contains("Pandora fixture"))
            val prx=PandoraArchiveAccess.materialize(root,iso,"PSP_GAME/MODULE.PRX")
            assertTrue(PandoraGameMetadata.describe(prx).contains("~PSP"))
            assertEquals(File(root,"DATA.BIN").readText(),PandoraArchiveAccess.materialize(root,iso,"PSP_GAME/DATA.BIN").readText())
            if(name!="psp.iso"){
                val unicodeName=(0 until rows.length()).map{rows.getJSONArray(it).getString(0)}.first{it.startsWith("Nome com acento")}
                val unicode=PandoraArchiveAccess.materialize(root,iso,"PSP_GAME/"+unicodeName)
                assertEquals(if(name=="joliet.iso")"Joliet test"else "Rock Ridge test",unicode.readText())
            }
        }
    }
    @Test fun isoCsoPbpAndRpaFullAndSelectedExtraction()=exercise{root->
        val cases=listOf(
            Triple("psp.iso","PSP_GAME/DATA.BIN",File(root,"DATA.BIN").readBytes()),
            Triple("joliet.iso","PSP_GAME/DATA.BIN",File(root,"DATA.BIN").readBytes()),
            Triple("rock-ridge.iso","PSP_GAME/DATA.BIN",File(root,"DATA.BIN").readBytes()),
            Triple("psp.cso","PSP_GAME/DATA.BIN",File(root,"DATA.BIN").readBytes()),
            Triple("EBOOT.PBP","DATA.PSAR","original synthetic PSAR".toByteArray()),
            Triple("fixture2.rpa","script/test.txt","ello Pandora!".toByteArray()),
            Triple("fixture3.rpa","script/test.txt","Hello Pandora!".toByteArray()),
            Triple("split.rpa","split/test.txt","Hellworld".toByteArray()),
            Triple("sample.jar","META-INF/fixture.txt","Pandora ZIP package".toByteArray()),
            Triple("sample.war","META-INF/fixture.txt","Pandora ZIP package".toByteArray()),
            Triple("note.txt.lzma","note.txt","Pandora LZMA fixture".toByteArray()),
            Triple("sample.v1.tar.lzma","dir/note.txt","Pandora TAR LZMA fixture".toByteArray())
        )
        for((i,item) in cases.withIndex()){
            val (name,entry,expected)=item
            val input=File(root,name);val original=input.readBytes()
            assertTrue(PandoraArchiveFormats.supportsName(name))
            val parent=entry.substringBeforeLast('/',"")
            val leaf=entry.substringAfterLast('/')
            val list=PandoraArchiveBrowser.directory(input,parent,0).getJSONArray("items")
            assertTrue("Conteúdo interno de $name",(0 until list.length()).any{list.getJSONArray(it).getString(0)==leaf})
            assertArrayEquals(name,expected,PandoraArchiveAccess.materialize(root,input,entry).readBytes())
            val selection=File(root,"selected-$i").apply{mkdir()}
            val files=PandoraArchiveAccess.stageSelection(input,parent,listOf(leaf),selection)
            assertArrayEquals(name,expected,files.single().readBytes())
            val destination=File(root,"full-$i").apply{mkdir()}
            val result=PandoraZipOperations.extract(listOf(input),destination,true)
            assertTrue(result.toString(),result.getBoolean("ok"))
            val extracted=File(File(destination,PandoraArchiveFormats.outputName(input)),entry)
            assertArrayEquals(name,expected,extracted.readBytes())
            assertArrayEquals("Original alterado: $name",original,input.readBytes())
            // Collision must never overwrite the previously extracted bytes.
            assertTrue(runCatching{PandoraZipOperations.extract(listOf(input),destination,true)}.isFailure)
            assertArrayEquals(name,expected,extracted.readBytes())
            assertTrue(destination.listFiles().orEmpty().none{it.name.startsWith(".pandora-")})
        }
    }
    @Test fun malformedCsoFailsWithoutPublishingOrChangingSource()=exercise{root->
        val source=File(root,"bad.cso");val original=source.readBytes()
        val destination=File(root,"bad-output").apply{mkdir()}
        assertTrue(runCatching{PandoraArchiveBrowser.directory(source,"",0)}.isFailure)
        assertTrue(runCatching{PandoraZipOperations.extract(listOf(source),destination,true)}.isFailure)
        assertTrue(destination.listFiles().orEmpty().isEmpty())
        assertArrayEquals(original,source.readBytes())
    }
    private fun assertPlayable(file:File,mime:String){
        val extractor=MediaExtractor()
        try{
            extractor.setDataSource(file.absolutePath)
            val track=(0 until extractor.trackCount).firstOrNull{extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)==mime}
            assertNotNull("Faixa $mime ausente",track)
            extractor.selectTrack(track!!)
            assertTrue("Sem pacote de mídia",extractor.readSampleData(ByteBuffer.allocate(1024*1024),0)>0)
        }finally{extractor.release()}
    }
    @Test fun pspMediaDecodesSilentAtrac3AndRemuxesPsmf()=exercise{root->
        val iso=File(root,"psp.iso")
        for((entry,mime) in listOf("SND0.AT3" to "audio/mp4a-latm","ICON1.PMF" to "video/avc")){
            val input=PandoraArchiveAccess.materialize(root,iso,"PSP_GAME/"+entry)
            val original=input.readBytes()
            val result=PandoraPspMedia.prepare(root,input)
            try{
                assertPlayable(result,mime)
                assertArrayEquals(original,input.readBytes())
            }finally{PandoraPspMedia.release(result)}
            assertFalse("Cache de reprodução permaneceu",result.exists())
        }
    }
}
