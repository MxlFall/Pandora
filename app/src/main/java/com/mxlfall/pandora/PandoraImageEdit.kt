package com.mxlfall.pandora

import android.graphics.*
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.math.*

internal object PandoraImageEdit {
    val supported=setOf("jpg","jpeg","jpe","png","bmp","webp")
    val modes=setOf("resize","rotateRight","rotateLeft","rotate180","mirrorX","mirrorY","square","wide","gray")
    fun fit(w:Int,h:Int,limit:Int):Pair<Int,Int>{
        require(w>0&&h>0&&limit in 128..4096){"Dimensões inválidas."}
        val scale=minOf(1.0,limit.toDouble()/max(w,h))
        return max(1,(w*scale).roundToInt()) to max(1,(h*scale).roundToInt())
    }
    fun cropSize(w:Int,h:Int,ratio:Double):Pair<Int,Int>{
        require(w>0&&h>0&&ratio.isFinite()&&ratio>0)
        return if(w.toDouble()/h>ratio)max(1,(h*ratio).roundToInt().coerceAtMost(w)) to h
            else w to max(1,(w/ratio).roundToInt().coerceAtMost(h))
    }
    fun apply(source:File,folder:File,mode:String,limit:Int,ext:String,quality:Int,maxPixels:Long):File{
        require(mode in modes&&ext in setOf("png","jpg")&&quality in 1..100&&limit in 128..4096){"Edição inválida."}
        require(source.isFile&&source.canRead()&&!Files.isSymbolicLink(source.toPath())&&source.extension.lowercase() in supported){"Formato de origem não suportado."}
        require(folder.isDirectory&&folder.canWrite()){"Pasta de saída indisponível."}
        val length=source.length();val modified=source.lastModified()
        PandoraOperation.item(source.name,length)
        val bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)){decoder,info,_->
            require(!info.isAnimated){"Imagens animadas não são editadas nesta versão."}
            val (w,h)=if(mode=="resize")fit(info.size.width,info.size.height,limit) else info.size.width to info.size.height
            require(w.toLong()*h<=maxPixels){"Imagem acima do limite de memória deste aparelho. Use Redimensionar primeiro."}
            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            if(w!=info.size.width||h!=info.size.height)decoder.setTargetSize(w,h)
        }
        var transformed:Bitmap=bitmap
        var flattened:Bitmap?=null
        val temp=File(folder,".pandora-edit-"+UUID.randomUUID()+".part")
        try{
            PandoraOperation.check()
            if(Thread.currentThread().isInterrupted)throw OperationCancelled()
            transformed=when(mode){
                "rotateRight","rotateLeft","rotate180","mirrorX","mirrorY"->{
                    val matrix=Matrix().apply{when(mode){
                        "rotateRight"->setRotate(90f)
                        "rotateLeft"->setRotate(-90f)
                        "rotate180"->setRotate(180f)
                        "mirrorX"->setScale(-1f,1f)
                        else->setScale(1f,-1f)
                    }}
                    Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,matrix,true)
                }
                "square","wide"->{
                    val (w,h)=cropSize(bitmap.width,bitmap.height,if(mode=="square")1.0 else 16.0/9)
                    Bitmap.createBitmap(bitmap,(bitmap.width-w)/2,(bitmap.height-h)/2,w,h)
                }
                "gray"->Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888).also{out->
                    val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{colorFilter=ColorMatrixColorFilter(ColorMatrix().apply{setSaturation(0f)})}
                    Canvas(out).drawBitmap(bitmap,0f,0f,paint)
                }
                else->bitmap
            }
            val output=if(ext=="jpg"&&transformed.hasAlpha()){
                Bitmap.createBitmap(transformed.width,transformed.height,Bitmap.Config.ARGB_8888).also{
                    flattened=it;Canvas(it).apply{drawColor(Color.WHITE);drawBitmap(transformed,0f,0f,null)}
                }
            }else transformed
            PandoraStorageErrors.requireSpace(folder,output.width.toLong()*output.height*4+65536)
            temp.outputStream().use{out->
                require(output.compress(if(ext=="jpg")Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,quality,out)){"Falha ao codificar imagem."}
                out.fd.sync()
            }
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(temp.absolutePath,bounds)
            require(temp.length()>0&&bounds.outWidth==output.width&&bounds.outHeight==output.height){"Imagem de saída inválida."}
            PandoraOperation.check()
            if(Thread.currentThread().isInterrupted)throw OperationCancelled()
            require(source.length()==length&&source.lastModified()==modified){"Origem alterada durante a edição."}
            val name=PandoraConflictNames.fit(source.nameWithoutExtension,if(mode=="resize")"_redimensionada.$ext" else "_editada.$ext")
            var target=File(folder,PandoraPathPolicy.validateSegment(name))
            for(i in 1..10000){if(!target.exists())break;target=File(folder,PandoraConflictNames.candidate(name,false,i))}
            require(!target.exists()){"Não foi possível escolher nome de saída."}
            Files.move(temp.toPath(),target.toPath())
            return target
        }finally{
            temp.delete();flattened?.recycle();if(transformed!==bitmap)transformed.recycle();bitmap.recycle()
        }
    }
}
