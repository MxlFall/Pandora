package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test

class PandoraDirectorySnapshotsTest{
    @Test fun expiryRenewsDuringActivePaging(){
        var time=0L
        val store=PandoraDirectorySnapshots<Any>(4,120){time}
        val snapshot=Any()
        assertTrue(store.publish(store.generation(),"a",snapshot))
        time=100;assertSame(snapshot,store.get("a"))
        time=200;assertTrue(store.finishPage("a",snapshot,false))
        time=300;assertSame(snapshot,store.get("a"))
        time=420;assertNull(store.get("a"))
    }
    @Test fun invalidationRejectsLatePublishAndLateCompletion(){
        val store=PandoraDirectorySnapshots<Any>(4,120){0L}
        val generation=store.generation()
        val old=Any()
        assertTrue(store.publish(generation,"a",old))
        store.clear()
        assertFalse(store.publish(generation,"late",Any()))
        assertNull(store.get("a"))
        val fresh=Any()
        assertTrue(store.publish(store.generation(),"a",fresh))
        assertFalse(store.finishPage("a",old,true))
        assertSame(fresh,store.get("a"))
        assertTrue(store.finishPage("a",fresh,true))
        assertNull(store.get("a"))
    }
    @Test fun idleSnapshotsEvictLeastRecentlyUsedAndCancelledNeverFinish(){
        var time=0L
        val store=PandoraDirectorySnapshots<Any>(2,1000){time}
        val a=Any();val b=Any()
        assertTrue(store.publish(store.generation(),"a",a))
        time++;assertTrue(store.publish(store.generation(),"b",b))
        time++;assertSame(a,store.get("a"))
        time++;assertTrue(store.publish(store.generation(),"c",Any()))
        assertNull(store.get("b"))
        assertSame(a,store.get("a"))
        store.remove("a")
        assertFalse(store.finishPage("a",a,true))
    }
}
