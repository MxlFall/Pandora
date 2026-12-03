package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFileOperationsTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun copiesWithoutRemovingOriginal() {
        val origin = temp.newFolder("origin")
        val dest = temp.newFolder("dest")
        val file = File(origin, "teste.txt").apply { writeText("conteúdo de teste") }
        val result = LocalFileOperations.transfer(listOf(file), dest, false)
        assertEquals(1, result.completed)
        assertTrue(result.errors.isEmpty())
        assertEquals(file.readText(), File(dest, "teste.txt").readText())
        assertTrue(file.exists())
    }

    @Test fun neverOverwritesExistingDestination() {
        val origin = temp.newFolder("origin2")
        val dest = temp.newFolder("dest2")
        val source = File(origin, "mesmo.txt").apply { writeText("novo") }
        val existing = File(dest, "mesmo.txt").apply { writeText("antigo") }
        val result = LocalFileOperations.transfer(listOf(source), dest, false)
        assertEquals(0, result.completed)
        assertTrue(result.errors.isNotEmpty())
        assertEquals("antigo", existing.readText())
    }

    @Test fun movesFileAfterVerifiedCopy() {
        val origin = temp.newFolder("origin3")
        val dest = temp.newFolder("dest3")
        val source = File(origin, "move.txt").apply { writeText("mover") }
        val result = LocalFileOperations.transfer(listOf(source), dest, true)
        assertEquals(1, result.completed)
        assertFalse(source.exists())
        assertEquals("mover", File(dest, "move.txt").readText())
    }

    @Test fun copiesNestedFolderAndMovesFolderAfterVerification() {
        val origin = temp.newFolder("origin4")
        val dest = temp.newFolder("dest4")
        val folder = File(origin, "sub").apply { mkdir() }
        File(folder, "x.txt").writeText("x")
        val result = LocalFileOperations.transfer(listOf(folder), dest, false)
        assertEquals(1, result.completed)
        assertEquals("x", File(dest, "sub/x.txt").readText())
        val other = temp.newFolder("anotherDest")
        val move = LocalFileOperations.transfer(listOf(folder), other, true)
        assertEquals(1, move.completed)
        assertFalse(folder.exists())
        assertEquals("x", File(other, "sub/x.txt").readText())
    }

    @Test fun duplicateSkipPreservesBothExistingFilesAndContinues() {
        val origin=temp.newFolder("duplicateOrigin")
        val dest=temp.newFolder("duplicateDest")
        val duplicate=File(origin,"same.txt").apply{writeText("new")}
        val existing=File(dest,"same.txt").apply{writeText("old")}
        val next=File(origin,"next.txt").apply{writeText("next")}
        val job=PandoraOperation("skip")
        val worker=java.util.concurrent.Executors.newSingleThreadExecutor()
        try{
            val future=worker.submit<LocalFileOperations.Report>{
                PandoraOperation.current.set(job)
                try{LocalFileOperations.transfer(listOf(duplicate,next),dest,true)}
                finally{PandoraOperation.current.remove()}
            }
            val until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3)
            while(job.conflictName==null&&System.nanoTime()<until)Thread.sleep(5)
            assertEquals("same.txt",job.conflictName)
            job.reply("skip")
            val report=future.get(3,java.util.concurrent.TimeUnit.SECONDS)
            assertEquals(1,report.completed)
            assertEquals("old",existing.readText());assertEquals("new",duplicate.readText())
            assertFalse(next.exists());assertEquals("next",File(dest,"next.txt").readText())
        }finally{job.cancel();worker.shutdownNow()}
    }

    @Test fun cancellationBeforeTransferPreservesSource(){
        val origin=temp.newFolder("cancelOrigin")
        val dest=temp.newFolder("cancelDest")
        val source=File(origin,"keep.txt").apply{writeText("keep")}
        val job=PandoraOperation("cancel");job.cancel()
        PandoraOperation.current.set(job)
        try{
            val report=LocalFileOperations.transfer(listOf(source),dest,true)
            assertEquals(0,report.completed);assertTrue(report.errors.isNotEmpty())
            assertTrue(source.exists());assertFalse(File(dest,source.name).exists())
        }finally{PandoraOperation.current.remove()}
    }

    @Test fun longFileNamesCanBeCopied(){
        val origin=temp.newFolder("longOrigin");val dest=temp.newFolder("longDest")
        val name="a".repeat(240)+".txt"
        val source=File(origin,name).apply{writeText("long")}
        val report=LocalFileOperations.transfer(listOf(source),dest,false)
        assertEquals(1,report.completed);assertEquals("long",File(dest,name).readText());assertTrue(source.exists())
    }

    @Test fun sourceStampDetectsNewAndChangedFiles(){
        val folder=temp.newFolder("stamp")
        val file=File(folder,"a.txt").apply{writeText("a")}
        val stamp=PandoraSourceStamp.capture(folder)
        PandoraSourceStamp.requireUnchanged(folder,stamp)
        file.writeText("changed")
        assertThrows(IllegalArgumentException::class.java){PandoraSourceStamp.requireUnchanged(folder,stamp)}
        val updated=PandoraSourceStamp.capture(folder)
        File(folder,"new.txt").writeText("new")
        assertThrows(IllegalArgumentException::class.java){PandoraSourceStamp.requireUnchanged(folder,updated)}
    }

    @Test fun rejectsCopyingFolderIntoItself() {
        val folder = temp.newFolder("inside")
        val child = File(folder, "child").apply { mkdir() }
        val result = LocalFileOperations.transfer(listOf(folder), child, false)
        assertEquals(0, result.completed)
        assertTrue(result.errors.isNotEmpty())
    }
}
