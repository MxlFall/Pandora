package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraVideoGesturesTest {
    @Test fun intervals(){assertEquals(10,PandoraVideoGestures.step(-1));assertEquals(30,PandoraVideoGestures.step(30));assertEquals(120,PandoraVideoGestures.range(999))}
    @Test fun axes(){assertTrue(PandoraVideoGestures.horizontal(50f,5f,12f));assertFalse(PandoraVideoGestures.horizontal(30f,30f,12f));assertTrue(PandoraVideoGestures.vertical(3f,-50f,12f,20f,300f));assertFalse(PandoraVideoGestures.vertical(3f,-50f,12f,150f,300f))}
    @Test fun aspectModesAndResume(){
        assertEquals(300f to 150f,PandoraVideoGestures.contentSize(300f,300f,2f,0))
        assertEquals(600f to 300f,PandoraVideoGestures.contentSize(300f,300f,2f,4))
        assertEquals(300f to 150f,PandoraVideoGestures.contentSize(300f,300f,2f,1))
        assertEquals(600f to 300f,PandoraVideoGestures.contentSize(300f,300f,2f,2))
        assertEquals(300f to 300f,PandoraVideoGestures.contentSize(300f,300f,2f,3))
        assertEquals(9900L,PandoraVideoGestures.resumePosition(9900,10000,false))
        assertNull(PandoraVideoGestures.resumePosition(10000,10000,true))
        assertNull(PandoraVideoGestures.resumePosition(500,10000,false))
        assertTrue(PandoraVideoGestures.pageZone(.1f));assertFalse(PandoraVideoGestures.pageZone(.5f))
    }
    @Test fun boundedSeek(){assertEquals(60000L,PandoraVideoGestures.target(30000,120000,150f,300f,60));assertEquals(0L,PandoraVideoGestures.target(1000,120000,-300f,300f,60));assertEquals(2000L,PandoraVideoGestures.target(1000,2000,300f,300f,60));assertEquals(1000L,PandoraVideoGestures.target(1000,2000,10f,0f,60))}
}
