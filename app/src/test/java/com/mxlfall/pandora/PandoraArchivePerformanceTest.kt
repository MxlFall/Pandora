package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PandoraArchivePerformanceTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun extractionPublishesVerifiedRootsWithoutExtraCopy(){
        val zip=temp.newFile("files.zip")
        ZipOutputStream(zip.outputStream()).use{out->
            out.putNextEntry(ZipEntry("dir/a.txt"));out.write("verified".toByteArray());out.closeEntry()
        }
        val destination=temp.newFolder("destination")
        val stage=File(destination,".pandora-test").apply{mkdir()}
        val inputs=PandoraArchiveAccess.stageSelection(zip,"",listOf("dir"),stage)
        val report=PandoraArchiveAccess.publishLocal(inputs,destination)
        assertEquals(1,report.completed)
        assertTrue(report.errors.isEmpty())
        assertEquals("verified",File(destination,"dir/a.txt").readText())
        assertFalse(inputs.single().exists())
        assertTrue(zip.isFile)
    }
    @Test fun cacheEvictsOldButNotLeased(){
        val root=temp.newFolder("cache")
        val old=File(root,"old").apply{mkdir()}
        val live=File(root,"live").apply{mkdir()}
        val now=System.currentTimeMillis()
        val oldFile=File(old,"old.bin")
        val liveFile=File(live,"live.bin")
        RandomAccessFile(oldFile,"rw").use{it.setLength(600L*1024*1024)}
        RandomAccessFile(liveFile,"rw").use{it.setLength(300L*1024*1024)}
        oldFile.setLastModified(now-7200000);liveFile.setLastModified(now-7200000)
        PandoraArchiveCache.retain(live)
        val available=PandoraArchiveCache.room(root,File(root,"new"),400L*1024*1024,512L*1024*1024,now)
        assertTrue(available>=400L*1024*1024)
        assertFalse(old.exists())
        assertTrue(liveFile.exists())
    }
    @Test fun solidCapableSequentialSevenZipBatch(){
        val f=temp.newFile("data.txt").apply{writeText("contents")}
        val archive=File(temp.root,"data.7z")
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(archive).use{out->
            for(name in listOf("a.txt","b.txt","c.txt")){
                val entry=out.createArchiveEntry(f,name)
                out.putArchiveEntry(entry);out.write(f.readBytes());out.closeArchiveEntry()
            }
        }
        val seen=linkedMapOf<String,String>()
        PandoraArchiveFormats.thumbnailBatch(archive,listOf("a.txt","c.txt"),128){name,data->seen[name]=String(data)}
        assertEquals(mapOf("a.txt" to "contents","c.txt" to "contents"),seen)
        assertEquals(3,PandoraArchiveFormats.verify(archive).files)
    }
}
