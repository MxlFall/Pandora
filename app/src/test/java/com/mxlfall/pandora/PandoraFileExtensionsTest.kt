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
    @Test fun preservesDotfilesRepeatedDotsAndUnicodePrefixes() {
        assertEquals("fb2.zip", PandoraFileExtensions.match("İ.vol..FB2.ZIP", known))
        assertEquals("nomedia", PandoraFileExtensions.match(".NOMEDIA", known))
        assertEquals("zip", PandoraFileExtensions.match("name..zip", known))
        assertNull(PandoraFileExtensions.match("name.", known))
        assertNull(PandoraFileExtensions.match("", known))
    }

    @Test fun matchesLegacyLongestSuffixOverRepresentativeNames() {
        val registered=known+setOf("tar.gz", "gz", "fb2", "a..zip", "")
        val names=listOf("", ".", "..", "README", ".zip", "a..zip", "a..ZIP",
            "ab.a..zip", "a.tar.gz", "a.fb2.zip", "İ.HELLO.FB2.ZIP", "name.",
            "a.b.c.docx", "文件.jpg", "file.jpgx", "FILE..rpgmvp")
        for(name in names){
            val pieces=name.lowercase(java.util.Locale.ROOT).split('.')
            val expected=(1 until pieces.size).map{pieces.subList(it,pieces.size).joinToString(".")}
                .firstOrNull{it in registered}
            assertEquals(name,expected,PandoraFileExtensions.match(name,registered))
        }
    }
}
