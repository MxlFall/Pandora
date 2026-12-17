package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InterruptedIOException
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.json.JSONObject

/** Read the XAPK's declared icon without extracting the bundle. If absent or
 * unusable, extract only an unambiguous base APK into private cache temporarily.
 * Neither route installs, launches, or modifies the signed package. */
internal object PandoraXapkPreview {
    private const val MAX_APK = 128L*1024*1024
    private const val MAX_MANIFEST = 64*1024
    private const val MAX_ICON = 2*1024*1024
    private const val MAX_ICON_SIDE = 1024

    internal fun safeName(name:String):Boolean = name.isNotEmpty() && name.length<=4096 &&
        !name.startsWith("/") && !name.contains('\\') && !name.contains(':') &&
        name.none { it.code<32 || it.code==127 } &&
        name.split('/').all { it.isNotEmpty() && it!="." && it!=".." }

    private fun splitApk(name:String):Boolean {
        val base=name.substringAfterLast('/').lowercase()
        return base.startsWith("config.") || base.startsWith("split_") || base.startsWith("split.")
    }
    internal fun chooseApk(names:List<String>,packageName:String?):String? {
        val apks=names.filter{it.endsWith(".apk",true)}
        if(apks.any{!safeName(it)}||apks.distinct().size!=apks.size)return null
        val base=apks.filter{it.substringAfterLast('/').equals("base.apk",true)}
        if(base.size==1)return base.single()
        if(base.size>1)return null
        if(!packageName.isNullOrBlank()){
            val exact=apks.filter{it.substringAfterLast('/').equals(packageName+".apk",true)}
            if(exact.size==1)return exact.single()
            if(exact.size>1)return null
        }
        return apks.singleOrNull()?.takeUnless(::splitApk)
    }

    private fun copyVerified(zip:ZipFile,entry:ZipEntry,out:OutputStream,limit:Long){
        require(entry.size in 1L..limit&&entry.crc>=0){"Entrada XAPK inválida ou grande demais."}
        val crc=CRC32()
        var total=0L
        zip.getInputStream(entry).use{input->
            val buffer=ByteArray(65536)
            while(true){
                if(Thread.currentThread().isInterrupted)throw InterruptedIOException()
                val n=input.read(buffer)
                if(n<0)break
                if(n==0)continue
                total+=n
                require(total<=limit&&total<=entry.size){"Entrada XAPK excede o limite."}
                out.write(buffer,0,n)
                crc.update(buffer,0,n)
            }
        }
        require(total==entry.size&&crc.value==entry.crc){"Entrada XAPK corrompida."}
    }

    internal fun readVerified(zip:ZipFile,entry:ZipEntry,limit:Int):ByteArray{
        require(entry.size in 1L..limit.toLong())
        return ByteArrayOutputStream(entry.size.toInt()).use{out->
            copyVerified(zip,entry,out,limit.toLong());out.toByteArray()
        }
    }

    private fun manifest(zip:ZipFile,entries:List<ZipEntry>):JSONObject? {
        val entry=entries.filter{it.name.equals("manifest.json",true)}.singleOrNull()?:return null
        return try { JSONObject(String(readVerified(zip,entry,MAX_MANIFEST),Charsets.UTF_8)) }
        catch(e:InterruptedIOException){throw e}
        catch(_:Exception){null}
    }

    internal fun declaredIconEntry(entries:List<ZipEntry>,name:String?):ZipEntry?{
        if(name.isNullOrEmpty()||!safeName(name)||name.substringAfterLast('.').lowercase() !in setOf("png","jpg","jpeg","webp"))return null
        return entries.filter{!it.isDirectory&&it.name==name}.singleOrNull()
            ?.takeIf{it.size in 1L..MAX_ICON.toLong()&&it.crc>=0}
    }

    private fun decodeIcon(bytes:ByteArray):ByteArray? {
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if(bounds.outWidth !in 1..MAX_ICON_SIDE||bounds.outHeight !in 1..MAX_ICON_SIDE||
            bounds.outMimeType !in setOf("image/png","image/jpeg","image/webp"))return null
        val image=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:return null
        try{
            val factor=minOf(1.0,288.0/maxOf(image.width,image.height))
            val scaled=if(factor<1.0)Bitmap.createScaledBitmap(image,maxOf(1,(image.width*factor).toInt()),maxOf(1,(image.height*factor).toInt()),true)else image
            try{
                return ByteArrayOutputStream().use{out->if(scaled.compress(Bitmap.CompressFormat.PNG,100,out))out.toByteArray()else null}
            }finally{if(scaled!==image)scaled.recycle()}
        }finally{image.recycle()}
    }

    fun icon(file:File,cache:File,loadApkIcon:(File)->ByteArray?):ByteArray? {
        val length=file.length();val modified=file.lastModified()
        return ZipFile(file).use{zip->
            if(zip.size()>2048)return null
            val entries=zip.entries().asSequence().filterNot{it.isDirectory}.toList()
            val data=manifest(zip,entries)
            val pkg=data?.optString("package_name")?.takeIf{it.matches(Regex("[A-Za-z0-9_.]{1,200}"))}
            // A split package may place its resources outside the base APK.
            // Prefer the icon explicitly packaged by its XAPK manifest: this
            // avoids unpacking tens of MiB merely to show a thumbnail.
            val declared=declaredIconEntry(entries,data?.optString("icon"))
            if(declared!=null){
                val png=try{decodeIcon(readVerified(zip,declared,MAX_ICON))}
                    catch(e:InterruptedIOException){throw e}
                    catch(_:Exception){null}
                if(png!=null){
                    require(file.length()==length&&file.lastModified()==modified){"XAPK alterado durante leitura."}
                    return png
                }
            }
            val name=chooseApk(entries.map{it.name},pkg)?:return null
            val entry=entries.filter{it.name==name}.singleOrNull()?:return null
            if(entry.size !in 1L..MAX_APK||cache.usableSpace<entry.size+128L*1024*1024)return null
            val temp=File.createTempFile("pandora-xapk-preview-",".apk",cache)
            try{
                temp.outputStream().use{copyVerified(zip,entry,it,MAX_APK)}
                require(file.length()==length&&file.lastModified()==modified){"XAPK alterado durante leitura."}
                val icon=loadApkIcon(temp)
                require(file.length()==length&&file.lastModified()==modified){"XAPK alterado durante leitura."}
                icon
            }finally{temp.delete()}
        }
    }
}
