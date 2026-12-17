package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraImageGesturesTest {
    @Test fun onlyUpwardUnzoomedGesturesStartDismissal() {
        assertTrue(PandoraImageGestures.canStartDismiss(10f,-80f,20f,false))
        assertFalse(PandoraImageGestures.canStartDismiss(10f,80f,20f,false))
        assertFalse(PandoraImageGestures.canStartDismiss(80f,-40f,20f,false))
        assertFalse(PandoraImageGestures.canStartDismiss(0f,-80f,20f,true))
        assertFalse(PandoraImageGestures.canStartDismiss(0f,-10f,20f,false))
    }
    @Test fun downwardReturnCancelsDismissal() {
        assertTrue(PandoraImageGestures.shouldDismiss(-120f,90f,false))
        assertFalse(PandoraImageGestures.shouldDismiss(120f,90f,false))
        assertFalse(PandoraImageGestures.shouldDismiss(-60f,90f,false))
        assertFalse(PandoraImageGestures.shouldDismiss(-120f,90f,true))
        assertEquals(0f,PandoraImageGestures.dismissTranslation(40f),0f)
        assertEquals(-40f,PandoraImageGestures.dismissTranslation(-40f),0f)
    }
}
