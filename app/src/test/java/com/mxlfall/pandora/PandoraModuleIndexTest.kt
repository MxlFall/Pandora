package com.mxlfall.pandora
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.File
import java.util.UUID
import org.junit.Test
class PandoraModuleIndexTest {
    @Test fun videoDurationBoundaries(){
        assertEquals("unknown",PandoraModuleIndex.videoClass(0))
        assertEquals("short",PandoraModuleIndex.videoClass(1199999))
        assertEquals("episode",PandoraModuleIndex.videoClass(1200000))
        assertEquals("episode",PandoraModuleIndex.videoClass(4500000))
        assertEquals("film",PandoraModuleIndex.videoClass(4500001))
    }
    private fun model(ext:String,type:String,viewer:String="")=PandoraFileModel(ext,"test",type,viewer,"")

    @Test fun moduleClassificationPreservesOverlappingKinds(){
        fun kinds(ext:String,vararg models:PandoraFileModel)=PandoraModuleIndex.candidateKinds(models.toList(),ext)
        assertEquals(emptyList<String>(),kinds("bin"))
        assertEquals(listOf("convert"),kinds("svg",model("svg","image")))
        assertEquals(listOf("book","convert"),kinds("pdf",model("pdf","doc")))
        assertEquals(listOf("book","archive"),kinds("zip",model("fb2.zip","doc","ebook")))
        assertEquals(listOf("book","archive","convert"),kinds("cbz",model("cbz","doc","comic"),model("cbz","archive")))
        assertEquals(listOf("book","archive","convert"),kinds("cbr",model("cbr","doc","comic")))
        assertEquals(listOf("book","archive"),kinds("cb7",model("cb7","doc","comic")))
        assertEquals(listOf("book","archive"),kinds("cbt",model("cbt","doc","comic")))
        assertEquals(listOf("audio","convert"),kinds("mp3",model("mp3","audio")))
        assertEquals(listOf("video","convert"),kinds("mp4",model("mp4","video")))
        assertEquals(listOf("app"),kinds("xapk",model("xapk","app")))
        assertEquals(listOf("archive"),kinds("rar"))
        assertEquals(listOf("convert"),kinds("png",model("png","image")))
    }

    @Test fun conversionOutputOnlyExcludedFromConverter(){
        val output=listOf("Documents","Pandora","Cópia de Conversão","output.pdf")
        assertFalse(PandoraModuleIndex.includeKindAtPath("convert",output))
        assertTrue(PandoraModuleIndex.includeKindAtPath("book",output))
        assertTrue(PandoraModuleIndex.includeKindAtPath("convert",listOf("Download","output.pdf")))
    }

    @Test fun readingKeySnapshotKeepsLegacyIdentity(){
        val file=File.createTempFile("pandora-reading",".pdf")
        try{
            file.writeBytes(byteArrayOf(1,2,3))
            val modified=file.lastModified()
            val size=file.length()
            val legacy=UUID.nameUUIDFromBytes((file.absolutePath+":"+modified+":"+size).toByteArray(Charsets.UTF_8)).toString()
            assertEquals(legacy,PandoraReading.key(file,modified,size))
            assertEquals(legacy,PandoraReading.key(file))
        }finally{file.delete()}
    }
    @Test fun optionalProviderFailureDoesNotPreventFilesystemFallback(){
        PandoraModuleIndex.readProvider { throw IllegalStateException("Unsupported test provider") }
    }

    @Test fun cancelledProviderReadDoesNotContinue(){
        var ran=false
        Thread.currentThread().interrupt()
        try{
            org.junit.Assert.assertThrows(InterruptedException::class.java){
                PandoraModuleIndex.readProvider { ran=true }
            }
            assertFalse(ran)
            assertTrue(Thread.currentThread().isInterrupted)
        }finally{Thread.interrupted()}
    }

    @Test fun interruptionInsideProviderIsNotSwallowed(){
        org.junit.Assert.assertThrows(InterruptedException::class.java){
            PandoraModuleIndex.readProvider { throw InterruptedException("Cancelled provider") }
        }
        try{
            org.junit.Assert.assertThrows(InterruptedException::class.java){
                PandoraModuleIndex.readProvider {
                    Thread.currentThread().interrupt()
                    throw IllegalStateException("Provider closed")
                }
            }
        }finally{Thread.interrupted()}
    }
}
