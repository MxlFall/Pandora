package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFileOperationsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun copiesWithoutRemovingOriginal() {
        val origin = temp.newFolder("origin")
        val dest = temp.newFolder("dest")
        val file = File(origin, "teste.txt").apply { writeText("conteúdo de teste") }
        val result = LocalFileOperations.transfer(listOf(file), dest, false)
        assertEquals(1, result.completed)
        assertTrue(result.errors.isEmpty())
        assertEquals(file.readText(), File(dest, "teste.txt").readText())
        assertTrue(file.exists())
    }

    @Test fun neverOverwritesExistingDestination() {
        val origin = temp.newFolder("origin2")
        val dest = temp.newFolder("dest2")
        val source = File(origin, "mesmo.txt").apply { writeText("novo") }
        val existing = File(dest, "mesmo.txt").apply { writeText("antigo") }
        val result = LocalFileOperations.transfer(listOf(source), dest, false)
        assertEquals(0, result.completed)
        assertTrue(result.errors.isNotEmpty())
        assertEquals("antigo", existing.readText())
    }

    @Test fun movesFileAfterVerifiedCopy() {
        val origin = temp.newFolder("origin3")
        val dest = temp.newFolder("dest3")
        val source = File(origin, "move.txt").apply { writeText("mover") }
        val result = LocalFileOperations.transfer(listOf(source), dest, true)
        assertEquals(1, result.completed)
        assertFalse(source.exists())
        assertEquals("mover", File(dest, "move.txt").readText())
    }

    @Test fun copiesNestedFolderAndMovesFolderAfterVerification() {
        val origin = temp.newFolder("origin4")
        val dest = temp.newFolder("dest4")
        val folder = File(origin, "sub").apply { mkdir() }
        File(folder, "x.txt").writeText("x")
        val result = LocalFileOperations.transfer(listOf(folder), dest, false)
        assertEquals(1, result.completed)
        assertEquals("x", File(dest, "sub/x.txt").readText())
        val other = temp.newFolder("anotherDest")
        val move = LocalFileOperations.transfer(listOf(folder), other, true)
        assertEquals(1, move.completed)
        assertFalse(folder.exists())
        assertEquals("x", File(other, "sub/x.txt").readText())
    }

    @Test fun rejectsCopyingFolderIntoItself() {
        val folder = temp.newFolder("inside")
        val child = File(folder, "child").apply { mkdir() }
        val result = LocalFileOperations.transfer(listOf(folder), child, false)
        assertEquals(0, result.completed)
        assertTrue(result.errors.isNotEmpty())
    }
}
