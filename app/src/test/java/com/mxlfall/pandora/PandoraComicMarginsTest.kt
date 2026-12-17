package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraComicMarginsTest {
    @Test fun removesOnlyClearOuterMarginsWithPadding(){
        val crop=PandoraComicMargins.find(200,160,{it<12||it>=150},{it<8||it>=194})
        assertEquals(PandoraComicMargins.Crop(6,10,196,152),crop)
    }
    @Test fun leavesBlankPagesAndLargeAmbiguousBordersUntouched(){
        assertNull(PandoraComicMargins.find(200,160,{true},{true}))
        assertNull(PandoraComicMargins.find(200,160,{false},{false}))
        assertNull(PandoraComicMargins.find(200,160,{it<40},{false}))
        assertNull(PandoraComicMargins.find(16,16,{true},{true}))
    }
    @Test fun doesNotTreatDarkColoredOrTransparentPixelsAsWhite(){
        assertTrue(PandoraComicMargins.white(0xffffffff.toInt()))
        assertTrue(PandoraComicMargins.white(0xfff8f8f8.toInt()))
        assertFalse(PandoraComicMargins.white(0xfff8f7f8.toInt()))
        assertFalse(PandoraComicMargins.white(0x00ffffff))
        assertFalse(PandoraComicMargins.white(0xff000000.toInt()))
    }
}
