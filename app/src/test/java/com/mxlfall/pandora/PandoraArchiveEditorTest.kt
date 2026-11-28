package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class PandoraArchiveEditorTest {
    @get:Rule val temp=TemporaryFolder()
    private fun sample():File=temp.newFile("sample.zip").also{file->
        ZipOutputStream(file.outputStream()).use{zip->
            for(name in listOf("dir/a.txt","dir/sub/b.txt","keep.txt")){
                zip.putNextEntry(ZipEntry(name));zip.write(name.toByteArray());zip.closeEntry()
            }
        }
    }
    @Test fun renameImplicitFolderDeleteAndAdd(){
        val zip=sample()
        PandoraArchiveEditor.edit(zip,"","rename",listOf("dir"),"new")
        PandoraArchiveEditor.edit(zip,"new","delete",listOf("sub"))
        PandoraArchiveEditor.edit(zip,"new","mkdir",emptyList(),"empty")
        val file=temp.newFile("added.txt").apply{writeText("new content")}
        PandoraArchiveEditor.edit(zip,"new","add",emptyList(),inputs=listOf(file))
        ZipFile(zip).use{
            assertEquals(setOf("new/a.txt","new/empty/","new/added.txt","keep.txt"),it.entries().asSequence().map{e->e.name}.toSet())
            assertEquals("dir/a.txt",it.getInputStream(it.getEntry("new/a.txt")).bufferedReader().readText())
            assertEquals("new content",it.getInputStream(it.getEntry("new/added.txt")).bufferedReader().readText())
        }
        assertTrue(file.exists())
    }
    @Test fun internalCopyAndMoveKeepFilesAndEmptySource(){
        val zip=sample()
        PandoraArchiveEditor.edit(zip,"","copy",listOf("a.txt"),sourceFolder="dir")
        PandoraArchiveEditor.edit(zip,"","move",listOf("b.txt"),sourceFolder="dir/sub")
        ZipFile(zip).use{
            assertEquals(setOf("dir/a.txt","a.txt","dir/sub/","b.txt","keep.txt"),it.entries().asSequence().map{e->e.name}.toSet())
            assertEquals("dir/sub/b.txt",it.getInputStream(it.getEntry("b.txt")).bufferedReader().readText())
        }
        val report=PandoraArchiveEditor.verify(zip)
        assertEquals(5,report.entries)
        assertEquals(4,report.files)
    }
    @Test fun copyIntoDescendantAndCollisionDoNotModify(){
        val zip=sample()
        val original=zip.readBytes()
        assertTrue(runCatching{PandoraArchiveEditor.edit(zip,"dir/sub","move",listOf("dir"),sourceFolder="")}.isFailure)
        PandoraArchiveEditor.edit(zip,"","copy",listOf("a.txt"),sourceFolder="dir")
        val copied=zip.readBytes()
        assertFalse(original.contentEquals(copied))
        assertTrue(runCatching{PandoraArchiveEditor.edit(zip,"","move",listOf("a.txt"),sourceFolder="dir")}.isFailure)
        assertArrayEquals(copied,zip.readBytes())
    }
    @Test fun corruptedStoredEntryFailsVerification(){
        val zip=temp.newFile("broken.zip")
        val bytes="UNIQUE_PAYLOAD_123".toByteArray()
        ZipOutputStream(zip.outputStream()).use{out->
            val crc=java.util.zip.CRC32().apply{update(bytes)}
            val entry=ZipEntry("file.txt").apply{method=ZipEntry.STORED;size=bytes.size.toLong();compressedSize=size;this.crc=crc.value}
            out.putNextEntry(entry);out.write(bytes);out.closeEntry()
        }
        val raw=zip.readBytes()
        val offset=(0..raw.size-bytes.size).first{start->bytes.indices.all{i->raw[start+i]==bytes[i]}}
        raw[offset]=(raw[offset].toInt() xor 1).toByte()
        zip.writeBytes(raw)
        assertTrue(runCatching{PandoraArchiveEditor.verify(zip)}.isFailure)
    }
    @Test fun conflictAndFailedCommitKeepOriginal(){
        val zip=sample()
        val original=zip.readBytes()
        assertTrue(runCatching{PandoraArchiveEditor.edit(zip,"","rename",listOf("dir"),"keep.txt")}.isFailure)
        assertArrayEquals(original,zip.readBytes())
        assertTrue(runCatching{PandoraArchiveEditor.edit(zip,"","delete",listOf("dir"),beforeCommit={error("simulated interruption")})}.isFailure)
        assertArrayEquals(original,zip.readBytes())
        assertEquals(listOf("sample.zip"),temp.root.list()!!.toList())
    }
}
