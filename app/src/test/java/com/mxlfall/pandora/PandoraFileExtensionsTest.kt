package com.mxlfall.pandora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PandoraFileExtensionsTest {
    private val known = setOf("jpg","jpeg","mp4","fb2.zip","zip","rpgmvp","nomedia","docx","heic")

    @Test fun recognizesCaseInsensitiveAndMultipartFormats() {
        assertEquals("jpg", PandoraFileExtensions.match("Foto.JPG", known))
        assertEquals("fb2.zip", PandoraFileExtensions.match("livro.fb2.zip", known))
        assertEquals("rpgmvp", PandoraFileExtensions.match("imagem.rpgmvp", known))
        assertEquals("heic", PandoraFileExtensions.match("IMG_001.HEIC", known))
        assertEquals("docx", PandoraFileExtensions.match("relatorio.DOCX", known))
        assertEquals("nomedia", PandoraFileExtensions.match(".nomedia", known))
    }

    @Test fun preservesUnknownAndAvoidsWrongSuffixMatches() {
        assertNull(PandoraFileExtensions.match("README", known))
        assertNull(PandoraFileExtensions.match("sem-suporte.exe", known))
        assertNull(PandoraFileExtensions.match("foto.jpgx", known))
        assertEquals("zip", PandoraFileExtensions.match("data.unknown.zip", known))
    }
}
