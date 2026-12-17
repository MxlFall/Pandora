package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraPagePickerTest {
    @Test fun alignsToNinePhysicalPagesAndBoundsLastGroup(){
        assertEquals(0L,PandoraPagePicker.start(0,20))
        assertEquals(0L,PandoraPagePicker.start(8,20))
        assertEquals(9L,PandoraPagePicker.start(9,20))
        assertEquals(18L,PandoraPagePicker.start(100,20))
        assertEquals(20L,PandoraPagePicker.end(18,20))
        assertEquals(1L,PandoraPagePicker.end(0,1))
    }
}
