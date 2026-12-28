package com.mxlfall.pandora

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.util.Locale
import java.util.UUID

/** The provider's name/MIME are hints, not permission to open arbitrary paths.
 * Only formats with an existing internal engine are accepted. */
internal object PandoraExternalFormats {
    enum class Route { MEDIA, DOCUMENT, ARCHIVE }
    data class Target(val name:String,val route:Route)
    private val images="jpg jpeg jpe png webp gif bmp heic heif avif apng svg svgz psd psb rpgmvp png_ ipv".split(' ').toSet()
    private val videos="mp4 mkv mov webm avi 3gp m4v ogv ts m2ts mts mpeg mpg".split(' ').toSet()
    private val archives="zip rar 7z tar gz tgz bz2 tbz2 xz txz lzma tlz jar war apk xapk apks rpa iso cso pbp".split(' ').toSet()
    private val mimeExtensions=mapOf(
        "image/jpeg" to "jpg","image/png" to "png","image/webp" to "webp","image/gif" to "gif",
        "image/bmp" to "bmp","image/heic" to "heic","image/heif" to "heif","image/avif" to "avif",
        "image/apng" to "apng","image/svg+xml" to "svg","image/vnd.adobe.photoshop" to "psd",
        "video/mp4" to "mp4","video/x-matroska" to "mkv","video/quicktime" to "mov","video/webm" to "webm",
        "video/x-msvideo" to "avi","video/3gpp" to "3gp","video/mpeg" to "mpeg","video/mp2t" to "ts",
        "audio/mpeg" to "mp3","audio/mp4" to "m4a","audio/x-m4a" to "m4a","audio/aac" to "aac",
        "audio/wav" to "wav","audio/x-wav" to "wav","audio/flac" to "flac","audio/x-flac" to "flac",
        "audio/ogg" to "ogg","application/ogg" to "ogg","audio/opus" to "opus","audio/amr" to "amr","audio/aiff" to "aiff",
        "application/pdf" to "pdf","application/epub+zip" to "epub",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
        "application/x-fictionbook+xml" to "fb2",
        "application/vnd.comicbook+zip" to "cbz","application/x-cbz" to "cbz",
        "application/vnd.comicbook-rar" to "cbr","application/x-cbr" to "cbr",
        "application/x-cb7" to "cb7","application/x-cbt" to "cbt",
        "application/x-iso9660-image" to "iso","application/x-cso" to "cso","application/x-psp-pbp" to "pbp","application/x-renpy-archive" to "rpa",
        "application/x-lzma" to "lzma","application/java-archive" to "jar","application/zip" to "zip","application/x-zip-compressed" to "zip",
        "application/vnd.rar" to "rar","application/x-rar-compressed" to "rar","application/x-rar" to "rar",
        "application/x-7z-compressed" to "7z","application/x-tar" to "tar",
        "application/gzip" to "gz","application/x-gzip" to "gz","application/x-bzip2" to "bz2","application/x-xz" to "xz",
        "application/vnd.android.package-archive" to "apk","application/x-xapk" to "xapk","application/x-apks" to "apks",
        "text/plain" to "txt","text/csv" to "csv","application/json" to "json"
    )
    private fun route(extension:String):Route?=when{
        extension in images||extension in videos->Route.MEDIA
        extension in archives->Route.ARCHIVE
        PandoraDocumentFormats.kind("file."+extension)!=null->Route.DOCUMENT
        else->null
    }
    fun target(displayName:String?,mime:String?):Target?{
        val safe=(displayName.orEmpty().take(1024).map{c->if(c=='/'||c=='\\'||c==':'||c.code<32||c.code==127)'_'else c}.joinToString("")).trim()
        val ext=if(safe.endsWith(".fb2.zip",ignoreCase=true))"fb2.zip" else safe.substringAfterLast('.',"").lowercase(Locale.ROOT)
        val byName=route(ext)
        val selected=if(byName!=null)ext else mimeExtensions[mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)]?:return null
        val stem=(if(byName!=null)safe.dropLast(ext.length+1)else safe).trim(' ','.').take(72).trim(' ','.').ifEmpty{"Arquivo"}
        return Target("$stem.$selected",route(selected)?:return null)
    }
}

