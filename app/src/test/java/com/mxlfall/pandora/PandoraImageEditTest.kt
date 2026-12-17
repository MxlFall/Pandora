package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraImageEditTest {
    @Test fun aspectPreservingResize(){
        assertEquals(1920 to 1080,PandoraImageEdit.fit(3840,2160,1920))
        assertEquals(1080 to 1920,PandoraImageEdit.fit(2160,3840,1920))
        assertEquals(100 to 50,PandoraImageEdit.fit(100,50,128))
        assertEquals(1 to 4096,PandoraImageEdit.fit(1,Int.MAX_VALUE,4096))
    }
    @Test fun centeredCropDimensions(){
        assertEquals(800 to 800,PandoraImageEdit.cropSize(1200,800,1.0))
        assertEquals(1600 to 900,PandoraImageEdit.cropSize(1600,1200,16.0/9))
    }

    @Test fun extraRatiosAndColorLimits(){
        assertEquals(9.0/16,PandoraImageEdit.ratio("portrait")!!,0.00001)
        assertEquals(4.0/3,PandoraImageEdit.ratio("photo")!!,0.00001)
        assertEquals(450 to 800,PandoraImageEdit.cropSize(1200,800,9.0/16))
        PandoraImageEdit.checkColor(-100,100,200)
        assertTrue(runCatching{PandoraImageEdit.checkColor(101,0,100)}.isFailure)
        assertTrue(runCatching{PandoraImageEdit.checkColor(0,-101,100)}.isFailure)
        assertTrue(runCatching{PandoraImageEdit.checkColor(0,0,201)}.isFailure)
    }
}
