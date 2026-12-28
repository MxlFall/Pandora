package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.os.Build
import java.nio.ByteBuffer
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.util.UUID
import java.nio.file.Files
import kotlin.math.sqrt

internal object PandoraModuleConversion {
    private val raster=setOf("jpg","jpeg","jpe","png","webp","bmp","gif","heic","heif","avif","svg","svgz","psd","psb","ipv","rpgmvp","png_")
    val conversions=mapOf("rpgmvp-png" to setOf("rpgmvp"),"mz-png" to setOf("png_"),
        "jpg-png" to setOf("jpg","jpeg"),"png-jpg" to setOf("png"),"webp-png" to setOf("webp"),
        "webp-jpg" to setOf("webp"),"bmp-png" to setOf("bmp"),"gif-png" to setOf("gif"),
        "pdf-png" to setOf("pdf"),"pdf-jpg" to setOf("pdf"),
        "images-pdf" to setOf("jpg","jpeg","png","webp","bmp","gif"),
        "images-cbz" to setOf("jpg","jpeg","png","webp","bmp","gif"),
        "pdf-cbz" to setOf("pdf"),"comic-pdf" to setOf("cbz","cbr"),
        "image-png" to (raster-"png"),"image-jpg" to (raster-setOf("jpg","jpeg","jpe")),
        "image-webp" to (raster-"webp"))+PandoraOfflineAudio.conversions
    fun extension(kind:String)=when(kind){
        "images-pdf","comic-pdf"->"pdf"
        "images-cbz","pdf-cbz"->"cbz"
        else->kind.substringAfterLast('-').also{require(it in setOf("png","jpg","webp","wav","flac","m4a")){"Saída indisponível."}}
    }
    fun pdfSize(width:Int,height:Int,maxPixels:Long):Pair<Int,Int>{
        require(width>0&&height>0&&maxPixels>0){"Dimensões de página inválidas."}
        val scale=minOf(150.0/72,4096.0/maxOf(width,height),sqrt(maxPixels/(width.toDouble()*height)))
        return maxOf(1,(width*scale).toInt()) to maxOf(1,(height*scale).toInt())
    }
    private fun available(folder:File,name:String,directory:Boolean):File{
        var target=File(folder,PandoraPathPolicy.validateSegment(name))
        for(i in 1..10000){
            if(!target.exists())return target
            target=File(folder,PandoraConflictNames.candidate(name,directory,i))
        }
        require(!target.exists()){"Nomes duplicados demais."}
        return target
    }
    private fun writeBitmap(bitmap:Bitmap,target:File,ext:String,quality:Int){
        target.outputStream().use{out->
            val format=when(ext){
                "jpg"->Bitmap.CompressFormat.JPEG
                "webp"->if(Build.VERSION.SDK_INT>=30){
                    if(quality==100)Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
                }else Bitmap.CompressFormat.WEBP
                else->Bitmap.CompressFormat.PNG
            }
            require(bitmap.compress(format,quality,out)){"Falha na conversão."}
            out.fd.sync()
        }
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(target.absolutePath,bounds)
        require(target.length()>0&&bounds.outWidth==bitmap.width&&bounds.outHeight==bitmap.height){"Imagem de saída inválida."}
    }
    fun convert(source:File,folder:File,kind:String,maxPixels:Long=6_000_000L,quality:Int=95,rpg:(File)->ByteArray):File{
        require(kind !in PandoraConversionDocuments.kinds){"Use a conversão documental em lote."}
        require(source.isFile&&source.canRead()&&!Files.isSymbolicLink(source.toPath())&&source.extension.lowercase() in (conversions[kind]?:emptySet())){"Formato de origem incompatível."}
        require(folder.isDirectory&&folder.canWrite()){"Pasta de conversão indisponível."}
        val modified=source.lastModified();val length=source.length()
        val ext=extension(kind)
        if(kind in PandoraOfflineAudio.conversions){
            val target=available(folder,PandoraConflictNames.fit(source.nameWithoutExtension,"."+ext),false)
            return PandoraOfflineAudio.convert(source,folder,target,kind,modified,length)
        }
        PandoraOperation.item(source.name)
        if(kind.startsWith("pdf-"))return convertPdf(source,folder,ext,maxPixels,modified,length,quality)
        val target=available(folder,PandoraConflictNames.fit(source.nameWithoutExtension,"."+ext),false)
        val temp=File(folder,".pandora-convert-"+UUID.randomUUID()+".part")
        try{
            val sourceExt=source.extension.lowercase()
            if(ext=="png"&&sourceExt in setOf("rpgmvp","png_")){
                val data=rpg(source)
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeByteArray(data,0,data.size,bounds)
                require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem RPG Maker inválida."}
                PandoraStorageErrors.requireSpace(folder,data.size.toLong())
                temp.outputStream().use{it.write(data);it.fd.sync()}
            }else if(ext=="png"&&sourceExt=="ipv"){
                val preview=PandoraIpvPreview.savedPreview(source)?:error("Composição IPV não reconhecida.")
                PandoraStorageErrors.requireSpace(folder,preview.size.toLong())
                temp.outputStream().use{out->PandoraIpvPreview.copySavedPreview(source,out);out.fd.sync()}
            }else{
                val bitmap=decodeImage(source,maxPixels,rpg)
                var image=bitmap
                try{
                    // Allow enough storage for an uncompressed raster plus a small margin.
                    PandoraStorageErrors.requireSpace(folder,bitmap.width.toLong()*bitmap.height*4+65536)
                    if(ext=="jpg"&&bitmap.hasAlpha()){
                        image=Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
                        Canvas(image).apply{drawColor(Color.WHITE);drawBitmap(bitmap,0f,0f,null)}
                    }
                    writeBitmap(image,temp,ext,quality)
                }finally{if(image!==bitmap)image.recycle();bitmap.recycle()}
            }
            PandoraOperation.check()
            require(temp.length()>0L&&source.length()==length&&source.lastModified()==modified){"Origem mudou ou conversão vazia."}
            require(!target.exists()){"Já existe um arquivo com esse nome."}
            Files.move(temp.toPath(),target.toPath())
            return target
        }finally{temp.delete()}
    }
    /** Read full original pixels or fail explicitly; SVG is intentionally rasterized
     * within the vector renderer's safe dimensions. Android applies EXIF orientation. */
    private fun decodeImage(source:File,maxPixels:Long,rpg:(File)->ByteArray):Bitmap{
        fun check(w:Int,h:Int,limit:Long=maxPixels){
            require(w>0&&h>0&&w.toLong()*h<=limit){"Imagem inválida ou acima do limite de "+(limit/1_000_000)+" MP neste aparelho."}
        }
        val ext=source.extension.lowercase()
        if(ext in setOf("psd","psb")){
            val size=PandoraPsdPreview.size(source)
            check(size.width,size.height,minOf(maxPixels,6_000_000L))
            return PandoraPsdPreview.region(source,Rect(0,0,size.width,size.height),1)
        }
        if(ext in setOf("svg","svgz")){
            val drawable=PandoraSvgDrawable.open(source,maxPixels.toDouble())
            val w=drawable.intrinsicWidth;val h=drawable.intrinsicHeight
            check(w,h)
            val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            try{drawable.setBounds(0,0,w,h);drawable.draw(Canvas(bitmap));return bitmap}
            catch(e:Throwable){bitmap.recycle();throw e}
        }
        val data=when(ext){
            "rpgmvp","png_"->ImageDecoder.createSource(ByteBuffer.wrap(rpg(source)))
            "ipv"->ImageDecoder.createSource(ByteBuffer.wrap(PandoraIpvPreview.read(source)))
            else->ImageDecoder.createSource(source)
        }
        return ImageDecoder.decodeBitmap(data){decoder,info,_->
            check(info.size.width,info.size.height)
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
    private fun convertPdf(source:File,folder:File,ext:String,maxPixels:Long,modified:Long,length:Long,quality:Int):File{
        val target=available(folder,PandoraConflictNames.fit(source.nameWithoutExtension,"_paginas_"+ext),true)
        val stage=Files.createTempDirectory(folder.toPath(),".pandora-convert-pdf-").toFile()
        try{
            val fd=ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
            renderer.use{pdf->
                require(pdf.pageCount in 1..500){"PDF vazio ou acima do limite de 500 páginas por arquivo."}
                val digits=maxOf(3,pdf.pageCount.toString().length)
                for(i in 0 until pdf.pageCount){
                    PandoraOperation.check()
                    PandoraOperation.current.get()?.phase="Página "+(i+1)+" / "+pdf.pageCount
                    pdf.openPage(i).use{page->
                        val (w,h)=pdfSize(page.width,page.height,minOf(maxPixels,4_000_000L))
                        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
                        try{
                            bitmap.eraseColor(Color.WHITE)
                            val matrix=Matrix().apply{setScale(w.toFloat()/page.width,h.toFloat()/page.height)}
                            page.render(bitmap,null,matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            writeBitmap(bitmap,File(stage,"pagina_"+(i+1).toString().padStart(digits,'0')+"."+ext),ext,quality)
                        }finally{bitmap.recycle()}
                    }
                }
            }
            PandoraOperation.check()
            require(source.length()==length&&source.lastModified()==modified){"PDF original mudou durante a conversão."}
            Files.move(stage.toPath(),target.toPath())
            return target
        }finally{if(stage.exists())runCatching{PandoraTrashPaths.remove(stage)}}
    }
}
