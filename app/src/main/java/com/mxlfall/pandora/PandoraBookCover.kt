package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.zip.ZipFile
import kotlin.math.*

/** Small, bounded covers. No extraction to a filesystem or execution of content. */
internal object PandoraBookCover {
    fun render(file:File):Bitmap?=when{
        file.name.endsWith(".fb2.zip",ignoreCase=true)||file.extension.equals("fb2",true)->PandoraBookReader.fb2Cover(file)?.let(::decode)
        else->renderRegular(file)
    }
    private fun renderRegular(file:File):Bitmap?=when(file.extension.lowercase()){
        "pdf"->pdf(file)
        "cbz"->comic(file)
        "epub"->ZipFile(file).use{zip->PandoraBookReader.epubCover(zip)?.let{zip.getEntry(it)}?.let{decodeEntry(zip,it)}}
        "docx"->ZipFile(file).use{zip->
            if(zip.size()>20000)null else listOf("docProps/thumbnail.jpeg","docProps/thumbnail.jpg","docProps/thumbnail.png")
                .firstNotNullOfOrNull{zip.getEntry(it)}?.let{decodeEntry(zip,it)}
        }
        "cbr","cb7","cbt"->{
            PandoraArchiveFormats.allItems(file).asSequence()
                .filter{!it.folder&&PandoraDocumentFormats.comicPage(it.path)}
                .minWithOrNull(Comparator { a,b -> PandoraDocumentFormats.comparePages(a.path,b.path) })
                ?.let{decode(PandoraArchiveFormats.bytes(file,it.path,8*1024*1024))}
        }
        else->null
    }
    private fun pdf(file:File):Bitmap?{
        val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
        return renderer.use{r->
            if(r.pageCount<=0)return@use null
            r.openPage(0).use{page->
                val scale=minOf(240.0/page.width,360.0/page.height)
                val bitmap=Bitmap.createBitmap(max(1,(page.width*scale).toInt()),max(1,(page.height*scale).toInt()),Bitmap.Config.ARGB_8888)
                try{bitmap.eraseColor(Color.WHITE);page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);bitmap}
                catch(e:Exception){bitmap.recycle();throw e}
            }
        }
    }
    private fun comic(file:File):Bitmap?=ZipFile(file,PandoraArchiveEncoding.charset(file)).use{zip->
        val entries=zip.entries();var best:java.util.zip.ZipEntry?=null;var count=0
        while(entries.hasMoreElements()){
            if(++count>20000)return@use null
            val entry=entries.nextElement()
            if(!entry.isDirectory&&PandoraDocumentFormats.comicPage(entry.name)&&
                (best==null||PandoraDocumentFormats.comparePages(entry.name,best!!.name)<0))best=entry
        }
        val entry=best?:return@use null
        decodeEntry(zip,entry)
    }

    private fun decodeEntry(zip:ZipFile,entry:java.util.zip.ZipEntry):Bitmap?{
        if(entry.isDirectory||entry.size !in 1L..8L*1024*1024)return null
        fun stream():java.io.InputStream=object:java.io.FilterInputStream(zip.getInputStream(entry)){
            var consumed=0L
            private fun account(n:Long){
                if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
                if(n>0){consumed+=n;require(consumed<=entry.size&&consumed<=8L*1024*1024){"Capa grande demais."}}
            }
            override fun read():Int=super.read().also{if(it>=0)account(1)}
            override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{account(it.toLong())}
            override fun skip(n:Long):Long=super.skip(n).also{account(it)}
            override fun markSupported()=false
        }
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        stream().use{BitmapFactory.decodeStream(it,null,bounds)}
        if(bounds.outWidth<=0||bounds.outHeight<=0)return null
        var sample=1
        while(max(bounds.outWidth,bounds.outHeight)/sample>400)sample*=2
        return stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}
    }
    private fun decode(bytes:ByteArray):Bitmap?{
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if(bounds.outWidth<=0||bounds.outHeight<=0)return null
        var sample=1
        while(max(bounds.outWidth,bounds.outHeight)/sample>400)sample*=2
        return BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
    }
}
