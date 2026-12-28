package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.Color
import android.media.ThumbnailUtils
import android.util.Size
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PandoraPerformanceRuntimeTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun galleryIndexesAndCaches1280MediaWithoutDuplicates(){
        val base=File(context.cacheDir,"performance-"+UUID.randomUUID()).apply{check(mkdir())}
        val pictures=File(base,"pictures").apply{mkdir()}
        val cache=PandoraThumbnailDiskCache(File(base,"thumbs"),0)
        val preview=File(context.cacheDir,"pandora-media-preview-v1.json")
        val previous=if(preview.isFile)preview.readBytes()else null
        val limit=64L*1024*1024
        val png=Bitmap.createBitmap(80,120,Bitmap.Config.ARGB_8888).let{bitmap->
            try{bitmap.eraseColor(Color.CYAN);ByteArrayOutputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it);it.toByteArray()}}
            finally{bitmap.recycle()}
        }
        try{
            repeat(1280){File(pictures,"image-$it.png").writeBytes(png)}
            val keys=linkedMapOf<String,String>()
            val start=android.os.SystemClock.elapsedRealtime()
            val result=JSONObject(PandoraMediaIndex.progressive(context,mapOf("Fixture" to pictures),
                {file,modified,size->pandoraThumbnailKey(file,modified,size)}){row->
                val path=row.getJSONArray(0)
                val name=path.getString(path.length()-1)
                assertNull("Duplicate: "+name,keys.put(name,row.getString(4)))
                assertEquals("image",row.getString(1))
            })
            assertTrue(result.getBoolean("ok"))
            assertEquals(1280,result.getInt("count"))
            assertEquals(1280,keys.size)
            val scanMs=android.os.SystemClock.elapsedRealtime()-start
            for((name,key) in keys){
                val bitmap=ThumbnailUtils.createImageThumbnail(File(pictures,name),Size(192,192),null)
                val bytes=try{ByteArrayOutputStream().use{assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,it));it.toByteArray()}}
                finally{bitmap.recycle()}
                cache.write(key,bytes,limit)
            }
            val reopened=PandoraThumbnailDiskCache(File(base,"thumbs"),0)
            assertTrue(keys.values.all{reopened.read(it,limit)?.isNotEmpty()==true})
            android.util.Log.i("PandoraPerformance","1280 indexed in "+scanMs+" ms; decoded and cached in "+(android.os.SystemClock.elapsedRealtime()-start)+" ms total")
        }finally{
            if(previous==null)preview.delete()else preview.writeBytes(previous)
            base.deleteRecursively()
        }
    }

    @Test fun sharedStorageMovesAndRenames3072FilesPreservingContents(){
        val external=context.getExternalFilesDir(null)?:error("Shared storage unavailable")
        val base=File(external,"performance-"+UUID.randomUUID()).apply{check(mkdir())}
        val source=File(base,"tree").apply{check(mkdir())}
        val dest=File(base,"destination").apply{check(mkdir())}
        try{
            repeat(32){n->
                val child=File(source,"album-$n").apply{mkdir()}
                repeat(96){i->File(child,"file-$i.txt").writeText("$n:$i")}
            }
            val verifiedMount=PandoraSharedVolume.sameEmulatedMount(source,dest)
            val before=android.system.Os.stat(File(source,"album-0/file-0.txt").path)
            val start=android.os.SystemClock.elapsedRealtime()
            val report=LocalFileOperations.transfer(listOf(source),dest,true,sharedMount=PandoraSharedVolume::sameEmulatedMount)
            val moveMs=android.os.SystemClock.elapsedRealtime()-start
            assertEquals(report.errors.toString(),1,report.completed)
            assertFalse(source.exists())
            val moved=File(dest,"tree")
            val renamed=File(dest,"renamed")
            assertTrue(BatchRename.apply(listOf(RenamePlan(moved,renamed))).startsWith("1"))
            assertFalse(moved.exists())
            if(verifiedMount){
                val after=android.system.Os.stat(File(renamed,"album-0/file-0.txt").path)
                assertEquals(before.st_ino,after.st_ino)
            }
            repeat(32){n->repeat(96){i->assertEquals("$n:$i",File(renamed,"album-$n/file-$i.txt").readText())}}
            android.util.Log.i("PandoraPerformance","3072 files: move "+moveMs+" ms; verified emulated mount="+verifiedMount)
        }finally{base.deleteRecursively()}
    }
}
