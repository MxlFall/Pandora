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
    @Test fun simultaneousReadersAndUnrelatedMoves(){
        val locks=PandoraPathLocks()
        val worker=Executors.newSingleThreadExecutor()
        try{
            locks.withReadPaths(listOf("/sd/books/a.zip")){
                assertEquals(7,worker.submit<Int>{locks.withReadPaths(listOf("/sd/books/a.zip")){7}}.get())
                assertEquals(9,worker.submit<Int>{locks.withPaths(listOf("/sd/books/b","/sd/dest/b")){9}}.get())
                assertTrue(worker.submit<Boolean>{runCatching{locks.withPaths(listOf("/sd/books")){}}.isFailure}.get())
            }
            locks.withAccess(listOf("/sd/books/a.zip"),listOf("/sd/dest/a.zip")){
                assertTrue(worker.submit<Boolean>{locks.withReadPaths(listOf("/sd/books/a.zip")){true}}.get())
                assertTrue(worker.submit<Boolean>{runCatching{locks.withReadPaths(listOf("/sd/dest/a.zip")){}}.isFailure}.get())
            }
        }finally{worker.shutdownNow()}
    }
    @Test fun releasesOnFailure(){
        val locks=PandoraPathLocks()
        try{locks.withPaths(listOf("/sd/a")){error("failure")}}catch(_:IllegalStateException){}
        assertTrue(locks.withPaths(listOf("/sd/a")){true})
    }
}
