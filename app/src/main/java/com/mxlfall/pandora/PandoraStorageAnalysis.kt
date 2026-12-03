package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.PriorityQueue
import org.json.JSONArray
import org.json.JSONObject

/** Bounded, read-only analysis of accessible storage. No files are changed. */
internal object PandoraStorageAnalysis {
    private const val MAX_FILES=120000
    private const val MAX_DIRS=16000
    private const val MAX_ROWS=100
    private const val HASH_BUDGET=512L*1024*1024
    private data class Row(val path:List<String>,val file:File,val size:Long,val modified:Long){
        fun json()=JSONObject().put("path",JSONArray(path)).put("size",size).put("modified",modified)
    }
    internal fun digest(file:File,stop:()->Boolean={false}):String? {
        val before=file.length()
        val modified=file.lastModified()
        return try{
            val md=MessageDigest.getInstance("SHA-256")
            var total=0L
            file.inputStream().use{input->
                val buffer=ByteArray(128*1024)
                while(true){
                    if(stop()||Thread.currentThread().isInterrupted)return null
                    val count=input.read(buffer)
                    if(count<0)break
                    total+=count
                    if(total>before)return null
                    md.update(buffer,0,count)
                }
            }
            if(total!=before||file.length()!=before||file.lastModified()!=modified)null
            else md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
        }catch(_:Exception){null}
    }
    fun scan(roots:Map<String,File>,mode:String,minBytes:Long,type:(File)->String,stop:()->Boolean):String{
        require(mode in setOf("summary","large","duplicates","empty"))
        require(minBytes>=0)
        val start=System.nanoTime()
        fun expired()=stop()||Thread.currentThread().isInterrupted||System.nanoTime()-start>25_000_000_000L
        val queue=ArrayDeque<Pair<File,List<String>>>()
        val canonicalRoots=roots.mapValues{it.value.canonicalPath}
        roots.forEach{(alias,root)->queue.add(root to listOf(alias))}
        val visited=hashSetOf<String>()
        val categories=linkedMapOf<String,Long>()
        val counts=linkedMapOf<String,Long>()
        val largest=PriorityQueue<Row>(compareBy{it.size})
        val candidates=hashMapOf<Long,MutableList<Row>>()
        val empty=mutableListOf<Row>()
        var files=0;var dirs=0;var inaccessible=0;var bytes=0L;var limited=false
        while(queue.isNotEmpty()){
            if(expired()||files>=MAX_FILES||dirs>=MAX_DIRS){limited=true;break}
            val (folder,path)=queue.removeFirst()
            val canonical=runCatching{folder.canonicalPath}.getOrNull()?:continue
            val root=canonicalRoots[path.first()]?:continue
            if(!PandoraPathPolicy.isInside(root,canonical)||!visited.add(canonical))continue
            dirs++
            try{
                var any=false
                var complete=true
                Files.newDirectoryStream(folder.toPath()).use{children->
                    for(child in children){
                        any=true
                        if(expired()||files>=MAX_FILES){limited=true;complete=false;break}
                        if(Files.isSymbolicLink(child))continue
                        val file=child.toFile()
                        if(PandoraPathPolicy.excludedIndexSegment(file.name,folder.name))continue
                        if(runCatching{PandoraPathPolicy.validateSegment(file.name)}.isFailure)continue
                        val next=path+file.name
                        if(file.isDirectory){
                            if(next.size<64&&queue.size<MAX_DIRS)queue.add(file to next)else limited=true
                        }else if(file.isFile&&file.canRead()){
                            files++
                            val size=file.length().coerceAtLeast(0L)
                            bytes+=size
                            if(mode=="summary"){
                                val kind=type(file)
                                categories[kind]=(categories[kind]?:0L)+size
                                counts[kind]=(counts[kind]?:0L)+1
                            }
                            if(mode=="large"&&size>=minBytes){
                                val row=Row(next,file,size,file.lastModified())
                                if(largest.size<MAX_ROWS)largest.add(row)
                                else{limited=true;if(size>largest.peek().size){largest.poll();largest.add(row)}}
                            }
                            if(mode=="duplicates"&&size>0&&size>=minBytes){
                                candidates.getOrPut(size){mutableListOf()}.add(Row(next,file,size,file.lastModified()))
                            }
                        }else inaccessible++
                    }
                }
                if(mode=="empty"&&complete&&!any&&path.size>1){
                    if(empty.size<MAX_ROWS)empty.add(Row(path,folder,0,folder.lastModified()))else limited=true
                }
            }catch(_:Exception){inaccessible++}
        }
        val groups=JSONArray()
        var hashed=0L
        if(mode=="duplicates"&&!stop()){
            val verified=linkedMapOf<Pair<Long,String>,MutableList<Row>>()
            hashLoop@ for((size,rows) in candidates.entries.sortedBy{it.key}){
                if(rows.size<2)continue
                for(row in rows){
                    if(expired()||hashed+size>HASH_BUDGET){limited=true;break@hashLoop}
                    hashed+=size
                    if(row.file.length()!=row.size||row.file.lastModified()!=row.modified)continue
                    val digest=digest(row.file,::expired)
                    if(digest!=null&&row.file.length()==row.size&&row.file.lastModified()==row.modified)
                        verified.getOrPut(size to digest){mutableListOf()}.add(row)
                    else limited=true
                }
            }
            var shown=0
            for((key,rows) in verified){
                if(rows.size<2)continue
                val batch=rows.take(MAX_ROWS-shown)
                if(batch.size<2){limited=true;break}
                if(batch.size<rows.size)limited=true
                groups.put(JSONObject().put("size",key.first).put("items",JSONArray(batch.map{it.json()})))
                shown+=batch.size
            }
        }
        val rows=if(mode=="empty")empty else largest.toList().sortedByDescending{it.size}
        val totals=JSONArray(categories.entries.sortedByDescending{it.value}.map{
            JSONObject().put("type",it.key).put("bytes",it.value).put("count",counts[it.key]?:0)
        })
        return JSONObject().put("ok",!stop()).put("cancelled",stop()).put("files",files).put("directories",dirs)
            .put("bytes",bytes).put("inaccessible",inaccessible).put("limited",limited).put("hashed",hashed)
            .put("categories",totals).put("items",JSONArray(rows.map{it.json()})).put("groups",groups).toString()
    }
}
