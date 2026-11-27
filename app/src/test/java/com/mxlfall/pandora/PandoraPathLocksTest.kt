package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
class PandoraPathLocksTest {
    @Test fun overlappingPathsRejectedAndDisjointAllowed(){
        val locks=PandoraPathLocks()
        locks.withPaths(listOf("/sd/a")){
            assertEquals(7,locks.withPaths(listOf("/sd/ab")){7})
            try{locks.withPaths(listOf("/sd/a/b")){fail("overlap accepted")};fail("expected conflict")}
            catch(_:IllegalArgumentException){}
            try{locks.withPaths(listOf("/sd")){fail("ancestor accepted")};fail("expected conflict")}
            catch(_:IllegalArgumentException){}
        }
        assertEquals(3,locks.withPaths(listOf("/sd/a/b")){3})
    }
    @Test fun releasesOnFailure(){
        val locks=PandoraPathLocks()
        try{locks.withPaths(listOf("/sd/a")){error("failure")}}catch(_:IllegalStateException){}
        assertTrue(locks.withPaths(listOf("/sd/a")){true})
    }
}
