package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test

class PandoraMediaBudgetTest {
    @Test fun diskThumbnailLimitIsBoundedAndCanBeDisabled(){
        assertEquals(listOf(0,32,64,128,256),PandoraMediaBudget.diskThumbnailLimitsMb)
        assertEquals(0L,PandoraMediaBudget.thumbnailDiskBytes(0))
        assertEquals(32L*1024*1024,PandoraMediaBudget.thumbnailDiskBytes(32))
        assertEquals(256L*1024*1024,PandoraMediaBudget.thumbnailDiskBytes(256))
        assertEquals(64L*1024*1024,PandoraMediaBudget.thumbnailDiskBytes(-1))
        assertEquals(64L*1024*1024,PandoraMediaBudget.thumbnailDiskBytes(Int.MAX_VALUE))
        assertEquals(4*1024*1024,PandoraMediaBudget.archiveThumbnailBytes(128,false))
        assertEquals(8*1024*1024,PandoraMediaBudget.archiveThumbnailBytes(256,false))
    }

    @Test fun regionSamplingBoundsDecodedPixels(){
        assertEquals(1_250_000L,PandoraMediaBudget.regionPixels(128,false))
        assertEquals(2_500_000L,PandoraMediaBudget.regionPixels(256,false))
        assertEquals(1,PandoraMediaBudget.regionSample(1000,1000,1_250_000))
        assertEquals(4,PandoraMediaBudget.regionSample(4000,3000,1_250_000))
        val sample=PandoraMediaBudget.regionSample(Int.MAX_VALUE,1,1_250_000)
        assertTrue((Int.MAX_VALUE.toLong()+sample-1)/sample<=1_250_000L)
    }

    @Test fun constrainedDevicesUseSmallerBudgets(){
        assertTrue(PandoraMediaBudget.low(128,false))
        assertTrue(PandoraMediaBudget.low(512,true))
        assertFalse(PandoraMediaBudget.low(256,false))
        assertEquals(4*1024*1024,PandoraMediaBudget.nextImageBytes(128,false))
        assertEquals(12*1024*1024,PandoraMediaBudget.nextImageBytes(256,false))
        assertEquals(8*1024*1024,PandoraMediaBudget.thumbnailBytes(128,false))
        assertEquals(16*1024*1024,PandoraMediaBudget.thumbnailBytes(256,false))
        assertEquals(6_000_000.0,PandoraMediaBudget.imagePixels(128,false),0.0)
        assertEquals(12_000_000.0,PandoraMediaBudget.imagePixels(256,false),0.0)
        assertEquals(2_000_000L,PandoraMediaBudget.documentPixels(128,false))
        assertEquals(12L*1024*1024,PandoraMediaBudget.adjacentBytes(128,false))
    }
}
