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
