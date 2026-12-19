package com.mxlfall.pandora

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExplorerSelectionTest {

    private val paths = listOf("a", "b", "c", "d", "e")

    @Test fun rangeSelectsEverythingBetweenEndpoints() {
        assertEquals(setOf("b", "c", "d"), ExplorerSelection.range(paths, "b", "d"))
    }

    @Test fun rangeWorksBackwards() {
        assertEquals(setOf("b", "c", "d"), ExplorerSelection.range(paths, "d", "b"))
    }

    @Test fun rangeWithSameEndpointSelectsSingleItem() {
        assertEquals(setOf("c"), ExplorerSelection.range(paths, "c", "c"))
    }

    @Test fun rangeWithUnknownAnchorSelectsOnlyTarget() {
        assertEquals(setOf("c"), ExplorerSelection.range(paths, "xx", "c"))
        assertEquals(setOf("xx"), ExplorerSelection.range(paths, "b", "xx"))
    }

    @Test fun invertKeepsOnlyVisibleUnselectedItems() {
        assertEquals(setOf("a", "e"), ExplorerSelection.invert(paths, setOf("b", "c", "d")))
    }

    @Test fun invertWithEmptySelectionSelectsAllVisible() {
        val inverted = ExplorerSelection.invert(paths, emptySet())
        assertEquals(paths.toSet(), inverted)
        assertTrue(inverted is LinkedHashSet)
    }

    @Test fun invertIgnoresHiddenSelectionEntries() {
        val inverted = ExplorerSelection.invert(paths, setOf("b", "ghost"))
        assertEquals(setOf("a", "c", "d", "e"), inverted)
    }

    @Test fun rangeUnionPreservesPreviousSelection() {
        val result = ExplorerSelection.rangeUnion(setOf("a"), paths, "c", "d")
        assertEquals(setOf("a", "c", "d"), result)
    }

    @Test fun rangeUnionWithOverlappingRangesKeepsUnion() {
        val first = ExplorerSelection.range(paths, "b", "c")
        val second = ExplorerSelection.rangeUnion(first, paths, "c", "e")
        assertEquals(setOf("b", "c", "d", "e"), second)
    }

    @Test fun rangeUnionWithDescendingRange() {
        val result = ExplorerSelection.rangeUnion(emptySet(), paths, "d", "b")
        assertEquals(setOf("b", "c", "d"), result)
    }

    @Test fun rangeUnionWithUnknownAnchorKeepsPreviousAndTarget() {
        val result = ExplorerSelection.rangeUnion(setOf("a"), paths, "ghost", "c")
        assertEquals(setOf("a", "c"), result)
    }

    @Test fun rangeUsesCurrentlyDisplayedOrder() {
        val reordered = listOf("e", "d", "c", "b", "a")
        assertEquals(setOf("d", "c", "b"), ExplorerSelection.range(reordered, "d", "b"))
    }
}
