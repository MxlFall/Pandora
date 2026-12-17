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

    @Test fun extendedFieldsRoundTripAndPreserveOriginalAudio(){
        val source=temp.newFile("extended.mp3").apply{writeBytes(payload)}
        val fields=mapOf("disc" to "2/3","composer" to "Compositor","copyright" to "© 2026",
            "comment" to "Comentário\nsegunda linha","lyrics" to "Primeira linha\nSegunda 😀")
        val first=PandoraMusicTags.copy(source,temp.root,fields,null)
        assertEquals(fields,PandoraMusicTags.editableFields(first))
        val second=PandoraMusicTags.copy(first,temp.root,mapOf("title" to "Nova","lyrics" to ""),null)
        val read=PandoraMusicTags.editableFields(second)
        assertEquals("Nova",read["title"])
        assertEquals(fields["comment"],read["comment"])
        assertEquals("2/3",read["disc"])
        assertFalse(read.containsKey("lyrics"))
        assertArrayEquals(payload,source.readBytes())
        assertArrayEquals(payload,second.readBytes().takeLast(payload.size).toByteArray())
    }

    @Test fun lyricsHaveIndependentSizeLimit(){
        val source=temp.newFile("lyrics.mp3").apply{writeBytes(payload)}
        val lyrics="L".repeat(1024)
        val saved=PandoraMusicTags.copy(source,temp.root,mapOf("lyrics" to lyrics),null)
        assertEquals(lyrics,PandoraMusicTags.editableFields(saved)["lyrics"])
        assertTrue(runCatching{PandoraMusicTags.copy(source,temp.root,mapOf("lyrics" to "x".repeat(32769)),null)}.isFailure)
        assertEquals(2,temp.root.listFiles()!!.size)
    }

    @Test fun batchPreservesUnselectedFieldsAndStableTrackNumbers(){
        val first=temp.newFile("one.mp3").apply{writeBytes(payload)}
        val second=temp.newFile("two.mp3").apply{writeBytes(payload)}
        val a=PandoraMusicTags.copy(first,temp.root,mapOf("title" to "Um","artist" to "Anterior"),null)
        val b=PandoraMusicTags.copy(second,temp.root,mapOf("title" to "Dois","artist" to "Anterior"),null)
        val common=mapOf("album" to "Coleção","artist" to "")
        val resultA=PandoraMusicTags.copy(a,temp.root,PandoraMusicTags.batchFields(common,7,0),null)
        val resultB=PandoraMusicTags.copy(b,temp.root,PandoraMusicTags.batchFields(common,7,2),null)
        assertEquals(mapOf("title" to "Um","album" to "Coleção","track" to "7"),PandoraMusicTags.editableFields(resultA))
        assertEquals(mapOf("title" to "Dois","album" to "Coleção","track" to "9"),PandoraMusicTags.editableFields(resultB))
        assertEquals("Anterior",PandoraMusicTags.editableFields(a)["artist"])
        assertArrayEquals(payload,first.readBytes())
        assertArrayEquals(payload,second.readBytes())
        assertThrows(IllegalArgumentException::class.java){PandoraMusicTags.batchFields(mapOf("title" to "X"),null,0)}
        assertThrows(IllegalArgumentException::class.java){PandoraMusicTags.batchFields(emptyMap(),0,0)}
    }
}
