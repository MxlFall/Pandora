package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PandoraArchiveEncodingTest {
    @get:Rule val temp=TemporaryFolder()
    @Test fun legacyNamesReadWithoutChangingArchive(){
        val file=temp.newFile("legacy.zip")
        ZipOutputStream(file.outputStream(),Charset.forName("CP437")).use{out->
            out.putNextEntry(ZipEntry("café.txt"));out.write("hello".toByteArray());out.closeEntry()
        }
        val original=file.readBytes()
        try{
            PandoraArchiveEncoding.set(file,"CP437")
            assertEquals("café.txt",PandoraArchiveBrowser.children(file,"",0).items.single().name)
            assertEquals("hello" to false,PandoraArchiveBrowser.textPreview(file,"café.txt"))
            assertEquals(1,PandoraArchiveEditor.verify(file).files)
            assertTrue(runCatching{PandoraArchiveEditor.edit(file,"","mkdir",emptyList(),"new")}.isFailure)
            assertArrayEquals(original,file.readBytes())
        }finally{PandoraArchiveEncoding.set(file,"UTF-8")}
    }
}
