package com.mxlfall.pandora

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PandoraRar5InstrumentedTest {
    @Test fun rar5ReadVerifyAndExtract(){
        val root=java.nio.file.Files.createTempDirectory(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir.toPath(),"rar5-").toFile()
        try{
            // Stored RAR5 fixture from libarchive's BSD-licensed test suite:
            // libarchive/test/test_read_format_rar5_stored.rar.uu.
            val archive=File(root,"sample.rar").apply{writeBytes(Base64.decode("UmFyIRoHAQAzkrXlCgEFBgAFAQGAgAA4MAZjLAIDC50ABJ0ApIMCtEOglYAAAQ5oZWxsb3dvcmxkLnR4dAoDE34Oq1tW6Q4aaGVsbG8gbGliYXJjaGl2ZSB0ZXN0IHN1aXRlIQodd1ZRAwUEAA==",Base64.DEFAULT))}
            val expected="hello libarchive test suite!\n"
            assertEquals(expected,String(PandoraArchiveFormats.bytes(archive,"helloworld.txt",128)))
            assertEquals(expected.toByteArray().size.toLong(),PandoraArchiveFormats.verify(archive).bytes)
            val stage=File(root,"selection").apply{mkdir()}
            assertEquals(expected,PandoraArchiveFormats.stage(archive,"",listOf("helloworld.txt"),stage).single().readText())
            val dest=File(root,"all").apply{mkdir()}
            assertTrue(PandoraZipOperations.extract(listOf(archive),dest,true).getBoolean("ok"))
            assertEquals(expected,File(dest,"sample/helloworld.txt").readText())
            assertTrue(runCatching{PandoraZipOperations.extract(listOf(archive),dest,true)}.isFailure)
            assertTrue(archive.exists())
        }finally{root.deleteRecursively()}
    }
}
