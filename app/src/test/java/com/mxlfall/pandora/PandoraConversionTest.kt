package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraConversionTest {
    @Test fun outputFormats(){
        assertEquals("jpg",PandoraModuleConversion.extension("pdf-jpg"))
        assertEquals("png",PandoraModuleConversion.extension("pdf-png"))
        assertTrue("pdf" in PandoraModuleConversion.conversions.getValue("pdf-png"))
    }
    @Test fun pdfDimensionsAreBounded(){
        val (w,h)=PandoraModuleConversion.pdfSize(612,792,4_000_000)
        assertEquals(1275,w);assertEquals(1650,h)
        val (x,y)=PandoraModuleConversion.pdfSize(30000,40000,2_000_000)
        assertTrue(x.toLong()*y<=2_000_000);assertTrue(maxOf(x,y)<=4096)
        assertTrue(x>0&&y>0)
    }
}
