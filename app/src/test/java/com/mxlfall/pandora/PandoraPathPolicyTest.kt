package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraPathPolicyTest {
    @Test fun acceptsNormalNamesButRejectsTraversal() {
        assertEquals("Minhas fotos.png", PandoraPathPolicy.validateSegment("Minhas fotos.png"))
        for (invalid in listOf("", ".", "..", "../Download", "/etc", "a/b", "a\\b",
            "x\u0000y", "x\ny", "x\ry", "x".repeat(256))) {
            assertThrows(IllegalArgumentException::class.java) {
                PandoraPathPolicy.validateSegment(invalid)
            }
        }
    }

    @Test fun indexPathsShareExclusionsAndKeepOrdinaryHiddenFolders() {
        val root = "/storage/emulated/0"
        assertEquals(listOf("DCIM", "a.jpg"), PandoraPathPolicy.indexRelative(root, "$root/DCIM/a.jpg"))
        assertEquals(listOf(".private", "a.jpg"), PandoraPathPolicy.indexRelative(root, "$root/.private/a.jpg"))
        assertEquals(listOf("Books", "data", "a.txt"), PandoraPathPolicy.indexRelative(root, "$root/Books/data/a.txt"))
        for (path in listOf("$root/Android/data/a.jpg", "$root/Android/obb/a.jpg",
            "$root/DCIM/.thumbnails/a.jpg", "$root/pandora-trash/a.jpg", "$root/cache/a.jpg",
            "$root/../a.jpg", "$root/Android/data", "${root}fake/a.jpg", root)) {
            assertNull(PandoraPathPolicy.indexRelative(root, path))
        }
        assertEquals(listOf("storage", "a.jpg"), PandoraPathPolicy.indexRelative("/", "/storage/a.jpg"))
    }

    @Test fun requiresCanonicalPathsInsideStorageRoot() {
        val root = "/storage/emulated/0"
        assertTrue(PandoraPathPolicy.isInside("/",root))
        assertTrue(PandoraPathPolicy.isChild("/",root))
        assertFalse(PandoraPathPolicy.isChild("/","/"))
        assertTrue(PandoraPathPolicy.isInside(root, root))
        assertTrue(PandoraPathPolicy.isInside(root, "$root/Download"))
        assertTrue(PandoraPathPolicy.isChild(root, "$root/Download"))
        assertFalse(PandoraPathPolicy.isChild(root, root))
        assertFalse(PandoraPathPolicy.isInside(root, "/storage/emulated/01/secrets"))
        assertFalse(PandoraPathPolicy.isInside(root, "/storage/private/secret"))
        assertFalse(PandoraPathPolicy.isChild(root, "/storage/emulated/0fake"))
    }
}
