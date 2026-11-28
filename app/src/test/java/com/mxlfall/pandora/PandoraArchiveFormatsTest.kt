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
    @Test fun tarAndGzipRead(){
        val tar=temp.newFile("sample.tar")
        val data="hello".toByteArray()
        TarArchiveOutputStream(tar.outputStream()).use{out->
            val entry=TarArchiveEntry("dir/hello.txt").apply{size=data.size.toLong()}
            out.putArchiveEntry(entry);out.write(data);out.closeArchiveEntry()
        }
        assertEquals("hello",String(PandoraArchiveFormats.bytes(tar,"dir/hello.txt",128)))
        val stage=temp.newFolder("stage")
        assertEquals("hello",File(PandoraArchiveFormats.stage(tar,"",listOf("dir"),stage).single(),"hello.txt").readText())
        val gz=temp.newFile("hello.txt.gz")
        GZIPOutputStream(gz.outputStream()).use{it.write(data)}
        assertEquals("hello",String(PandoraArchiveFormats.bytes(gz,"hello.txt",128)))
        assertEquals(5L,PandoraArchiveFormats.verify(gz).bytes)
    }
}
