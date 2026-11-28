package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
class PandoraStorageErrorsTest{
    @Test fun reportsNativeSpaceFailure(){
        assertTrue(PandoraStorageErrors.describe(IOException("write failed: ENOSPC")).contains("Memória cheia"))
        assertTrue(PandoraStorageErrors.describe(IOException("Permission denied")).contains("Sem permissão"))
        assertTrue(PandoraStorageErrors.describe(IOException("unknown")).contains("unknown"))
    }
    @Test fun readerRouting(){
        assertEquals("docx",PandoraDocumentFormats.kind("a.DOCX"))
        assertEquals("epub",PandoraDocumentFormats.kind("a.epub"))
        assertEquals("fb2",PandoraDocumentFormats.kind("a.fb2"))
    }
}
