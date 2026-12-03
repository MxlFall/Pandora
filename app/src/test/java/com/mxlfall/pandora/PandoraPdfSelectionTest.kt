package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraPdfSelectionTest {
    @Test fun orderAndDuplicates(){
        assertEquals(listOf(0,2,3,4),PandoraPdfSelection.parse("5, 3-5, 1",5))
    }
    @Test fun singleAndAll(){
        assertEquals(listOf(2),PandoraPdfSelection.parse("3",5))
        assertEquals((0..9).toList(),PandoraPdfSelection.parse("1-10",10))
    }
    @Test fun invalidSelections(){
        for(value in listOf("","0","6","4-2","1,","1.5","a","9999999999999")){
            assertTrue(value,runCatching{PandoraPdfSelection.parse(value,5)}.isFailure)
        }
    }
}
