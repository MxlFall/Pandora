package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraThumbnailCooldownTest {
    @Test fun expiresAndDoesNotExtendOnRead() {
        var now = 0L
        val cache = PandoraThumbnailCooldown(2, 15) { now }
        assertFalse(cache.blocked("a"))
        cache.record("a")
        now = 14
        assertTrue(cache.blocked("a"))
        now = 15
        assertFalse(cache.blocked("a"))
    }

    @Test fun capacityEvictsLeastRecentlyUsedEntry() {
        val cache = PandoraThumbnailCooldown(2, 15) { 0L }
        cache.record("a")
        cache.record("b")
        assertTrue(cache.blocked("a"))
        cache.record("c")
        assertFalse(cache.blocked("b"))
        assertTrue(cache.blocked("a"))
        assertTrue(cache.blocked("c"))
    }

    @Test fun newVersionOfSameFileIsNotBlocked() {
        val cache = PandoraThumbnailCooldown(2, 15) { 0L }
        cache.record("file:version1")
        assertFalse(cache.blocked("file:version2"))
        cache.forget("file:version1")
        assertFalse(cache.blocked("file:version1"))
        cache.record("other")
        cache.clear()
        assertFalse(cache.blocked("other"))
    }
}
