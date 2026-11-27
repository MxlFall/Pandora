package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import java.io.File
import java.util.UUID
import java.nio.file.Files

internal object PandoraModuleConversion {
    val conversions=mapOf("rpgmvp-png" to setOf("rpgmvp"),"mz-png" to setOf("png_"),
        "jpg-png" to setOf("jpg","jpeg"),"png-jpg" to setOf("png"),"webp-png" to setOf("webp"))
    fun convert(source:File,folder:File,kind:String,rpg:(File)->ByteArray):File{
        require(source.isFile&&source.canRead()&&source.extension.lowercase() in (conversions[kind]?:emptySet())){"Formato de origem incompatível."}
        require(folder.isDirectory&&folder.canWrite()){"Pasta de conversão indisponível."}
        val ext=if(kind=="png-jpg")"jpg"else "png"
        var target=File(folder,source.nameWithoutExtension+"."+ext)
        var i=1
        while(target.exists()){require(i<=10000){"Nomes duplicados demais."};target=File(folder,source.nameWithoutExtension+" ("+(i++)+")."+ext)}
        val temp=File(folder,".pandora-convert-"+UUID.randomUUID()+".part")
        try{
            PandoraOperation.item(source.name,source.length())
            if(kind in setOf("rpgmvp-png","mz-png"))temp.writeBytes(rpg(source))
            else{
                val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                BitmapFactory.decodeFile(source.absolutePath,bounds)
                require(bounds.outWidth>0&&bounds.outHeight>0&&bounds.outWidth.toLong()*bounds.outHeight<=12_000_000L){"Imagem inválida ou acima do limite de 12 MP."}
                val bitmap=BitmapFactory.decodeFile(source.absolutePath,BitmapFactory.Options().apply{inPreferredConfig=Bitmap.Config.ARGB_8888})?:error("Imagem não decodificada.")
                var image=bitmap
                try{
                    if(ext=="jpg"){
                        image=Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
                        Canvas(image).apply{drawColor(Color.WHITE);drawBitmap(bitmap,0f,0f,null)}
                    }
                    temp.outputStream().use{require(image.compress(if(ext=="jpg")Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,95,it)){"Falha na conversão."}}
                }finally{if(image!==bitmap)image.recycle();bitmap.recycle()}
            }
            PandoraOperation.check()
            require(temp.length()>0L){"Conversão vazia."}
            Files.move(temp.toPath(),target.toPath())
            return target
        }finally{temp.delete()}
    }
}
