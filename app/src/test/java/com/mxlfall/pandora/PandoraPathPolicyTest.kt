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
