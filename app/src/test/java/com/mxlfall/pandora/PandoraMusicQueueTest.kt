package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraMusicQueueTest {
    @Test fun movesBeforeOrAfterCurrentWithoutOffByOne(){
        assertEquals(2,PandoraMusicQueue.nextPosition(0,2,5))
        assertEquals(2,PandoraMusicQueue.nextPosition(4,1,5))
        assertEquals(4,PandoraMusicQueue.nextPosition(0,4,5))
        assertNull(PandoraMusicQueue.nextPosition(2,2,5))
        assertNull(PandoraMusicQueue.nextPosition(3,2,5))
        assertThrows(IllegalArgumentException::class.java){PandoraMusicQueue.nextPosition(5,0,5)}
    }
    @Test fun nextPositionActuallyPlacesSelectedAfterCurrent(){
        for(count in 1..12)for(current in 0 until count)for(selected in 0 until count){
            val order=(0 until count).toMutableList()
            val target=PandoraMusicQueue.nextPosition(selected,current,count)
            if(target!=null){order.removeAt(selected);order.add(target,selected)}
            if(selected!=current)assertEquals(order.indexOf(current)+1,order.indexOf(selected))
            assertEquals(count,order.distinct().size)
        }
    }
}
