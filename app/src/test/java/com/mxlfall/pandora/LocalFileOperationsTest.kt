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
    @Test fun sameFilesystemFolderMoveKeepsOriginalFileIdentityAndContent(){
        val origin=temp.newFolder("directOrigin")
        val dest=temp.newFolder("directDest")
        val folder=File(origin,"tree").apply{mkdir()}
        val child=File(folder,"nested").apply{mkdir()}
        val file=File(child,"data.bin").apply{writeBytes(ByteArray(131137){(it%251).toByte()})}
        val expected=file.readBytes()
        val fileKey=java.nio.file.Files.readAttributes(file.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java).fileKey()
        org.junit.Assume.assumeNotNull(fileKey)
        org.junit.Assume.assumeTrue(java.nio.file.Files.getFileStore(folder.toPath())==java.nio.file.Files.getFileStore(dest.toPath()))
        val report=LocalFileOperations.transfer(listOf(folder),dest,true)
        val moved=File(dest,"tree/nested/data.bin")
        assertEquals(1,report.completed)
        assertTrue(report.errors.isEmpty())
        assertFalse(folder.exists())
        assertArrayEquals(expected,moved.readBytes())
        assertEquals(fileKey,java.nio.file.Files.readAttributes(moved.toPath(),java.nio.file.attribute.BasicFileAttributes::class.java).fileKey())
        assertEquals(mapOf("tree" to "tree"),report.destinations)
    }

    @Test fun folderMoveWithSymlinkIsRefusedWithoutMovingContents(){
        val origin=temp.newFolder("linkOrigin")
        val dest=temp.newFolder("linkDest")
        val outside=temp.newFile("outside.txt").apply{writeText("outside")}
        val folder=File(origin,"tree").apply{mkdir()}
        val keep=File(folder,"keep.txt").apply{writeText("inside")}
        val link=File(folder,"link.txt")
        try{java.nio.file.Files.createSymbolicLink(link.toPath(),outside.toPath())}
        catch(e:Exception){org.junit.Assume.assumeNoException(e)}
        val report=LocalFileOperations.transfer(listOf(folder),dest,true)
        assertEquals(0,report.completed)
        assertTrue(report.errors.isNotEmpty())
        assertEquals("inside",keep.readText())
        assertEquals("outside",outside.readText())
        assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
        assertFalse(File(dest,"tree").exists())
    }

    @Test fun danglingDestinationSymlinkIsNotReplaced(){
        val origin=temp.newFolder("danglingOrigin")
        val dest=temp.newFolder("danglingDest")
        val source=File(origin,"data.txt").apply{writeText("original")}
        val link=File(dest,source.name)
        try{java.nio.file.Files.createSymbolicLink(link.toPath(),File(dest,"missing.txt").toPath())}
        catch(e:Exception){org.junit.Assume.assumeNoException(e)}
        val report=LocalFileOperations.transfer(listOf(source),dest,true)
        assertEquals(0,report.completed)
        assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
        assertEquals("original",source.readText())
        assertFalse(File(dest,"missing.txt").exists())
    }

    @Test fun nestedCopyReusesWorkspaceWithoutChangingContents(){
        val origin=temp.newFolder("bufferOrigin")
        val dest=temp.newFolder("bufferDest")
        val folder=File(origin,"tree").apply{mkdir()}
        val files=listOf(ByteArray(0),ByteArray(1){7},ByteArray(65536){(it%241).toByte()},
            ByteArray(65537){(it%237).toByte()},ByteArray(190000){(it%229).toByte()})
        files.forEachIndexed{i,data->File(folder,"file-$i.bin").writeBytes(data)}
        val report=LocalFileOperations.transfer(listOf(folder),dest,false)
        assertEquals(1,report.completed)
        assertTrue(report.errors.isEmpty())
        files.forEachIndexed{i,data->
            assertArrayEquals(data,File(dest,"tree/file-$i.bin").readBytes())
            assertArrayEquals(data,File(folder,"file-$i.bin").readBytes())
        }
    }
    @Test fun forcedVerifiedFallbackMovesNestedFolderWithoutLosingBytes(){
        val origin=temp.newFolder("fallbackOrigin")
        val dest=temp.newFolder("fallbackDest")
        val folder=File(origin,"tree").apply{mkdir()}
        val nested=File(folder,"nested").apply{mkdir()}
        val data=ByteArray(140013){(it%239).toByte()}
        File(nested,"file.bin").writeBytes(data)
        File(folder,"empty").mkdir()
        val report=LocalFileOperations.transfer(listOf(folder),dest,true,allowDirectMove=false)
        assertEquals(1,report.completed)
        assertTrue(report.errors.isEmpty())
        assertFalse(folder.exists())
        assertTrue(File(dest,"tree/empty").isDirectory)
        assertArrayEquals(data,File(dest,"tree/nested/file.bin").readBytes())
        assertEquals(mapOf("tree" to "tree"),report.destinations)
    }
    @Test fun verifiedSharedMountMovesDeepTreeWithoutRecursivePreflight(){
        val origin=temp.newFolder("sharedOrigin")
        val dest=temp.newFolder("sharedDest")
        val root=File(origin,"tree").apply{mkdir()}
        var leaf=root
        repeat(52){leaf=File(leaf,"d").apply{mkdir()}}
        File(leaf,"data.txt").writeText("kept")
        var checked=0
        // Simulate a native verified no-symlink mount. The normal JVM path
        // cannot pass the deliberately deep tree's recursive preflight.
        val result=LocalFileOperations.transfer(listOf(root),dest,true,sharedMount={_,_->checked++;true})
        assertEquals(1,checked)
        assertEquals(result.errors.toString(),1,result.completed)
        assertFalse(root.exists())
        assertEquals("kept",File(File(dest,"tree"),leaf.relativeTo(root).path+"/data.txt").readText())
    }
}
