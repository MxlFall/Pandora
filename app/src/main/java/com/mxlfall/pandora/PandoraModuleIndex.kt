package com.mxlfall.pandora

import android.content.Context
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.ArrayDeque
import java.util.Locale

/** Catalogue for specialised modules. This is independent from gallery and file
 * operations; filenames and metadata are local only. Missing tags remain unknown. */
internal object PandoraModuleIndex {
    private const val MAX_DIRS=20000
    private const val MAX_ITEMS=60000
    private const val MAX_PER_KIND=25000
    private val bookExtensions=setOf("pdf","docx","epub","fb2","txt")
    private val archiveExtensions=setOf("zip","rar","7z","tar","gz","bz2","xz","zst","tgz","tbz2","txz","cbz","cbr","cb7","cbt","rpa","iso","cso","pbp","jar","war","lzma","tlz")
    private val conversionExtensions by lazy { PandoraModuleConversion.conversions.values.flatten().toSet() }
    private val documentConversionExtensions=setOf("pdf","cbz","cbr")
    private val audioThumbExtensions=setOf("mp3","m4a","flac","ogg","opus")
    private val bookThumbExtensions=setOf("pdf","cbz","cbr","cb7","cbt","epub","docx","fb2","fb2.zip")
    private val appThumbExtensions=setOf("apk","xapk","apks")
    private val conversionOutputPath=listOf("Documents","Pandora","Cópia de Conversão")

    /** Decide whether a name belongs to a module before filesystem/path work. */
    internal fun candidateKinds(models:List<PandoraFileModel>,actualExt:String):List<String>{
        val ext=models.firstOrNull()?.extension?:actualExt
        return buildList {
            if(ext in bookExtensions||models.any{it.viewer=="ebook"||it.viewer=="comic"})add("book")
            if(models.any{it.type=="audio"})add("audio")
            if(models.any{it.type=="video"})add("video")
            if(models.any{it.type=="archive"}||actualExt in archiveExtensions)add("archive")
            if(models.any{it.type=="app"})add("app")
            if(actualExt in conversionExtensions)add("convert")
        }
    }

    internal fun includeKindAtPath(kind:String,parts:List<String>):Boolean =
        kind!="convert"||parts.take(3)!=conversionOutputPath
    private data class Tags(val title:String="",val artist:String="",val album:String="",val genre:String="",val duration:Long=0L,val music:Boolean=false,val width:Int=0,val height:Int=0,val year:Int=0,val albumArtist:String="",val added:Long=0L)
    fun videoClass(duration:Long):String=when{
        duration<=0L->"unknown"
        duration>4500000L->"film"
        duration>=1200000L->"episode"
        else->"short"
    }
    internal fun requireActiveScan(){
        if(Thread.currentThread().isInterrupted)throw InterruptedException("Indexação interrompida.")
    }

    /** Unsupported MediaStore queries are optional, but interruption is not.
     * Do not keep scanning a destroyed Activity's executor. */
    internal fun readProvider(block:()->Unit){
        requireActiveScan()
        try{block()}catch(e:InterruptedException){throw e}
        catch(_:Exception){ /* OEM provider may not implement this collection. */ }
        requireActiveScan()
    }