/** Temporary read-only copies of granted content. No whole-file buffers or
 * caller-provided filesystem paths. Active leases are never evicted. */
internal object PandoraExternalCache {
    const val MAX_FILE=512L*1024*1024
    private const val MAX_TOTAL=1024L*1024*1024
    private const val RESERVE=32L*1024*1024
    private val active=linkedMapOf<String,Long>()
    private val id=Regex("[a-f0-9-]{36}")
    @Synchronized private fun allocate(cache:File,capacity:Long,knownSize:Long?):File{
        val root=File(cache,"external-view")
        require(root.isDirectory||root.mkdirs()){"Cache indisponível."}
        // Leftovers can exist after a process death. Only our UUID directories
        // may be cleaned; active files remain reserved until the viewer closes.
        root.listFiles()?.filter{it.isDirectory&&id.matches(it.name)&&it.canonicalPath !in active}?.forEach{it.deleteRecursively()}
        val used=active.values.sum()
        require(used+capacity<=MAX_TOTAL){"Cache de arquivos externos cheio. Feche outro visualizador e tente novamente."}
        require(root.usableSpace>=(knownSize?:0L)+RESERVE){"Espaço insuficiente para abrir este arquivo."}
        val folder=File(root,UUID.randomUUID().toString())
        require(folder.mkdir()){"Não foi possível criar o cache."}
        active[folder.canonicalPath]=capacity
        return folder
    }
    @Synchronized private fun releaseFolder(folder:File){
        if(active.remove(folder.canonicalPath)!=null)folder.deleteRecursively()
    }
    fun release(file:File){file.parentFile?.let(::releaseFolder)}
    fun copy(cache:File,target:PandoraExternalFormats.Target,size:Long?,cancelled:()->Boolean,
             progress:(Long,Long?)->Unit,open:()->InputStream):File{
        require(size==null||size in 0..MAX_FILE){"Arquivo externo acima do limite de 512 MiB. Abra pelo gerenciador de arquivos."}
        require(PandoraPathPolicy.validateSegment(target.name)==target.name&&
            PandoraExternalFormats.target(target.name,null)==target){"Nome de arquivo externo inválido."}
        fun check(){if(cancelled()||Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Abertura cancelada.")}
        check()
        val capacity=size?:MAX_FILE
        val folder=allocate(cache,capacity,size)
        val partial=File(folder,".receiving")
        val output=File(folder,target.name)
        var published=false
        try{
            var total=0L
            open().use{input->
                FileOutputStream(partial).use{out->
                    val buffer=ByteArray(128*1024)
                    while(true){
                        check()
                        val n=input.read(buffer)
                        if(n<0)break
                        if(n==0)continue
                        total+=n
                        require(total<=capacity){"O conteúdo excedeu o tamanho informado ou o limite de 512 MiB."}
                        if(size==null&&total%(8L*1024*1024)<n)require(folder.usableSpace>=RESERVE){"Espaço insuficiente para abrir este arquivo."}
                        out.write(buffer,0,n);progress(total,size)
                    }
                    check();out.fd.sync()
                }
            }
            require(size==null||total==size){"O provedor enviou um arquivo incompleto."}
            check()
            Files.move(partial.toPath(),output.toPath())
            published=true;return output
        }finally{if(!published)releaseFolder(folder)}
    }
}

internal object PandoraExternalArchiveLaunch {
    const val EXTRA="pandora.external.archive"
    private val pending=linkedMapOf<String,File>()
    @Synchronized fun put(file:File):String{
        require(pending.size<8){"Muitas aberturas pendentes."}
        return UUID.randomUUID().toString().also{pending[it]=file}
    }
    @Synchronized fun take(token:String):File?=pending.remove(token)
}
