package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRenameTest {
    @Test
    fun naturalOrderComparesNumbersByValue() {
        assertTrue(naturalCompare("IMG_2.jpg", "IMG_10.jpg") < 0)
        assertTrue(naturalCompare("IMG_10.jpg", "IMG_2.jpg") > 0)
        assertEquals(0, naturalCompare("IMG_01.jpg", "img_1.jpg"))
    }

    @Test
    fun numberingFollowsNaturalOrder() {
        val dir = Files.createTempDirectory("pandora-rename").toFile()
        try {
            val files = listOf("IMG_10.jpg", "IMG_2.jpg", "IMG_1.jpg").map { name ->
                File(dir, name).apply { writeText("x") }
            }
            val plan = BatchRename.plan(files, RenameMode.NAME_NUMBER, "Foto ", 1)
            assertEquals(listOf("IMG_1.jpg", "IMG_2.jpg", "IMG_10.jpg"), plan.map { it.source.name })
            assertEquals(listOf("Foto 1.jpg", "Foto 2.jpg", "Foto 3.jpg"), plan.map { it.target.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun failedPublicationRestoresSwapWithoutOverwriting() {
        val dir = Files.createTempDirectory("pandora-rollback").toFile()
        try {
            val a = File(dir, "a.txt").apply { writeText("original A") }
            val b = File(dir, "b.txt").apply { writeText("original B") }
            var calls = 0
            val error = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                BatchRename.apply(listOf(RenamePlan(a, b), RenamePlan(b, a))) { from, to ->
                    if (++calls == 4) throw java.io.IOException("falha simulada")
                    Files.move(from.toPath(), to.toPath())
                }
            }
            assertTrue(error.message.orEmpty().contains("Nomes originais restaurados"))
            assertEquals("original A", a.readText())
            assertEquals("original B", b.readText())
            assertEquals(setOf("a.txt", "b.txt"), dir.list()!!.toSet())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun occupiedNameDuringRollbackPreservesBothFiles() {
        val dir = Files.createTempDirectory("pandora-collision").toFile()
        try {
            val a = File(dir, "a.txt").apply { writeText("original A") }
            val target = File(dir, "target.txt")
            var calls = 0
            val error = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
                BatchRename.apply(listOf(RenamePlan(a, target))) { from, to ->
                    if (++calls == 2) {
                        a.writeText("new external file")
                        throw java.io.IOException("falha simulada")
                    }
                    Files.move(from.toPath(), to.toPath())
                }
            }
            assertTrue(error.message.orEmpty().contains("Recuperação parcial"))
            assertEquals("new external file", a.readText())
            val preserved = dir.listFiles()!!.single { it.name.startsWith(".pandora-rename-") }
            assertEquals("original A", preserved.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun unchangedNamesDoNotTouchTheFilesystem() {
        val dir = Files.createTempDirectory("pandora-noop").toFile()
        try {
            val a = File(dir, "a.txt").apply { writeText("original") }
            assertTrue(BatchRename.apply(listOf(RenamePlan(a, a))) { _, _ ->
                error("Não deve mover")
            }.startsWith("0"))
            assertEquals("original", a.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun successfulSwapPreservesBothContents() {
        val dir = Files.createTempDirectory("pandora-swap").toFile()
        try {
            val a = File(dir, "a.txt").apply { writeText("original A") }
            val b = File(dir, "b.txt").apply { writeText("original B") }
            assertTrue(BatchRename.apply(listOf(RenamePlan(a, b), RenamePlan(b, a))).startsWith("2"))
            assertEquals("original B", a.readText())
            assertEquals("original A", b.readText())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun duplicateTargetsAreRejectedBeforeMovingAnything() {
        val dir = Files.createTempDirectory("pandora-duplicate").toFile()
        try {
            val a = File(dir, "a.txt").apply { writeText("original A") }
            val b = File(dir, "b.txt").apply { writeText("original B") }
            val c = File(dir, "c.txt")
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                BatchRename.apply(listOf(RenamePlan(a, c), RenamePlan(b, c)))
            }
            assertEquals("original A", a.readText())
            assertEquals("original B", b.readText())
            assertTrue(!c.exists())
        } finally { dir.deleteRecursively() }
    }
}
