package com.mxlfall.pandora

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import org.json.JSONArray
import org.json.JSONObject

internal object PandoraArchiveManagement {
    data class Stamp(val directory:Boolean,val bytes:Long,val sha:String)
    private fun digest(input:InputStream,expected:Long):String{
        val md=MessageDigest.getInstance("SHA-256")
        var total=0L
        val buffer=ByteArray(65536)
        input.use{stream->
            while(true){
                PandoraOperation.check()
                val count=stream.read(buffer);if(count<0)break
                total+=count;require(total<=expected){"Conteúdo mudou."}
                md.update(buffer,0,count)
            }
        }
        require(total==expected){"Tamanho mudou."}
        return md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
    }
    /** Hash complete source trees. Relative paths, directories and empty files matter. */
    fun snapshot(root:File):Map<String,Stamp>{
        val stamps=linkedMapOf<String,Stamp>()
        var total=0L;var chars=0L
        fun walk(file:File,path:String){
            PandoraOperation.check()
            require(!Files.isSymbolicLink(file.toPath())&&file.canRead()&&(file.isDirectory||file.isFile)){"Origem inacessível ou link simbólico."}
            require(stamps.size<25000&&path.length<=4096){"Seleção grande demais."}
            if(path.isNotEmpty())PandoraZipOperations.safeEntryParts(path)
            chars+=path.length;require(chars<=8_000_000L){"Seleção grande demais."}
            if(file.isDirectory){
                stamps[path]=Stamp(true,0,"")
                (file.listFiles()?:error("Pasta inacessível.")).forEach{walk(it,if(path.isEmpty())it.name else "$path/"+it.name)}
            }else{
                val size=file.length();val time=file.lastModified()
                require(size in 0..2L*1024*1024*1024){"Arquivo grande demais."}
                total+=size;require(total<=6L*1024*1024*1024){"Seleção grande demais."}
                val sha=digest(file.inputStream(),size)
                require(file.length()==size&&file.lastModified()==time){"Origem mudou durante a leitura."}
                stamps[path]=Stamp(false,size,sha)
            }
        }
        walk(root,"");return stamps
    }
    fun verifyRoot(archive:File,folder:String,name:String,expected:Map<String,Stamp>){
        val prefix=(if(folder.isEmpty())"" else "$folder/")+name
        val actual=linkedMapOf<String,Stamp>()
        ZipFile(archive,Charsets.UTF_8).use{zip->
            val entries=zip.entries()
            while(entries.hasMoreElements()){
                PandoraOperation.check()
                val entry=entries.nextElement()
                val path=entry.name.trimEnd('/')
                if(path!=prefix&&!path.startsWith("$prefix/"))continue
                val relative=path.removePrefix(prefix).removePrefix("/")
                require(!actual.containsKey(relative)){"Entrada duplicada."}
                val stamp=expected[relative]?:error("Entrada inesperada: "+relative)
                require(stamp.directory==entry.isDirectory&&entry.size==stamp.bytes){"Entrada não corresponde à origem."}
                val hash=if(entry.isDirectory)"" else digest(zip.getInputStream(entry),entry.size)
                actual[relative]=Stamp(entry.isDirectory,entry.size,hash)
            }
        }
        require(actual==expected){"Os dados gravados no ZIP não correspondem à origem."}
    }
    /** Rename to a recovery sibling before deleting. If changed, restore instead. */
    fun removeVerified(root:File,expected:Map<String,Stamp>){
        require(snapshot(root)==expected){"Origem foi modificada; mantida no local."}
        PandoraOperation.check()
        val parent=root.parentFile?:error("Origem inválida.")
        val recovery=File(parent,"Pandora_move_recovery_"+UUID.randomUUID())
        require(!recovery.exists()){"Nome de recuperação já existe."}
        Files.move(root.toPath(),recovery.toPath(),StandardCopyOption.ATOMIC_MOVE)
        try{
            require(snapshot(recovery)==expected){"Origem mudou; não será apagada."}
            PandoraOperation.check()
        }catch(err:Exception){
            if(!root.exists())runCatching{Files.move(recovery.toPath(),root.toPath(),StandardCopyOption.ATOMIC_MOVE)}
            if(recovery.exists())throw IllegalStateException("Origem preservada em "+recovery.name+".",err)
            throw err
        }
        // A complete verified copy exists in the destination. Never delete a new path
        // that appeared at the original name. Walk without following symbolic links.
        try{
            Files.walkFileTree(recovery.toPath(),object:java.nio.file.SimpleFileVisitor<java.nio.file.Path>(){
                override fun visitFile(file:java.nio.file.Path,attrs:java.nio.file.attribute.BasicFileAttributes):java.nio.file.FileVisitResult{
                    Files.delete(file);return java.nio.file.FileVisitResult.CONTINUE
                }
                override fun postVisitDirectory(dir:java.nio.file.Path,exc:java.io.IOException?):java.nio.file.FileVisitResult{
                    if(exc!=null)throw exc
                    Files.delete(dir);return java.nio.file.FileVisitResult.CONTINUE
                }
            })
        }catch(err:Exception){throw IllegalStateException("Confira a cópia de recuperação "+recovery.name+".",err)}
    }
    fun uniqueName(name:String,folder:Boolean,occupied:MutableSet<String>):String{
        if(occupied.add(name))return name
        val ext=if(folder||!name.contains('.')||name.startsWith('.'))"" else "."+name.substringAfterLast('.')
        val base=name.removeSuffix(ext)
        for(i in 1..10000){
            val suffix=" ($i)"+ext
            val candidate=base.take((255-suffix.length).coerceAtLeast(1))+suffix
            PandoraPathPolicy.validateSegment(candidate)
            if(occupied.add(candidate))return candidate
        }
        error("Não foi possível gerar nome disponível.")
    }
    fun properties(file:File):JSONObject{
        val items=PandoraArchiveBrowser.allItems(file)
        val files=items.filterNot{it.folder}
        val known=files.all{it.size>=0}
        val total=if(known)files.sumOf{it.size}else -1L
        val zip=file.extension.equals("zip",true)
        val encrypted=zip&&PandoraArchiveFormats.encrypted(file)
        val result=JSONObject().put("ok",true).put("name",file.name)
            .put("format",if(file.name.endsWith(".tar.gz",true))"TAR.GZ" else file.extension.uppercase())
            .put("bytes",file.length()).put("expanded",total).put("files",files.size)
            .put("folders",items.count{it.folder}).put("encrypted",encrypted)
            .put("encoding",PandoraArchiveEncoding.name(file)).put("revision",PandoraArchiveFormats.revision(file))
        if(zip){
            net.lingala.zip4j.ZipFile(file).use{reader->
                reader.setCharset(PandoraArchiveEncoding.charset(file))
                result.put("comment",reader.comment.orEmpty())
                result.put("methods",reader.fileHeaders.filterNot{it.isDirectory}.map{it.compressionMethod.toString()}.distinct().joinToString(", "))
                result.put("split",reader.isSplitArchive)
            }
        }
        return result
    }
    fun search(file:File,query:String,extension:String,folder:String,offset:Int):JSONObject{
        require(query.length<=255&&extension.length<=32&&offset in 0..50000){"Pesquisa inválida."}
        if(folder.isNotEmpty())PandoraZipOperations.safeEntryParts(folder)
        val prefix=if(folder.isEmpty())"" else "$folder/"
        val matches=PandoraArchiveBrowser.allItems(file).asSequence()
            .filter{it.path.startsWith(prefix)&&it.name.contains(query,true)}
            .filter{extension.isBlank()||(!it.folder&&it.name.endsWith("."+extension.trimStart('.'),true))}
            .sortedWith(compareBy<PandoraArchiveBrowser.Item>{!it.folder}.thenBy{it.path.lowercase()}).toList()
        val rows=JSONArray()
        matches.drop(offset).take(200).forEach{rows.put(JSONArray().put(it.path).put(it.folder).put(it.size).put(it.modified))}
        return JSONObject().put("ok",true).put("count",matches.size).put("items",rows).put("offset",offset)
    }
}
