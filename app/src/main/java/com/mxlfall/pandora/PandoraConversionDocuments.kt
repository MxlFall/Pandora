package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

internal object PandoraConversionDocuments {
    val kinds=setOf("images-pdf","images-cbz","pdf-cbz","comic-pdf")
    private val imageExtensions=setOf("jpg","jpeg","png","webp","bmp","gif")
    private const val MAX_IMAGE_BYTES=32L*1024*1024
    private const val MAX_DOCUMENT_BYTES=2L*1024*1024*1024
    private const val MAX_TOTAL=6L*1024*1024*1024
    private const val MAX_PDF_PAGES=500
    private const val MAX_COMIC_PAGES=5000
    private data class Stamp(val size:Long,val modified:Long)

    private fun sources(sources:List<File>,extensions:Set<String>,maxEach:Long,maxTotal:Long):List<Stamp>{
        require(sources.isNotEmpty()&&sources.size<=100){"Selecione de 1 a 100 arquivos."}
        val result=sources.map{source->
            require(source.isFile&&source.canRead()&&!Files.isSymbolicLink(source.toPath())&&source.extension.lowercase() in extensions){"Formato de origem incompatível: "+source.name}
            val size=source.length();require(size in 1..maxEach){"Arquivo grande demais: "+source.name}
            Stamp(size,source.lastModified())
        }
        var total=0L
        for(stamp in result){total=Math.addExact(total,stamp.size);require(total<=maxTotal){"Seleção ultrapassa o limite de conversão."}}
        return result
    }
    private fun unchanged(source:File,stamp:Stamp){
        require(source.isFile&&source.length()==stamp.size&&source.lastModified()==stamp.modified){"A origem mudou durante a conversão: "+source.name}
    }
    private fun available(folder:File,name:String):File{
        var target=File(folder,PandoraPathPolicy.validateSegment(name))
        for(i in 1..10000){
            if(!target.exists())return target
            target=File(folder,PandoraConflictNames.candidate(name,false,i))
        }
        error("Nomes duplicados demais.")
    }
    private fun target(folder:File,sources:List<File>,extension:String):File{
        val stem=if(sources.size==1)sources[0].nameWithoutExtension else sources[0].nameWithoutExtension+"_document"
        return available(folder,PandoraConflictNames.fit(stem,extension))
    }
    private fun temporary(folder:File,extension:String)=File(folder,".pandora-document-"+UUID.randomUUID()+extension)
    private fun pageSize(width:Int,height:Int,maxPixels:Long):Pair<Int,Int>{
        require(width>0&&height>0&&maxPixels>0){"Dimensões de página inválidas."}
        val scale=minOf(1.0,4096.0/maxOf(width,height),sqrt(maxPixels/(width.toDouble()*height)))
        return maxOf(1,(width*scale).toInt()) to maxOf(1,(height*scale).toInt())
    }
    private fun decodeImage(file:File,maxPixels:Long):Bitmap{
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeFile(file.absolutePath,bounds)
        require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem inválida: "+file.name}
        var sample=1
        while(bounds.outWidth.toLong()*bounds.outHeight/(sample.toLong()*sample)>maxPixels||max(bounds.outWidth,bounds.outHeight)/sample>4096)sample*=2
        val bitmap=BitmapFactory.decodeFile(file.absolutePath,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Imagem não decodificada: "+file.name)
        require(bitmap.width>0&&bitmap.height>0){"Imagem vazia: "+file.name}
        require(bitmap.width.toLong()*bitmap.height<=maxPixels){"Imagem acima do orçamento de memória."}
        return bitmap
    }
    private fun addPage(document:PdfDocument,bitmap:Bitmap,number:Int,maxPixels:Long){
        val (width,height)=pageSize(bitmap.width,bitmap.height,maxPixels)
        val info=PdfDocument.PageInfo.Builder(width,height,number).setContentRect(Rect(0,0,width,height)).create()
        val page=document.startPage(info)
        try{
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawBitmap(bitmap,null,Rect(0,0,width,height),null)
        }finally{document.finishPage(page)}
    }
    private fun writePdf(document:PdfDocument,file:File){
        FileOutputStream(file).use{out->document.writeTo(out);out.fd.sync()}
    }
    private fun createPdf(block:(PdfDocument)->Unit){
        val document=PdfDocument()
        try{block(document)}finally{document.close()}
    }
    private fun validatePdf(file:File,pages:Int){
        require(file.length()>0){"PDF de saída vazio."}
        val fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
        renderer.use{require(it.pageCount==pages){"A quantidade de páginas da saída não confere."}}
    }
    private fun copy(input:InputStream,out:java.io.OutputStream,expected:Long){
        val buffer=ByteArray(65536);var total=0L
        while(true){
            PandoraOperation.check()
            val count=input.read(buffer);if(count<0)break
            total+=count;require(total<=expected){"Conteúdo da entrada mudou."}
            out.write(buffer,0,count);PandoraOperation.advance(count)
        }
        require(total==expected){"Tamanho da entrada incorreto."}
    }
    private fun imagesPdf(inputs:List<File>,folder:File,maxPixels:Long):File{
        require(inputs.size<=100){"Selecione até 100 imagens."}
        val stamps=sources(inputs,imageExtensions,MAX_IMAGE_BYTES,MAX_TOTAL)
        val target=target(folder,inputs,".pdf")
        val temp=temporary(folder,".pdf")
        try{
            createPdf{document->
                inputs.forEachIndexed{index,source->
                    PandoraOperation.check();PandoraOperation.item(source.name,source.length())
                    val bitmap=decodeImage(source,maxPixels)
                    try{addPage(document,bitmap,index+1,maxPixels)}finally{bitmap.recycle()}
                    unchanged(source,stamps[index])
                }
                writePdf(document,temp)
            }
            validatePdf(temp,inputs.size)
            PandoraOperation.check();require(!target.exists()){"Já existe um PDF com esse nome."}
            Files.move(temp.toPath(),target.toPath());return target
        }finally{temp.delete()}
    }
    private fun imagesCbz(inputs:List<File>,folder:File,maxPixels:Long):File{
        require(inputs.size<=100){"Selecione até 100 imagens."}
        val stamps=sources(inputs,imageExtensions,MAX_IMAGE_BYTES,MAX_TOTAL)
        val target=target(folder,inputs,".cbz")
        val temp=temporary(folder,".cbz")
        try{
            ZipOutputStream(FileOutputStream(temp).buffered(),Charsets.UTF_8).use{out->
                out.setLevel(6)
                inputs.forEachIndexed{index,source->
                    PandoraOperation.check();PandoraOperation.item(source.name,source.length())
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    BitmapFactory.decodeFile(source.absolutePath,bounds)
                    require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem inválida: "+source.name}
                    val extension=source.extension.lowercase()
                    val gif=extension=="gif"
                    val entry=ZipEntry("pagina_"+(index+1).toString().padStart(3,'0')+"."+(if(gif)"png" else extension)).apply{time=source.lastModified()}
                    out.putNextEntry(entry)
                    if(gif){
                        val bitmap=decodeImage(source,maxPixels)
                        try{require(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)){"Falha ao converter GIF."}}finally{bitmap.recycle()}
                    }else source.inputStream().buffered().use{copy(it,out,stamps[index].size)}
                    out.closeEntry();unchanged(source,stamps[index])
                }
            }
            require(PandoraArchiveFormats.verify(temp).files==inputs.size){"CBZ de saída inválido."}
            PandoraOperation.check();require(!target.exists()){"Já existe um CBZ com esse nome."}
            Files.move(temp.toPath(),target.toPath());return target
        }finally{temp.delete()}
    }
    private fun pdfCbz(input:File,folder:File,maxPixels:Long):File{
        val stamps=sources(listOf(input),setOf("pdf"),MAX_DOCUMENT_BYTES,MAX_DOCUMENT_BYTES)
        val target=target(folder,listOf(input),".cbz")
        val temp=temporary(folder,".cbz")
        try{
            val fd=ParcelFileDescriptor.open(input,ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
            try{
                val pageCount=renderer.pageCount
                require(pageCount in 1..MAX_PDF_PAGES){"PDF vazio ou acima de 500 páginas."}
                ZipOutputStream(FileOutputStream(temp).buffered(),Charsets.UTF_8).use{out->
                    out.setLevel(6)
                    val digits=maxOf(3,pageCount.toString().length)
                    for(index in 0 until pageCount){
                        PandoraOperation.check();PandoraOperation.current.get()?.phase="Página "+(index+1)+" / "+pageCount
                        renderer.openPage(index).use{page->
                            val (width,height)=PandoraModuleConversion.pdfSize(page.width,page.height,minOf(maxPixels,4_000_000L))
                            val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                            try{
                                bitmap.eraseColor(Color.WHITE)
                                val matrix=Matrix().apply{setScale(width.toFloat()/page.width,height.toFloat()/page.height)}
                                page.render(bitmap,null,matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val entry=ZipEntry("pagina_"+(index+1).toString().padStart(digits,'0')+".png")
                                out.putNextEntry(entry)
                                try{require(bitmap.compress(Bitmap.CompressFormat.PNG,100,out)){"Falha ao compactar a página."}}finally{out.closeEntry()}
                            }finally{bitmap.recycle()}
                        }
                    }
                }
                require(PandoraArchiveFormats.verify(temp).files==pageCount){"CBZ de saída inválido."}
            }finally{renderer.close()}
            unchanged(input,stamps[0]);PandoraOperation.check();require(!target.exists()){"Já existe um CBZ com esse nome."}
            Files.move(temp.toPath(),target.toPath());return target
        }finally{temp.delete()}
    }
    private fun comicPages(source:File):List<String>{
        val pages=mutableListOf<String>()
        if(source.extension.equals("cbz",true)){
            ZipFile(source,PandoraArchiveEncoding.charset(source)).use{zip->
                val entries=zip.entries();var examined=0
                while(entries.hasMoreElements()){
                    PandoraOperation.check();require(++examined<=25000){"Quadrinho com entradas demais."}
                    val entry=entries.nextElement()
                    if(!entry.isDirectory&&PandoraDocumentFormats.comicPage(entry.name)){
                        PandoraZipOperations.safeEntryParts(entry.name)
                        require(entry.size in 1..MAX_IMAGE_BYTES){"Página compactada grande demais."}
                        pages.add(entry.name)
                    }
                }
            }
        }else{
            require(source.extension.equals("cbr",true)){"Formato de quadrinho incompatível."}
            pages.addAll(PandoraArchiveFormats.allItems(source).filter{!it.folder&&PandoraDocumentFormats.comicPage(it.path)}.map{it.path})
        }
        require(pages.size in 1..MAX_COMIC_PAGES){"Sem páginas compatíveis ou mais de 5000 páginas."}
        return pages.sortedWith(PandoraDocumentFormats.pageOrder)
    }
    private fun readComicPage(source:File,path:String,destination:File){
        if(source.extension.equals("cbz",true)){
            ZipFile(source,PandoraArchiveEncoding.charset(source)).use{zip->
                val entry=zip.getEntry(path)?:error("Página não encontrada.")
                require(!entry.isDirectory&&entry.size in 1..MAX_IMAGE_BYTES){"Página inválida ou grande demais."}
                destination.outputStream().buffered().use{out->zip.getInputStream(entry).use{input->copy(input,out,entry.size)}}
            }
        }else destination.outputStream().buffered().use{PandoraArchiveFormats.read(source,path,it,MAX_IMAGE_BYTES)}
    }
    private fun comicPdf(input:File,folder:File,maxPixels:Long):File{
        val stamps=sources(listOf(input),setOf("cbz","cbr"),MAX_DOCUMENT_BYTES,MAX_DOCUMENT_BYTES)
        val pages=comicPages(input)
        val target=target(folder,listOf(input),".pdf")
        val temp=temporary(folder,".pdf")
        try{
            createPdf{document->
                pages.forEachIndexed{index,path->
                    PandoraOperation.check();PandoraOperation.current.get()?.phase="Página "+(index+1)+" / "+pages.size
                    val pageFile=File.createTempFile(".pandora-comic-",".page",folder)
                    try{
                        readComicPage(input,path,pageFile)
                        val bitmap=decodeImage(pageFile,maxPixels)
                        try{addPage(document,bitmap,index+1,maxPixels)}finally{bitmap.recycle()}
                    }finally{pageFile.delete()}
                }
                writePdf(document,temp)
            }
            validatePdf(temp,pages.size)
            unchanged(input,stamps[0]);PandoraOperation.check();require(!target.exists()){"Já existe um PDF com esse nome."}
            Files.move(temp.toPath(),target.toPath());return target
        }finally{temp.delete()}
    }
    fun convert(inputs:List<File>,folder:File,kind:String,maxPixels:Long):File{
        require(folder.isDirectory&&folder.canWrite()){"Pasta de conversão indisponível."}
        require(maxPixels>0){"Orçamento de imagem inválido."}
        return when(kind){
            "images-pdf"->imagesPdf(inputs,folder,maxPixels)
            "images-cbz"->imagesCbz(inputs,folder,maxPixels)
            "pdf-cbz"->{require(inputs.size==1){"Converta um PDF por vez."};pdfCbz(inputs[0],folder,maxPixels)}
            "comic-pdf"->{require(inputs.size==1){"Converta um quadrinho por vez."};comicPdf(inputs[0],folder,maxPixels)}
            else->error("Conversão indisponível.")
        }
    }
}
