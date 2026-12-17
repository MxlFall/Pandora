package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
class PandoraDocumentFormatsTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun routesFormats(){
        assertEquals("pdf",PandoraDocumentFormats.kind("a.PDF"));assertEquals("text",PandoraDocumentFormats.kind("a.json"))
        assertEquals("audio",PandoraDocumentFormats.kind("a.flac"));assertEquals("cbz",PandoraDocumentFormats.kind("a.cbz"));assertEquals("cbz",PandoraDocumentFormats.kind("a.CBR"))
        assertEquals("hex",PandoraDocumentFormats.kind("a.dat"));assertEquals("docx",PandoraDocumentFormats.kind("a.docx"))
        assertEquals("epub",PandoraDocumentFormats.kind("a.EPUB"));assertEquals("fb2",PandoraDocumentFormats.kind("a.fb2"))
        assertNull(PandoraDocumentFormats.kind("a.unknown"));assertNull(PandoraDocumentFormats.kind("a.doc"));assertNull(PandoraDocumentFormats.kind("a.mobi"))
    }
    @Test fun pageBoundariesAndUtf8(){
        val f=temp.newFile()
        val prefix="a".repeat(PandoraDocumentFormats.TEXT_BYTES-1)
        f.writeText(prefix+"😀"+"end")
        assertEquals(prefix+"😀",PandoraDocumentFormats.textPage(f,0))
        assertEquals("end",PandoraDocumentFormats.textPage(f,1))
        assertEquals(2L,PandoraDocumentFormats.count(f.length(),PandoraDocumentFormats.TEXT_BYTES))
    }
    @Test fun hexAndComicSafety(){
        val result=PandoraDocumentFormats.hex(byteArrayOf(65,0,127),16)
        assertTrue(result.startsWith("00000010  41 00 7F"));assertTrue(result.contains("|A..|"))
        assertTrue(PandoraDocumentFormats.comicPage("chapter/002.jpg"))
        assertFalse(PandoraDocumentFormats.comicPage("../002.jpg"))
        assertFalse(PandoraDocumentFormats.comicPage("chapter/script.js"))
        assertTrue(PandoraDocumentFormats.naturalKey("2.png")<PandoraDocumentFormats.naturalKey("10.png"))
    }

    @Test fun comicsShareNaturalPageOrderAndFormats(){
        val names=listOf("chapter10/1.jpg","chapter2/10.jpg","chapter2/2.jpg","chapter2/02.jpg")
        assertEquals(listOf("chapter2/02.jpg","chapter2/2.jpg","chapter2/10.jpg","chapter10/1.jpg"),
            names.sortedWith(PandoraDocumentFormats.pageOrder))
        assertTrue(PandoraDocumentFormats.comparePages("999999999999999999999.jpg","1000000000000000000000.jpg")<0)
        assertEquals("cbz",PandoraDocumentFormats.kind("a.CB7"))
        assertEquals("cbz",PandoraDocumentFormats.kind("a.CBT"))
    }

    @Test fun utf16SurrogatePairsCrossPageBoundaries(){
        for(little in listOf(true,false)){
            val f=temp.newFile()
            val prefix="a".repeat(PandoraDocumentFormats.TEXT_BYTES/2-2)
            val charset=if(little)Charsets.UTF_16LE else Charsets.UTF_16BE
            val bom=if(little)byteArrayOf(0xFF.toByte(),0xFE.toByte()) else byteArrayOf(0xFE.toByte(),0xFF.toByte())
            f.writeBytes(bom+(prefix+"😀"+"fim").toByteArray(charset))
            assertEquals(prefix+"😀",PandoraDocumentFormats.textPage(f,0))
            assertEquals("fim",PandoraDocumentFormats.textPage(f,1))
        }
    }
}
