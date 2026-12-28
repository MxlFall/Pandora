package com.mxlfall.pandora

import java.io.ByteArrayInputStream
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PandoraExternalCacheTest {
    private fun target(name:String?,mime:String?=null)=requireNotNull(PandoraExternalFormats.target(name,mime))
    @Test fun routesBySupportedExtensionBeforeGenericMime(){
        val media=PandoraExternalFormats.Route.MEDIA
        val docs=PandoraExternalFormats.Route.DOCUMENT
        val archive=PandoraExternalFormats.Route.ARCHIVE
        for(name in listOf("image.JPG","photo.psd","clip.mp4","drawing.ipv"))assertEquals(media,target(name,"application/octet-stream").route)
        for(name in listOf("book.pdf","book.epub","file.docx","comic.cb7","song.m4a"))assertEquals(docs,target(name,"application/octet-stream").route)
        for(name in listOf("files.zip","data.rar","stuff.7z","split.xapk","app.apk","bundle.apks"))assertEquals(archive,target(name,"application/zip").route)
        assertEquals("Arquivo.pdf",target(null,"application/pdf").name)
        assertEquals(docs,target("Livro.FB2.ZIP","application/zip").route)
        assertEquals("Livro.fb2.zip",target("Livro.FB2.ZIP","application/zip").name)
        assertEquals("download.docx",target("download","application/vnd.openxmlformats-officedocument.wordprocessingml.document").name)
        assertNull(PandoraExternalFormats.target("file.exe","application/octet-stream"))
        assertNull(PandoraExternalFormats.target(null,"image/*"))
    }
    @Test fun sanitizesProviderNameAndPreservesExtension(){
        val name=target("../../a\\b:\u0000\n.PNG","image/png").name
        assertTrue(name.endsWith(".png"))
        assertFalse(name.contains('/'));assertFalse(name.contains('\\'));assertFalse(name.contains(':'));assertFalse(name.contains('\u0000'))
        val long=target("ç".repeat(700)+".pdf","application/pdf").name
        assertTrue(long.endsWith(".pdf"))
        assertTrue(long.toByteArray(Charsets.UTF_8).size<=255)
    }
    @Test fun streamsAndReleasesWithoutEvictingAnotherActiveFile(){
        val cache=java.nio.file.Files.createTempDirectory("pandora-external-test").toFile()
        try{
            val bytes=ByteArray(260000){(it%251).toByte()}
            val old=File(cache,"external-view/00000000-0000-0000-0000-000000000000")
            old.mkdirs();File(old,".receiving").writeText("stale")
            val first=PandoraExternalCache.copy(cache,target("source.pdf"),bytes.size.toLong(),{false},{_,_->}){ByteArrayInputStream(bytes)}
            assertFalse(old.exists());assertArrayEquals(bytes,first.readBytes())
            val second=PandoraExternalCache.copy(cache,target("second.png"),null,{false},{_,_->}){ByteArrayInputStream(byteArrayOf(1,2))}
            assertTrue(first.isFile);assertArrayEquals(byteArrayOf(1,2),second.readBytes())
            PandoraExternalCache.release(first);assertFalse(first.exists());assertTrue(second.exists())
            PandoraExternalCache.release(second);assertFalse(second.exists())
        }finally{cache.deleteRecursively()}
    }
    @Test fun rejectsOversizeTruncationAndCancellationAndCleansPartials(){
        val cache=java.nio.file.Files.createTempDirectory("pandora-external-failure").toFile()
        try{
            var opened=false
            val format=target("test.pdf")
            assertTrue(runCatching{PandoraExternalCache.copy(cache,format,PandoraExternalCache.MAX_FILE+1,{false},{_,_->}){opened=true;ByteArrayInputStream(byteArrayOf())}}.isFailure)
            assertFalse(opened)
            for(size in listOf(1L,3L)){
                assertTrue(runCatching{PandoraExternalCache.copy(cache,format,size,{false},{_,_->}){ByteArrayInputStream(byteArrayOf(1,2))}}.isFailure)
            }
            var cancel=false
            assertTrue(runCatching{PandoraExternalCache.copy(cache,format,260000,{cancel},{_,_->cancel=true}){ByteArrayInputStream(ByteArray(260000))}}.isFailure)
            assertEquals(0,File(cache,"external-view").listFiles()?.size)
            val forged=PandoraExternalFormats.Target("../escape.pdf",PandoraExternalFormats.Route.DOCUMENT)
            assertTrue(runCatching{PandoraExternalCache.copy(cache,forged,1,{false},{_,_->}){ByteArrayInputStream(byteArrayOf(1))}}.isFailure)
        }finally{cache.deleteRecursively()}
    }
}
