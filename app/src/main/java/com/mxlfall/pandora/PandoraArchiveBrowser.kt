package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

/** Read-only ZIP browser: central directory metadata, bounded pages and previews. */
internal object PandoraArchiveBrowser {
    private const val MAX_ENTRIES = 25000
    private const val PAGE_SIZE = 100
    private const val TEXT_LIMIT = 128 * 1024
    private const val IMAGE_LIMIT = 8 * 1024 * 1024
    data class Item(val name: String, val path: String, val folder: Boolean, val size: Long, val modified: Long = 0)
    data class Page(val items: List<Item>, val total: Int)
    private data class Index(val folders: Map<String, List<Item>>,val nodes:Int,val chars:Long)
    private val cached=LinkedHashMap<String,Index>(4,.75f,true)

    private fun checkArchive(file: File) {
        require(file.isFile && file.canRead() && file.extension.equals("zip", true)) {
            "Selecione um ZIP acessível."
        }
    }

    @Synchronized
    fun invalidate(file:File?=null) { if(file==null)cached.clear() else cached.keys.removeAll{it.startsWith(file.canonicalPath+":")} }

    @Synchronized
    private fun index(file:File):Index {
        checkArchive(file)
        val key = file.canonicalPath + ":" + PandoraArchiveEncoding.revision(file)
        val index = cached[key] ?: run {
            val folders = linkedMapOf<String, MutableMap<String, Item>>()
            folders[""] = linkedMapOf()
            var nodes = 0
            var pathChars = 0L
            ZipFile(file, PandoraArchiveEncoding.charset(file)).use { zip ->
                require(zip.size() <= MAX_ENTRIES) { "ZIP contém itens demais." }
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
                    val entry = entries.nextElement()
                    val parts = PandoraZipOperations.safeEntryParts(entry.name)
                    var parent = ""
                    parts.forEachIndexed { i, name ->
                        val path = if (parent.isEmpty()) name else "$parent/$name"
                        require(path.length <= 4096) { "Caminho interno longo demais." }
                        val isFolder = i < parts.lastIndex || entry.isDirectory
                        val map = folders.getOrPut(parent) { linkedMapOf() }
                        val item = Item(name, path, isFolder, if (isFolder) 0 else entry.size.coerceAtLeast(0), if (i == parts.lastIndex) entry.time.coerceAtLeast(0) else 0)
                        val previous = map[name]
                        require(previous == null || (previous.folder && isFolder)) {
                            "Nomes duplicados ou conflitantes no ZIP."
                        }
                        if (previous == null) {
                            require(++nodes <= MAX_ENTRIES * 2) { "ZIP contém pastas demais." }
                            pathChars += path.length.toLong()
                            require(pathChars <= 8_000_000L) { "Índice do ZIP grande demais." }
                            map[name] = item
                        }
                        if (isFolder) folders.getOrPut(path) { linkedMapOf() }
                        parent = path
                    }
                }
            }
            Index(folders.mapValues { (_, items) ->
                items.values.sortedWith(compareBy<Item> { !it.folder }.thenComparator { a,b -> PandoraDocumentFormats.comparePages(a.name,b.name) })
            },nodes,pathChars).also { value ->
                cached[key]=value
                while(cached.size>4||cached.values.sumOf{it.nodes}>50000||cached.values.sumOf{it.chars}>8_000_000L)cached.remove(cached.keys.first())
            }
        }
        return index
    }
    fun requireFileEntry(file:File,path:String){
        val parts=PandoraZipOperations.safeEntryParts(path)
        val folder=parts.dropLast(1).joinToString("/")
        val name=parts.last()
        val exists=if(PandoraArchiveFormats.special(file))PandoraArchiveFormats.hasFile(file,path)else index(file).folders[folder].orEmpty().any{it.name==name&&!it.folder}
        require(exists){"Arquivo interno não encontrado."}
    }
    fun allItems(file:File):List<Item>{
        if(PandoraArchiveFormats.special(file))return PandoraArchiveFormats.allItems(file)
        return index(file).folders.values.flatten()
    }
    fun children(file: File, folder: String, offset: Int, limit: Int = PAGE_SIZE): Page {
        require(offset in 0..MAX_ENTRIES * 2 && limit in 1..MAX_ENTRIES * 2) { "Página inválida." }
        if(folder.isNotEmpty())PandoraZipOperations.safeEntryParts(folder)
        val items = index(file).folders[folder] ?: error("Pasta interna não encontrada.")
        val start = offset.coerceAtMost(items.size)
        return Page(items.subList(start, minOf(start + limit, items.size)), items.size)
    }

    fun list(file: File, folder: String, offset: Int): JSONObject {
        if(PandoraArchiveFormats.special(file)){
            val response=PandoraArchiveFormats.directory(file,folder,offset)
            val items=response.getJSONArray("items");val entries=JSONArray()
            for(i in 0 until items.length()){
                val item=items.getJSONArray(i);val name=item.getString(0)
                entries.put(JSONObject().put("name",name).put("path",if(folder.isEmpty())name else "$folder/$name")
                    .put("folder",item.getBoolean(1)).put("size",item.getLong(2)))
            }
            return response.put("entries",entries)
        }
        val page = children(file, folder, offset)
        val result = JSONArray()
        page.items.forEach { result.put(JSONObject().put("name", it.name)
            .put("path", it.path).put("folder", it.folder).put("size", it.size)) }
        return JSONObject().put("ok", true).put("entries", result)
            .put("count", page.total).put("offset", offset)
    }

    /** Compact metadata only; the UI renders a bounded number of rows at a time. */
    fun directory(file: File, folder: String, offset: Int): JSONObject {
        if(PandoraArchiveFormats.special(file))return PandoraArchiveFormats.directory(file,folder,offset)
        val page = children(file, folder, offset, 500)
        val rows = JSONArray()
        val folders=index(file).folders
        page.items.forEach { item ->
            val row=JSONArray().put(item.name).put(item.folder).put(item.size).put(item.modified)
            if(item.folder){val children=folders[item.path].orEmpty();val dirs=children.count{it.folder};row.put(dirs).put(children.size-dirs)}
            rows.put(row)
        }
        return JSONObject().put("ok", true).put("items", rows).put("count", page.total).put("offset", offset)
            .put("revision",PandoraArchiveEncoding.revision(file)).put("encoding",PandoraArchiveEncoding.name(file))
    }

    private fun readBounded(file: File, path: String, limit: Int, truncate: Boolean): Pair<ByteArray, Boolean> {
        if(PandoraArchiveFormats.special(file)){
            val bytes=PandoraArchiveFormats.bytes(file,path,limit)
            return bytes to false
        }
        checkArchive(file)
        PandoraZipOperations.safeEntryParts(path)
        return ZipFile(file, PandoraArchiveEncoding.charset(file)).use { zip -> readZipBounded(zip,path,limit,truncate) }
    }
    private fun readZipBounded(zip:ZipFile,path:String,limit:Int,truncate:Boolean):Pair<ByteArray,Boolean>{
            PandoraZipOperations.safeEntryParts(path)
            val entry = zip.getEntry(path) ?: error("Arquivo interno não encontrado.")
            require(!entry.isDirectory) { "Selecione um arquivo." }
            if (!truncate) require(entry.size in 0..limit.toLong()) { "Arquivo grande demais para a prévia." }
            return zip.getInputStream(entry).use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (out.size() <= limit) {
                    val n = input.read(buffer, 0, minOf(buffer.size, limit + 1 - out.size()))
                    if (n < 0) break
                    if (n > 0) out.write(buffer, 0, n)
                }
                val data = out.toByteArray()
                val clipped = data.size > limit
                require(truncate || !clipped) { "Arquivo grande demais para a prévia." }
                (if (clipped) data.copyOf(limit) else data) to clipped
            }
    }

    fun textPreview(file: File, path: String): Pair<String, Boolean> {
        val (data, truncated) = readBounded(file, path, TEXT_LIMIT, true)
        return data.toString(Charsets.UTF_8) to truncated
    }

    fun thumbnail(file: File, path: String): Bitmap? {
        val ext = path.substringAfterLast('.', "").lowercase()
        if (ext !in setOf("jpg","jpeg","png","webp","bmp","gif","heic","heif","avif")) return null
        if(!PandoraArchiveFormats.special(file)){
            checkArchive(file)
            return ZipFile(file,PandoraArchiveEncoding.charset(file)).use{zip->decodeZipThumbnail(zip,path)}
        }
        val (bytes, _) = readBounded(file, path, IMAGE_LIMIT, false)
        return decodeThumbnail(bytes)
    }
    // ZIP permits reopening an individual entry for bounds and sampled decode.
    // Keep the same expansion limit without allocating the entire image twice.
    private fun decodeZipThumbnail(zip:ZipFile,path:String):Bitmap?{
        PandoraZipOperations.safeEntryParts(path)
        val entry=zip.getEntry(path)?:return null
        if(entry.isDirectory||entry.size !in 1L..IMAGE_LIMIT.toLong())return null
        fun stream():java.io.InputStream=object:java.io.FilterInputStream(zip.getInputStream(entry)){
            private var used=0L
            private fun account(n:Long){
                if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
                if(n>0){used+=n;require(used<=entry.size&&used<=IMAGE_LIMIT.toLong()){"Imagem compactada grande demais."}}
            }
            override fun read():Int=super.read().also{if(it>=0)account(1)}
            override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{account(it.toLong())}
            override fun skip(n:Long):Long=super.skip(n).also{account(it)}
            override fun markSupported()=false
        }
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        stream().use{BitmapFactory.decodeStream(it,null,bounds)}
        val sample=thumbnailSample(bounds.outWidth,bounds.outHeight)?:return null
        return stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}
    }
    private fun thumbnailSample(width:Int,height:Int):Int?{
        if(width<=0||height<=0||width.toLong()*height>100_000_000L)return null
        var sample=1
        while(maxOf(width,height)/sample>288)sample*=2
        return sample
    }
    private fun decodeThumbnail(bytes:ByteArray):Bitmap?{
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample=thumbnailSample(bounds.outWidth,bounds.outHeight)?:return null
        return BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})
    }

    fun thumbnails(file:File, paths:JSONArray):JSONObject {
        require(paths.length() in 1..12){"Seleção de miniaturas inválida."}
        val wanted=(0 until paths.length()).map{paths.getString(it)}.distinct()
        val result=linkedMapOf<String,String>()
        fun image(path:String)=path.substringAfterLast('.', "").lowercase() in setOf("jpg","jpeg","png","webp","bmp","gif","heic","heif","avif")
        fun encode(path:String,decode:()->Bitmap?){
            if(!image(path))return
            try{
                decode()?.let{bitmap->
                    try{
                        val out=ByteArrayOutputStream()
                        // WebP lossy avoids large PNG/base64 payloads for photographs.
                        if(bitmap.compress(Bitmap.CompressFormat.WEBP,78,out)&&out.size()<=120_000)
                            result[path]=Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP)
                    }finally{bitmap.recycle()}
                }
            }catch(_:Exception){}catch(_:OutOfMemoryError){}
        }
        if(PandoraArchiveFormats.special(file)){
            PandoraArchiveFormats.thumbnailBatch(file,wanted.filter{image(it)},IMAGE_LIMIT){path,bytes->encode(path){decodeThumbnail(bytes)}}
        }else{
            ZipFile(file,PandoraArchiveEncoding.charset(file)).use{zip->
                for(path in wanted){
                    if(Thread.currentThread().isInterrupted)break
                    if(!image(path))continue
                    try{encode(path){decodeZipThumbnail(zip,path)}}
                    catch(_:Exception){}catch(_:OutOfMemoryError){}
                }
            }
        }
        val rows=JSONArray()
        for(path in wanted)rows.put(JSONArray().put(path).put(result[path].orEmpty()))
        return JSONObject().put("ok",true).put("items",rows)
    }

    fun preview(file: File, path: String): JSONObject {
        val ext = path.substringAfterLast('.', "").lowercase()
        val result = JSONObject().put("ok", true)
        if (ext in setOf("txt", "log", "md", "csv", "json", "xml", "ini", "kt", "js", "css", "html", "py", "rpy", "yaml", "yml")) {
            val (text, truncated) = textPreview(file, path)
            return result.put("kind", "text").put("text", text).put("truncated", truncated)
        }
        require(ext in setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")) {
            "Prévia interna ainda indisponível para este formato."
        }
        val (bytes, _) = readBounded(file, path, IMAGE_LIMIT, false)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
            bounds.outWidth.toLong() * bounds.outHeight <= 100_000_000L) { "Imagem inválida ou grande demais." }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Não foi possível decodificar a imagem.")
        try {
            val output = ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Não foi possível gerar a prévia." }
            return result.put("kind", "image").put("data", Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP))
        } finally { bitmap.recycle() }
    }
}
