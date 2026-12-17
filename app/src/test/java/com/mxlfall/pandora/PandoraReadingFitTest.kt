package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraReadingFitTest {
    @Test fun fitsAndDoesNotTurnWhilePanning(){
        assertEquals(.5f,PandoraReadingFit.scale(600f,800f,600f,1600f,0),.0001f)
        assertEquals(1f,PandoraReadingFit.scale(600f,800f,600f,1600f,1),.0001f)
        assertFalse(PandoraReadingFit.canTurn(600f,800f,600f,1600f,1,true))
        assertTrue(PandoraReadingFit.canTurn(600f,800f,600f,1600f,1,false))
        assertFalse(PandoraReadingFit.canTurn(600f,800f,1600f,800f,2,false))
        assertTrue(PandoraReadingFit.canTurn(600f,800f,1600f,800f,2,true))
        assertEquals(2,PandoraReadingFit.normalize(9))
    }
}
