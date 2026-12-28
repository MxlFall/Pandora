package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraReadingTest {
    @Test fun legacyPositionAndUnreadAreCompatible(){
        val unread=PandoraReading.progress(-1,0,0,0)
        assertEquals(0L,unread.page);assertFalse(unread.completed)
        val legacy=PandoraReading.progress(1,3,0,1)
        assertEquals(2L,legacy.page);assertEquals(2L,legacy.through);assertFalse(legacy.completed)
    }
    @Test fun lastSpreadCompletesWithoutChangingResumeAnchor(){
        val last=PandoraComicSpread.last(1,3,true)
        val saved=PandoraReading.progress(1,3,last+1,100)
        assertEquals(2L,saved.page);assertEquals(3L,saved.through);assertTrue(saved.completed)
    }
    @Test fun revisitingEarlierPageRetainsReachedPage(){
        val saved=PandoraReading.progress(0,12,12,1000)
        assertEquals(1L,saved.page);assertEquals(12L,saved.through);assertTrue(saved.completed)
    }
}
