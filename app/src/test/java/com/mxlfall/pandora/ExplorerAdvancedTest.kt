package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExplorerAdvancedTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun descendingAndAscendingSortPreserveFolderFirst() {
        val directory = temp.newFolder("folder")
        val alpha = temp.newFile("A.txt")
        val zulu = temp.newFile("Z.txt")
        val values = listOf(alpha, directory, zulu)
        assertEquals(listOf(directory, alpha, zulu),
            ExplorerOptions(ascending = true).visibleAndSorted(values))
        assertEquals(listOf(directory, zulu, alpha),
            ExplorerOptions(ascending = false).visibleAndSorted(values))
    }

    @Test fun savedOptionsRoundTripAndOldVersionDefaultsAscending() {
        val options = ExplorerOptions(ExplorerLayout.COMPACT, PreviewSize.LARGE,
            ExplorerSort.DATE, false, false)
        assertEquals(options, ExplorerOptions.parse(options.serialize()))
        assertEquals(true, ExplorerOptions.parse("GRID|MEDIUM|NAME|true").ascending)
    }

    @Test fun recursivePropertiesCountFolderAndFiles() {
        val folder = temp.newFolder("nested")
        File(folder, "a.txt").writeText("abc")
        val child = File(folder, "sub").apply { mkdir() }
        File(child, "b.txt").writeText("12345")
        val stats = FileStatistics.calculate(listOf(folder))
        assertEquals(1, stats.selectedItems)
        assertEquals(2L, stats.files)
        assertEquals(1L, stats.folders)
        assertEquals(8L, stats.bytes)
        assertFalse(stats.truncated)
    }

    @Test fun multipleSelectionAddsSizesAndCounts() {
        val folder = temp.newFolder("one")
        val first = File(folder, "first.txt").apply { writeText("a") }
        val second = File(folder, "second.txt").apply { writeText("1234") }
        val stats = FileStatistics.calculate(listOf(first, second))
        assertEquals(2, stats.selectedItems)
        assertEquals(2L, stats.files)
        assertEquals(5L, stats.bytes)
    }

    @Test fun batchRenamePreservesExtensionsAndRejectsCollision() {
        val parent = temp.newFolder("batch")
        val a = File(parent, "a.txt").apply { writeText("a") }
        val b = File(parent, "b.txt").apply { writeText("b") }
        val plan = BatchRename.plan(listOf(b, a), RenameMode.NAME_NUMBER, "Nova", 1)
        assertEquals(listOf("Nova1.txt", "Nova2.txt"), plan.map { it.target.name })
        val result = BatchRename.apply(plan)
        assertTrue(result.contains("2"))
        assertEquals("a", File(parent, "Nova1.txt").readText())
        assertEquals("b", File(parent, "Nova2.txt").readText())
        File(parent, "Nova3.txt").writeText("old")
        assertThrows(IllegalArgumentException::class.java) {
            BatchRename.plan(listOf(File(parent, "Nova1.txt")),
                RenameMode.NAME_NUMBER, "Nova", 3)
        }
    }

    @Test fun naturalSortKeepsFoldersFirstInBothDirections() {
        val folder = temp.newFolder("folder")
        val two = temp.newFile("IMG_2.jpg")
        val ten = temp.newFile("IMG_10.jpg")
        val items = listOf(ten, two, folder)
        assertEquals(listOf(folder, two, ten), ExplorerOptions().visibleAndSorted(items))
        assertEquals(listOf(folder, ten, two), ExplorerOptions(ascending = false).visibleAndSorted(items))
    }
}
