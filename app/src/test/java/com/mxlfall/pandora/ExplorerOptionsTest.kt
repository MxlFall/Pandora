package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExplorerOptionsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun defaultViewIsMediumGrid() {
        val options = ExplorerOptions()
        assertEquals(ExplorerLayout.GRID, options.layout)
        assertEquals(PreviewSize.MEDIUM, options.previewSize)
        assertEquals(ExplorerSort.NAME, options.sort)
    }

    @Test fun foldersAreFirstAndNamesAreSorted() {
        val b = temp.newFile("B.txt")
        val a = temp.newFile("a.txt")
        val folder = temp.newFolder("folder")
        assertEquals(listOf(folder, a, b), ExplorerOptions().visibleAndSorted(listOf(b, folder, a)))
    }

    @Test fun hiddenFilesCanBeShownOrExcluded() {
        val hidden = temp.newFile(".hidden")
        val visible = temp.newFile("shown.txt")
        val all = listOf(hidden, visible)
        assertEquals(2, ExplorerOptions(showHidden = true).visibleAndSorted(all).size)
        assertEquals(listOf(visible), ExplorerOptions(showHidden = false).visibleAndSorted(all))
    }

    @Test fun sortBySizeUsesFileLengths() {
        val small = temp.newFile("small.txt").apply { writeText("1") }
        val large = temp.newFile("large.txt").apply { writeText("123456") }
        val sorted = ExplorerOptions(sort = ExplorerSort.SIZE).visibleAndSorted(listOf(large, small))
        assertEquals(listOf(small, large), sorted)
    }

    @Test fun optionsSerializeAndLoadAndInvalidFallback() {
        val options = ExplorerOptions(
            layout = ExplorerLayout.LIST,
            previewSize = PreviewSize.SMALL,
            sort = ExplorerSort.DATE,
            showHidden = false
        )
        assertEquals(options, ExplorerOptions.parse(options.serialize()))
        assertEquals(ExplorerOptions(), ExplorerOptions.parse("invalid input"))
    }
}
