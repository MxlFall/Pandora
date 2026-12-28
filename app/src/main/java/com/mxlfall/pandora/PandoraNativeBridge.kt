package com.mxlfall.pandora

import android.content.Intent
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FilterInputStream
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Backend of the offline Pandora interface. Only root-relative paths are accepted.
 * It is deliberately NEVER available to arbitrary external web pages.
 */
internal class PandoraNativeBridge(private val activity: ComponentActivityWithWeb) {
    companion object {
        const val ORIGIN = "https://appassets.androidplatform.net"
    }

    private val mediaFiles = ConcurrentHashMap<String, File>()
    private val appIconPackages=ConcurrentHashMap<String,String>()
    private val appIcons=object:android.util.LruCache<String,ByteArray>(4*1024*1024){override fun sizeOf(key:String,value:ByteArray)=value.size}
    private val rpgSessionKeys = ConcurrentHashMap<String, String>()
    private fun rpgKeyScope(file: File): String {
        var parent = file.parentFile
        while (parent != null) {
            if (parent.name.equals("img", ignoreCase = true) && parent.parentFile != null)
                return parent.parentFile.canonicalPath
            parent = parent.parentFile
        }
        return file.parentFile?.canonicalPath ?: file.canonicalPath
    }
    private fun thumbnailKey(file: File, modified: Long, size: Long): String =
        pandoraThumbnailKey(file, modified, size)
    private fun registerThumbnail(file: File): String {
        val info=PandoraDirectoryInfo.read(file)
        return registerThumbnail(file,info.modified,info.size)
    }
    private fun registerThumbnail(file: File, modified: Long, size: Long): String {
        val key = thumbnailKey(file,modified,size)
        mediaFiles[key] = file
        return "$ORIGIN/thumb/$key"
    }
    private fun thumbnailVersionMatches(key: String, file: File): Boolean {
        val info=PandoraDirectoryInfo.read(file)
        return info.regularFile && key==thumbnailKey(file,info.modified,info.size)
    }
    private val diskThumbnails by lazy { pandoraThumbnailDir(activity).apply{mkdirs()} }
    private val diskLock=Any()
    private val thumbPrefs = activity.getSharedPreferences("pandora.thumbnail.cache",0)
    @Volatile private var diskLimitMb = PandoraMediaBudget.thumbnailLimitMb(thumbPrefs.getInt("limitMb",64))
    private var diskBytes = -1L
    private var diskCount = 0
    private var diskWrites = 0
    private val thumbFilename = Regex("[a-f0-9-]{36}(\\.px\\d+)?")
    // Called under diskLock. Only generated thumbnails are eligible for deletion.
    private fun trimDiskLocked() {
        val limit = PandoraMediaBudget.thumbnailDiskBytes(diskLimitMb)
        val files = diskThumbnails.listFiles()?.filter { it.isFile && thumbFilename.matches(it.name) }
            ?.sortedBy { it.lastModified() }.orEmpty()
        var size = files.sumOf { it.length() }
        var count = files.size
        for (file in files) {
            if (size <= limit && count <= 1800) break
            val bytes = file.length()
            if (file.delete()) { size -= bytes; count-- }
        }
        diskBytes = size.coerceAtLeast(0L)
        diskCount = count.coerceAtLeast(0)
    }
    private fun readThumb(key:String):ByteArray?=runCatching {
        synchronized(diskLock) {
            if(diskLimitMb==0) return@synchronized null
            if(diskBytes<0) trimDiskLocked()
            val f=File(diskThumbnails,key)
            if(f.isFile&&f.length() in 1L..2_000_000L){
                val bytes=f.readBytes()
                val now=System.currentTimeMillis()
                if(now-f.lastModified()>3600000L)f.setLastModified(now)
                bytes
            }else null
        }
    }.getOrNull()
    private fun saveThumb(key:String,bytes:ByteArray){
        if(bytes.isEmpty()||bytes.size>2_000_000)return
        synchronized(thumbnails){thumbnails.put(key,bytes)}
        if(diskLimitMb==0)return
        // Keep available storage for user operations and app updates.
        if(diskThumbnails.usableSpace<256L*1024*1024)return
        runCatching {
            synchronized(diskLock) {
                if(diskLimitMb==0)return@synchronized
                if(diskBytes<0)trimDiskLocked()
                val file=File(diskThumbnails,key)
                val previousWrites=diskWrites
                if(!file.exists()){
                    val temp=File(diskThumbnails,key+".part")
                    try {
                        temp.writeBytes(bytes)
                        if(temp.renameTo(file)){diskBytes+=file.length();diskCount++;diskWrites++}
                    }finally{temp.delete()}
                }
                if(diskBytes>PandoraMediaBudget.thumbnailDiskBytes(diskLimitMb)||diskCount>1800||(diskWrites!=previousWrites&&diskWrites%32==1))
                    trimDiskLocked()
            }
        }
    }
    @JavascriptInterface fun thumbnailCacheLimitMb():Int = diskLimitMb
    @JavascriptInterface fun archiveThumbnailMemoryBytes():Int =
        PandoraMediaBudget.archiveThumbnailBytes(memoryInfo.memoryClass,memoryInfo.isLowRamDevice)
    @JavascriptInterface fun setThumbnailCacheLimitMb(value:Int):Boolean {
        if(value !in PandoraMediaBudget.diskThumbnailLimitsMb)return false
        diskLimitMb=value
        thumbPrefs.edit().putInt("limitMb",value).apply()
        // Prune off the UI thread, without touching originals or archive materializations.
        runCatching { workers.execute { runCatching { synchronized(diskLock){trimDiskLocked()} } } }
        return true
    }
    internal fun trimThumbnailMemory(level:Int) {
        if(level<android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)return
        synchronized(thumbnails) {
            if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)thumbnails.evictAll()
            else thumbnails.trimToSize(thumbnails.maxSize()/2)
        }
        synchronized(appIcons) {
            if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)appIcons.evictAll()
            else appIcons.trimToSize(appIcons.maxSize()/2)
        }
    }
    private val memoryInfo=activity.getSystemService(android.app.ActivityManager::class.java)
    private val thumbnailDecodeSlots=java.util.concurrent.Semaphore(if(PandoraMediaBudget.low(memoryInfo.memoryClass,memoryInfo.isLowRamDevice))1 else 2,true)
    private val thumbnailLocks=Array(32){Any()}
    private val thumbnailCooldown=PandoraThumbnailCooldown()
    private val thumbnails = object : LruCache<String, ByteArray>(PandoraMediaBudget.thumbnailBytes(memoryInfo.memoryClass,memoryInfo.isLowRamDevice)) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    private val workers = Executors.newSingleThreadExecutor()
    private val directoryReader = Executors.newSingleThreadExecutor()
    private val statisticsReader = Executors.newSingleThreadExecutor()
    private val searchWorker = Executors.newSingleThreadExecutor()
    @Volatile private var activeSearchId = ""
    @JavascriptInterface fun cancelFileSearch() { activeSearchId = "" }

    private fun searchFiles(id:String, request:JSONObject):String {
        val combiningMarks=Regex("\\p{M}+")
        fun normalized(value:String)=java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFD)
            .replace(combiningMarks,"").lowercase(java.util.Locale.ROOT).trim()
        val query=normalized(request.getString("query"))
        require(query.isNotEmpty()&&query.length<=255){"Pesquisa inválida."}
        val includeHidden=request.optBoolean("hidden",false)
        val matchMode=request.optString("matchMode","contains")
        require(matchMode in setOf("contains","starts","exact")){"Modo de pesquisa inválido."}
        val extension=request.optString("extension","").lowercase(java.util.Locale.ROOT).trim().removePrefix(".")
        require(extension.length<=64&&extension.all{it.isLetterOrDigit()||it=='.'||it=='_'||it=='-'}){"Extensão inválida."}
        val kind=request.optString("kind","all")
        require(kind in setOf("all","file","folder")){"Tipo inválido."}
        val minBytes=request.optLong("minBytes",0L)
        require(minBytes>=0){"Tamanho inválido."}
        val raw=request.getJSONArray("roots")
        require(raw.length() in 1..16){"Escopo inválido."}
        val results=JSONArray()
        val pending=java.util.ArrayDeque<Pair<File,List<String>>>()
        for(i in 0 until raw.length()){
            val p=raw.getJSONArray(i)
            val folder=resolve(p)
            val parts=(0 until p.length()).map{p.getString(it)}
            if(!includeHidden&&parts.drop(1).any{it.startsWith(".")})continue
            if(folder.isDirectory&&folder.canRead())pending.add(folder to parts)
        }
        val visited=hashSetOf<String>()
        var examined=0
        var limited=false
        scan@ while(pending.isNotEmpty()){
            if(activeSearchId!=id||Thread.currentThread().isInterrupted)return JSONObject().put("ok",false).put("cancelled",true).toString()
            if(visited.size>=12000||examined>=150000||results.length()>=500){limited=true;break}
            val (folder,parts)=pending.removeFirst()
            val canonical=runCatching{folder.canonicalPath}.getOrNull()?:continue
            val root=rootFiles[parts.first()]?:continue
            val rootCanonical=runCatching{root.canonicalPath}.getOrNull()?:continue
            if(!PandoraPathPolicy.isInside(rootCanonical,canonical)||!visited.add(canonical))continue
            try {
                java.nio.file.Files.newDirectoryStream(folder.toPath()).use { children ->
                    for(child in children){
                        if(activeSearchId!=id||Thread.currentThread().isInterrupted)return JSONObject().put("ok",false).put("cancelled",true).toString()
                        if(++examined>150000||results.length()>=500){limited=true;break}
                        val file=child.toFile()
                        if(java.nio.file.Files.isSymbolicLink(child)||(!includeHidden&&file.name.startsWith(".")))continue
                        if(runCatching{PandoraPathPolicy.validateSegment(file.name)}.isFailure)continue
                        val dir=file.isDirectory
                        if(!file.canRead())continue
                        val name=normalized(file.name)
                        val matched=when(matchMode){"exact"->name==query;"starts"->name.startsWith(query);else->name.contains(query)}
                        val kindMatches=kind=="all"||(kind=="folder"&&dir)||(kind=="file"&&!dir)
                        if(matched&&kindMatches){
                            val extMatches=extension.isEmpty()||(!dir&&file.name.lowercase(java.util.Locale.ROOT).endsWith("."+extension))
                            if(extMatches){
                                val size=if(dir)0L else file.length()
                                if(size>=minBytes)results.put(JSONObject().put("name",file.name)
                                    .put("type",formats.type(file.name,dir)).put("path",JSONArray(parts))
                                    .put("size",size).put("modified",file.lastModified()))
                            }
                        }
                        if(dir&&parts.size<63&&pending.size<12000)pending.add(file to (parts+file.name))
                        else if(dir)limited=true
                    }
                }
            }catch(_:java.io.IOException){}catch(_:SecurityException){}
            if(examined>=150000||results.length()>=500){limited=true;break@scan}
        }
        return JSONObject().put("ok",true).put("items",results).put("truncated",limited).toString()
    }
    private val archiveReader = Executors.newSingleThreadExecutor()
    private val pspReader = Executors.newSingleThreadExecutor()
    private val archiveThumbWorker = Executors.newSingleThreadExecutor()
    private val pathLocks = PandoraFileTasks.locks
    // Large gallery indexing must never block real file operations or opening.
    private val mediaWorker = Executors.newSingleThreadExecutor()
    private val catalogueWorker=Executors.newSingleThreadExecutor()
    private val packageWorker=Executors.newSingleThreadExecutor()
    private val analysisWorker=Executors.newSingleThreadExecutor()
    @Volatile private var analysisId=""
    @JavascriptInterface fun cancelStorageAnalysis(){analysisId=""}
    private val retentionPrefs=activity.getSharedPreferences("pandora.trash.retention",0)
    @JavascriptInterface fun trashRetentionDays():Int=retentionPrefs.getInt("days",0).takeIf{it in setOf(7,30,90)}?:0
    @JavascriptInterface fun setTrashRetentionDays(days:Int):Boolean{
        if(days !in setOf(0,7,30,90))return false
        return retentionPrefs.edit().putInt("days",days).remove("lastRun").commit()
    }
    private fun cleanExpiredTrash():String{
        val days=trashRetentionDays()
        if(days==0)return JSONObject().put("ok",true).put("completed",0).toString()
        val now=System.currentTimeMillis()
        val last=retentionPrefs.getLong("lastRun",0L)
        if(now-last in 0L..86400000L)return JSONObject().put("ok",true).put("completed",0).toString()
        val cutoff=now-days*86400000L
        var done=0;var failed=0
        for(entry in trash.list().filter{it.deletedAt>0&&it.deletedAt<=cutoff}.take(100)){
            if(Thread.currentThread().isInterrupted||trashRetentionDays()!=days)break
            try{
                pathLocks.withPaths(listOf(File(entry.storedPath).canonicalPath,File(entry.originalPath).canonicalPath)){
                    if(trashRetentionDays()==days){
                        val fresh=trash.list().firstOrNull{it.id==entry.id}
                        if(fresh!=null&&fresh.deletedAt in 1L..cutoff&&trash.stored(fresh).exists()){
                            trash.eraseForever(fresh);done++
                        }
                    }
                }
            }catch(_:Exception){failed++}
        }
        if(trashRetentionDays()==days&&!Thread.currentThread().isInterrupted)retentionPrefs.edit().putLong("lastRun",now).apply()
        return JSONObject().put("ok",failed==0).put("completed",done).put("message","Limpeza automática: "+done+" item(ns) excluído(s)."+if(failed>0)" Falhas: "+failed else "").toString()
    }
    private val indexSnapshotLock=Any()
    @Volatile private var gallerySnapshot:PandoraIndexSnapshot<JSONArray>?=null
    @Volatile private var moduleSnapshot:PandoraIndexSnapshot<JSONObject>?=null

    private fun <T:Any> indexPage(snapshot:PandoraIndexSnapshot<T>?,scanId:String,offset:Int):String{
        if(snapshot?.id!=scanId)return JSONObject().put("ok",false).put("pending",true).toString()
        val page=snapshot.page(offset)?:return JSONObject().put("ok",false).put("message","Posição de índice inválida ou índice liberado.").toString()
        val items=JSONArray()
        page.items.forEach{items.put(it)}
        return JSONObject().put("ok",true).put("items",items).put("next",page.next).put("available",page.available).toString()
    }
    @JavascriptInterface fun galleryIndexPage(scanId:String,offset:Int):String=indexPage(gallerySnapshot,scanId,offset)
    @JavascriptInterface fun moduleIndexPage(scanId:String,offset:Int):String=indexPage(moduleSnapshot,scanId,offset)
    @JavascriptInterface fun releaseDirectoryListing(scanId:String){
        directoryListings.remove(scanId)
    }
    @JavascriptInterface fun releaseIndexSnapshot(scanId:String){
        synchronized(indexSnapshotLock){
            if(gallerySnapshot?.id==scanId){gallerySnapshot?.release();gallerySnapshot=null}
            if(moduleSnapshot?.id==scanId){moduleSnapshot?.release();moduleSnapshot=null}
        }
    }
    @Volatile private var responder: ((String, String) -> Unit)? = null
    @Volatile private var closed=false

    internal fun setResponder(callback: (String, String) -> Unit) {
        responder = callback
    }

    internal fun close() {
        closed=true
        responder = null
        // Process-owned file tasks are independent of this WebView.
        workers.shutdownNow()
        directoryReader.shutdownNow()
        directoryListings.clear()
        statisticsReader.shutdownNow()
        activeSearchId=""
        searchWorker.shutdownNow()
        archiveReader.shutdownNow()
        pspReader.shutdownNow()
        archiveThumbWorker.shutdownNow()
        mediaWorker.shutdownNow()
        catalogueWorker.shutdownNow()
        synchronized(indexSnapshotLock){
            gallerySnapshot?.release();gallerySnapshot=null
            moduleSnapshot?.release();moduleSnapshot=null
        }
        packageWorker.shutdownNow()
        analysisId="";analysisWorker.shutdownNow()
        mediaFiles.clear()
        thumbnailCooldown.clear()
        rpgSessionKeys.clear()
        externalMedia=null
        // Archive credentials and leased files belong to the process, not one WebView.
        // Do not erase protected materializations while a viewer or file task may use them.
        synchronized(thumbnails){thumbnails.evictAll()}
    }

    @JavascriptInterface
    fun rotateVideoScreen() { activity.runOnUiThread { (activity as? PandoraWebActivity)?.rotateVideoScreen() } }

    @JavascriptInterface
    fun resetVideoScreen() { activity.runOnUiThread { (activity as? PandoraWebActivity)?.resetVideoScreen() } }

    @JavascriptInterface
    fun enterVideoPip(width: Int, height: Int) {
        activity.runOnUiThread { (activity as? PandoraWebActivity)?.enterVideoPip(width, height) }
    }

    internal fun isTrashPath(path:String):Boolean=runCatching{JSONArray(path).optString(0)=="Lixeira"}.getOrDefault(false)
    private fun trashFile(parts:JSONArray):File{
        require(parts.length() in 2..64&&parts.optString(0)=="Lixeira"){"Item inválido."}
        val entry=trash.list().firstOrNull{it.id==parts.getString(1)}?:error("Item não encontrado na lixeira.")
        if(parts.length()>2)require(parts.getString(2)==entry.name){"Nome do item inválido."}
        val file=trash.stored(entry,(3 until parts.length()).map{parts.getString(it)})
        return file.also{require(it.exists()&&it.canRead()){"Item indisponível."}}
    }
    private fun trashTarget(parts:JSONArray):Pair<TrashEntry,List<String>>{
        require(parts.length() in 3..64&&parts.optString(0)=="Lixeira"){"Seleção inválida."}
        val entry=trash.list().firstOrNull{it.id==parts.getString(1)}?:error("Item não encontrado na lixeira.")
        require(parts.getString(2)==entry.name){"Nome inválido."}
        val relative=(3 until parts.length()).map{checkName(parts.getString(it))}
        trash.stored(entry,relative)
        return entry to relative
    }
    private fun originalTrashTarget(entry:TrashEntry,relative:List<String>):File{
        val path=PandoraTrashPaths.child(File(entry.originalPath),relative)
        require(rootFiles.values.any{PandoraPathPolicy.isChild(it.canonicalPath,path.canonicalPath)}){"Armazenamento original indisponível."}
        return path
    }
    private fun restoreTrash(entry:TrashEntry,relative:List<String>):String{
        val target=originalTrashTarget(entry,relative)
        val parent=target.parentFile?:error("Destino inválido.")
        val base=File(entry.originalPath).parentFile?:error("Destino original inválido.")
        require(base.isDirectory){"Pasta original indisponível. Reconecte o armazenamento ou recrie a pasta."}
        val missing=mutableListOf<File>()
        var cursor=parent
        while(!cursor.isDirectory){
            require(!cursor.exists()&&PandoraPathPolicy.isChild(base.canonicalPath,cursor.canonicalPath)){"Destino original inválido."}
            missing.add(cursor);cursor=cursor.parentFile?:error("Destino inválido.")
        }
        for(folder in missing.asReversed()){
            val p=folder.parentFile!!
            if(saf.useSaf(p))saf.create(p,folder.name,"folder","")else require(folder.mkdir()||folder.isDirectory){"Não foi possível recriar "+folder.name}
        }
        val viaSaf=saf.useSaf(parent)
        return trash.restore(entry,if(viaSaf){source:File,dest:File->
            val report=saf.transfer(listOf(source),dest,false)
            require(report.completed==1){report.errors.firstOrNull()?:"Falha ao restaurar pelo cartão SD."}
        }else null,relative)
    }
    private fun readFile(parts:JSONArray):File=if(parts.optString(0)=="Lixeira")trashFile(parts)else resolve(parts)
    /** Destino das exportações do visualizador (imagens, camadas e quadros GIF). */
    internal fun exportFolder():File{
        val root=rootFiles["Armazenamento interno"]?:error("Armazenamento interno indisponível.")
        val folder=File(root,"Documents/Pandora/Exportações")
        require(PandoraPathPolicy.isChild(root.canonicalPath,folder.canonicalPath)){"Destino inválido."}
        require(folder.isDirectory||folder.mkdirs()){"Não foi possível criar a pasta de exportações."}
        return folder
    }
    private fun openPspPreview(output:File){
        activity.runOnUiThread{
            if(activity.isFinishing||activity.isDestroyed||closed){PandoraPspMedia.release(output);return@runOnUiThread}
            var temporaryBridge:PandoraNativeBridge?=null
            var sessionToken:String?=null
            val video=output.extension.equals("mp4",true)
            try{
                (activity as? PandoraWebActivity)?.returningFromInternalViewer=true
                if(video){
                    val bridge=PandoraNativeBridge(activity);temporaryBridge=bridge
                    val path=bridge.mountExternalMedia(output)
                    val token=PandoraMediaSessions.put(PandoraMediaSession(bridge,listOf(path),0,onClose={
                        bridge.close();PandoraPspMedia.release(output)
                    }))
                    sessionToken=token
                    activity.startActivity(Intent(activity,PandoraMediaActivity::class.java).putExtra("session",token))
                }else{
                    val token=PandoraDocumentSessions.put(PandoraDocumentSession(listOf(output),0,"audio",onClose={PandoraPspMedia.release(output)}))
                    sessionToken=token
                    activity.startActivity(Intent(activity,PandoraDocumentActivity::class.java).putExtra("session",token))
                }
            }catch(e:Exception){
                sessionToken?.let{if(video)PandoraMediaSessions.take(it)else PandoraDocumentSessions.take(it)}
                temporaryBridge?.close();PandoraPspMedia.release(output)
                Toast.makeText(activity,e.message?:"Não foi possível abrir a prévia PSP.",Toast.LENGTH_LONG).show()
            }
        }
    }
    private data class NestedZip(val file:File,val depth:Int)
    private data class ExternalMedia(val token:String,val file:File)
    private var externalMedia:ExternalMedia?=null

    internal fun mountExternalMedia(file:File):String{
        require(externalMedia==null&&file.isFile&&file.canRead()&&
            PandoraExternalFormats.target(file.name,null)?.route==PandoraExternalFormats.Route.MEDIA){"Mídia externa indisponível."}
        val token=UUID.randomUUID().toString()
        externalMedia=ExternalMedia(token,file)
        return JSONArray().put("@external").put(token).put(file.name).toString()
    }

    internal fun mountExternalArchive(file:File):JSONArray{
        require(file.isFile&&file.canRead()&&PandoraExternalFormats.target(file.name,null)?.route==PandoraExternalFormats.Route.ARCHIVE){"Compactado externo indisponível."}
        val token=UUID.randomUUID().toString()
        nestedZips[token]=NestedZip(file,0)
        return JSONArray().put("@nested").put(token)
    }
    @JavascriptInterface fun closeExternalArchive(){activity.runOnUiThread{(activity as? PandoraWebActivity)?.closeExternalArchive()}}
    internal fun isExternalPath(path:String):Boolean=runCatching{JSONArray(path).optString(0)=="@external"}.getOrDefault(false)
    internal fun isReadOnlyViewerPath(path:String):Boolean=isExternalPath(path)||isTrashPath(path)||isArchivePath(path)
    private fun externalViewerFile(path:String):File{
        val parts=JSONArray(path);val mount=externalMedia?:error("Mídia externa indisponível.")
        require(parts.length()==3&&parts.optString(0)=="@external"&&parts.optString(1)==mount.token&&parts.optString(2)==mount.file.name&&mount.file.isFile&&mount.file.canRead()){"Mídia externa indisponível."}
        return mount.file
    }
    private val nestedZips=java.util.concurrent.ConcurrentHashMap<String,NestedZip>()
    private fun isNested(parts:JSONArray)=parts.optString(0)=="@nested"
    private fun archiveFile(parts:JSONArray):File{
        if(!isNested(parts))return readFile(parts)
        require(parts.length()==2){"Localização compactada inválida."}
        val nested=nestedZips[parts.getString(1)]?:error("Reabra o ZIP interno.")
        require(nested.file.isFile){"Cache do ZIP interno indisponível. Reabra o arquivo."}
        return nested.file
    }
    private fun archiveDepth(parts:JSONArray):Int=if(isNested(parts))nestedZips[parts.getString(1)]?.depth?:error("ZIP interno indisponível.")else 0
    private fun checkArchiveRevision(file:File,expected:String){
        require(expected.isEmpty()||expected==PandoraArchiveFormats.revision(file)){"O compactado mudou. Atualize a listagem e selecione novamente."}
    }
    internal fun isArchivePath(path:String):Boolean=runCatching{JSONArray(path).optString(0)=="@archive"}.getOrDefault(false)
    private fun archiveSource(parts:JSONArray):Pair<File,String>{
        require(parts.length() in 4..5&&parts.optString(0)=="@archive"){"Localização ZIP inválida."}
        val source=archiveFile(JSONArray(parts.getString(1)))
        val entry=parts.getString(2)
        require(PandoraZipOperations.safeEntryParts(entry).last()==parts.getString(parts.length()-1)){"Nome interno inválido."}
        if(parts.length()==5)checkArchiveRevision(source,parts.getString(3))
        return source to entry
    }
    internal fun viewerFile(path: String): File {
        if(isExternalPath(path))return externalViewerFile(path)
        if(isArchivePath(path)){
            val parts=JSONArray(path)
            val (source,entry)=archiveSource(parts)
            return pathLocks.withReadPaths(listOf(source.canonicalPath)){
                if(parts.length()==5)checkArchiveRevision(source,parts.getString(3))
                val file=PandoraArchiveAccess.materialize(activity.cacheDir,source,entry)
                require(fileType(file) in setOf("image","video")){"Mídia indisponível."}
                file
            }
        }
        val file = readFile(JSONArray(path))
        require(mediaAllowed(file) && fileType(file) in setOf("image", "video")) { "Mídia indisponível." }
        return file
    }
    internal fun viewerType(file: File): String = fileType(file)
    internal fun viewerThumbnail(path: String): android.graphics.Bitmap? {
        if(isExternalPath(path)){
            val file=externalViewerFile(path)
            // Do not retain private incoming content in the persistent thumbnail cache.
            return runCatching{
                if(fileType(file)=="video")ThumbnailUtils.createVideoThumbnail(file,Size(192,192),null)
                else ThumbnailUtils.createImageThumbnail(file,Size(192,192),null)
            }.getOrNull()
        }
        if(isArchivePath(path)){
            val parts=JSONArray(path)
            val (source,entry)=archiveSource(parts)
            return pathLocks.withReadPaths(listOf(source.canonicalPath)){
                if(parts.length()==5)checkArchiveRevision(source,parts.getString(3))
                PandoraArchiveBrowser.thumbnail(source,entry)
            }
        }
        val file = viewerFile(path)
        val ext = file.extension.lowercase()
        if(ext == "svg" || ext == "svgz") {
            val svg = com.caverock.androidsvg.SVG.getFromInputStream(PandoraSvgPreview.sanitized(file).inputStream())
            val bitmap = android.graphics.Bitmap.createBitmap(288,288,android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(bitmap).drawPicture(svg.renderToPicture(288,288))
            return bitmap
        }
        val url = registerThumbnail(file)
        return thumbnailResponse(url.substringAfterLast('/'))?.data?.use { android.graphics.BitmapFactory.decodeStream(it) }
    }
    internal fun viewerRpg(file: File, key: String? = null): ByteArray {
        val scope = rpgKeyScope(file)
        val bytes = if(key!=null) PandoraRpgImage.open(file,key) else runCatching{PandoraRpgImage.open(file)}.getOrElse{PandoraRpgImage.open(file,rpgSessionKeys[scope] ?: throw it)}
        if (key != null) rpgSessionKeys[scope] = key
        return bytes
    }
    internal fun viewerRename(path: String, name: String): String {
        require(!isExternalPath(path)){"O arquivo externo foi recebido somente para leitura."}
        require(!isTrashPath(path)){"Restaure o arquivo antes de renomear."}
        require(!isArchivePath(path)){"Extraia o arquivo antes de modificá-lo."}
        val original = viewerFile(path)
        val newName = checkName(name)
        require(newName.substringAfterLast('.', "").equals(original.extension, ignoreCase = true)) {
            "Mantenha a extensão original para continuar visualizando a mídia."
        }
        val parts = JSONArray(path)
        val folder = JSONArray()
        for (i in 0 until parts.length() - 1) folder.put(parts.getString(i))
        val result = JSONObject(action("rename", JSONObject().put("folder", folder)
            .put("changes", JSONArray().put(JSONObject().put("old", original.name).put("name", newName))).toString()))
        require(result.optBoolean("ok")) { result.optString("message", "Não foi possível renomear.") }
        parts.put(parts.length() - 1, newName)
        (activity as? PandoraWebActivity)?.mediaViewerChanged = true
        return parts.toString()
    }

    internal fun viewerReturn(command: String, path: String) {
        require(!isExternalPath(path)){"O arquivo externo foi recebido somente para leitura."}
        require(!isTrashPath(path)){"Restaure o arquivo primeiro."}
        require(!isArchivePath(path)){"Extraia o arquivo antes de modificá-lo."}
        require(command in setOf("copy", "cut", "locate")) { "Ação inválida." }
        viewerFile(path)
        val host = activity as? PandoraWebActivity ?: error("Explorador indisponível.")
        host.mediaViewerAction = JSONObject().put("action", command).put("path", JSONArray(path)).toString()
    }

    internal fun viewerTrash(path: String, permanent:Boolean=false): TrashReport {
        require(!isExternalPath(path)){"O arquivo externo foi recebido somente para leitura."}
        require(!isTrashPath(path)){"Use as operações da lixeira."}
        require(!isArchivePath(path)){"Extraia o arquivo antes de modificá-lo."}
        val source=viewerFile(path)
        val report=pathLocks.withPaths(listOf(source.canonicalPath)){
            val viaSaf=saf.useSaf(source.parentFile?:error("Origem inválida."))
            trash.deleteSelection(listOf(source),permanent,if(viaSaf){file:File->saf.delete(file)}else null)
        }
        if (report.succeeded > 0) (activity as? PandoraWebActivity)?.mediaViewerChanged = true
        return report
    }

    @JavascriptInterface
    fun setViewerTheme(value: String) {
        if(value!="system"&&value !in PandoraPalettes.keys)return
        activity.getSharedPreferences("pandora.appearance",0).edit().putString("theme",value).apply()
        activity.runOnUiThread{(activity as? PandoraWebActivity)?.applyAppearance()}
    }

    private val flagDefaults=mapOf("imageOneFingerZoom" to true,"imageDismissGesture" to true,
        "musicEqualizer" to false,"musicShuffle" to false,"musicBackground" to true,"videoGesturesEnabled" to true,
        "remember" to true,"rtl_cbz" to false)
    private fun flagStore(key:String)=activity.getSharedPreferences(
        if(key=="rtl_cbz")"pandora.reading" else "pandora.playback.v2",0)
    @JavascriptInterface fun moduleFlag(key:String):Boolean{
        val default=flagDefaults[key]?:return false
        return flagStore(key).getBoolean(key,default)
    }
    @JavascriptInterface fun changeModuleFlag(key:String,value:Boolean){
        if(key !in flagDefaults)return
        flagStore(key).edit().putBoolean(key,value).apply{
            if(key=="rtl_cbz"&&value)putBoolean("vertical_cbz",false)
        }.apply()
    }
    @JavascriptInterface fun systemTheme():String=PandoraPalettes.systemKey(activity)
    @JavascriptInterface fun setUiTextScale(value:String){if(value in setOf("tiny","small","normal","large","larger"))activity.getSharedPreferences("pandora.appearance",0).edit().putString("textScale",value).apply()}

    @JavascriptInterface
    fun appVersion(): String = runCatching {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    @JavascriptInterface fun readingStatus():String=PandoraReading.last(activity)
    @JavascriptInterface fun readingUpdates(since:Long):String=PandoraReading.updates(activity,since)
    @JavascriptInterface fun videoHistory():String=PandoraVideoHistory.json(activity)
    @JavascriptInterface fun clearVideoHistory(){PandoraVideoHistory.clear(activity)}
    @JavascriptInterface fun backgroundVideoStatus():String=PandoraPlaybackService.videoSnapshot()
    @JavascriptInterface fun backgroundVideoControl(action:String){activity.runOnUiThread{PandoraPlaybackService.videoControl(action)}}
    @JavascriptInterface fun resumeBackgroundVideo(){activity.runOnUiThread{
        val (paths,index)=PandoraPlaybackService.videoQueue()?:return@runOnUiThread
        if(activity.isFinishing||activity.isDestroyed)return@runOnUiThread
        val token=PandoraMediaSessions.put(PandoraMediaSession(this,paths,index))
        (activity as? PandoraWebActivity)?.returningFromInternalViewer=true
        activity.startActivity(Intent(activity,PandoraMediaActivity::class.java).putExtra("session",token))
    }}
    @JavascriptInterface fun exportMusicPlaylists(json:String):String=try{
        require(json.length<=2_000_000){"Backup excede 2 MB."}
        val value=JSONObject(json)
        require(value.optString("format")=="pandora.music.playlists"&&value.optInt("version")==1){"Formato inválido."}
        require(value.getJSONArray("playlists").length()<=100){"Limite de playlists excedido."}
        val bytes=json.toByteArray(Charsets.UTF_8)
        require(bytes.size<=2_000_000){"Backup excede 2 MB."}
        val folder=prepareModuleFolder("Playlists")
        val target=File.createTempFile("Playlists-", ".json",folder)
        try{target.writeBytes(bytes)}catch(e:Exception){target.delete();throw e}
        JSONObject().put("ok",true).put("message","Backup salvo em Documents/Pandora/Playlists/"+target.name).toString()
    }catch(e:Exception){JSONObject().put("ok",false).put("message",e.message?:"Não foi possível exportar.").toString()}
    @JavascriptInterface fun musicHistory():String=PandoraMusicSession.history(activity)
    @JavascriptInterface fun clearMusicHistory(){PandoraMusicSession.clear(activity)}
    @JavascriptInterface fun backgroundMusicSeek(position:Long){activity.runOnUiThread{PandoraPlaybackService.musicSeek(position)}}
    @JavascriptInterface fun backgroundMusicStatus():String=PandoraPlaybackService.musicSnapshot()
    @JavascriptInterface fun backgroundMusicControl(action:String){activity.runOnUiThread{PandoraPlaybackService.musicControl(action)}}
    @JavascriptInterface fun resumeBackgroundMusic(){activity.runOnUiThread{
        val (files,index)=PandoraPlaybackService.musicQueue()?:return@runOnUiThread
        if(activity.isFinishing||activity.isDestroyed)return@runOnUiThread
        val token=PandoraDocumentSessions.put(PandoraDocumentSession(files,index,"audio",true))
        (activity as? PandoraWebActivity)?.returningFromInternalViewer=true
        activity.startActivity(Intent(activity,PandoraDocumentActivity::class.java).putExtra("session",token))
    }}
    @JavascriptInterface fun operationStatus(id:String):String=PandoraFileTasks.get(id)?.json()?:"{}"
    @JavascriptInterface fun cancelOperation(id:String){PandoraFileTasks.get(id)?.cancel()}
    @JavascriptInterface fun resolveDuplicate(id:String,choice:String){PandoraFileTasks.get(id)?.reply(choice)}
    @JavascriptInterface fun resolveDuplicateToken(id:String,choice:String,token:String){token.toLongOrNull()?.let{PandoraFileTasks.get(id)?.reply(choice,it)}}
    @JavascriptInterface fun operationList():String=PandoraFileTasks.snapshot()
    @JavascriptInterface fun acknowledgeOperation(id:String){PandoraFileTasks.acknowledge(id)}
    @JavascriptInterface
    fun submit(id: String, command: String, requestJson: String) {
        if (closed || !id.matches(Regex("[a-zA-Z0-9_-]{1,40}"))) return
        try{dispatchNativeRequest(id,command,requestJson)}catch(e:java.util.concurrent.RejectedExecutionException){
            if(!closed)activity.runOnUiThread{responder?.invoke(id,failureJson(e))}
        }
    }
    private fun dispatchNativeRequest(id:String,command:String,requestJson:String){
        if(command=="storageAnalysis"){
            analysisId=id
            analysisWorker.execute{
                val result=try{
                    val request=JSONObject(requestJson)
                    val alias=request.optString("root","")
                    val roots=if(alias.isEmpty())rootFiles else mapOf(alias to (rootFiles[alias]?:error("Armazenamento indisponível.")))
                    require(roots.isNotEmpty()){"Nenhum armazenamento acessível."}
                    PandoraStorageAnalysis.scan(roots,request.getString("mode"),request.optLong("minBytes",0),::fileType){analysisId!=id}
                }catch(e:Exception){failureJson(e)}catch(_:OutOfMemoryError){failureJson(IllegalStateException("Memória insuficiente para análise."))}
                activity.runOnUiThread{responder?.invoke(id,result)}
            }
            return
        }
        if(command=="trashRetention"){
            analysisWorker.execute{
                val result=try{cleanExpiredTrash()}catch(e:Exception){failureJson(e)}
                activity.runOnUiThread{responder?.invoke(id,result)}
            }
            return
        }
        if(command=="fileSearch"){
            activeSearchId=id
            searchWorker.execute {
                val answer=try{searchFiles(id,JSONObject(requestJson))}catch(e:Exception){failureJson(e)}
                    catch(_:OutOfMemoryError){failureJson(IllegalStateException("Memória insuficiente para pesquisa."))}
                activity.runOnUiThread{responder?.invoke(id,answer)}
            }
            return
        }
        val heavy=command in setOf("packageInstall","musicTags","moduleImageEdit","moduleAppBackup","transfer","trash","archiveCreate","archiveExtract","archiveExtractSelection","archiveEdit","archiveVerify","eraseBatch","moduleConvert","moduleExtract","restore","erase","restoreBatch","trashEraseBatch")
        if(heavy){
            val request=try{JSONObject(requestJson)}catch(e:Exception){
                activity.runOnUiThread{responder?.invoke(id,failureJson(e))};return
            }
            if(command=="archiveCreate")request.remove("password")
            if(command=="musicTags"){request.remove("cover");request.remove("fields")}
            val task=PandoraFileTasks.register(id,command,request)
            if(task==null){
                activity.runOnUiThread{responder?.invoke(id,failureJson(IllegalStateException("Limite de 3 operações em andamento.")))};return
            }
            activity.runOnUiThread{
                try{
                    // Start while the UI is visible; if Android refuses, do not begin writing.
                    androidx.core.content.ContextCompat.startForegroundService(activity.applicationContext,Intent(activity.applicationContext,PandoraFileTaskService::class.java))
                    PandoraFileTasks.workers.execute{
                        PandoraOperation.current.set(task.operation)
                        val answer=try{task.operation.check();action(command,requestJson)}catch(e:Exception){failureJson(e)}catch(_:OutOfMemoryError){failureJson(IllegalStateException("Memória insuficiente. Confira os resultados já gravados antes de repetir a operação."))}finally{PandoraOperation.current.remove()}
                        PandoraFileTasks.finish(id,answer)
                        activity.runOnUiThread{responder?.invoke(id,answer)}
                    }
                }catch(e:Exception){
                    val answer=failureJson(IllegalStateException("Não foi possível iniciar operação em segundo plano.",e))
                    PandoraFileTasks.finish(id,answer);responder?.invoke(id,answer)
                }
            }
            return
        }
        val queue=when{
            command in setOf("packageDetails","moduleAppDetails")->packageWorker
            command in setOf("mediaIndex","mediaIndexFull","mediaIndexProgressive","mediaIndexCached")->mediaWorker
            command=="moduleIndex"||command=="moduleMetadata"->catalogueWorker
            command in setOf("directoryList","directoryListPage","folderCounts")->directoryReader
            command in setOf("selectionStats","selectionDetails")->statisticsReader
            command=="pspPlayback"->pspReader
            command=="archiveThumbnails"->archiveThumbWorker
            command in setOf("archiveBrowse","archivePreview","archiveDirectory","archiveNested","archiveEncoding","archiveUnlock","archiveProperties","archiveSearch","archiveOpen")->archiveReader
            else->workers
        }
        queue.execute{
            val answer=try{action(command,requestJson)}catch(e:Exception){failureJson(e)}catch(_:OutOfMemoryError){failureJson(IllegalStateException("Memória insuficiente para concluir esta operação."))}
            activity.runOnUiThread{responder?.invoke(id,answer)}
        }
    }
    private val trash by lazy { PandoraTrash(activity) }
    private val saf by lazy { PandoraSafStorage(activity){rootFiles.filterKeys{it!="Armazenamento interno"}.values.toList()} }
    @Volatile private var cachedRoots: Map<String, File>? = null

    internal fun invalidateStorageRoots() {
        cachedRoots = null
        directoryListings.clear()
        mediaFiles.clear()
        thumbnailCooldown.clear()
        synchronized(thumbnails) { thumbnails.evictAll() }
    }

    private val rootFiles: Map<String, File>
        get() {
            cachedRoots?.let { return it }
            val found = linkedMapOf<String, File>()
            val internal = Environment.getExternalStorageDirectory()
            if (internal.isDirectory && internal.canRead()) {
                found["Armazenamento interno"] = internal
            }
            val others = activity.getExternalFilesDirs(null).drop(1)
                .mapNotNull { it?.absolutePath?.substringBefore("/Android/")?.let(::File) }
                .distinctBy { it.absolutePath }
                .filter { it.isDirectory && it.canRead() }
            if (others.isNotEmpty()) found["Cartão SD"] = others.first()
            if (others.size > 1) found["Pendrive USB"] = others[1]
            cachedRoots = found
            return found
        }
    // Full file recognition is shared with Hatchable formats.js via Gradle.
    private val formats by lazy { PandoraFileCatalog(activity) }
    // Only a subset of recognized formats can be decoded by Android's image
    // and video pipelines. Unsupported ones retain their category icon.
    private val imageExtensions = setOf(
        "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp",
        "heic", "heif", "avif", "apng", "svg", "svgz", "psd", "psb", "rpgmvp", "png_", "ipv"
    )
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v"
    )
    private fun fileType(file: File): String = formats.type(file)

    @JavascriptInterface
    fun formatCatalogInfo(): String = try {
        JSONObject().put("ok", true)
            .put("categories", formats.categoryCount)
            .put("extensions", formats.extensionCount)
            .toString()
    } catch (e: Exception) { failureJson(e) }

    private fun checkName(value: String): String = PandoraPathPolicy.validateSegment(value)

    internal fun resolve(parts: JSONArray): File {
        require(parts.length() in 1..64) { "Localização inválida." }
        val alias = parts.getString(0)
        val root = rootFiles[alias] ?: error("Armazenamento não disponível: $alias")
        val rootPath = root.canonicalPath
        var path = root
        for (i in 1 until parts.length()) {
            path = File(path, checkName(parts.getString(i)))
            val canonical = path.canonicalPath
            require(PandoraPathPolicy.isChild(rootPath, canonical)) {
                "Tentativa de acesso fora do armazenamento autorizado."
            }
        }
        return path
    }

    private fun deleteSources(request: JSONObject):List<File>{
        if(!request.has("paths"))return selected(request)
        val paths=request.getJSONArray("paths")
        require(paths.length() in 1..10000)
        return List(paths.length()){ i ->
            val parts=paths.getJSONArray(i)
            require(parts.length()>=2)
            val file=resolve(parts)
            require(file.isFile && !java.nio.file.Files.isSymbolicLink(file.toPath())){"Arquivo indisponível."}
            file
        }.distinctBy { it.canonicalPath }
    }

    private fun selected(request: JSONObject): List<File> {
        val folder = resolve(request.getJSONArray("folder"))
        require(folder.isDirectory) { "Pasta de origem indisponível." }
        val names = request.getJSONArray("names")
        require(names.length() in 1..10000) { "Seleção inválida." }
        val files = (0 until names.length()).map { index ->
            val name = checkName(names.getString(index))
            val file = File(folder, name)
            require(PandoraPathPolicy.isChild(folder.canonicalPath, file.canonicalPath)) {
                "Caminho inválido."
            }
            require(file.exists()) { "Arquivo não encontrado: $name" }
            file
        }
        require(files.distinctBy { it.canonicalPath }.size == files.size) {
            "Seleção contém itens repetidos."
        }
        return files
    }

    private fun success(message: String): String =
        JSONObject().put("ok", true).put("message", message).toString()

    private fun failureJson(t: Throwable): String {
        val result=JSONObject().put("ok",false).put("message",PandoraStorageErrors.describe(t))
        if(t is PandoraSafRequired){
            val path=relativeStoragePath(t.folder)
            if(path!=null)result.put("safRequired",path)
        }
        return result.toString()
    }

    // Only use this for failures before the per-item transfer loop begins.
    private fun transferPreflightFailure(error:Exception,request:JSONObject):String =
        JSONObject(failureJson(error)).put("completed",0)
            .put("retryNames",request.optJSONArray("names")?:JSONArray()).toString()

    private fun relativeStoragePath(file:File):JSONArray?{
        val entry=rootFiles.entries.firstOrNull{it.key!="Armazenamento interno"&&PandoraSafPaths.covers(it.value,file)}?:return null
        val parts=JSONArray().put(entry.key)
        val relative=file.canonicalFile.relativeTo(entry.value.canonicalFile).path
        if(relative.isNotEmpty())relative.split(File.separator).forEach{parts.put(it)}
        return parts
    }

    @JavascriptInterface fun sdWriteAuthorized():Boolean=runCatching{rootFiles["Cartão SD"]?.let{saf.authorized(it)}?:false}.getOrDefault(false)
    @JavascriptInterface fun requestSaf(pathJson:String){
        val folder=runCatching{resolve(JSONArray(pathJson))}.getOrNull()?:return
        val root=saf.rootFor(folder)?:return
        if(!folder.isDirectory)return
        activity.runOnUiThread{(activity as? PandoraWebActivity)?.requestSafTree(root,folder)}
    }

    @JavascriptInterface
    fun safStatus(pathJson:String):String=try{
        val folder=resolve(JSONArray(pathJson))
        JSONObject().put("removable",saf.rootFor(folder)!=null).put("authorized",saf.authorized(folder))
            .put("directWritable",folder.canWrite()).toString()
    }catch(e:Exception){failureJson(e)}

    @JavascriptInterface
    fun roots(): String = try {
        val list = JSONArray()
        rootFiles.forEach { (alias, folder) ->
            val stat = StatFs(folder.absolutePath)
            val bytes = stat.totalBytes.coerceAtLeast(0L)
            val remaining = stat.availableBytes.coerceIn(0L, bytes)
            list.put(JSONObject()
                .put("name", alias)
                .put("label", when(alias) {
                    "Armazenamento interno" -> "Armazenamento Interno"
                    "Cartão SD" -> "Cartão SD"
                    else -> alias
                })
                .put("icon", when(alias) {
                    "Cartão SD" -> "sd"
                    "Pendrive USB" -> "usb"
                    else -> "storage"
                })
                .put("total", bytes.toDouble() / 1e9)
                .put("free", remaining.toDouble() / 1e9))
        }
        JSONObject().put("ok", true).put("roots", list).toString()
    } catch (t: Exception) { failureJson(t) }

    private val otherThumbnailExtensions=setOf("apk","xapk","apks","pdf","cbz","cbr","cb7","cbt","epub","docx","fb2","mp3","m4a","flac","ogg","opus")
    private fun supportsThumbnail(file:File,regularFile:Boolean=file.isFile):Boolean=regularFile&&
        (file.name.endsWith(".fb2.zip",ignoreCase=true)||file.extension.lowercase().let{it in imageExtensions||it in videoExtensions||it in otherThumbnailExtensions})
    // Only a few name snapshots are retained; each bridge response contains at most 512 rows.
    private data class DirectoryListing(val path:String,val children:Array<File>,val modified:Long)
    private val directoryListings=PandoraDirectorySnapshots<DirectoryListing>(4,120000L){android.os.SystemClock.elapsedRealtime()}
    private fun directoryListPage(request: JSONObject): String {
        val id = request.getString("scanId")
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,40}"))) { "Identificação de listagem inválida." }
        val offset = request.optInt("offset",0)
        require(offset >= 0) { "Posição inválida." }
        val generation=directoryListings.generation()
        val folder = readFile(request.getJSONArray("path"))
        require(folder.isDirectory && folder.canRead()) { "Pasta inacessível." }
        val canonical = folder.canonicalPath
        // Filesystem IO must not hold the store monitor: WebView cancellation
        // and root invalidation remain responsive while a large directory is read.
        val snapshot = if(offset==0){
            val modified=folder.lastModified()
            val children=folder.listFiles()?:error("Não foi possível ler esta pasta.")
            require(folder.lastModified()==modified){"A pasta mudou durante a leitura. Atualize a listagem."}
            val entry=DirectoryListing(canonical,children,modified)
            require(!closed&&directoryListings.publish(generation,id,entry)){"A listagem foi invalidada. Atualize a pasta."}
            entry
        }else directoryListings.get(id)?:error("Listagem expirada. Atualize a pasta.")
        require(snapshot.path == canonical && snapshot.modified == folder.lastModified()) { "A pasta mudou durante a leitura. Atualize a listagem." }
        require(offset <= snapshot.children.size) { "Posição inválida." }
        val end = minOf(snapshot.children.size.toLong(), offset.toLong()+512L).toInt()
        val rows = JSONArray()
        for (index in offset until end) {
            if (Thread.currentThread().isInterrupted) throw java.io.IOException("Leitura interrompida.")
            val file = snapshot.children[index]
            val info = PandoraDirectoryInfo.read(file)
            rows.put(JSONArray().put(file.name).put(formats.type(file.name,info.directory))
                .put(info.size).put(info.modified)
                .put(if (supportsThumbnail(file,info.regularFile)) registerThumbnail(file,info.modified,info.size) else JSONObject.NULL))
        }
        require(snapshot.modified == folder.lastModified()) { "A pasta mudou durante a leitura. Atualize a listagem." }
        require(directoryListings.finishPage(id,snapshot,end==snapshot.children.size)){"A listagem foi invalidada. Atualize a pasta."}
        return JSONObject().put("ok",true).put("items",rows).put("count",snapshot.children.size)
            .put("next",end).put("truncated",end < snapshot.children.size).toString()
    }
    @JavascriptInterface
    fun listDirectory(pathJson: String): String = listDirectoryBounded(pathJson,3000)
    private fun listDirectoryBounded(pathJson:String,limit:Int):String=try{
        val path = readFile(JSONArray(pathJson))
        require(path.isDirectory && path.canRead()) { "Pasta inacessível." }
        val children = path.listFiles() ?: error("Não foi possível ler esta pasta.")
        val items = JSONArray()
        for(index in 0 until minOf(children.size,limit)){
            if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
            val file=children[index]
            val info=PandoraDirectoryInfo.read(file)
            items.put(JSONArray()
                .put(file.name).put(formats.type(file.name,info.directory))
                .put(info.size)
                .put(info.modified)
                .put(if (supportsThumbnail(file,info.regularFile))
                    registerThumbnail(file,info.modified,info.size) else JSONObject.NULL))
        }
        JSONObject().put("ok", true)
            .put("items", items).put("count",children.size).put("truncated", children.size > limit).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun metadata(pathJson: String): String = try {
        val file = readFile(JSONArray(pathJson))
        require(file.exists() && file.canRead()) { "Arquivo inacessível." }
        val info=PandoraDirectoryInfo.read(file)
        val model=if(info.directory)null else formats.recognize(file.name).firstOrNull()
        JSONObject().put("ok", true)
            .put("name", file.name)
            .put("type", if(info.directory)"folder" else model?.type?:"file")
            .put("model", model?.description ?: JSONObject.NULL)
            .put("category", model?.category ?: JSONObject.NULL)
            .put("viewer", model?.viewer ?: JSONObject.NULL)
            .put("recognized", model != null)
            .put("size", info.size)
            .put("created", JSONObject.NULL)
            .put("modified", info.modified)
            .put("readable", file.canRead())
            .put("writable", file.canWrite())
            .toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun properties(pathsJson: String): String = try {
        val json = JSONArray(pathsJson)
        require(json.length() in 1..10000) { "Seleção inválida." }
        val files = (0 until json.length()).map { readFile(json.getJSONArray(it)) }
        val stats = FileStatistics.calculate(files)
        JSONObject().put("ok", true)
            .put("bytes", stats.bytes).put("folders", stats.folders)
            .put("selectedFolders",files.count{it.isDirectory})
            .put("files", stats.files).put("inaccessible", stats.inaccessible)
            .put("truncated", stats.truncated).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun trashList(): String = try {
        val entries = JSONArray()
        trash.list().forEach { entry ->
            entries.put(JSONObject()
                .put("id", entry.id).put("name", entry.name)
                .put("type", fileType(File(entry.storedPath)))
                .put("original",entry.originalPath).put("available",File(entry.storedPath).exists())
                .put("modified",File(entry.storedPath).lastModified())
                .put("size",if(File(entry.storedPath).isFile)File(entry.storedPath).length()else 0L)
                .put("thumbUrl",if(supportsThumbnail(File(entry.storedPath)))registerThumbnail(File(entry.storedPath))else "")
                .put("date", entry.deletedAt))
        }
        JSONObject().put("ok", true).put("entries", entries).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun galleryGifUrl(pathJson:String):String=try{
        val file=resolve(JSONArray(pathJson))
        require(file.isFile&&file.canRead()&&file.extension.equals("gif",true)&&file.length() in 13L..2097152L)
        val head=ByteArray(10)
        java.io.DataInputStream(file.inputStream()).use{it.readFully(head)}
        require(String(head,0,6,Charsets.US_ASCII) in setOf("GIF87a","GIF89a"))
        val width=(head[6].toInt() and 255)+((head[7].toInt() and 255) shl 8)
        val height=(head[8].toInt() and 255)+((head[9].toInt() and 255) shl 8)
        require(width in 1..512&&height in 1..512)
        mediaUrl(pathJson)
    }catch(_:Exception){""}

    @JavascriptInterface
    fun mediaUrl(pathJson: String): String = try {
        val file = resolve(JSONArray(pathJson))
        require(file.isFile && file.canRead() &&
            (file.extension.lowercase() in imageExtensions ||
                file.extension.lowercase() in videoExtensions)) {
            "Prévia de mídia indisponível."
        }
        val key = UUID.nameUUIDFromBytes(
            (file.canonicalPath + ":" + file.lastModified()).toByteArray(Charsets.UTF_8)
        ).toString()
        mediaFiles[key] = file
        "$ORIGIN/media/$key"
    } catch (_: Exception) { "" }

    @JavascriptInterface
    fun thumbnailUrl(pathJson: String): String = try {
        val file = readFile(JSONArray(pathJson))
        require(file.canRead()&&supportsThumbnail(file)) { "Miniatura não disponível." }
        registerThumbnail(file)
    } catch (_: Exception) { "" }

    private fun mediaAllowed(file: File): Boolean {
        if(!file.isFile||!file.canRead())return false
        val canonical=runCatching{file.canonicalPath}.getOrNull()?:return false
        return rootFiles.values.any{root->runCatching{PandoraPathPolicy.isChild(root.canonicalPath,canonical)}.getOrDefault(false)}||
            runCatching{trash.list().any{PandoraPathPolicy.isInside(File(it.storedPath).canonicalPath,canonical)}}.getOrDefault(false)
    }

    private fun drawablePng(drawable:android.graphics.drawable.Drawable):ByteArray{
        val size=80
        val bitmap=android.graphics.Bitmap.createBitmap(size,size,android.graphics.Bitmap.Config.ARGB_8888)
        try{
            val old=android.graphics.Rect(drawable.bounds)
            try{
                drawable.setBounds(0,0,size,size);drawable.draw(android.graphics.Canvas(bitmap))
                return ByteArrayOutputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it);it.toByteArray()}
            }finally{drawable.bounds=old}
        }finally{bitmap.recycle()}
    }
    private fun registerAppIcon(pkg:String):String{
        val key=UUID.nameUUIDFromBytes(("app:"+pkg).toByteArray(Charsets.UTF_8)).toString()
        appIconPackages[key]=pkg
        return "$ORIGIN/appicon/$key"
    }
    internal fun appIconResponse(key:String):WebResourceResponse?{
        val pkg=appIconPackages[key]?:return null
        return runCatching{
            val bytes=synchronized(appIcons){appIcons.get(key)}?:drawablePng(activity.packageManager.getApplicationIcon(pkg)).also{
                synchronized(appIcons){appIcons.put(key,it)}
            }
            WebResourceResponse("image/png",null,ByteArrayInputStream(bytes))
        }.getOrNull()
    }
    // Source archive remains locked; publish a complete backup before removal.
    private fun retainArchiveBackup(source:File,viaSaf:Boolean):String{
        val parent=source.parentFile?:error("Origem inválida.")
        val name="Pandora_backup_"+source.nameWithoutExtension.take(48)+"_"+UUID.randomUUID()+".zip"
        val stage=java.nio.file.Files.createTempDirectory((if(viaSaf)activity.cacheDir else parent).toPath(),".pandora-backup-").toFile()
        val temp=File(stage,name)
        try{
            val length=source.length()
            source.inputStream().use{input->temp.outputStream().use{output->
                val buffer=ByteArray(128*1024)
                while(true){PandoraOperation.check();val count=input.read(buffer);if(count<0)break;output.write(buffer,0,count)}
            }}
            require(temp.length()==length&&source.length()==length){"Cópia de segurança incompleta."}
            PandoraOperation.check()
            if(viaSaf){
                val report=saf.transfer(listOf(temp),parent,false)
                require(report.completed==1&&report.errors.isEmpty()){"Não foi possível gravar a cópia de segurança: "+report.summary()}
            }else java.nio.file.Files.move(temp.toPath(),File(parent,name).toPath())
            return name
        }finally{stage.deleteRecursively()}
    }
    private fun apkIcon(file:File):ByteArray?{
        val pm=activity.packageManager
        val info=pm.getPackageArchiveInfo(file.absolutePath,0)?.applicationInfo?:return null
        info.sourceDir=file.absolutePath;info.publicSourceDir=file.absolutePath
        return drawablePng(info.loadIcon(pm))
    }
    // Resolve only an exact indexed file; never guess a public thumbnail filename.
    private fun systemThumbnail(file: File): android.graphics.Bitmap? {
        if (android.os.Build.VERSION.SDK_INT < 29) return null
        val ext = file.extension.lowercase()
        val video = ext in videoExtensions
        if (!video && ext !in imageExtensions) return null
        return runCatching {
            val resolver = activity.contentResolver
            val collection = if (video)
                android.provider.MediaStore.Video.Media.getContentUri("external")
            else android.provider.MediaStore.Images.Media.getContentUri("external")
            val columns = arrayOf("_id", "_size", "date_modified", "volume_name")
            val uri = resolver.query(collection, columns, "_data = ?", arrayOf(file.absolutePath), null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                if (cursor.getLong(1) != file.length() || cursor.getLong(2) != file.lastModified()/1000L) return@use null
                val id = cursor.getLong(0)
                val volume = cursor.getString(3) ?: return@use null
                if (cursor.moveToNext()) return@use null
                val base = if (video) android.provider.MediaStore.Video.Media.getContentUri(volume)
                    else android.provider.MediaStore.Images.Media.getContentUri(volume)
                android.content.ContentUris.withAppendedId(base,id)
            } ?: return null
            resolver.loadThumbnail(uri, Size(192,192), null)
        }.getOrNull()
    }

    internal fun thumbnailResponse(key: String): WebResourceResponse? = synchronized(thumbnailLocks[(key.hashCode() and Int.MAX_VALUE)%thumbnailLocks.size]) {
        thumbnailResponseLocked(key)
    }
    private fun thumbnailResponseLocked(key:String):WebResourceResponse?{
        val file = mediaFiles[key] ?: return null
        if (!mediaAllowed(file)) return null
        // Never return an old revision's bytes after a file was replaced or edited.
        if (!thumbnailVersionMatches(key,file)) {
            synchronized(thumbnails) { thumbnails.remove(key) }
            mediaFiles.remove(key,file)
            return null
        }
        val ext = file.extension.lowercase()
        // RPG resources may become readable immediately after a key is supplied.
        val canCooldown=ext !in setOf("rpgmvp","png_")
        fun failed():WebResourceResponse? {
            if(canCooldown&&!Thread.currentThread().isInterrupted)thumbnailCooldown.record(key)
            return null
        }
        var acquired=false
        try {
            val specialPng = ext in setOf("rpgmvp","png_","psd","psb","ipv")
            val png = specialPng || ext in setOf("png","webp","gif","apng","apk","xapk","apks")
            val mime = if(png) "image/png" else "image/jpeg"
            val cached = synchronized(thumbnails) { thumbnails.get(key) }
            if (cached != null) return WebResourceResponse(mime, null, ByteArrayInputStream(cached))
            // Provider access and decoding share the same low-memory concurrency budget.
            thumbnailDecodeSlots.acquire();acquired=true
            if(Thread.currentThread().isInterrupted||!thumbnailVersionMatches(key,file))return null
            // Keep provider thumbnails in RAM only, avoiding a second persistent copy.
            val shared = if (!specialPng && ext !in setOf("svg", "svgz", "apk", "xapk", "apks")) systemThumbnail(file) else null
            if (shared != null) {
                val bytes = try { ByteArrayOutputStream().use { output ->
                    if(shared.compress(if(png) android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG,81,output)) output.toByteArray() else ByteArray(0)
                } } finally { shared.recycle() }
                if (bytes.isNotEmpty() && thumbnailVersionMatches(key,file)) {
                    synchronized(thumbnails) { thumbnails.put(key,bytes) }
                    return WebResourceResponse(mime,null,ByteArrayInputStream(bytes))
                }
            }
            if (!thumbnailVersionMatches(key,file)) return null
            val privateCached = readThumb(key)?.also { bytes -> synchronized(thumbnails) { thumbnails.put(key,bytes) } }
            if (privateCached != null) return WebResourceResponse(mime, null, ByteArrayInputStream(privateCached))
            if(canCooldown&&thumbnailCooldown.blocked(key))return null
            if(ext in setOf("apk","xapk","apks")){
                val bytes=(if(ext!="apk")PandoraXapkPreview.icon(file,activity.cacheDir,::apkIcon)else apkIcon(file))?:return failed()
                if(bytes.isEmpty())return failed()
                if (!thumbnailVersionMatches(key,file)) return null
                saveThumb(key,bytes)
                return WebResourceResponse("image/png",null,ByteArrayInputStream(bytes))
            }
            if (ext == "svg" || ext == "svgz") return PandoraSvgPreview.response(file)?:failed()
            if(specialPng){
                val bytes=if(ext=="psd"||ext=="psb") PandoraPsdPreview.png(file,288)
                else if(ext=="ipv") {
                    val bitmap=android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(PandoraIpvPreview.read(file)))){decoder,info,_->
                        val factor=minOf(1.0,288.0/maxOf(info.size.width,info.size.height))
                        decoder.setTargetSize(maxOf(1,(info.size.width*factor).toInt()),maxOf(1,(info.size.height*factor).toInt()))
                        decoder.allocator=android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                    try{ByteArrayOutputStream().use{bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it);it.toByteArray()}}finally{bitmap.recycle()}
                }
                else runCatching{PandoraRpgImage.thumbnail(file)}.getOrElse{PandoraRpgImage.thumbnail(file,rpgSessionKeys[rpgKeyScope(file)] ?: throw it)}
                if(bytes.isEmpty())return failed()
                if (!thumbnailVersionMatches(key,file)) return null
                saveThumb(key,bytes)
                return WebResourceResponse(mime,null,ByteArrayInputStream(bytes))
            }
            val bitmap = when (if(file.name.endsWith(".fb2.zip",ignoreCase=true))"fb2" else file.extension.lowercase()) {
                "pdf","cbz","cbr","cb7","cbt","epub","docx","fb2" -> PandoraBookCover.render(file)?:return failed()
                "mp3","m4a","flac","ogg","opus" -> ThumbnailUtils.createAudioThumbnail(file,Size(192,192),null)
                in videoExtensions -> ThumbnailUtils.createVideoThumbnail(file, Size(192, 192), null)
                in imageExtensions -> ThumbnailUtils.createImageThumbnail(file, Size(192, 192), null)
                else -> return failed()
            }
            val bytes = try{ByteArrayOutputStream().use { output ->
                bitmap.compress(if(png)android.graphics.Bitmap.CompressFormat.PNG else android.graphics.Bitmap.CompressFormat.JPEG, 81, output)
                output.toByteArray()
            }}finally{bitmap.recycle()}
            if(bytes.isEmpty())return failed()
            if (!thumbnailVersionMatches(key,file)) return null
            saveThumb(key,bytes)
            return WebResourceResponse(mime, null, ByteArrayInputStream(bytes))
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt();return null
        } catch (_: Exception) {
            return failed()
        } catch (_: OutOfMemoryError){
            synchronized(thumbnails){thumbnails.evictAll()};return null
        } finally {if(acquired)thumbnailDecodeSlots.release()}
    }

    internal fun mediaResponse(key: String, rangeHeader: String? = null): WebResourceResponse? {
        val file = mediaFiles[key] ?: return null
        if (!mediaAllowed(file) || (file.extension.lowercase() !in imageExtensions &&
                file.extension.lowercase() !in videoExtensions)) return null
        return try {
            val ext = file.extension.lowercase()
            if (ext == "svg" || ext == "svgz") return PandoraSvgPreview.response(file)
            if (ext == "ipv") return WebResourceResponse("image/png",null,ByteArrayInputStream(PandoraIpvPreview.read(file)))
            if (ext == "psd" || ext == "psb") return WebResourceResponse(
                "image/png", null,
                ByteArrayInputStream(PandoraPsdPreview.png(file, 3000))
            )
            if (ext == "rpgmvp" || ext == "png_") {
                val keyValue = rpgSessionKeys[rpgKeyScope(file)]
                return WebResourceResponse("image/png", null,
                    ByteArrayInputStream(PandoraRpgImage.open(file, keyValue)))
            }
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase())
                ?: if (file.extension.lowercase() in videoExtensions) "video/mp4" else "image/jpeg"
            val total = file.length()
            val headers = mapOf("Accept-Ranges" to "bytes", "Content-Length" to total.toString())
            if (rangeHeader.isNullOrBlank()) {
                WebResourceResponse(mime, null, 200, "OK", headers, file.inputStream())
            } else {
                val range = Regex("""bytes=(\d*)-(\d*)""", RegexOption.IGNORE_CASE).matchEntire(rangeHeader.trim())
                val first = range?.groupValues?.get(1)?.toLongOrNull()
                val end = range?.groupValues?.get(2)?.toLongOrNull()
                val start = first ?: if (end != null && end > 0) (total - end).coerceAtLeast(0L) else -1L
                val last = if (first == null) total - 1 else minOf(total - 1, end ?: total - 1)
                if (range == null || start < 0 || start >= total || last < start) {
                    return WebResourceResponse(mime, null, 416, "Range Not Satisfiable",
                        mapOf("Accept-Ranges" to "bytes", "Content-Range" to "bytes */$total",
                            "Content-Length" to "0"), ByteArrayInputStream(ByteArray(0)))
                }
                val size = last - start + 1
                val input = FileInputStream(file)
                input.channel.position(start)
                val limited = object : FilterInputStream(input) {
                    var remaining = size
                    override fun read(): Int {
                        if (remaining <= 0) return -1
                        val read = super.read()
                        if (read >= 0) remaining--
                        return read
                    }
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        if (length == 0) return 0
                        if (remaining <= 0) return -1
                        val read = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
                        if (read > 0) remaining -= read
                        return read
                    }
                    override fun skip(n: Long): Long {
                        val skipped = super.skip(n.coerceIn(0L, remaining))
                        remaining -= skipped
                        return skipped
                    }
                    override fun available(): Int = minOf(super.available().toLong(), remaining).toInt()
                }
                WebResourceResponse(mime, null, 206, "Partial Content", mapOf(
                    "Accept-Ranges" to "bytes",
                    "Content-Range" to "bytes " + start + "-" + last + "/" + total,
                    "Content-Length" to size.toString()
                ), limited)
            }
        } catch (_: Exception) { null }
    }

    private fun moduleFolder(name:String):File{
        val root=rootFiles["Armazenamento interno"]?:error("Armazenamento interno indisponível.")
        val folder=File(root,"Documents/Pandora/"+name)
        require(PandoraPathPolicy.isChild(root.canonicalPath,folder.canonicalPath)){"Destino inválido."}
        return folder
    }
    private fun prepareModuleFolder(name:String):File=moduleFolder(name).also{
        require(it.isDirectory||it.mkdirs()){"Não foi possível preparar Documents/Pandora/"+name}
    }
    private fun conversionInputs(request:JSONObject):List<File>{
        val paths=request.optJSONArray("paths")?:JSONArray().put(request.getJSONArray("path"))
        require(paths.length() in 1..100){"Selecione até 100 arquivos por conversão."}
        val files=(0 until paths.length()).map{resolve(paths.getJSONArray(it))}
        require(files.map{it.canonicalPath}.distinct().size==files.size){"Seleção contém arquivos repetidos."}
        return files
    }
    private fun overlayFile(request:JSONObject):File?{
        val value=request.optJSONObject("overlay")?:return null
        val root=activity.cacheDir.canonicalFile
        val file=File(value.optString("path","")).canonicalFile
        require(file.parentFile==root&&file.name.startsWith("pandora-editor-overlay-")&&file.isFile&&!java.nio.file.Files.isSymbolicLink(file.toPath())){"Sobreposição fora do cache privado."}
        return file
    }
    private fun imageEditSpec(request:JSONObject):PandoraImageEditSpec{
        fun optionalInt(name:String)=if(request.has(name)&&!request.isNull(name))request.getInt(name)else null
        val crop=request.optJSONObject("crop")?.let{value->
            PandoraEditCrop(value.getDouble("left").toFloat(),value.getDouble("top").toFloat(),value.getDouble("right").toFloat(),value.getDouble("bottom").toFloat())
        }
        val strokeArray=request.optJSONArray("strokes")
        val strokes=if(strokeArray==null)emptyList()else{
            require(strokeArray.length()<=200){"Quantidade de traços excessiva."}
            var pointCount=0
            (0 until strokeArray.length()).map{index->
                val stroke=strokeArray.getJSONObject(index)
                val pointArray=stroke.getJSONArray("points")
                require(pointArray.length() in 1..5000){"Traçado de desenho inválido."}
                pointCount+=pointArray.length()
                require(pointCount<=20000){"Quantidade de pontos de desenho excessiva."}
                val points=(0 until pointArray.length()).map{pointIndex->
                    val point=pointArray.getJSONArray(pointIndex)
                    PandoraEditPoint(point.getDouble(0).toFloat(),point.getDouble(1).toFloat())
                }
                PandoraEditStroke(stroke.optInt("color",0xff000000.toInt()),stroke.getDouble("width").toFloat(),points)
            }
        }
        val focus=request.optInt("focus",0)
        val text=request.optJSONObject("text")?.let{value->PandoraEditText(
            value=value.optString("value",""),color=value.optInt("color",0xffffffff.toInt()),
            size=value.optDouble("size",0.08).toFloat(),x=value.optDouble("x",0.5).toFloat(),y=value.optDouble("y",0.5).toFloat()
        )}
        val sticker=request.optJSONObject("sticker")?.let{value->PandoraEditSticker(
            kind=value.optString("kind","circle"),color=value.optInt("color",0xffc6a45e.toInt()),
            x=value.optDouble("x",0.5).toFloat(),y=value.optDouble("y",0.5).toFloat(),scale=value.optDouble("scale",0.2).toFloat()
        )}
        val overlay=request.optJSONObject("overlay")?.let{value->PandoraEditOverlay(
            path=value.optString("path",""),x=value.optDouble("x",0.5).toFloat(),y=value.optDouble("y",0.5).toFloat(),
            scale=value.optDouble("scale",0.25).toFloat(),opacity=value.optInt("opacity",100)
        )}
        overlayFile(request)
        val spec=PandoraImageEditSpec(
            rotation=request.optInt("rotation",0),straighten=request.optInt("straighten",0),
            flipHorizontal=request.optBoolean("flipHorizontal",false),
            flipVertical=request.optBoolean("flipVertical",false),
            crop=crop,
            filter=request.optString("filter","none"),
            brightness=request.optInt("brightness",0),
            contrast=request.optInt("contrast",0),
            saturation=request.optInt("saturation",100),
            strokes=strokes,
            resizeWidth=optionalInt("resizeWidth"),
            resizeHeight=optionalInt("resizeHeight"),
            keepAspectRatio=request.optBoolean("keepAspectRatio",true),
            focus=focus,text=text,sticker=sticker,overlay=overlay
        )
        PandoraImageEditorEngine.validate(spec)
        return spec
    }
    private fun mutationPaths(command:String,request:JSONObject):List<String>{
        fun folder(key:String)=resolve(request.getJSONArray(key))
        fun names()=selected(request).map{it.canonicalPath}
        fun trashPaths(ids:List<String>)=trash.list().filter{it.id in ids}.flatMap{
            listOf(File(it.storedPath).canonicalPath,File(it.originalPath).canonicalPath)
        }
        return when(command){
            "create"->listOf(File(folder("folder"),checkName(request.getString("name"))).canonicalPath)
            "rename"->{
                val parent=folder("folder");val changes=request.getJSONArray("changes")
                (0 until changes.length()).flatMap{i->
                    val change=changes.getJSONObject(i)
                    listOf("old","name").map{File(parent,checkName(change.getString(it))).canonicalPath}
                }
            }
            "transfer"->{
                val sources=selected(request);val destination=folder("destination")
                sources.map{it.canonicalPath}+sources.map{File(destination,it.name).canonicalPath}
            }
            "archiveExtract"->{
                val sources=selected(request);val destination=folder("destination")
                sources.map{it.canonicalPath}+(if(request.optBoolean("separate",true))sources.map{File(destination,PandoraArchiveFormats.outputName(it)).canonicalPath}else listOf(destination.canonicalPath))
            }
            "folderCounts"->{val items=request.getJSONArray("paths");require(items.length() in 1..16){"Quantidade inválida."};(0 until items.length()).map{readFile(items.getJSONArray(it)).canonicalPath}}
            "archiveBrowse","archivePreview","archiveDirectory","archiveThumbnails","archiveOpen","archiveNested","archiveEncoding","archiveUnlock","archiveProperties","archiveSearch"->listOf(archiveFile(request.getJSONArray("path")).canonicalPath)
            "archiveEdit"->{
                val archive=resolve(request.getJSONArray("path"))
                val op=request.optString("operation")
                val inputs=if(op in setOf("add","moveLocal"))selected(request)else emptyList()
                listOf(archive.canonicalPath)+inputs.map{it.canonicalPath}+(if(op in setOf("copyZip","moveZip"))listOf(archiveFile(request.getJSONArray("sourceArchive")).canonicalPath)else emptyList())
            }
            "archiveVerify"->listOf(archiveFile(request.getJSONArray("path")).canonicalPath)
            "archiveExtractSelection"->{
                val destination=folder("destination");val names=request.getJSONArray("names")
                listOf(archiveFile(request.getJSONArray("path")).canonicalPath)+(0 until names.length()).map{File(destination,checkName(names.getString(it))).canonicalPath}
            }
            "archiveCreate"->{
                val destination=folder("folder");val inputs=selected(request)
                val ext=PandoraArchiveWriter.extension(request.optString("format","ZIP"))
                inputs.map{it.canonicalPath}+(if(request.optBoolean("individual",false))inputs.map{File(destination,checkName(it.name+ext)).canonicalPath}else listOf(File(destination,checkName(request.getString("name"))).canonicalPath))
            }
            "moduleAppBackup"->listOf(moduleFolder("Backup de Aplicativos").canonicalPath)
            "packageInstall","packageDetails"->listOf(archiveFile(request.getJSONArray("path")).canonicalPath)
            "musicTags"->{
                val items=request.optJSONArray("items")
                val sources=if(items==null)listOf(folder("path").canonicalPath)else{
                    require(items.length() in 1..100){"Selecione até 100 faixas."}
                    (0 until items.length()).map{resolve(items.getJSONObject(it).getJSONArray("path")).canonicalPath}
                        .also{require(it.distinct().size==it.size){"Seleção duplicada."}}
                }
                sources+moduleFolder("Músicas Editadas").canonicalPath
            }
            "moduleImageEdit"->conversionInputs(request).map{it.canonicalPath}+
                listOfNotNull(overlayFile(request)?.canonicalPath)+moduleFolder("Imagens Editadas").canonicalPath
            "moduleConvert"->conversionInputs(request).map{it.canonicalPath}+moduleFolder("Cópia de Conversão").canonicalPath
            "moduleExtract"->{
                val source=archiveFile(request.getJSONArray("path"))
                // Lock the destination root when extracting an inner archive.
                listOf(source.canonicalPath,moduleFolder("Compactados").canonicalPath)
            }
            "trash"->deleteSources(request).map{it.canonicalPath}
            "restore","erase"->trashPaths(listOf(request.getString("id")))
            "restoreBatch","trashEraseBatch"->{
                val items=request.getJSONArray("paths");require(items.length() in 1..5000){"Seleção inválida."}
                (0 until items.length()).flatMap{i->val (entry,relative)=trashTarget(items.getJSONArray(i));
                    val source=trash.stored(entry,relative).canonicalPath
                    if(command=="restoreBatch")listOf(source,originalTrashTarget(entry,relative).parentFile!!.canonicalPath)else listOf(source)
                }
            }
            "eraseBatch"->{val ids=request.getJSONArray("ids");trashPaths((0 until ids.length()).map{ids.getString(it)})}
            else->emptyList()
        }
    }

    @JavascriptInterface
    fun action(command:String,requestJson:String):String {
        val request=try{JSONObject(requestJson)}catch(e:Exception){return failureJson(e)}
        return try{
        val paths=mutationPaths(command,request)
        when {
            command in setOf("archiveBrowse","archivePreview","archiveDirectory","archiveThumbnails","archiveOpen","archiveList","archiveNested","archiveProperties","archiveSearch") ->
                pathLocks.withReadPaths(if(command=="archiveList")listOf(readFile(request.getJSONArray("path")).canonicalPath)else paths){executeAction(command,request)}
            command=="transfer"&&!request.optBoolean("move",false) -> {
                val count=request.getJSONArray("names").length()
                pathLocks.withAccess(paths.take(count),paths.drop(count)){executeAction(command,request)}
            }
            command=="archiveCreate" -> {
                val count=request.getJSONArray("names").length()
                pathLocks.withAccess(paths.take(count),paths.drop(count)){executeAction(command,request)}
            }
            command in setOf("moduleConvert","moduleImageEdit","musicTags") -> pathLocks.withAccess(paths.dropLast(1),paths.takeLast(1)){executeAction(command,request)}
            command in setOf("archiveVerify","folderCounts","packageInstall","packageDetails") -> pathLocks.withReadPaths(paths){executeAction(command,request)}
            command=="archiveEdit" -> if(request.optString("operation") in setOf("moveZip","moveLocal"))pathLocks.withPaths(paths){executeAction(command,request)}else pathLocks.withAccess(paths.drop(1),paths.take(1)){executeAction(command,request)}
            command=="archiveExtractSelection" -> if(request.optBoolean("move",false))pathLocks.withPaths(paths){executeAction(command,request)}else pathLocks.withAccess(paths.take(1),paths.drop(1)){executeAction(command,request)}
            else -> pathLocks.withPaths(paths){executeAction(command,request)}
        }
        }catch(e:Exception){
            if(command=="transfer")transferPreflightFailure(e,request)else failureJson(e)
        }
    }

    /** Build a new grant-scoped intent for each chooser action. No implicit
     * launch occurs while enumerating installed handlers. */
    private fun chooserIntent(request:JSONObject):Intent{
        val mode=request.getString("mode")
        require(mode=="open"||mode=="share"){"Ação inválida."}
        val files=if(mode=="open")listOf(readFile(request.getJSONArray("path")))else selected(request)
        require(files.isNotEmpty()&&files.size<=1000&&files.all{it.isFile&&it.canRead()}){"Selecione arquivos legíveis; compacte as pastas antes de compartilhar."}
        val uris=ArrayList(files.map{FileProvider.getUriForFile(activity,activity.packageName+".files",it)})
        val types=files.map{MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.extension.lowercase())?:"application/octet-stream"}
        val mime=if(types.distinct().size==1)types.first()else if(types.map{it.substringBefore('/')}.distinct().size==1)types.first().substringBefore('/')+"/*"else "*/*"
        val intent=when{
            mode=="open"->Intent(Intent.ACTION_VIEW).apply{setDataAndType(uris.first(),mime)}
            uris.size==1->Intent(Intent.ACTION_SEND).apply{type=mime;putExtra(Intent.EXTRA_STREAM,uris.first())}
            else->Intent(Intent.ACTION_SEND_MULTIPLE).apply{type=mime;putParcelableArrayListExtra(Intent.EXTRA_STREAM,uris)}
        }
        intent.clipData=android.content.ClipData.newRawUri("Pandora",uris.first()).apply{
            for(uri in uris.drop(1))addItem(android.content.ClipData.Item(uri))
        }
        return intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    private fun chooserHandlers(intent:Intent):List<android.content.pm.ResolveInfo>{
        val pm=activity.packageManager
        return pm.queryIntentActivities(intent,android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .filter{it.activityInfo?.let{a->a.exported&&a.enabled&&a.packageName!=activity.packageName}==true}
            .distinctBy{it.activityInfo.packageName+"/"+it.activityInfo.name}
            .sortedBy{it.loadLabel(pm).toString().lowercase()}
    }
    private fun executeAction(command: String, request: JSONObject): String {
        return try {
        when (command) {
            "selectionStats"->properties(request.getJSONArray("paths").toString())
            "selectionDetails"->{
                val paths=request.getJSONArray("paths")
                val result=JSONObject(properties(paths.toString()))
                if(result.optBoolean("ok")&&paths.length()==1){
                    result.put("metadata",JSONObject(metadata(paths.getJSONArray(0).toString())))
                }
                result.toString()
            }
            "moduleIndex"->{
                val scanId=request.getString("scanId")
                require(scanId.matches(Regex("[a-zA-Z0-9_-]{1,40}"))){"Identificador inválido."}
                val snapshot=PandoraIndexSnapshot<JSONObject>(scanId,180)
                synchronized(indexSnapshotLock){check(!closed);moduleSnapshot?.release();moduleSnapshot=snapshot}
                PandoraModuleIndex.scan(activity,rootFiles,::registerThumbnail,snapshot::add)
            }
            "moduleMetadata"->{
                val paths=request.getJSONArray("paths")
                require(paths.length() in 1..60){"Selecione até 60 mídias para análise."}
                val result=JSONArray()
                for(i in 0 until paths.length()){
                    if(Thread.currentThread().isInterrupted)break
                    val path=paths.getJSONArray(i)
                    val metadata=runCatching{
                        val file=resolve(path)
                        require(file.isFile&&file.canRead()&&fileType(file) in setOf("audio","video"))
                        val details=PandoraModuleIndex.inspect(file)
                        if(request.optBoolean("editableTags")&&file.extension.equals("mp3",true)){
                            PandoraMusicTags.editableFields(file).forEach{(key,value)->details.put(key,value)}
                        }
                        details
                    }.getOrNull()
                    result.put(JSONObject().put("path",path).put("metadata",metadata?:JSONObject.NULL))
                }
                JSONObject().put("ok",true).put("items",result).toString()
            }
            "musicTags"->{
                val items=request.optJSONArray("items")
                val fields=request.getJSONObject("fields")
                val edits=fields.keys().asSequence().associateWith{fields.getString(it)}
                val cover=if(request.has("cover")){
                    val encoded=request.getString("cover")
                    require(encoded.length<=2800000){"Capa muito grande."}
                    android.util.Base64.decode(encoded,android.util.Base64.DEFAULT).also{bytes->
                        if(bytes.isNotEmpty()){
                            val options=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
                            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
                            require(options.outWidth in 1..4096 && options.outHeight in 1..4096){"Use uma imagem de até 4096 × 4096."}
                        }
                    }
                }else null
                fun checkedSource(item:JSONObject):File{
                    val source=resolve(item.getJSONArray("path"))
                    require(source.extension.equals("mp3",true)&&source.isFile&&source.canRead()){"MP3 indisponível."}
                    require(source.lastModified()==item.getLong("modified")&&source.length()==item.getLong("size")){"A faixa foi alterada. Atualize a lista."}
                    return source
                }
                if(items==null){
                    val source=checkedSource(request)
                    PandoraOperation.total(1);PandoraOperation.item(source.name,source.length())
                    val target=PandoraMusicTags.copy(source,prepareModuleFolder("Músicas Editadas"),edits,cover)
                    PandoraOperation.next()
                    runCatching{android.media.MediaScannerConnection.scanFile(activity,arrayOf(target.path),null,null)}
                    JSONObject().put("ok",true).put("path",relativeStoragePath(target))
                        .put("message","Cópia salva em Documents/Pandora/Músicas Editadas/"+target.name).toString()
                }else{
                    require(items.length() in 1..100){"Selecione até 100 faixas."}
                    val first=if(request.has("firstTrack"))request.getInt("firstTrack")else null
                    require(PandoraMusicTags.batchFields(edits,first,0).isNotEmpty()||cover!=null){"Nenhuma alteração selecionada."}
                    val output=prepareModuleFolder("Músicas Editadas")
                    val outputs=mutableListOf<String>();val errors=mutableListOf<String>()
                    PandoraOperation.total(items.length())
                    for(i in 0 until items.length()){
                        if(PandoraOperation.current.get()?.cancelled==true||Thread.currentThread().isInterrupted)break
                        val item=items.getJSONObject(i)
                        var name="Faixa "+(i+1)
                        try{
                            val source=checkedSource(item);name=source.name
                            PandoraOperation.item(name,source.length())
                            val target=PandoraMusicTags.copy(source,output,PandoraMusicTags.batchFields(edits,first,i),cover)
                            outputs.add(target.name)
                            runCatching{android.media.MediaScannerConnection.scanFile(activity,arrayOf(target.path),null,null)}
                        }catch(e:OperationCancelled){break}
                        catch(e:Exception){errors.add(name+": "+PandoraStorageErrors.describe(e))}
                        catch(_:OutOfMemoryError){errors.add(name+": Memória insuficiente.");break}
                        finally{PandoraOperation.next()}
                    }
                    if(outputs.size<items.length()&&errors.isEmpty())errors.add("Operação incompleta; cópias concluídas mantidas.")
                    if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; cópias concluídas mantidas.")
                    JSONObject().put("ok",errors.isEmpty()&&outputs.size==items.length()).put("completed",outputs.size)
                        .put("outputs",JSONArray(outputs)).put("errors",JSONArray(errors))
                        .put("message",outputs.size.toString()+"/"+items.length()+" salvo(s) · Documents/Pandora/Músicas Editadas").toString()
                }
            }
            "moduleImageEdit"->{
                val inputs=conversionInputs(request)
                val composed=request.optString("mode")=="composed"
                val spec=if(composed)imageEditSpec(request)else null
                val ext=request.optString("ext","png");val quality=request.optInt("quality",90)
                val folder=prepareModuleFolder("Imagens Editadas")
                val cap=PandoraMediaBudget.imagePixels(memoryInfo.memoryClass,memoryInfo.isLowRamDevice).toLong()/2
                val outputs=mutableListOf<String>();val outputPaths=mutableListOf<String>();val errors=mutableListOf<String>()
                PandoraOperation.total(inputs.size)
                if(composed){
                    require(inputs.size==1){"Edição individual necessária."}
                    val source=inputs.single()
                    try{
                        val target=PandoraImageEditorEngine.applyComposed(source,folder,spec!!,ext,quality,cap)
                        outputs.add(target.name);outputPaths.add(target.canonicalPath)
                        runCatching{android.media.MediaScannerConnection.scanFile(activity,arrayOf(target.path),null,null)}
                    }catch(e:OperationCancelled){errors.add("Cancelado.")}
                    catch(e:Exception){errors.add(source.name+": "+PandoraStorageErrors.describe(e))}
                    catch(_:OutOfMemoryError){errors.add(source.name+": Memória insuficiente.")}
                    finally{PandoraOperation.next()}
                }else{
                    val mode=request.getString("mode");val limit=request.optInt("limit",1920)
                    val brightness=request.optInt("brightness",0);val contrast=request.optInt("contrast",0);val saturation=request.optInt("saturation",100)
                    PandoraImageEdit.checkColor(brightness,contrast,saturation)
                    require(mode in PandoraImageEdit.modes&&ext in setOf("png","jpg")&&limit in 128..4096&&quality in 1..100){"Configuração inválida."}
                    require(mode=="resize"||inputs.size==1){"Edição individual necessária."}
                    for(source in inputs){
                        if(PandoraOperation.current.get()?.cancelled==true||Thread.currentThread().isInterrupted)break
                        try{
                            val target=PandoraImageEdit.apply(source,folder,mode,limit,ext,quality,cap,brightness,contrast,saturation)
                            outputs.add(target.name);outputPaths.add(target.canonicalPath)
                        }catch(e:OperationCancelled){break}
                        catch(e:Exception){errors.add(source.name+": "+PandoraStorageErrors.describe(e))}
                        catch(_:OutOfMemoryError){errors.add(source.name+": Memória insuficiente.");break}
                        finally{PandoraOperation.next()}
                    }
                }
                if(outputs.size<inputs.size&&errors.isEmpty())errors.add("Operação incompleta; cópias concluídas mantidas.")
                if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; cópias concluídas mantidas.")
                JSONObject().put("ok",errors.isEmpty()&&outputs.size==inputs.size).put("completed",outputs.size)
                    .put("outputs",JSONArray(outputs)).put("outputPaths",JSONArray(outputPaths)).put("errors",JSONArray(errors))
                    .put("message",outputs.size.toString()+"/"+inputs.size+" salvo(s) · Documents/Pandora/Imagens Editadas"+if(errors.isEmpty())""else " · "+errors.size+" falha(s)").toString()
            }
            "moduleConvert"->{
                val inputs=conversionInputs(request)
                val kind=request.getString("conversion")
                require(kind in PandoraModuleConversion.conversions){"Conversão indisponível."}
                val output=prepareModuleFolder("Cópia de Conversão")
                val cap=PandoraMediaBudget.imagePixels(memoryInfo.memoryClass,memoryInfo.isLowRamDevice).toLong()
                val documentary=kind in PandoraConversionDocuments.kinds
                val expected=if(documentary)1 else inputs.size
                val errors=mutableListOf<String>();val outputs=mutableListOf<String>()
                PandoraOperation.total(expected)
                if(documentary){
                    try{
                        val target=PandoraConversionDocuments.convert(inputs,output,kind,cap)
                        outputs.add(target.name)
                    }catch(e:Exception){errors.add("Documento: "+PandoraStorageErrors.describe(e))}
                    catch(_:OutOfMemoryError){errors.add("Documento: Memória insuficiente para converter.")}
                    finally{PandoraOperation.next()}
                }else for(file in inputs){
                    if(PandoraOperation.current.get()?.cancelled==true)break
                    try{
                        val target=PandoraModuleConversion.convert(file,output,kind,cap,request.optInt("jpegQuality",95).coerceIn(1,100)){viewerRpg(it)}
                        outputs.add(target.name)
                    }catch(e:Exception){errors.add(file.name+": "+PandoraStorageErrors.describe(e))}
                    catch(_:OutOfMemoryError){errors.add(file.name+": Memória insuficiente para converter.");break}
                    finally{PandoraOperation.next()}
                }
                if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; resultados já concluídos foram mantidos.")
                if(outputs.size<expected&&errors.isEmpty())errors.add("Conversão incompleta.")
                JSONObject().put("ok",errors.isEmpty()&&outputs.size==expected).put("completed",outputs.size).put("outputs",JSONArray(outputs))
                    .put("errors",JSONArray(errors)).put("message",outputs.size.toString()+"/"+expected+" convertido(s) · Documents/Pandora/Cópia de Conversão"+if(errors.isEmpty())""else " · "+errors.size+" falha(s)").toString()
            }
            "moduleExtract"->{
                val parent=archiveFile(request.getJSONArray("path"))
                val source=if(request.has("entry")){
                    checkArchiveRevision(parent,request.optString("revision",""))
                    PandoraArchiveAccess.materialize(activity.cacheDir,parent,request.getString("entry"))
                }else parent
                require(source.isFile&&source.canRead()&&PandoraArchiveFormats.supportsName(source.name)){"Formato indisponível para extração interna."}
                val remove=request.optBoolean("trashOriginal",false)&&!request.has("entry")&&!isNested(request.getJSONArray("path"))
                val viaSaf=if(remove)saf.useSaf(source.parentFile?:error("Origem inválida."))else false
                val dest=prepareModuleFolder("Compactados")
                val result=PandoraZipOperations.extract(listOf(source),dest,true)
                if(remove&&result.optBoolean("ok")){
                    val trashResult=runCatching{trash.moveToTrash(listOf(source),if(viaSaf){f:File->saf.delete(f)}else null)}
                    val removed=trashResult.getOrNull()?.succeeded==1
                    result.put("message",result.optString("message")+if(removed)" Original enviado à Lixeira."else " Original mantido ou parcialmente removido; confira a Lixeira.")
                }
                result.toString()
            }
            "moduleAppDetails"->PandoraAppPackages.details(activity,request.getString("package")).toString()
            "moduleAppBackup"->{
                val file=PandoraAppPackages.backup(activity,request.getString("package"),prepareModuleFolder("Backup de Aplicativos"))
                success("Backup salvo em Documents/Pandora/Backup de Aplicativos/"+file.name)
            }
            "packageDetails","packageInstall"->{
                val source=archiveFile(request.getJSONArray("path"))
                val file=if(request.has("entry")){
                    checkArchiveRevision(source,request.optString("revision",""))
                    PandoraArchiveAccess.materialize(activity.cacheDir,source,request.getString("entry"))
                }else source
                require(file.isFile&&file.canRead()&&file.extension.lowercase() in setOf("apk","xapk","apks")){"Pacote indisponível."}
                if(command=="packageDetails")return PandoraAppPackages.packageDetails(activity,file).toString()
                if(!activity.packageManager.canRequestPackageInstalls()){
                    activity.runOnUiThread{runCatching{activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.packageName)))}}
                    JSONObject().put("ok",false).put("message","Autorize a instalação desta fonte no Android e tente novamente.").toString()
                }else success(PandoraAppPackages.installBundle(activity,file,request.optBoolean("apkOnly",false)))
            }
            "moduleApps"->{
                val pm=activity.packageManager
                val apps=JSONArray()
                val visible=pm.getInstalledPackages(0).mapNotNull { info ->
                    val app=info.applicationInfo?:return@mapNotNull null
                    info to app
                }.sortedBy { (_,app)->pm.getApplicationLabel(app).toString().lowercase() }.take(3000)
                for((info,app) in visible){
                    val label=pm.getApplicationLabel(app).toString()
                    val version=info.versionName.orEmpty()
                    apps.put(JSONObject().put("package",app.packageName).put("name",label).put("version",version)
                        .put("system",(app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM)!=0)
                        .put("launchable",pm.getLaunchIntentForPackage(app.packageName)!=null).put("icon",registerAppIcon(app.packageName)))
                }
                JSONObject().put("ok",true).put("apps",apps).toString()
            }
            "moduleAppOpen","moduleAppInfo"->{
                val pkg=request.getString("package")
                require(pkg.length<=255&&pkg.matches(Regex("[A-Za-z0-9_.]+"))){"Pacote inválido."}
                activity.packageManager.getApplicationInfo(pkg,0)
                val intent=if(command=="moduleAppOpen")activity.packageManager.getLaunchIntentForPackage(pkg)?:error("Aplicativo sem tela de abertura.")
                    else Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+pkg))
                activity.runOnUiThread{runCatching{activity.startActivity(intent)}.onFailure{Toast.makeText(activity,"Não foi possível abrir.",Toast.LENGTH_SHORT).show()}}
                success("Abrindo aplicativo.")
            }
            "mediaIndexProgressive" -> {
                val scanId=request.getString("scanId")
                require(scanId.matches(Regex("[a-zA-Z0-9_-]{1,40}"))){"Identificador inválido."}
                val snapshot=PandoraIndexSnapshot<JSONArray>(scanId,200)
                synchronized(indexSnapshotLock){check(!closed);gallerySnapshot?.release();gallerySnapshot=snapshot}
                PandoraMediaIndex.progressive(activity,rootFiles,::registerThumbnail,snapshot::add)
            }
            "mediaIndexCached" -> PandoraMediaIndex.cachedPreview(activity,rootFiles,::registerThumbnail)
            "mediaIndex" -> PandoraMediaIndex.preview(activity, rootFiles, ::registerThumbnail)
            "mediaIndexFull" -> PandoraMediaIndex.full(
                activity, rootFiles, ::registerThumbnail,
                request.optBoolean("force", false)
            )
            "create" -> {
                val folder = resolve(request.getJSONArray("folder"))
                require(folder.isDirectory){"Pasta indisponível."}
                val name = checkName(request.getString("name"))
                val kind=request.getString("kind")
                val content=request.optString("content","")
                if(saf.useSaf(folder))saf.create(folder,name,kind,content)
                else PandoraLocalCreate.create(folder,name,kind,content)
                success("Criado: $name")
            }
            "rename" -> {
                val folder = resolve(request.getJSONArray("folder"))
                val changes = request.getJSONArray("changes")
                require(changes.length() in 1..5000) { "Quantidade de alterações inválida." }
                val plan = (0 until changes.length()).map { i ->
                    val change = changes.getJSONObject(i)
                    val original = File(folder, checkName(change.getString("old")))
                    val target = File(folder, checkName(change.getString("name")))
                    require(original.exists()) { "Arquivo original não encontrado." }
                    if(change.has("modified")||change.has("size")){
                        require(original.isFile&&original.lastModified()==change.getLong("modified")&&original.length()==change.getLong("size")){
                            "O arquivo foi alterado. Atualize a lista."
                        }
                    }
                    RenamePlan(original, target)
                }
                val prior=plan.filter{it.source.isFile}.associate{it.source.name to PandoraReading.key(it.source)}
                val lyricDirectory=File(activity.filesDir,"music-lyrics")
                val lyricMoves=plan.filter{it.source.isFile&&it.source!=it.target}.map{it.source.canonicalPath to it.target}
                val message=if(saf.useSaf(folder))saf.rename(folder,plan)else BatchRename.apply(plan)
                PandoraReading.relocate(activity,prior,plan.associate{it.source.name to it.target.name},folder)
                val lyricWarnings=lyricMoves.count{(oldCanonical,target)->
                    if(File(oldCanonical).exists()||!target.isFile)return@count false
                    runCatching{PandoraLyrics.relocateImported(lyricDirectory,oldCanonical,target)}.exceptionOrNull()!=null
                }
                success(message+if(lyricWarnings>0)" $lyricWarnings letra(s) importada(s) permanece(ram) no vínculo anterior."else "")
            }
            "transfer" -> {
                val sources = try{selected(request)}catch(e:Exception){return transferPreflightFailure(e,request)}
                val destination = try{resolve(request.getJSONArray("destination"))}catch(e:Exception){return transferPreflightFailure(e,request)}
                val move = request.optBoolean("move", false)
                val prior=if(move)sources.filter{it.isFile}.associate{it.name to PandoraReading.key(it)}else emptyMap()
                val lyricDirectory=File(activity.filesDir,"music-lyrics")
                val lyricSources=if(move)sources.filter{it.isFile}.map{it.name to it.canonicalPath}else emptyList()
                val report = try{saf.transfer(sources,destination,move)}catch(e:Exception){return transferPreflightFailure(e,request)}
                if(move)PandoraReading.relocate(activity,prior,report.destinations,destination)
                val lyricWarnings=if(move)lyricSources.count{(name,oldCanonical)->
                    val destName=report.destinations[name]?:return@count false
                    runCatching{PandoraLyrics.relocateImported(lyricDirectory,oldCanonical,File(destination,destName))}.exceptionOrNull()!=null
                }else 0
                JSONObject().put("ok", report.errors.isEmpty())
                    .put("completed", report.completed)
                    .put("message", report.summary()+if(lyricWarnings>0)" $lyricWarnings letra(s) importada(s) permanece(ram) no vínculo anterior."else "")
                    .put("errors",JSONArray(report.errors)).put("retryNames",JSONArray(report.retryNames)).put("destinations",JSONObject(report.destinations)).toString()
            }
            "documentViewer" -> {
                val requested = request.getJSONArray("path")
                val file = readFile(requested)
                require(file.isFile && file.canRead()) { "Arquivo inacessível." }
                val mode = request.optString("mode","auto")
                val kind = PandoraDocumentFormats.kind(file.name, mode)
                    ?: error("Formato sem visualizador interno.")
                val queue = if(kind=="audio" && requested.optString(0)!="Lixeira"){
                    val raw=request.optJSONArray("queue")
                    val paths=mutableListOf<File>()
                    if(raw!=null)for(i in 0 until minOf(raw.length(),500)){
                        val candidate=runCatching{readFile(raw.getJSONArray(i))}.getOrNull()
                        if(candidate!=null&&candidate.isFile&&candidate.canRead()&&
                            (PandoraDocumentFormats.kind(candidate.name)=="audio"||fileType(candidate)=="audio"))paths.add(candidate)
                    }
                    if(file !in paths)paths.add(0,file)
                    paths.distinct()
                }else if(kind in setOf("cbz","pdf","epub","docx","fb2","text") && requested.optString(0)!="Lixeira"){
                    val raw=request.optJSONArray("queue")
                    if(raw!=null&&raw.length()>0){
                        val paths=mutableListOf<File>()
                        for(i in 0 until minOf(raw.length(),500)){
                            val candidate=runCatching{readFile(raw.getJSONArray(i))}.getOrNull()
                            if(candidate!=null&&candidate.isFile&&candidate.canRead()&&PandoraDocumentFormats.kind(candidate.name)==kind)paths.add(candidate)
                        }
                        if(file !in paths)paths.add(0,file)
                        PandoraDocumentFormats.queueWindow(paths,file)
                    }else if(kind!="text")PandoraDocumentFormats.documentQueue(file.parentFile,file,kind)
                    else listOf(file)
                }else listOf(file)
                val token=PandoraDocumentSessions.put(PandoraDocumentSession(queue,queue.indexOf(file).coerceAtLeast(0),kind,shuffle=if(request.has("shuffle"))request.getBoolean("shuffle") else null))
                activity.runOnUiThread{
                    if(!activity.isFinishing&&!activity.isDestroyed)
                        { (activity as? PandoraWebActivity)?.returningFromInternalViewer=true
                          activity.startActivity(Intent(activity,PandoraDocumentActivity::class.java).putExtra("session",token)) }
                    else PandoraDocumentSessions.take(token)
                }
                success("Abrindo visualizador.")
            }
            "mediaViewer" -> {
                val items = request.getJSONArray("items")
                require(items.length() in 1..20000) { "Lista de mídia muito grande." }
                val index = request.getInt("index")
                require(index in 0 until items.length()) { "Posição inválida." }
                val paths = (0 until items.length()).map { items.getJSONArray(it).toString() }
                if(isArchivePath(paths[index])){
                    val (source,entry)=archiveSource(JSONArray(paths[index]))
                    pathLocks.withReadPaths(listOf(source.canonicalPath)){PandoraArchiveBrowser.requireFileEntry(source,entry)}
                }else viewerFile(paths[index])
                val token = PandoraMediaSessions.put(PandoraMediaSession(this, paths, index,request.optBoolean("playQueue",false)))
                activity.runOnUiThread {
                    if (!activity.isFinishing && !activity.isDestroyed)
                        { (activity as? PandoraWebActivity)?.returningFromInternalViewer=true
                          activity.startActivity(Intent(activity, PandoraMediaActivity::class.java).putExtra("session", token)) }
                    else PandoraMediaSessions.take(token)
                }
                success("Abrindo mídia.")
            }
            "rpgImagePrepare" -> {
                val file = resolve(request.getJSONArray("path"))
                require(file.extension.lowercase() in setOf("rpgmvp", "png_")) {
                    "Formato inválido."
                }
                if (PandoraRpgImage.isPlainPng(file)) {
                    success("Recurso PNG pronto para abrir.")
                } else {
                    val key = rpgSessionKeys[rpgKeyScope(file)]
                    if (key != null && runCatching {
                        PandoraRpgImage.decode(file, key)
                    }.isSuccess) {
                        success("Recurso autorizado pronto para abrir.")
                    } else {
                        JSONObject().put("ok", false).put("needsKey", true)
                            .put("message", "Informe a chave do projeto uma vez para abrir estas imagens.")
                            .toString()
                    }
                }
            }
            "rpgImageKey" -> {
                val file = resolve(request.getJSONArray("path"))
                val keyValue = request.getString("key")
                // Validate the actual resource before accepting the key.
                PandoraRpgImage.decode(file, keyValue)
                rpgSessionKeys[rpgKeyScope(file)] = keyValue
                success("Chave autorizada para as imagens deste projeto durante a sessão.")
            }
            "archiveThumbnails" -> {
                val source=archiveFile(request.getJSONArray("path"));checkArchiveRevision(source,request.optString("revision",""))
                PandoraArchiveBrowser.thumbnails(source,request.getJSONArray("entries")).toString()
            }
            "archiveUnlock" -> {
                val file=archiveFile(request.getJSONArray("path"))
                PandoraArchiveFormats.unlock(file,request.getString("password").toCharArray())
                success("Senha validada nesta sessão.")
            }
            "archiveEncoding" -> {
                val file=archiveFile(request.getJSONArray("path"))
                PandoraArchiveEncoding.set(file,request.getString("encoding"))
                PandoraArchiveBrowser.invalidate()
                success("Codificação alterada.")
            }
            "archiveNested" -> {
                val path=request.getJSONArray("path")
                val depth=archiveDepth(path)+1
                require(depth<=3){"Limite de três níveis de ZIPs internos."}
                val source=archiveFile(path)
                checkArchiveRevision(source,request.optString("revision",""))
                val entry=request.getString("entry")
                require(PandoraArchiveFormats.supportsName(entry)){"Selecione um compactado ou pacote interno."}
                require(nestedZips.size<24){"Limite de ZIPs internos nesta sessão. Reinicie o aplicativo para liberar."}
                val file=PandoraArchiveAccess.materialize(activity.cacheDir,source,entry)
                // Verify the central directory before exposing the handle.
                PandoraArchiveBrowser.directory(file,"",0)
                val token=java.util.UUID.randomUUID().toString()
                nestedZips[token]=NestedZip(file,depth)
                JSONObject().put("ok",true).put("path",JSONArray().put("@nested").put(token)).toString()
            }
            "pspPlayback" -> {
                val output=if(request.has("archivePath")){
                    val source=archiveFile(request.getJSONArray("archivePath"))
                    pathLocks.withReadPaths(listOf(source.canonicalPath)){
                        checkArchiveRevision(source,request.optString("revision",""))
                        val input=PandoraArchiveAccess.materialize(activity.cacheDir,source,request.getString("entry"))
                        PandoraPspMedia.prepare(activity.cacheDir,input)
                    }
                }else{
                    val source=readFile(request.getJSONArray("path"))
                    pathLocks.withReadPaths(listOf(source.canonicalPath)){PandoraPspMedia.prepare(activity.cacheDir,source)}
                }
                openPspPreview(output)
                success("Prévia PSP preparada.")
            }
            "archiveOpen" -> {
                val source=archiveFile(request.getJSONArray("path"))
                checkArchiveRevision(source,request.optString("revision",""))
                val entry=request.getString("entry")
                val file=PandoraArchiveAccess.materialize(activity.cacheDir,source,entry)
                if(file.extension.equals("apk",true)){
                    require(request.optBoolean("install",false)){"Escolha Instalar explicitamente ou explore o pacote."}
                    val uri=FileProvider.getUriForFile(activity,activity.packageName+".files",file)
                    val intent=Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    activity.runOnUiThread{
                        try{activity.startActivity(intent)}
                        catch(e:Exception){Toast.makeText(activity,e.message?:"Instalador indisponível.",Toast.LENGTH_LONG).show()}
                    }
                }else{
                    val kind=PandoraDocumentFormats.kind(file.name)?:error("Formato sem visualizador interno; extraia para abrir externamente.")
                    val token=PandoraDocumentSessions.put(PandoraDocumentSession(listOf(file),0,kind))
                    activity.runOnUiThread{
                        if(!activity.isFinishing&&!activity.isDestroyed){(activity as? PandoraWebActivity)?.returningFromInternalViewer=true;activity.startActivity(Intent(activity,PandoraDocumentActivity::class.java).putExtra("session",token))}
                        else PandoraDocumentSessions.take(token)
                    }
                }
                success("Abrindo arquivo interno.")
            }
            "archiveEdit" -> {
                val archive=resolve(request.getJSONArray("path"))
                val destinationSaf=saf.useSaf(archive.parentFile?:error("Pasta indisponível."))
                require(!PandoraArchiveFormats.special(archive)&&PandoraArchiveEncoding.name(archive)=="UTF-8"){"ZIP protegido ou somente leitura."}
                val op=request.getString("operation")
                val raw=request.optJSONArray("entries")?:JSONArray()
                val names=(0 until raw.length()).map{raw.getString(it)}
                val inputs=if(op in setOf("add","moveLocal"))selected(request)else emptyList()
                val folder=request.optString("internalFolder","")
                fun checkRevision(file:File,key:String){
                    val expected=request.optString(key,"")
                    require(expected.isEmpty()||expected==PandoraArchiveFormats.revision(file)){"O ZIP mudou desde a seleção. Atualize e selecione novamente."}
                }
                checkRevision(archive,"revision")
                val backups=mutableListOf<String>()
                fun editTarget(target:File,viaSaf:Boolean,action:(File)->Int):Int{
                    if(!viaSaf)return action(target)
                    val result=saf.editZip(target,action)
                    result.backup?.let{backups.add(it)}
                    return result.changed
                }
                val conflict=request.optString("conflict","fail")
                require(conflict in setOf("fail","keep","skip")){"Conflito inválido."}
                fun prepare(files:List<File>,moving:Boolean):Pair<List<File>,Map<String,String>>{
                    val occupied=PandoraArchiveBrowser.children(archive,folder,0,50000).items.map{it.name}.toMutableSet()
                    val accepted=mutableListOf<File>()
                    val aliases=linkedMapOf<String,String>()
                    for(file in files){
                        if(file.name in occupied){
                            if(conflict=="skip"&&!moving)continue
                            require(conflict=="keep"){"Já existe "+file.name+" no ZIP. Escolha manter ambos."}
                        }
                        aliases[file.name]=PandoraArchiveManagement.uniqueName(file.name,file.isDirectory,occupied)
                        accepted.add(file)
                    }
                    return accepted to aliases
                }
                val changed=if(op=="moveLocal"){
                    require(inputs.isNotEmpty()&&inputs.distinctBy{it.canonicalPath}.size==inputs.size){"Seleção inválida."}
                    require(inputs.none{PandoraPathPolicy.isInside(it.canonicalPath,archive.canonicalPath)}){"A origem contém o ZIP de destino."}
                    require(inputs.none{saf.useSaf(it.parentFile?:error("Origem inválida."))}){"Mover de pasta comum no SD via SAF ainda não disponível. Use copiar."}
                    val (chosen,aliases)=prepare(inputs,true)
                    val snapshots=chosen.associateWith{PandoraArchiveManagement.snapshot(it)}
                    val copied=editTarget(archive,destinationSaf){target->
                        PandoraArchiveEditor.edit(target,folder,"add",emptyList(),inputs=chosen,aliases=aliases)
                    }
                    var removed=0
                    try{
                        for(file in chosen)PandoraArchiveManagement.verifyRoot(archive,folder,aliases.getValue(file.name),snapshots.getValue(file))
                        for(file in chosen){PandoraArchiveManagement.removeVerified(file,snapshots.getValue(file));removed++}
                    }catch(err:Exception){
                        return JSONObject().put("ok",false).put("partial",true).put("completed",copied).put("removed",removed)
                            .put("backups",JSONArray(backups)).put("message","ZIP atualizado; "+removed+" origem(ns) removida(s). Confira os itens restantes e eventuais backups. "+PandoraStorageErrors.describe(err)).toString()
                    }
                    copied
                }else if(op in setOf("copyZip","moveZip")){
                    val source=archiveFile(request.getJSONArray("sourceArchive"))
                    require(source.canonicalPath!=archive.canonicalPath){"Use a transferência interna para o mesmo ZIP."}
                    checkRevision(source,"sourceRevision")
                    val moving=op=="moveZip"
                    val sourceFolder=request.optString("sourceFolder","")
                    val sourceSaf=if(moving){
                        require(!isNested(request.getJSONArray("sourceArchive"))&&!PandoraArchiveFormats.special(source)&&PandoraArchiveEncoding.name(source)=="UTF-8"){"Origem somente leitura."}
                        saf.useSaf(source.parentFile?:error("Origem indisponível."))
                    }else false
                    val stage=java.nio.file.Files.createTempDirectory(activity.cacheDir.toPath(),"archive-copy-").toFile()
                    try{
                        val staged=PandoraArchiveAccess.stageSelection(source,sourceFolder,names,stage)
                        PandoraOperation.check()
                        checkRevision(source,"sourceRevision")
                        checkRevision(archive,"revision")
                        PandoraOperation.current.get()?.done=0
                        val (chosen,aliases)=prepare(staged,moving)
                        if(chosen.isEmpty())return JSONObject().put("ok",true).put("completed",0).put("message","Itens duplicados ignorados.").toString()
                        val copied=editTarget(archive,destinationSaf){target->
                            PandoraArchiveEditor.edit(target,folder,"add",emptyList(),inputs=chosen,aliases=aliases)
                        }
                        if(moving){
                            try{
                                // Never delete source before destination is published and checked.
                                for(file in chosen)PandoraArchiveManagement.verifyRoot(archive,folder,aliases.getValue(file.name),PandoraArchiveManagement.snapshot(file))
                                PandoraOperation.check()
                                checkRevision(source,"sourceRevision")
                                PandoraOperation.current.get()?.done=0
                                editTarget(source,sourceSaf){target->PandoraArchiveEditor.edit(target,sourceFolder,"delete",names)}
                            }catch(e:Exception){
                                val message="Destino atualizado, mas a remoção da origem não foi concluída. Confira os dois ZIPs; a cópia de destino foi mantida. "+PandoraStorageErrors.describe(e)+(if(backups.isEmpty())"" else " Recuperação: "+backups.joinToString())
                                return JSONObject().put("ok",false).put("completed",copied).put("partial",true).put("message",message).toString()
                            }
                        }
                        copied
                    }finally{stage.deleteRecursively()}
                }else if(op=="add"){
                    val (chosen,aliases)=prepare(inputs,false)
                    if(chosen.isEmpty())0 else editTarget(archive,destinationSaf){target->PandoraArchiveEditor.edit(target,folder,"add",emptyList(),inputs=chosen,aliases=aliases)}
                }else editTarget(archive,destinationSaf){target->
                    PandoraArchiveEditor.edit(target,folder,op,names,request.optString("newName",""),inputs,sourceFolder=request.optString("sourceFolder",""))
                }
                val message=(if(op in setOf("moveZip","moveLocal"))"Movimentação concluída: " else "ZIP atualizado: ")+changed+" item(ns)."+if(backups.isEmpty())"" else " Cópia(s) de recuperação mantida(s): "+backups.joinToString()
                JSONObject().put("ok",true).put("completed",changed).put("backups",JSONArray(backups)).put("message",message).toString()
            }
            "archiveVerify" -> {
                val source=archiveFile(request.getJSONArray("path"))
                val result=PandoraArchiveEditor.verify(source)
                val tar=source.name.lowercase().let{it.endsWith(".tar")||it.endsWith(".tar.gz")||it.endsWith(".tgz")}
                val message=if(tar)"Leitura e estrutura verificadas: "+result.files+" arquivo(s). TAR não possui CRC individual dos conteúdos." else if(source.extension.lowercase() in setOf("apk","xapk","apks"))"Conteúdo verificado por CRC: "+result.files+" arquivo(s). A assinatura do aplicativo não foi autenticada." else "Integridade verificada: "+result.files+" arquivo(s), sem erros."
                JSONObject().put("ok",true).put("entries",result.entries).put("files",result.files).put("bytes",result.bytes)
                    .put("message",message).toString()
            }
            "archiveExtractSelection" -> {
                val source=archiveFile(request.getJSONArray("path"))
                val moving=request.optBoolean("move",false)
                val expected=request.optString("revision","")
                require(expected.isEmpty()||expected==PandoraArchiveFormats.revision(source)){"Compactado mudou desde a seleção."}
                val sourceRevision=PandoraArchiveFormats.revision(source)
                val sourceSaf=if(moving){
                    require(!isNested(request.getJSONArray("path"))&&!PandoraArchiveFormats.special(source)&&PandoraArchiveEncoding.name(source)=="UTF-8"){"Origem somente leitura."}
                    saf.useSaf(source.parentFile?:error("Origem inválida."))
                }else false
                val destination=resolve(request.getJSONArray("destination"))
                val viaSaf=saf.useSaf(destination)
                val names=request.getJSONArray("names")
                val selection=(0 until names.length()).map{names.getString(it)}
                val stage=java.nio.file.Files.createTempDirectory((if(viaSaf)activity.cacheDir else destination).toPath(),".pandora-archive-stage-").toFile()
                try{
                    val inputs=PandoraArchiveAccess.stageSelection(source,request.optString("folder",""),selection,stage)
                    PandoraOperation.check()
                    val report=if(viaSaf)saf.transfer(inputs,destination,false)else PandoraArchiveAccess.publishLocal(inputs,destination)
                    if(moving&&report.completed==selection.size&&report.errors.isEmpty()){
                        val retained=mutableListOf<String>()
                        try{
                            PandoraOperation.check()
                            require(sourceRevision==PandoraArchiveFormats.revision(source)){"ZIP original mudou."}
                            val folder=request.optString("folder","")
                            if(request.optBoolean("keepOriginalBackup",false)){
                                retained.add(retainArchiveBackup(source,sourceSaf))
                                PandoraOperation.check()
                                require(sourceRevision==PandoraArchiveFormats.revision(source)){"ZIP original mudou durante a cópia de segurança."}
                            }
                            val backup=if(sourceSaf)saf.editZip(source){target->PandoraArchiveEditor.edit(target,folder,"delete",selection)}.backup else {PandoraArchiveEditor.edit(source,folder,"delete",selection);null}
                            backup?.let{retained.add(it)}
                            JSONObject().put("ok",true).put("completed",report.completed).put("moved",true).put("backups",JSONArray(retained))
                                .put("message","Movimentação concluída."+if(retained.isEmpty())"" else " Backup: "+retained.joinToString(", ")).toString()
                        }catch(err:Exception){JSONObject().put("ok",false).put("partial",true).put("completed",report.completed).put("backups",JSONArray(retained)).put("message","Destino gravado; origem não removida por completo. Confira os dois locais. "+PandoraStorageErrors.describe(err)+(if(retained.isEmpty())"" else " Backup: "+retained.joinToString(", "))).toString()}
                    }else JSONObject().put("ok",report.errors.isEmpty()&&(!moving||report.completed==selection.size)).put("completed",report.completed)
                        .put("partial",moving&&report.completed>0).put("errors",JSONArray(report.errors)).put("message",report.summary()+if(moving)" Origem mantida." else "").toString()
                }finally{stage.deleteRecursively()}
            }
            "folderCounts" -> {
                val paths=request.getJSONArray("paths")
                require(paths.length() in 1..16){"Quantidade inválida."}
                val rows=JSONArray()
                for(i in 0 until paths.length()){
                    val row=JSONObject().put("index",i)
                    try{
                        val dir=readFile(paths.getJSONArray(i));require(dir.isDirectory&&dir.canRead()){"Pasta inacessível."}
                        var folders=0;var files=0;var partial=false
                        java.nio.file.Files.newDirectoryStream(dir.toPath()).use{stream->
                            for(child in stream){
                                if(Thread.currentThread().isInterrupted)throw java.io.IOException("Consulta interrompida.")
                                if(folders+files>=10000){partial=true;break}
                                if(java.nio.file.Files.isDirectory(child,java.nio.file.LinkOption.NOFOLLOW_LINKS))folders++ else files++
                            }
                        }
                        row.put("folders",folders).put("files",files).put("partial",partial)
                    }catch(e:Exception){row.put("error",true)}
                    rows.put(row)
                }
                JSONObject().put("ok",true).put("items",rows).toString()
            }
            "directoryList" -> listDirectoryBounded(request.getJSONArray("path").toString(),10000)
            "directoryListPage" -> directoryListPage(request)
            "archiveProperties" -> PandoraArchiveManagement.properties(archiveFile(request.getJSONArray("path"))).toString()
            "archiveSearch" -> PandoraArchiveManagement.search(archiveFile(request.getJSONArray("path")),request.optString("query",""),request.optString("extension",""),request.optString("folder",""),request.optInt("offset",0)).toString()
            "archiveDirectory" -> {
                PandoraArchiveBrowser.directory(archiveFile(request.getJSONArray("path")),
                    request.optString("folder", ""), request.optInt("offset", 0)).toString()
            }
            "archiveBrowse" -> {
                PandoraArchiveBrowser.list(archiveFile(request.getJSONArray("path")),
                    request.optString("folder", ""), request.optInt("offset", 0)).toString()
            }
            "archivePreview" -> {
                PandoraArchiveBrowser.preview(archiveFile(request.getJSONArray("path")),
                    request.getString("entry")).toString()
            }
            "archiveCreate" -> {
                val inputs=selected(request)
                val folder=resolve(request.getJSONArray("folder"))
                val level=request.optInt("level",6)
                val format=request.optString("format","ZIP")
                val ext=PandoraArchiveWriter.extension(format)
                val comment=request.optString("comment","")
                val viaSaf=saf.useSaf(folder)
                val password=request.optString("password","").toCharArray()
                request.remove("password")
                try{
                    fun create(files:List<File>,name:String,individual:Boolean):Long{
                        return if(viaSaf)saf.archiveCreate(files,folder,name,format,level,password,comment,individual,!individual)
                        else PandoraArchiveWriter.create(files,folder,name,format,level,password,comment,individual,!individual).length()
                    }
                    if(request.optBoolean("individual",false)){
                        require(inputs.size>=2&&inputs.all{it.isDirectory}){"Selecione pelo menos duas pastas para compactar individualmente."}
                        PandoraOperation.total(inputs.size)
                        var done=0;var bytes=0L
                        val errors=mutableListOf<String>()
                        for(input in inputs){
                            if(PandoraOperation.current.get()?.cancelled==true)break
                            try{bytes+=create(listOf(input),checkName(input.name+ext),true);done++}
                            catch(e:Exception){errors.add(input.name+": "+PandoraStorageErrors.describe(e))}
                            finally{PandoraOperation.next()}
                        }
                        if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; compactados concluídos foram mantidos.")
                        JSONObject().put("ok",errors.isEmpty()).put("completed",done).put("bytes",bytes).put("errors",JSONArray(errors))
                            .put("message",done.toString()+" compactado(s) criado(s)."+if(errors.isEmpty())"" else " "+errors.size+" falha(s).").toString()
                    }else{
                        val name=checkName(request.getString("name"))
                        val bytes=create(inputs,name,false)
                        JSONObject().put("ok",true).put("completed",inputs.size).put("bytes",bytes).put("message","Compactado criado: "+name).toString()
                    }
                }finally{password.fill('\u0000')}
            }
            "archiveList" -> {
                val archive = resolve(request.getJSONArray("path"))
                PandoraZipOperations.list(archive).toString()
            }
            "archiveExtract" -> {
                val inputs = selected(request)
                val folder = resolve(request.getJSONArray("destination"))
                val separate=request.optBoolean("separate",true)
                (if(saf.useSaf(folder))saf.zipExtract(inputs,folder,separate)else PandoraZipOperations.extract(inputs,folder,separate)).toString()
            }
            "trash" -> {
                val sources=deleteSources(request)
                val permanent=request.opt("confirmPermanent")==true
                val providers=sources.map{requireNotNull(it.parentFile)}.distinct().associateWith{saf.useSaf(it)}
                val report=trash.deleteSelection(sources,permanent,provider={f->providers[f.parentFile]==true},deleteViaSaf={saf.delete(it)})
                JSONObject().put("ok", report.failures.isEmpty())
                    .put("completed", report.succeeded)
                    .put("message", report.summary(if(permanent)"excluído(s) definitivamente" else "movido(s) para a lixeira")).put("errors",JSONArray(report.failures)).toString()
            }
            "restoreBatch","trashEraseBatch" -> {
                val paths=request.getJSONArray("paths");require(paths.length() in 1..5000){"Seleção inválida."}
                PandoraOperation.total(paths.length());var done=0;val failures=mutableListOf<String>()
                for(i in 0 until paths.length()){
                    if(PandoraOperation.current.get()?.cancelled==true)break
                    try{val (entry,relative)=trashTarget(paths.getJSONArray(i));PandoraOperation.item(relative.lastOrNull()?:entry.name)
                        if(command=="restoreBatch")restoreTrash(entry,relative)else trash.eraseForever(entry,relative)
                        done++
                    }catch(e:PandoraSafRequired){if(done==0)throw e;failures.add("Autorize a escrita no cartão SD e tente novamente.")}
                    catch(e:Exception){failures.add(PandoraStorageErrors.describe(e))}
                    finally{PandoraOperation.next()}
                }
                if(PandoraOperation.current.get()?.cancelled==true)failures.add("Operação cancelada; itens concluídos foram mantidos.")
                JSONObject().put("ok",failures.isEmpty()).put("completed",done).put("message","$done "+(if(command=="restoreBatch")"restaurado(s)."else "excluído(s).")+" "+failures.take(3).joinToString("; ")).put("errors",JSONArray(failures)).toString()
            }
            "eraseBatch" -> {
                val ids=request.getJSONArray("ids")
                require(ids.length() in 1..5000){"Seleção inválida."}
                PandoraOperation.total(ids.length())
                var done=0
                val failures=mutableListOf<String>()
                for(i in 0 until ids.length()){
                    if(PandoraOperation.current.get()?.cancelled==true)break
                    try{
                        val entry=trash.list().firstOrNull{it.id==ids.getString(i)}?:error("Item não encontrado.")
                        PandoraOperation.item(entry.name)
                        trash.eraseForever(entry);done++
                    }catch(e:Exception){failures.add(PandoraStorageErrors.describe(e))}
                    finally{PandoraOperation.next()}
                }
                if(PandoraOperation.current.get()?.cancelled==true)failures.add("Cancelado; exclusões concluídas não podem ser desfeitas.")
                JSONObject().put("ok",failures.isEmpty()).put("completed",done)
                    .put("message","$done excluído(s) definitivamente. "+failures.take(3).joinToString("; ")).put("errors",JSONArray(failures)).toString()
            }
            "restore", "erase" -> {
                val id = request.getString("id")
                val entry = trash.list().firstOrNull { it.id == id }
                    ?: error("Item não encontrado na lixeira.")
                if(command=="restore"){
                    success(restoreTrash(entry,emptyList()))
                }else success(trash.eraseForever(entry))
            }
            "chooserTargets"->{
                val intent=chooserIntent(request)
                val pm=activity.packageManager
                val result=JSONArray()
                for(info in chooserHandlers(intent).take(250)){
                    val a=info.activityInfo
                    result.put(JSONObject().put("name",info.loadLabel(pm).toString())
                        .put("package",a.packageName).put("component",a.name)
                        .put("icon",registerAppIcon(a.packageName)))
                }
                JSONObject().put("ok",true).put("targets",result).toString()
            }
            "chooserLaunch"->{
                val intent=chooserIntent(request)
                val system=request.optBoolean("system",false)
                if(!system){
                    val pkg=request.getString("package");val component=request.getString("component")
                    require(chooserHandlers(intent).any{it.activityInfo.packageName==pkg&&it.activityInfo.name==component}){"O aplicativo não está mais disponível para esta ação."}
                    intent.component=android.content.ComponentName(pkg,component)
                }
                activity.runOnUiThread{
                    try{
                        activity.startActivity(if(system)Intent.createChooser(intent,if(request.getString("mode")=="share")"Compartilhar"else "Abrir com")else intent)
                    }catch(e:Exception){Toast.makeText(activity,e.message?:"Não foi possível abrir o aplicativo.",Toast.LENGTH_LONG).show()}
                }
                success("Solicitação enviada ao Android.")
            }
            "open" -> {
                val file = readFile(request.getJSONArray("path"))
                require(file.isFile && file.canRead()) { "Arquivo inacessível." }
                activity.runOnUiThread {
                    try {
                        val uri = FileProvider.getUriForFile(
                            activity, activity.packageName + ".files", file)
                        val mime = MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        activity.startActivity(Intent.createChooser(intent, "Abrir com"))
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Não foi possível abrir.", Toast.LENGTH_LONG).show()
                    }
                }
                success("Abrindo arquivo.")
            }
            "share" -> {
                val chosen = selected(request)
                require(chosen.all { it.isFile && it.canRead() }) {
                    "O compartilhamento requer arquivos legíveis."
                }
                activity.runOnUiThread {
                    try {
                        val uris = ArrayList(chosen.map {
                            FileProvider.getUriForFile(activity,
                                activity.packageName + ".files", it)
                        })
                        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
                            type = "*/*"
                            putExtra(Intent.EXTRA_STREAM, uris[0])
                        } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "*/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        }
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        activity.startActivity(Intent.createChooser(intent, "Compartilhar"))
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Falha ao compartilhar.",
                            Toast.LENGTH_LONG).show()
                    }
                }
                success("Compartilhamento solicitado.")
            }
            "classic" -> {
                val file = resolve(request.getJSONArray("path"))
                val root = rootFiles[request.getJSONArray("path").getString(0)] ?: error("Armazenamento indisponível.")
                activity.runOnUiThread {
                    activity.startActivity(
                        Intent(activity, LocalExplorerActivity::class.java)
                            .putExtra(LocalExplorerActivity.EXTRA_ROOT, root.absolutePath)
                    )
                }
                success("Explorador clássico.")
            }
            else -> error("Ação desconhecida ou ainda não implementada.")
        }
        } catch (t: Exception) { failureJson(t) }
    }
}

/** Activity abstraction only so the native bridge stays testable without WebView. */
internal typealias ComponentActivityWithWeb = androidx.activity.ComponentActivity
