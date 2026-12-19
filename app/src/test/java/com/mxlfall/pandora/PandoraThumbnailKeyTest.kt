package com.mxlfall.pandora

import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PandoraThumbnailKeyTest {
    @Test fun stableForSameFile() {
        val file = File("/sdcard/Download/a.jpg")
        assertEquals(pandoraThumbnailKey(file, 100L, 200L), pandoraThumbnailKey(file, 100L, 200L))
    }

    @Test fun invalidatesWhenFileChanges() {
        val file = File("/sdcard/Download/a.jpg")
        assertNotEquals(pandoraThumbnailKey(file, 100L, 200L), pandoraThumbnailKey(file, 101L, 200L))
        assertNotEquals(pandoraThumbnailKey(file, 100L, 200L), pandoraThumbnailKey(file, 100L, 201L))
        assertNotEquals(pandoraThumbnailKey(file, 100L, 200L), pandoraThumbnailKey(File("/sdcard/Download/b.jpg"), 100L, 200L))
    }

    @Test fun xapkUsesDeclaredIconVersion() {
        val expected = UUID.nameUUIDFromBytes(
            "/sdcard/Download/app.xapk:1:2:xapk-icon-v2".toByteArray(Charsets.UTF_8)
        ).toString()
        assertEquals(expected, pandoraThumbnailKey(File("/sdcard/Download/app.xapk"), 1L, 2L))
    }

    @Test fun keyMatchesSharedCacheName() {
        assertTrue(pandoraThumbnailKey(File("/sdcard/a.jpg"), 1L, 2L).matches(Regex("[a-f0-9-]{36}")))
    }
}
