package com.mxlfall.pandora

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class PandoraPackageArchiveTest {
    private fun zip(file:File,entries:List<Pair<String,ByteArray>>){
        ZipOutputStream(file.outputStream()).use{z->
            for((name,data) in entries){
                val e=ZipEntry(name).apply{
                    method=ZipEntry.STORED;size=data.size.toLong();compressedSize=size
                    crc=CRC32().apply{update(data)}.value
                }
                z.putNextEntry(e);z.write(data);z.closeEntry()
            }
        }
    }

    @Test fun exploresNestedPackagesAndCopiesWithoutChangingOriginal(){
        val root=java.nio.file.Files.createTempDirectory("pandora-package-test").toFile()
        try{
            val apk=File(root,"base.apk")
            val bytes=byteArrayOf(1,5,9,20)
            zip(apk,listOf("AndroidManifest.xml" to byteArrayOf(4),"res/drawable/icon.png" to bytes))
            val bundle=File(root,"app.xapk")
            zip(bundle,listOf("base.apk" to apk.readBytes(),"manifest.json" to "{}".toByteArray()))
            val original=bundle.readBytes()
            assertTrue(PandoraArchiveFormats.special(bundle))
            assertTrue(PandoraArchiveFormats.special(apk))
            assertEquals(setOf("base.apk","manifest.json"),PandoraArchiveBrowser.allItems(bundle).map{it.path}.toSet())
            val nested=PandoraArchiveAccess.materialize(root,bundle,"base.apk")
            assertArrayEquals(apk.readBytes(),nested.readBytes())
            assertTrue(PandoraArchiveFormats.hasFile(nested,"res/drawable/icon.png"))
            assertArrayEquals(bytes,PandoraArchiveFormats.bytes(nested,"res/drawable/icon.png",10))
            val stage=File(root,"stage").apply{mkdir()}
            val result=PandoraArchiveAccess.stageSelection(nested,"",listOf("res"),stage)
            assertArrayEquals(bytes,File(result.single(),"drawable/icon.png").readBytes())
            assertEquals(2,PandoraArchiveFormats.verify(nested).files)
            assertTrue(runCatching{PandoraArchiveEditor.edit(bundle,"","delete",listOf("base.apk"))}.isFailure)
            assertArrayEquals(original,bundle.readBytes())
            val splits=File(root,"app.apks").apply{writeBytes(original)}
            assertTrue(PandoraArchiveFormats.hasFile(splits,"base.apk"))
        }finally{root.deleteRecursively()}
    }

    @Test fun rejectsUnsafeAndConflictingEntries(){
        val root=java.nio.file.Files.createTempDirectory("pandora-unsafe-package").toFile()
        try{
            val data=byteArrayOf(1)
            for((i,path) in listOf("../escape","/root","a//b","a/./b","a\\b","a:b").withIndex()){
                val file=File(root,"bad$i.apk")
                zip(file,listOf(path to data))
                assertTrue(path,runCatching{PandoraArchiveBrowser.allItems(file)}.isFailure)
            }
            val conflicting=File(root,"conflict.xapk")
            zip(conflicting,listOf("res" to data,"res/file" to data))
            assertTrue(runCatching{PandoraArchiveBrowser.allItems(conflicting)}.isFailure)
            val duplicate=File(root,"duplicate.apk")
            zip(duplicate,listOf("aaa" to data,"bbb" to data))
            // Patch both local and central names to make an actual duplicate.
            val raw=duplicate.readBytes()
            for(i in 0..raw.size-3)if(raw[i]==98.toByte()&&raw[i+1]==98.toByte()&&raw[i+2]==98.toByte()){
                raw[i]=97;raw[i+1]=97;raw[i+2]=97
            }
            duplicate.writeBytes(raw)
            assertTrue(runCatching{PandoraArchiveBrowser.allItems(duplicate)}.isFailure)
            assertFalse(File(root.parentFile,"escape").exists())
        }finally{root.deleteRecursively()}
    }

    @Test fun rejectsCorruptPackageEntryOnReadAndVerification(){
        val file=File.createTempFile("pandora-corrupt-package-",".apk")
        try{
            zip(file,listOf("classes.dex" to byteArrayOf(1,2,3)))
            RandomAccessFile(file,"rw").use{r->
                r.seek(26)
                fun short():Int=r.readUnsignedByte() or (r.readUnsignedByte() shl 8)
                val offset=30L+short()+short()
                r.seek(offset);r.writeByte(99)
            }
            assertTrue(runCatching{PandoraArchiveFormats.bytes(file,"classes.dex",20)}.isFailure)
            assertTrue(runCatching{PandoraArchiveFormats.verify(file)}.isFailure)
        }finally{file.delete()}
    }
}
