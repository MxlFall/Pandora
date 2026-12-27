package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

class PandoraArchiveRegressionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun compoundExtensionsDoNotLeaveTarInOutputName() {
        assertEquals("Fotos", PandoraZipOperations.directoryName("Fotos.TAR.GZ"))
        assertEquals("Teste", PandoraZipOperations.directoryName("Teste.RAR"))
        assertEquals("dados", PandoraZipOperations.directoryName("dados.tar.xz"))
        assertEquals("dados.txt", PandoraZipOperations.directoryName("dados.txt.gz"))
        assertThrows(IllegalArgumentException::class.java) { PandoraZipOperations.directoryName(".zip") }
    }

    @Test fun createZipPreservesDirectoryAndUnicodeIncludingEmptyFolder() {
        val source = temp.newFolder("Documentos")
        File(source, "pasta vazia").mkdir()
        val text = File(source, "ação.txt").apply { writeText("Olá Pandora!") }
        val output = temp.newFolder("Destino")
        val result = PandoraZipOperations.create(listOf(source), output, "dados.zip", 6)
        assertTrue(result.getBoolean("ok"))
        ZipFile(File(output, "dados.zip")).use { zip ->
            assertNotNull(zip.getEntry("Documentos/pasta vazia/"))
            assertEquals(text.readText(), zip.getInputStream(zip.getEntry("Documentos/ação.txt"))
                .bufferedReader().use { it.readText() })
        }
        assertTrue(text.exists())
        assertEquals(listOf("dados.zip"), output.list()!!.toList())
    }

    @Test fun refuseArchiveInsideSelectedTreeWithoutLeavingTemporaryFiles() {
        val source = temp.newFolder("pasta")
        File(source, "original").writeText("intacto")
        assertThrows(IllegalArgumentException::class.java) {
            PandoraZipOperations.create(listOf(source), source, "dados.zip", 6)
        }
        assertEquals(listOf("original"), source.list()!!.toList())
    }

    @Test fun refuseOverwriteAndInvalidWriteFormat() {
        val original = temp.newFile("texto.txt").apply { writeText("original") }
        val target = temp.newFile("dados.zip").apply { writeText("intacto") }
        assertThrows(IllegalArgumentException::class.java) {
            PandoraZipOperations.create(listOf(original), target.parentFile!!, target.name, 6)
        }
        assertEquals("intacto", target.readText())
        assertThrows(IllegalStateException::class.java) {
            PandoraZipOperations.create(listOf(original), target.parentFile!!, "dados.rar", 6)
        }
        assertFalse(File(target.parentFile, "dados.rar").exists())
    }
}
