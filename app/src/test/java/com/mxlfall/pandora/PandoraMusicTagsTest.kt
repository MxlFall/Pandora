package com.mxlfall.pandora

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraMusicTagsTest {
    @get:Rule val temp=TemporaryFolder()
    private val payload=byteArrayOf(-1,-5,0x10,0)+ByteArray(78000){it.toByte()}
    @Test fun editPreservesAudioCoverAndSource(){
        val src=temp.newFile("audio.mp3").apply{writeBytes(payload)}
        val cover=byteArrayOf(-1,-40,1,2,3,4,-1,-39)
        val first=PandoraMusicTags.copy(src,temp.root,mapOf("artist" to "Teste","title" to "Título"),cover)
        val second=PandoraMusicTags.copy(first,temp.root,mapOf("title" to "Novo"),null)
        val third=PandoraMusicTags.copy(second,temp.root,mapOf("artist" to ""),byteArrayOf())
        assertArrayEquals(payload,src.readBytes())
        for(file in listOf(first,second,third)){
            val data=file.readBytes()
            assertArrayEquals(payload,data.copyOfRange(data.size-payload.size,data.size))
            val tags=String(data,0,data.size-payload.size,Charsets.ISO_8859_1)
            assertTrue(tags.contains("TIT2"))
            assertEquals(file!=third,tags.contains("APIC"))
            assertEquals(file!=third,tags.contains("TPE1"))
        }
        val duplicate=PandoraMusicTags.copy(src,temp.root,mapOf("genre" to "Rock"),null)
        assertNotEquals(first,duplicate)
    }
    @Test fun malformedOrCancelledWritesDoNotPublish(){
        val src=temp.newFile("bad.mp3")
        for(bytes in listOf(ByteArray(40),byteArrayOf(73,68,51,4,0,0,127,127,127,127))){
            src.writeBytes(bytes)
            assertTrue(runCatching{PandoraMusicTags.copy(src,temp.root,mapOf("title" to "X"),null)}.isFailure)
        }
        src.writeBytes(payload)
        PandoraOperation.current.set(PandoraOperation("cancel").apply{cancel()})
        try{assertTrue(runCatching{PandoraMusicTags.copy(src,temp.root,mapOf("title" to "X"),null)}.isFailure)}
        finally{PandoraOperation.current.remove()}
        assertEquals(listOf(src),temp.root.listFiles()!!.toList())
    }
}
