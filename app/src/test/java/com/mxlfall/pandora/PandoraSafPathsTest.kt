package com.mxlfall.pandora
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class PandoraSafPathsTest{
    @Test fun acceptsOnlyMatchingVolumeAndScopedPaths(){
        val root=File("/storage/1234-ABCD")
        val scope=PandoraSafPaths.scope(root,"1234-ABCD:Pictures")!!
        assertTrue(PandoraSafPaths.covers(scope,File(root,"Pictures/Art")))
        assertFalse(PandoraSafPaths.covers(scope,File(root,"Pictures2")))
        assertFalse(PandoraSafPaths.covers(scope,root))
        assertEquals(root.canonicalFile,PandoraSafPaths.scope(root,"1234-ABCD:"))
        assertNull(PandoraSafPaths.scope(root,"DEAD-BEEF:Pictures"))
        assertNull(PandoraSafPaths.scope(root,"1234-ABCD:../Pictures"))
        assertNull(PandoraSafPaths.scope(root,"1234-ABCD:/Pictures"))
    }
}
