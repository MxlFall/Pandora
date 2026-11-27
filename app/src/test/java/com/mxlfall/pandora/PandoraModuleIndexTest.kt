package com.mxlfall.pandora
import org.junit.Assert.assertEquals
import org.junit.Test
class PandoraModuleIndexTest {
    @Test fun videoDurationBoundaries(){
        assertEquals("unknown",PandoraModuleIndex.videoClass(0))
        assertEquals("short",PandoraModuleIndex.videoClass(1199999))
        assertEquals("episode",PandoraModuleIndex.videoClass(1200000))
        assertEquals("episode",PandoraModuleIndex.videoClass(4500000))
        assertEquals("film",PandoraModuleIndex.videoClass(4500001))
    }
}
