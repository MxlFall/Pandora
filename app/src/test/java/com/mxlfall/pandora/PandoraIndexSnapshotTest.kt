package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraIndexSnapshotTest {
    @Test fun pagesAreBoundedAndAppendOnly(){
        val snapshot=PandoraIndexSnapshot<Int>("gallery",200)
        repeat(501){snapshot.add(it)}
        val first=snapshot.page(0)!!
        assertEquals((0 until 200).toList(),first.items)
        assertEquals(200,first.next)
        assertEquals(501,first.available)
        snapshot.add(501)
        assertEquals(501,first.available)
        assertEquals((200 until 400).toList(),snapshot.page(200)!!.items)
        val last=snapshot.page(400)!!
        assertEquals((400 until 502).toList(),last.items)
        assertEquals(502,last.next)
        assertTrue(snapshot.page(502)!!.items.isEmpty())
    }
    @Test fun invalidOffsetsNeverClampOrRewind(){
        val snapshot=PandoraIndexSnapshot<String>("module",180)
        snapshot.add("row")
        assertNull(snapshot.page(-1))
        assertNull(snapshot.page(2))
        assertEquals(listOf("row"),snapshot.page(0)!!.items)
    }
    @Test fun releasedGenerationCannotBeRepopulated(){
        val old=PandoraIndexSnapshot<Int>("old",200)
        old.add(1)
        val page=old.page(0)!!
        old.release()
        old.add(2)
        old.release()
        assertNull(old.page(0))
        assertEquals(listOf(1),page.items)
        val fresh=PandoraIndexSnapshot<Int>("new",200)
        fresh.add(3)
        assertEquals(listOf(3),fresh.page(0)!!.items)
    }
}
