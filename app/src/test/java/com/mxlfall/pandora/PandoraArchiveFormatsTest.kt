package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream

class PandoraArchiveFormatsTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun protectedZipRequiresPassword(){
        val source=temp.newFile("hello.txt").apply{writeText("secret")}
        val zip=File(temp.root,"protected.zip")
        val parameters=ZipParameters().apply{isEncryptFiles=true;encryptionMethod=EncryptionMethod.AES}
        ZipFile(zip,"abc123".toCharArray()).use{it.addFile(source,parameters)}
        assertTrue(PandoraArchiveFormats.special(zip))
        assertTrue(runCatching{PandoraArchiveFormats.bytes(zip,"hello.txt",128)}.isFailure)
        assertTrue(runCatching{PandoraArchiveFormats.unlock(zip,"wrong".toCharArray())}.isFailure)
        PandoraArchiveFormats.unlock(zip,"abc123".toCharArray())
        assertEquals("secret",String(PandoraArchiveFormats.bytes(zip,"hello.txt",128)))
        assertEquals(1,PandoraArchiveFormats.verify(zip).files)
        PandoraArchiveFormats.clear(temp.root)
        assertFalse(PandoraArchiveFormats.unlocked(zip))
    }
    @Test fun sevenZipReadAndStage(){
        val source=temp.newFile("sample.txt").apply{writeText("seven")}
        val archive=File(temp.root,"sample.7z")
        org.apache.commons.compress.archivers.sevenz.SevenZOutputFile(archive).use{out->
            val entry=out.createArchiveEntry(source,"dir/sample.txt")
            out.putArchiveEntry(entry);out.write("seven".toByteArray());out.closeArchiveEntry()
        }
        assertEquals("seven",String(PandoraArchiveFormats.bytes(archive,"dir/sample.txt",128)))
        val cb7=archive.copyTo(File(temp.root,"issue.cb7"))
        assertEquals("cbz",PandoraDocumentFormats.kind(cb7.name))
        assertEquals("seven",String(PandoraArchiveFormats.bytes(cb7,"dir/sample.txt",128)))
        val stage=temp.newFolder("seven-stage")
        assertEquals("seven",File(PandoraArchiveFormats.stage(archive,"",listOf("dir"),stage).single(),"sample.txt").readText())
        assertEquals(5L,PandoraArchiveFormats.verify(archive).bytes)
    }
    @Test fun tarAndGzipRead(){
        val tar=temp.newFile("sample.tar")
        val data="hello".toByteArray()
        TarArchiveOutputStream(tar.outputStream()).use{out->
            val entry=TarArchiveEntry("dir/hello.txt").apply{size=data.size.toLong()}
            out.putArchiveEntry(entry);out.write(data);out.closeArchiveEntry()
        }
        assertEquals("hello",String(PandoraArchiveFormats.bytes(tar,"dir/hello.txt",128)))
        val cbt=tar.copyTo(File(temp.root,"issue.cbt"))
        assertEquals("cbz",PandoraDocumentFormats.kind(cbt.name))
        assertEquals("hello",String(PandoraArchiveFormats.bytes(cbt,"dir/hello.txt",128)))
        val stage=temp.newFolder("stage")
        assertEquals("hello",File(PandoraArchiveFormats.stage(tar,"",listOf("dir"),stage).single(),"hello.txt").readText())
        val gz=temp.newFile("hello.txt.gz")
        GZIPOutputStream(gz.outputStream()).use{it.write(data)}
        assertEquals("hello",String(PandoraArchiveFormats.bytes(gz,"hello.txt",128)))
        assertEquals(5L,PandoraArchiveFormats.verify(gz).bytes)
    }
    @Test fun extractNonZipDirectlyAndProtectExistingFiles(){
        val archive=temp.newFile("hello.txt.gz")
        GZIPOutputStream(archive.outputStream()).use{it.write("hello".toByteArray())}
        val dest=temp.newFolder("direct")
        assertTrue(PandoraZipOperations.extract(listOf(archive),dest,false).getBoolean("ok"))
        assertEquals("hello",File(dest,"hello.txt").readText())
        assertTrue(runCatching{PandoraZipOperations.extract(listOf(archive),dest,false)}.isFailure)
        assertEquals(listOf("hello.txt"),dest.listFiles()!!.map{it.name})
        val separate=temp.newFolder("separate")
        assertTrue(PandoraZipOperations.extract(listOf(archive),separate,true).getBoolean("ok"))
        assertEquals("hello",File(separate,"hello.txt/hello.txt").readText())
        assertTrue(archive.exists())
    }
    @Test fun detectsRar5SignatureWithoutLoadingJni(){
        val rar=temp.newFile("test.rar").apply{writeBytes(byteArrayOf(0x52,0x61,0x72,0x21,0x1a,0x07,0x01,0))}
        assertTrue(PandoraArchiveFormats.isRar5(rar))
        rar.writeBytes(byteArrayOf(0x52,0x61,0x72,0x21,0x1a,0x07,0))
        assertFalse(PandoraArchiveFormats.isRar5(rar))
    }
    @Test fun cbzUsesTheZipBackend(){
        val archive=temp.newFile("issue.cbz")
        java.util.zip.ZipOutputStream(archive.outputStream()).use{out->
            for((name,data) in listOf("pages/page2.jpg" to byteArrayOf(1,2),"pages/page10.jpg" to byteArrayOf(3,4))){
                out.putNextEntry(java.util.zip.ZipEntry(name));out.write(data);out.closeEntry()
            }
        }
        assertEquals(setOf("pages/page2.jpg","pages/page10.jpg"),PandoraArchiveBrowser.allItems(archive).filterNot{it.folder}.map{it.path}.toSet())
        assertArrayEquals(byteArrayOf(1,2),PandoraArchiveFormats.bytes(archive,"pages/page2.jpg",32))
        assertEquals(2,PandoraArchiveFormats.verify(archive).files)
    }
}
