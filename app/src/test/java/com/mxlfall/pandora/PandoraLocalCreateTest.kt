package com.mxlfall.pandora

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraLocalCreateTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun createsFolderEmptyFileAndText() {
        val root = temp.newFolder()
        PandoraLocalCreate.create(root, "Pasta", "folder")
        PandoraLocalCreate.create(root, "vazio.txt", "file")
        PandoraLocalCreate.create(root, "texto.txt", "text", "Olá, Pandora")
        assertTrue(File(root, "Pasta").isDirectory)
        assertEquals(0L, File(root, "vazio.txt").length())
        assertEquals("Olá, Pandora", File(root, "texto.txt").readText())
        assertEquals(3, root.list()!!.size)
    }

    @Test fun oversizedTextLeavesNoPartialFile() {
        val root = temp.newFolder()
        assertThrows(IllegalArgumentException::class.java) {
            PandoraLocalCreate.create(root, "grande.txt", "text", "a".repeat(1024 * 1024 + 1))
        }
        assertTrue(root.list()!!.isEmpty())
    }

    @Test fun existingFileIsNeverOverwritten() {
        val root = temp.newFolder()
        val existing = File(root, "texto.txt").apply { writeText("original") }
        assertThrows(IllegalArgumentException::class.java) {
            PandoraLocalCreate.create(root, existing.name, "text", "novo")
        }
        assertEquals("original", existing.readText())
        assertEquals(1, root.list()!!.size)
    }

    @Test fun invalidNamesAndTypesLeaveNoFiles() {
        val root = temp.newFolder()
        for (name in listOf("../fora", "x/y", "é".repeat(128))) {
            assertThrows(IllegalArgumentException::class.java) {
                PandoraLocalCreate.create(root, name, "file")
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            PandoraLocalCreate.create(root, "arquivo", "invalid")
        }
        assertTrue(root.list()!!.isEmpty())
    }
}
