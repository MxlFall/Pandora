package com.mxlfall.pandora

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class PandoraLibraryRuntimeTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private fun image(color:Int):ByteArray{
        val bitmap=Bitmap.createBitmap(80,120,Bitmap.Config.ARGB_8888)
        try{
            bitmap.eraseColor(color)
            return ByteArrayOutputStream().use{out->assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));out.toByteArray()}
        }finally{bitmap.recycle()}
    }
    private fun comic(file:File){
        ZipOutputStream(file.outputStream()).use{zip->
            for((name,color) in listOf("page10.png" to Color.BLUE,"page2.png" to Color.GREEN,"page1.png" to Color.RED)){
                zip.putNextEntry(ZipEntry(name));zip.write(image(color));zip.closeEntry()
            }
        }
    }
    private fun waitFor(label:String,condition:()->Boolean){
        val deadline=android.os.SystemClock.elapsedRealtime()+20000
        while(android.os.SystemClock.elapsedRealtime()<deadline){
            if(condition())return
            Thread.sleep(100)
        }
        fail("Tempo limite: "+label)
    }
    private fun find(view:View,description:String):View?{
        if(view.contentDescription?.toString()==description)return view
        if(view is ViewGroup)for(i in 0 until view.childCount)find(view.getChildAt(i),description)?.let{return it}
        return null
    }
    private fun click(activity:PandoraDocumentActivity,description:String){
        instrumentation.runOnMainSync{
            val view=find(activity.window.decorView,description)?:error("Controle ausente: "+description)
            assertTrue("Controle desativado: "+description,view.isEnabled)
            assertTrue(view.performClick())
        }
    }
    private fun cleanReading(vararg keys:String){
        val prefs=context.getSharedPreferences("pandora.reading",0)
        val editor=prefs.edit()
        for(key in keys)for(prefix in listOf("","pages_","through_","readAt_","scroll_","marks_"))editor.remove(prefix+key)
        if(prefs.getString("last",null) in keys)editor.remove("last")
        editor.commit()
    }

    @Test fun comicReaderOpensVolumesAndRecordsBothBooks(){
        val dir=File(context.filesDir,"library-test-"+UUID.randomUUID()).apply{check(mkdir())}
        val first=File(dir,"vol1.cbz");val second=File(dir,"vol2.cbz")
        comic(first);comic(second)
        val original=first.readBytes()
        val prefs=context.getSharedPreferences("pandora.reading",0)
        val oldDual=prefs.getBoolean("dual_comic_pages",false)
        val firstKey=PandoraReading.key(first);val secondKey=PandoraReading.key(second)
        prefs.edit().putBoolean("dual_comic_pages",true).commit()
        var activity:PandoraDocumentActivity?=null
        try{
            PandoraBookCover.render(first)!!.let{cover->try{assertEquals(Color.RED,cover.getPixel(10,10))}finally{cover.recycle()}}
            val token=PandoraDocumentSessions.put(PandoraDocumentSession(listOf(first,second),0,"cbz"))
            val opened=instrumentation.startActivitySync(Intent(context,PandoraDocumentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("session",token)) as PandoraDocumentActivity
            activity=opened
            waitFor("capa exibida"){PandoraReading.state(context,firstKey).optLong("page")==1L}
            click(opened,"Próxima página")
            waitFor("última página dupla concluída"){PandoraReading.state(context,firstKey).optBoolean("completed")}
            val progress=PandoraReading.state(context,firstKey)
            assertEquals(2L,progress.getLong("page"))
            assertEquals(3L,progress.getLong("through"))
            click(opened,"Próximo arquivo")
            waitFor("segundo volume"){PandoraReading.state(context,secondKey).optLong("page")==1L}
            val updates=JSONObject(PandoraReading.updates(context,0)).getJSONArray("items")
            val keys=(0 until updates.length()).map{updates.getJSONObject(it).getString("readingKey")}
            assertTrue(keys.containsAll(listOf(firstKey,secondKey)))
            assertArrayEquals(original,first.readBytes())
        }finally{
            activity?.let{opened->instrumentation.runOnMainSync{opened.finish()};instrumentation.waitForIdleSync()}
            cleanReading(firstKey,secondKey)
            prefs.edit().putBoolean("dual_comic_pages",oldDual).commit()
            dir.deleteRecursively()
        }
    }

    @Test fun zippedFictionBookUsesDeclaredRasterCover(){
        val dir=File(context.cacheDir,"library-cover-"+UUID.randomUUID()).apply{check(mkdir())}
        try{
            val cover=java.util.Base64.getEncoder().encodeToString(image(Color.GREEN))
            val xml="""<FictionBook xmlns:xlink="http://www.w3.org/1999/xlink"><description><title-info>
                <coverpage><image xlink:href="#cover"/></coverpage></title-info></description>
                <body><section><p>Texto de teste Pandora.</p></section></body>
                <binary id="cover" content-type="image/png">$cover</binary></FictionBook>"""
            val file=File(dir,"original.fb2.zip")
            ZipOutputStream(file.outputStream()).use{zip->zip.putNextEntry(ZipEntry("livro.fb2"));zip.write(xml.toByteArray());zip.closeEntry()}
            val original=file.readBytes()
            assertEquals(listOf("Texto de teste Pandora."),PandoraBookReader.read(file,"fb2"))
            val bitmap=PandoraBookCover.render(file)!!
            try{assertEquals(Color.GREEN,bitmap.getPixel(10,10))}finally{bitmap.recycle()}
            assertArrayEquals(original,file.readBytes())
        }finally{dir.deleteRecursively()}
    }

    @Test fun textResumeRetainsPageAndScrollFraction(){
        val file=File(context.filesDir,"library-text-"+UUID.randomUUID()+".txt").apply{
            writeText((1..400).joinToString("\n"){"Linha $it de um livro de teste Pandora."})
        }
        val key=PandoraReading.key(file)
        var activity:PandoraDocumentActivity?=null
        try{
            PandoraReading.save(context,key,0,1,0,scroll=.65f)
            val token=PandoraDocumentSessions.put(PandoraDocumentSession(listOf(file),0,"text"))
            val opened=instrumentation.startActivitySync(Intent(context,PandoraDocumentActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("session",token)) as PandoraDocumentActivity
            activity=opened
            fun scroll(view:View):android.widget.ScrollView?{
                if(view is android.widget.ScrollView)return view
                if(view is ViewGroup)for(i in 0 until view.childCount)scroll(view.getChildAt(i))?.let{return it}
                return null
            }
            waitFor("posição de leitura restaurada"){
                var restored=false
                instrumentation.runOnMainSync{restored=(scroll(opened.window.decorView)?.scrollY?:0)>0}
                restored
            }
            assertEquals(1L,PandoraReading.state(context,key).getLong("page"))
        }finally{
            activity?.let{opened->instrumentation.runOnMainSync{opened.finish()};instrumentation.waitForIdleSync()}
            cleanReading(key);file.delete()
        }
    }
}