    private fun tags(context:Context):Map<String,Tags>{
        val result=HashMap<String,Tags>()
        val resolver=context.contentResolver
        fun canonical(path:String)=runCatching{File(path).canonicalPath}.getOrDefault(path)
        readProvider{
            resolver.query(MediaStore.Audio.Media.getContentUri("external"),
                arrayOf("_data","title","artist","album","duration","is_music","year","date_added"),null,null,null)?.use{c->
                while(result.size<MAX_ITEMS&&c.moveToNext()){
                    requireActiveScan()
                    val path=c.getString(0)?:continue
                    result[canonical(path)]=Tags(c.getString(1).orEmpty(),c.getString(2).orEmpty(),c.getString(3).orEmpty(),
                        duration=c.getLong(4).coerceAtLeast(0),music=c.getInt(5)!=0,year=c.getInt(6).coerceAtLeast(0),added=c.getLong(7).coerceAtLeast(0)*1000L)
                }
            }
        }
        // Optional provider column, isolated so unsupported OEMs keep basic tags.
        if(result.isNotEmpty())readProvider{
            resolver.query(MediaStore.Audio.Media.getContentUri("external"),arrayOf("_data","album_artist"),null,null,null)?.use{c->
                var read=0
                while(read++<MAX_ITEMS&&c.moveToNext()){
                    requireActiveScan()
                    val path=c.getString(0)?:continue
                    val key=if(path in result)path else canonical(path)
                    result[key]?.let{result[key]=it.copy(albumArtist=c.getString(1).orEmpty())}
                }
            }
        }
        // Android 10 uses the genre/member collection. Skip it entirely unless
        // audio rows need genre enrichment, and stop once all are assigned.
        var missingGenres=result.size
        if(missingGenres>0)readProvider{
            resolver.query(MediaStore.Audio.Genres.getContentUri("external"),arrayOf("_id","name"),null,null,null)?.use{g->
                var count=0
                while(missingGenres>0&&count<250&&g.moveToNext()){
                    requireActiveScan();count++
                    val genre=g.getString(1).orEmpty()
                    if(genre.isBlank())continue
                    readProvider{
                        resolver.query(MediaStore.Audio.Genres.Members.getContentUri("external",g.getLong(0)),
                            arrayOf("_data"),null,null,null)?.use{members->
                            var read=0
                            while(missingGenres>0&&read<MAX_PER_KIND&&members.moveToNext()){
                                requireActiveScan();read++
                                val path=members.getString(0)?:continue
                                // MediaStore often already returns canonical _data.
                                // Only resolve aliases where lookup by raw path misses.
                                val key=if(path in result)path else canonical(path)
                                val old=result[key]?:continue
                                if(old.genre.isBlank()){
                                    result[key]=old.copy(genre=genre)
                                    missingGenres--
                                }
                            }
                        }
                    }
                }
            }
        }
        readProvider{
            resolver.query(MediaStore.Video.Media.getContentUri("external"),arrayOf("_data","title","duration","width","height"),null,null,null)?.use{c->
                while(result.size<MAX_ITEMS&&c.moveToNext()){
                    requireActiveScan()
                    val path=c.getString(0)?:continue
                    result[canonical(path)]=Tags(title=c.getString(1).orEmpty(),duration=c.getLong(2).coerceAtLeast(0),width=c.getInt(3).coerceAtLeast(0),height=c.getInt(4).coerceAtLeast(0))
                }
            }
        }
        return result
    }
    fun inspect(file:File):JSONObject{
        val retriever=android.media.MediaMetadataRetriever()
        try{
            retriever.setDataSource(file.absolutePath)
            fun value(key:Int)=retriever.extractMetadata(key).orEmpty()
            val duration=value(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION).toLongOrNull()?.coerceAtLeast(0)?:0L
            return JSONObject().put("duration",duration).put("videoClass",videoClass(duration))
                .put("width",value(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toIntOrNull()?.coerceAtLeast(0)?:0)
                .put("height",value(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toIntOrNull()?.coerceAtLeast(0)?:0)
                .put("title",value(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE))
                .put("artist",value(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST))
                .put("track",value(android.media.MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER))
                .put("albumArtist",value(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                .put("album",value(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM))
                .put("genre",value(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE))
                .put("year",value(android.media.MediaMetadataRetriever.METADATA_KEY_YEAR).toIntOrNull()?.takeIf{it>0}?:0)
        }finally{runCatching{retriever.release()}}
    }
    fun scan(context:Context,roots:Map<String,File>,thumbnail:(File,Long,Long)->String,publish:(JSONObject)->Unit):String{
        val catalogue=PandoraFileCatalog(context)
        val metadata=tags(context)
        var total=0
        val seen=hashSetOf<String>()
        val visited=hashSetOf<String>()
        val counts=mutableMapOf<String,Int>()
        val queue=ArrayDeque<Pair<File,Int>>()
        val locations=roots.entries.map{it.key to it.value.canonicalPath}.sortedByDescending{it.second.length}
        var dirs=0;var truncated=false
        fun include(file:File){
            requireActiveScan()
            if(total>=MAX_ITEMS){truncated=true;return}
            val models=catalogue.recognize(file.name)
            val actualExt=file.extension.lowercase(Locale.ROOT)
            val ext=models.firstOrNull()?.extension?:actualExt
            val kinds=candidateKinds(models,actualExt)
            if(kinds.isEmpty())return
            if(!file.canRead()||java.nio.file.Files.isSymbolicLink(file.toPath()))return
            val path=runCatching{file.canonicalPath}.getOrNull()?:return
            val location=locations.firstOrNull{PandoraPathPolicy.isChild(it.second,path)}?:return
            val parts=PandoraPathPolicy.indexRelative(location.second,path)?:return
            if(path in seen)return
            val info=PandoraDirectoryInfo.read(file)
            if(!info.regularFile)return
            seen.add(path)
            val size=info.size
            val modified=info.modified
            val full=JSONArray().put(location.first);parts.forEach{full.put(it)}
            val tag=metadata[path]?:Tags()
            for(kind in kinds){
                if(!includeKindAtPath(kind,parts))continue

                if(total>=MAX_ITEMS){truncated=true;break}
                val count=counts[kind]?:0
                if(count>=MAX_PER_KIND){truncated=true;continue}
                val type=when(kind){"book"->"doc";"convert"->when(actualExt){in documentConversionExtensions->"doc";in PandoraOfflineAudio.audio->"audio";in PandoraOfflineAudio.video->"video";else->"image"};else->kind}
                val row=JSONObject().put("path",full).put("kind",kind).put("type",type)
                    .put("name",file.name).put("ext",if(kind=="convert"||kind=="archive"&&actualExt=="zip")actualExt else ext)
                    .put("size",size).put("modified",modified)
                if(kind=="audio" && ext in audioThumbExtensions)row.put("thumb",thumbnail(file,modified,size))
                if(kind=="audio")row.put("musicKey",PandoraMusicSession.key(file)).put("title",tag.title).put("artist",tag.artist).put("album",tag.album).put("albumArtist",tag.albumArtist).put("genre",tag.genre).put("added",tag.added)
                    .put("music",tag.music||parts.firstOrNull().equals("Music",true)).put("duration",tag.duration).put("year",tag.year)
                if(kind=="video")row.put("duration",tag.duration).put("videoClass",videoClass(tag.duration)).put("width",tag.width).put("height",tag.height)
                    .put("thumb",thumbnail(file,modified,size))
                if(kind=="book"){
                    row.put("bookClass",when{ext=="pdf"->"pdf";ext=="docx"->"docx";ext=="txt"->"text";models.any{it.viewer=="comic"}->"comic";else->"ebook"})
                    val progress=PandoraReading.state(context,PandoraReading.key(file,modified,size))
                    progress.keys().forEach{key->row.put(key,progress.get(key))}
                    if(ext in bookThumbExtensions||file.name.endsWith(".fb2.zip",ignoreCase=true))row.put("thumb",thumbnail(file,modified,size))
                }
                if(kind=="app"&&ext in appThumbExtensions)row.put("thumb",thumbnail(file,modified,size))
                // Registration only: the on-screen observer loads real pixels lazily.
                if(kind=="convert"){
                    if(type in setOf("image","video","doc")||actualExt in audioThumbExtensions)row.put("thumb",thumbnail(file,modified,size))
                    if(type in setOf("audio","video"))row.put("duration",tag.duration).put("width",tag.width).put("height",tag.height)
                }
                publish(row);counts[kind]=count+1;total++
            }
        }
        // Seed the first results from MediaStore, then enrich by real filesystem
        // discovery (including .nomedia and hidden folders). Deduplicate paths.
        for(path in metadata.keys){
            requireActiveScan()
            if(total>=MAX_ITEMS){truncated=true;break}
            include(File(path))
        }
        for(root in roots.values){
            listOf("Music","Movies","Download","Documents","Books","Audiobooks","Pictures","DCIM").forEach{queue.addLast(File(root,it) to 1)}
            queue.addLast(root to 0)
        }
        while(queue.isNotEmpty()&&dirs<MAX_DIRS&&total<MAX_ITEMS){
            requireActiveScan()
            val (folder,depth)=queue.removeFirst()
            if(depth>32||!folder.isDirectory||!folder.canRead())continue
            val canonical=runCatching{folder.canonicalPath}.getOrNull()?:continue
            if(!locations.any{PandoraPathPolicy.isInside(it.second,canonical)}||!visited.add(canonical))continue
            dirs++
            for(file in folder.listFiles().orEmpty()){
                requireActiveScan()
                if(total>=MAX_ITEMS){truncated=true;break}
                if(java.nio.file.Files.isSymbolicLink(file.toPath()))continue
                if(file.isDirectory){
                    if(PandoraPathPolicy.excludedIndexSegment(file.name,folder.name))continue
                    if(depth<32)queue.addLast(file to depth+1)
                }else include(file)
            }
        }
        return JSONObject().put("ok",true).put("count",total).put("truncated",truncated||queue.isNotEmpty()).toString()
    }
}
