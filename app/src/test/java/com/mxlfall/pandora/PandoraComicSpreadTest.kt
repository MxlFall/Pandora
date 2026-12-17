package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraComicSpreadTest {
    @Test fun coverPairsAndFinalOddPage(){
        assertEquals(0L,PandoraComicSpread.anchor(0,true))
        assertEquals(1L,PandoraComicSpread.anchor(2,true))
        assertEquals(3L,PandoraComicSpread.anchor(4,true))
        assertEquals(5L,PandoraComicSpread.last(5,6,true))
        assertEquals(4L,PandoraComicSpread.last(3,6,true))
        assertEquals(1L,PandoraComicSpread.step(0,1,true))
        assertEquals(3L,PandoraComicSpread.step(1,1,true))
        assertEquals(0L,PandoraComicSpread.step(1,-1,true))
        assertEquals(1L,PandoraComicSpread.step(3,-1,true))
        assertEquals(-1L,PandoraComicSpread.step(0,-1,true))
    }
    @Test fun singlePageModeKeepsPhysicalPositions(){
        assertEquals(4L,PandoraComicSpread.anchor(4,false))
        assertEquals(4L,PandoraComicSpread.last(4,6,false))
        assertEquals(5L,PandoraComicSpread.step(4,1,false))
    }
}
