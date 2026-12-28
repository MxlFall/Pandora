package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class PandoraThumbnailDiskCacheTest {
    @get:Rule val temp=TemporaryFolder()
    private fun key(i:Int)=UUID.nameUUIDFromBytes("thumbnail-$i".toByteArray()).toString()

    @Test fun retainsThousandsAndReopensWithoutEvictingValidCache(){
        val folder=temp.newFolder("thumbs")
        val unrelated=File(folder,"original.jpg").apply{writeText("not a generated thumbnail")}
        val limit=32L*1024*1024
        val cache=PandoraThumbnailDiskCache(folder,0)
        val data=ByteArray(4096){(it%251).toByte()}
        val start=System.nanoTime()
        repeat(4096){cache.write(key(it),data,limit)}
        assertEquals(4097,folder.list()!!.size)
        val reopened=PandoraThumbnailDiskCache(folder,0)
        repeat(4096){assertArrayEquals(data,reopened.read(key(it),limit))}
        println("PANDORA 4096 thumbnail writes and reads: "+(System.nanoTime()-start)/1_000_000+" ms")
        reopened.prune(0)
        assertEquals(listOf("original.jpg"),folder.list()!!.toList())
        assertEquals("not a generated thumbnail",unrelated.readText())
        assertNull(reopened.read(key(0),0))
    }

    @Test fun evictionIsBatchedAndRecentlyReadEntriesSurvive(){
        val folder=temp.newFolder("lru")
        val cache=PandoraThumbnailDiskCache(folder,0)
        val limit=1024L*1024
        val data=ByteArray(32*1024){7}
        repeat(32){cache.write(key(it),data,limit)}
        assertArrayEquals(data,cache.read(key(0),limit))
        cache.write(key(32),data,limit)
        assertNull(cache.read(key(1),limit))
        assertArrayEquals(data,cache.read(key(0),limit))
        assertTrue(folder.listFiles()!!.sumOf{it.length()}<=limit*9/10)
        assertArrayEquals(data,cache.read(key(32),limit))
    }
}
