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
    private data class Tags(val title:String="",val artist:String="",val album:String="",val genre:String="",val duration:Long=0L,val music:Boolean=false)
    fun videoClass(duration:Long):String=when{
        duration<=0L->"unknown"
        duration>4500000L->"film"
        duration>=1200000L->"episode"
        else->"short"
    }
    private fun tags(context:Context):Map<String,Tags>{
        val result=HashMap<String,Tags>()
        val resolver=context.contentResolver
        fun canonical(path:String)=runCatching{File(path).canonicalPath}.getOrDefault(path)
        runCatching{
            resolver.query(MediaStore.Audio.Media.getContentUri("external"),
                arrayOf("_data","title","artist","album","duration","is_music"),null,null,null)?.use{c->
                while(c.moveToNext()&&result.size<MAX_ITEMS){
                    val path=c.getString(0)?:continue
                    result[canonical(path)]=Tags(c.getString(1).orEmpty(),c.getString(2).orEmpty(),c.getString(3).orEmpty(),
                        duration=c.getLong(4).coerceAtLeast(0),music=c.getInt(5)!=0)
                }
            }
        }
        // Genres on Android 10 use the genre/member collection; unsupported
        // OEM providers simply leave the genre empty.
        runCatching{
            resolver.query(MediaStore.Audio.Genres.getContentUri("external"),arrayOf("_id","name"),null,null,null)?.use{g->
                var count=0
                while(g.moveToNext()&&count++<250){
                    val genre=g.getString(1).orEmpty()
                    runCatching{
                        resolver.query(MediaStore.Audio.Genres.Members.getContentUri("external",g.getLong(0)),
                            arrayOf("_data"),null,null,null)?.use{members->
                            var read=0
                            while(members.moveToNext()&&read++<MAX_PER_KIND){
                                val path=members.getString(0)?:continue
                                val key=canonical(path);val old=result[key]?:continue
                                if(old.genre.isBlank())result[key]=old.copy(genre=genre)
                            }
                        }
                    }
                }
            }
        }
        runCatching{
            resolver.query(MediaStore.Video.Media.getContentUri("external"),arrayOf("_data","title","duration"),null,null,null)?.use{c->
                while(c.moveToNext()&&result.size<MAX_ITEMS){
                    val path=c.getString(0)?:continue
                    result[canonical(path)]=Tags(title=c.getString(1).orEmpty(),duration=c.getLong(2).coerceAtLeast(0))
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
                .put("title",value(android.media.MediaMetadataRetriever.METADATA_KEY_TITLE))
                .put("artist",value(android.media.MediaMetadataRetriever.METADATA_KEY_ARTIST))
                .put("album",value(android.media.MediaMetadataRetriever.METADATA_KEY_ALBUM))
                .put("genre",value(android.media.MediaMetadataRetriever.METADATA_KEY_GENRE))
        }finally{runCatching{retriever.release()}}
    }
    fun scan(context:Context,roots:Map<String,File>,thumbnail:(File,Long,Long)->String):String{
        val catalogue=PandoraFileCatalog(context)
        val metadata=tags(context)
        val output=JSONArray()
        val visited=hashSetOf<String>()
        val counts=mutableMapOf<String,Int>()
        val queue=ArrayDeque<Pair<File,Int>>()
        val locations=roots.entries.map{it.key to it.value.canonicalPath}.sortedByDescending{it.second.length}
        for(root in roots.values){
            listOf("Music","Movies","Download","Documents","Books","Audiobooks","Pictures","DCIM").forEach{queue.addLast(File(root,it) to 1)}
            queue.addLast(root to 0)
        }
        var dirs=0;var truncated=false
        while(queue.isNotEmpty()&&dirs<MAX_DIRS&&output.length()<MAX_ITEMS){
            if(Thread.currentThread().isInterrupted)throw InterruptedException("Indexação interrompida.")
            val (folder,depth)=queue.removeFirst()
            if(depth>32||!folder.isDirectory||!folder.canRead())continue
            val canonical=runCatching{folder.canonicalPath}.getOrNull()?:continue
            if(!locations.any{PandoraPathPolicy.isInside(it.second,canonical)}||!visited.add(canonical))continue
            dirs++
            for(file in folder.listFiles().orEmpty()){
                if(output.length()>=MAX_ITEMS){truncated=true;break}
                if(java.nio.file.Files.isSymbolicLink(file.toPath()))continue
                if(file.isDirectory){
                    if(file.name in setOf("cache",".cache",".thumbnails","pandora-trash")||file.name in setOf("data","obb")&&folder.name=="Android")continue
                    if(depth<32)queue.addLast(file to depth+1)
                    continue
                }
                if(!file.isFile||!file.canRead())continue
                val models=catalogue.recognize(file.name)
                val ext=file.extension.lowercase(Locale.ROOT)
                val first=models.firstOrNull()
                val kind=when{
                    ext=="pdf"||models.any{it.viewer=="ebook"||it.viewer=="comic"}->"book"
                    first?.type=="audio"->"audio"
                    first?.type=="video"->"video"
                    first?.type=="archive"->"archive"
                    first?.type=="app"->"app"
                    ext in setOf("rpgmvp","png_","jpg","jpeg","png","webp")->"convert"
                    else->continue
                }
                val count=counts[kind]?:0
                if(count>=MAX_PER_KIND){truncated=true;continue}
                val path=runCatching{file.canonicalPath}.getOrNull()?:continue
                val location=locations.firstOrNull{PandoraPathPolicy.isChild(it.second,path)}?:continue
                val parts=path.removePrefix(location.second+File.separator).split(File.separatorChar)
                if(parts.any{runCatching{PandoraPathPolicy.validateSegment(it)}.isFailure})continue
                val full=JSONArray().put(location.first);parts.forEach{full.put(it)}
                val tag=metadata[path]?:Tags()
                val row=JSONObject().put("path",full).put("kind",kind).put("type",first?.type?:"file")
                    .put("name",file.name).put("ext",ext).put("size",file.length()).put("modified",file.lastModified())
                if(kind=="audio"){
                    row.put("title",tag.title).put("artist",tag.artist).put("album",tag.album).put("genre",tag.genre)
                        .put("music",tag.music||parts.firstOrNull().equals("Music",true)).put("duration",tag.duration)
                }
                if(kind=="video")row.put("duration",tag.duration).put("videoClass",videoClass(tag.duration))
                    .put("thumb",thumbnail(file,file.lastModified(),file.length()))
                if(kind=="book"){
                    row.put("bookClass",when{ext=="pdf"->"pdf";models.any{it.viewer=="comic"}->"comic";else->"ebook"})
                    if(ext in setOf("pdf","cbz"))row.put("thumb",thumbnail(file,file.lastModified(),file.length()))
                }
                if(kind=="app"&&ext=="apk")row.put("thumb",thumbnail(file,file.lastModified(),file.length()))
                output.put(row);counts[kind]=count+1
            }
        }
        return JSONObject().put("ok",true).put("items",output).put("truncated",truncated||queue.isNotEmpty()).toString()
    }
}
