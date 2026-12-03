package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraConflictNamesTest {
    @Test fun suffixPreservesExtension(){
        assertEquals("foto (01).png",PandoraConflictNames.candidate("foto.png",false,1))
        assertEquals("pasta.png (02)",PandoraConflictNames.candidate("pasta.png",true,2))
        assertEquals(".nomedia (10)",PandoraConflictNames.candidate(".nomedia",false,10))
        assertEquals("README (100)",PandoraConflictNames.candidate("README",false,100))
    }
    @Test fun longUnicodeNamesFit(){
        val result=PandoraConflictNames.candidate("😀".repeat(120)+".png",false,1)
        assertTrue(result.toByteArray(Charsets.UTF_8).size<=255)
        assertTrue(result.endsWith(" (01).png"))
    }
}
