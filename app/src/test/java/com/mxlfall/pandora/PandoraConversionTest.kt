package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraConversionTest {
    @Test fun outputFormats(){
        assertEquals("jpg",PandoraModuleConversion.extension("pdf-jpg"))
        assertEquals("png",PandoraModuleConversion.extension("pdf-png"))
        assertTrue("pdf" in PandoraModuleConversion.conversions.getValue("pdf-png"))
        assertEquals("pdf",PandoraModuleConversion.extension("images-pdf"))
        assertEquals("cbz",PandoraModuleConversion.extension("images-cbz"))
        assertEquals("cbz",PandoraModuleConversion.extension("pdf-cbz"))
        assertEquals("pdf",PandoraModuleConversion.extension("comic-pdf"))
        assertTrue("cbz" in PandoraModuleConversion.conversions.getValue("comic-pdf"))
        assertTrue("cbr" in PandoraModuleConversion.conversions.getValue("comic-pdf"))
    }
    @Test fun expandedLocalFormats(){
        assertEquals("webp",PandoraModuleConversion.extension("image-webp"))
        assertTrue("svgz" in PandoraModuleConversion.conversions.getValue("image-png"))
        assertTrue("ipv" in PandoraModuleConversion.conversions.getValue("image-png"))
        assertTrue("heic" in PandoraModuleConversion.conversions.getValue("image-jpg"))
        assertFalse("png" in PandoraModuleConversion.conversions.getValue("image-png"))
        assertEquals("wav",PandoraModuleConversion.extension("media-wav"))
        assertEquals("flac",PandoraModuleConversion.extension("media-flac"))
        assertEquals("m4a",PandoraModuleConversion.extension("media-m4a"))
        assertTrue("mp4" in PandoraModuleConversion.conversions.getValue("media-m4a"))
        assertFalse("m3u8" in PandoraModuleConversion.conversions.getValue("media-wav"))
        assertTrue("pcm_s16le" in PandoraOfflineAudio.outputArgs("media-wav"))
        assertTrue("aac" in PandoraOfflineAudio.outputArgs("media-m4a"))
    }
    @Test fun pdfDimensionsAreBounded(){
        val (w,h)=PandoraModuleConversion.pdfSize(612,792,4_000_000)
        assertEquals(1275,w);assertEquals(1650,h)
        val (x,y)=PandoraModuleConversion.pdfSize(30000,40000,2_000_000)
        assertTrue(x.toLong()*y<=2_000_000);assertTrue(maxOf(x,y)<=4096)
        assertTrue(x>0&&y>0)
    }
}
