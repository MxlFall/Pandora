package com.mxlfall.pandora
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject

/** Extract only the main APK into app cache, never install or unpack XAPK paths. */
internal object PandoraXapkPreview {
    private const val MAX_APK = 128L*1024*1024
    private const val MAX_MANIFEST = 64*1024
    internal fun chooseApk(names:List<String>,packageName:String?):String? {
        val apks=names.filter{it.endsWith(".apk",true)}
        if(apks.size==1)return apks.single()
        val base=apks.filter{it.substringAfterLast('/').equals("base.apk",true)}
        if(base.size==1)return base.single()
        if(base.size>1)return null
        if(!packageName.isNullOrBlank()){
            val exact=apks.filter{it.substringAfterLast('/').equals(packageName+".apk",true)}
            if(exact.size==1)return exact.single()
        }
        return null
    }
    fun icon(file:File,cache:File,loadApkIcon:(File)->ByteArray?):ByteArray? {
        return ZipFile(file).use{zip->
            if(zip.size()>2048)return null
            val entries=zip.entries().asSequence().filterNot{it.isDirectory}.toList()
            val pkg=entries.filter{it.name.equals("manifest.json",true)}.singleOrNull()?.takeIf{it.size in 1L..MAX_MANIFEST.toLong()}?.let{entry->
                runCatching{
                    val raw=zip.getInputStream(entry).use{input->
                        val buffer=ByteArray(MAX_MANIFEST+1)
                        var n=0
                        while(n<buffer.size){val k=input.read(buffer,n,buffer.size-n);if(k<0)break;n+=k}
                        require(n<=MAX_MANIFEST)
                        String(buffer,0,n,Charsets.UTF_8)
                    }
                    JSONObject(raw).optString("package_name").takeIf{it.matches(Regex("[A-Za-z0-9_.]{1,200}"))}
                }.getOrNull()
            }
            val name=chooseApk(entries.map{it.name},pkg)?:return null
            val entry=entries.filter{it.name==name}.singleOrNull()?:return null
            if(entry.size !in 1L..MAX_APK||cache.usableSpace<entry.size+128L*1024*1024)return null
            val temp=File.createTempFile("pandora-xapk-preview-",".apk",cache)
            try{
                var total=0L
                zip.getInputStream(entry).use{input->temp.outputStream().use{output->
                    val buffer=ByteArray(64*1024)
                    while(true){
                        if(Thread.currentThread().isInterrupted)throw InterruptedException()
                        val n=input.read(buffer);if(n<0)break
                        total+=n
                        require(total<=MAX_APK&&total<=entry.size){"APK interno excede o limite."}
                        output.write(buffer,0,n)
                    }
                }}
                if(total!=entry.size)return null
                loadApkIcon(temp)
            }finally{temp.delete()}
        }
    }
}
