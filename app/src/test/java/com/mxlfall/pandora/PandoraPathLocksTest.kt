package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executors
class PandoraPathLocksTest {
    @Test fun siblingsAllowedConflictsRejected(){
        val locks=PandoraPathLocks()
        val worker=Executors.newSingleThreadExecutor()
        try{
            locks.withPaths(listOf("/sd/a")){
                assertEquals(7,worker.submit<Int>{locks.withPaths(listOf("/sd/ab")){7}}.get())
                assertTrue(worker.submit<Boolean>{runCatching{locks.withPaths(listOf("/sd/a/b")){}}.isFailure}.get())
                assertTrue(worker.submit<Boolean>{runCatching{locks.withPaths(listOf("/sd")){}}.isFailure}.get())
                locks.withPaths(listOf("/sd/a")){assertTrue(worker.submit<Boolean>{runCatching{locks.withPaths(listOf("/sd/a")){}}.isFailure}.get())}
            }
            assertEquals(3,worker.submit<Int>{locks.withPaths(listOf("/sd/a/b")){3}}.get())
        }finally{worker.shutdownNow()}
    }
    @Test fun releasesOnFailure(){
        val locks=PandoraPathLocks()
        try{locks.withPaths(listOf("/sd/a")){error("failure")}}catch(_:IllegalStateException){}
        assertTrue(locks.withPaths(listOf("/sd/a")){true})
    }
}
