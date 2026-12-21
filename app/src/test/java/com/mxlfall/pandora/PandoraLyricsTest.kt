package com.mxlfall.pandora

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraLyricsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun sortsMultipleTimestampsAndAppliesOffset(){
        val lyrics=PandoraLyrics.parse("[ar:Artista]\n[00:05.2][00:01.05]Refrão\n[00:03]Verso\n[offset:+200]")!!
        assertEquals(listOf(1250L,3200L,5400L),lyrics.cues.map{it.timeMs})
        assertEquals("Refrão\nVerso\nRefrão",lyrics.text)
        assertEquals(listOf(0,7,13),lyrics.starts)
        assertEquals(-1,lyrics.activeAt(1249))
        assertEquals(0,lyrics.activeAt(1250))
        assertEquals(1,lyrics.activeAt(5399))
        assertEquals(2,lyrics.activeAt(5400))
        assertEquals(0,lyrics.activeAt(1500)) // backwards seek
    }

    @Test fun groupsSimultaneousLinesAndKeepsBlankCues(){
        val lyrics=PandoraLyrics.parse("[00:02]A\n[00:02]B\n[00:02]A\n[00:03]\n[offset:-3000]")!!
        assertEquals(1,lyrics.cues.size)
        assertEquals(0L,lyrics.cues[0].timeMs)
        assertEquals("A\nB\n",lyrics.text)
        val blank=PandoraLyrics.parse("[00:01]A\n[00:02]")!!
        assertEquals(1,blank.activeAt(2000))
        assertEquals("",blank.cues[1].text)
    }

    @Test fun readsUntimedLyricsAndUtf16Sidecars(){
        val audio=temp.newFile("song.mp3")
        File(temp.root,"song.LRC").writeBytes(byteArrayOf(-1,-2)+
            "[ti:Song]\n[00:01.123]Olá 😀".toByteArray(Charsets.UTF_16LE))
        val doc=PandoraLyrics.sidecar(audio)!!
        assertEquals("Olá 😀",doc.text)
        assertEquals(1123L,doc.cues.single().timeMs)
        assertEquals("Linha 1\nLinha 2",PandoraLyrics.parse("[ar:Artist]\nLinha 1\nLinha 2")!!.text)
        assertNull(PandoraLyrics.parse("[ti:Song]\n"))
    }

    @Test fun boundsInputAndExpandedTimestamps(){
        assertThrows(IllegalArgumentException::class.java){PandoraLyrics.parse("x".repeat(262145))}
        assertThrows(IllegalArgumentException::class.java){PandoraLyrics.parse("[00:01]".repeat(5001)+"x")}
        assertThrows(IllegalArgumentException::class.java){PandoraLyrics.parse("[00:01]".repeat(400)+"x".repeat(1000))}
    }

    @Test fun fallsBackToEmbeddedMp3LyricsWithoutChangingSource(){
        val audio=temp.newFile("source.mp3").apply{writeBytes(byteArrayOf(-1,-5,0x10,0)+ByteArray(100))}
        val original=audio.readBytes()
        val saved=PandoraMusicTags.copy(audio,temp.root,mapOf("lyrics" to "Letra\nLocal"),null)
        assertEquals("Letra\nLocal",PandoraLyrics.load(saved)!!.text)
        assertArrayEquals(original,audio.readBytes())
        File(temp.root,saved.nameWithoutExtension+".lrc").writeText("[00:01]Sincronizada")
        assertEquals("Sincronizada",PandoraLyrics.load(saved)!!.text)
    }

    @Test fun importsAndExportsWithoutOverwritingExternalFiles(){
        val audio=temp.newFile("sample.mp3").apply{writeBytes(byteArrayOf(1,2,3))}
        val sidecar=File(temp.root,"sample.lrc").apply{writeText("[00:01]Original")}
        val directory=temp.newFolder("private")
        val imported="[ti:Minha música]\n[offset:100]\n[00:02.25]Importada 😀"
        PandoraLyrics.import(directory,audio,imported.byteInputStream())
        assertTrue(PandoraLyrics.hasImported(directory,audio))
        assertEquals("Importada 😀",PandoraLyrics.load(audio,directory)!!.text)
        assertEquals(2350L,PandoraLyrics.load(audio,directory)!!.cues.single().timeMs)
        assertEquals(imported,PandoraLyrics.export(audio,directory).toString(Charsets.UTF_8))
        assertThrows(IllegalArgumentException::class.java){
            PandoraLyrics.import(directory,audio,"[ti:Empty]".byteInputStream())
        }
        assertEquals(imported,PandoraLyrics.export(audio,directory).toString(Charsets.UTF_8))
        PandoraLyrics.removeImported(directory,audio)
        assertFalse(PandoraLyrics.hasImported(directory,audio))
        assertEquals("Original",PandoraLyrics.load(audio,directory)!!.text)
        assertEquals("[00:01]Original",sidecar.readText())
        assertArrayEquals(byteArrayOf(1,2,3),audio.readBytes())
    }

    @Test fun rejectsOversizedImportedFileBeforeSaving(){
        val audio=temp.newFile("large.mp3")
        val directory=temp.newFolder("private")
        assertThrows(IllegalArgumentException::class.java){
            PandoraLyrics.import(directory,audio,ByteArray(262145){65}.inputStream())
        }
        assertFalse(PandoraLyrics.hasImported(directory,audio))
    }

    @Test fun importedLyricsFollowSingleRenameWithoutOverwriting(){
        val audio=temp.newFile("before.mp3")
        val directory=temp.newFolder("private")
        PandoraLyrics.import(directory,audio,"[00:01]Letra".byteInputStream())
        val old=audio.canonicalPath
        val target=File(temp.root,"after.mp3")
        assertTrue(audio.renameTo(target))
        PandoraLyrics.relocateImported(directory,old,target)
        assertFalse(PandoraLyrics.hasImported(directory,audio))
        assertEquals("Letra",PandoraLyrics.load(target,directory)!!.text)
        val other=temp.newFile("other.mp3")
        PandoraLyrics.import(directory,other,"Outra".byteInputStream())
        assertThrows(IllegalArgumentException::class.java){PandoraLyrics.relocateImported(directory,target.canonicalPath,other)}
        assertEquals("Letra",PandoraLyrics.load(target,directory)!!.text)
        assertEquals("Outra",PandoraLyrics.load(other,directory)!!.text)
    }

    @Test fun importedLyricsFollowBatchRenameAndMove(){
        val directory=temp.newFolder("private")
        val first=temp.newFile("um.mp3")
        val second=temp.newFile("dois.mp3")
        PandoraLyrics.import(directory,first,"[00:01]Um".byteInputStream())
        PandoraLyrics.import(directory,second,"[00:02]Dois".byteInputStream())
        val oldFirst=first.canonicalPath
        val oldSecond=second.canonicalPath
        val renamed=File(temp.root,"um-renomeado.mp3")
        assertTrue(first.renameTo(renamed))
        PandoraLyrics.relocateImported(directory,oldFirst,renamed)
        val destination=temp.newFolder("destino")
        val moved=File(destination,"dois.mp3")
        assertTrue(second.renameTo(moved))
        PandoraLyrics.relocateImported(directory,oldSecond,moved)
        assertFalse(PandoraLyrics.hasImported(directory,first))
        assertFalse(PandoraLyrics.hasImported(directory,second))
        assertEquals("Um",PandoraLyrics.load(renamed,directory)!!.text)
        assertEquals("Dois",PandoraLyrics.load(moved,directory)!!.text)
    }

    @Test fun batchRelocationKeepsOriginalWhenDestinationAlreadyHasImportedLyric(){
        val directory=temp.newFolder("private")
        val source=temp.newFile("origem.mp3")
        val target=temp.newFile("destino.mp3")
        PandoraLyrics.import(directory,source,"Original".byteInputStream())
        PandoraLyrics.import(directory,target,"Existente".byteInputStream())
        assertThrows(IllegalArgumentException::class.java){
            PandoraLyrics.relocateImported(directory,source.canonicalPath,target)
        }
        assertTrue(PandoraLyrics.hasImported(directory,source))
        assertEquals("Original",PandoraLyrics.load(source,directory)!!.text)
        assertEquals("Existente",PandoraLyrics.load(target,directory)!!.text)
    }
}
