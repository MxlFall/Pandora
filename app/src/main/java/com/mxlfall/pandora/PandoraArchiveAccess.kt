package com.mxlfall.pandora

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Private temporary materialization; never modifies the source archive. */
internal object PandoraArchiveAccess {
    private const val MAX_VIEW = 512L * 1024 * 1024
    private const val MAX_CACHE = 1024L * 1024 * 1024
    private const val MAX_ONE = 2L * 1024 * 1024 * 1024
    private const val MAX_TOTAL = 6L * 1024 * 1024 * 1024
    private const val MAX_ENTRIES = 25000

    private fun checkZip(file:File){
        require(file.isFile&&file.canRead()&&file.extension.equals("zip",true)){"ZIP indisponível."}
    }
    private fun copy(zip:ZipFile, entry:ZipEntry, target:File, limit:Long, progress:Boolean):Long{
        require(!entry.isDirectory&&entry.size in 0..limit){"Arquivo interno grande demais ou tamanho inválido."}
        require(!target.exists()){"Nome duplicado no ZIP."}
        require(target.parentFile?.let{it.isDirectory||it.mkdirs()}==true){"Não foi possível criar pasta."}
        val crc=CRC32()
        var written=0L
        try{
            if(progress)PandoraOperation.item(entry.name,entry.size)
            zip.getInputStream(entry).use{input->
                target.outputStream().buffered().use{out->
                    val buffer=ByteArray(65536)
                    while(true){
                        if(Thread.currentThread().isInterrupted)throw IOException("Leitura interrompida.")
                        if(progress)PandoraOperation.check()
                        val count=input.read(buffer)
                        if(count<0)break
                        written+=count
                        require(written<=limit&&written<=entry.size){"ZIP ultrapassou o tamanho declarado."}
                        out.write(buffer,0,count);crc.update(buffer,0,count)
                        if(progress)PandoraOperation.advance(count)
                    }
                }
            }
            require(written==entry.size&&crc.value==entry.crc){"Falha na integridade do arquivo interno."}
            return written
        }catch(e:Exception){target.delete();throw e}
    }

    @Synchronized fun materialize(cache:File,archive:File,path:String):File{
        if(PandoraArchiveFormats.special(archive))return PandoraArchiveFormats.materialize(cache,archive,path)
        checkZip(archive)
        val parts=PandoraZipOperations.safeEntryParts(path)
        val root=File(cache,"archive-view")
        require(root.isDirectory||root.mkdirs()){"Cache indisponível."}
        val key=UUID.nameUUIDFromBytes((archive.canonicalPath+":"+PandoraArchiveEncoding.revision(archive)+":"+path).toByteArray(Charsets.UTF_8)).toString()
        val folder=File(root,key)
        val target=File(folder,parts.last())
        ZipFile(archive, PandoraArchiveEncoding.charset(archive)).use{zip->
            val entry=zip.getEntry(path)?:error("Arquivo interno não encontrado.")
            require(!entry.isDirectory&&entry.size in 0..MAX_VIEW){"Arquivo grande demais para abrir diretamente; extraia primeiro."}
            if(target.isFile&&target.length()==entry.size){PandoraArchiveCache.retain(folder);target.setLastModified(System.currentTimeMillis());return target}
            PandoraArchiveCache.room(root,folder,entry.size,MAX_VIEW)
            PandoraStorageErrors.requireSpace(root,entry.size)
            require(folder.isDirectory||folder.mkdirs()){"Cache indisponível."}
            val temp=File(folder,".pandora-"+UUID.randomUUID()+".part")
            try{
                copy(zip,entry,temp,MAX_VIEW,false)
                Files.move(temp.toPath(),target.toPath())
                return target
            }finally{temp.delete()}
        }
    }

    fun publishLocal(inputs:List<File>,destination:File):LocalFileOperations.Report{
        require(destination.isDirectory&&destination.canWrite()){"Pasta de destino sem acesso."}
        var completed=0
        val errors=mutableListOf<String>()
        val retry=inputs.map{it.name}.toMutableSet()
        PandoraOperation.total(inputs.size)
        PandoraOperation.current.get()?.done=0
        for(source in inputs){
            try{
                PandoraOperation.check()
                require(source.exists()&&source.parentFile?.parentFile?.canonicalPath==destination.canonicalPath){"Arquivo temporário inválido."}
                val target=PandoraOperation.target(source,destination)?:error("Nome já existente no destino; item ignorado.")
                PandoraOperation.item(source.name)
                PandoraFileTasks.locks.withPaths(listOf(target.canonicalPath)){
                    PandoraOperation.check()
                    require(!target.exists()){"O destino já existe."}
                    // Sibling directory on the same volume: no extraction/copy of bytes a second time.
                    Files.move(source.toPath(),target.toPath())
                }
                completed++;retry.remove(source.name)
            }catch(e:Exception){
                errors.add(source.name+": "+PandoraStorageErrors.describe(e))
                if(e is OperationCancelled)break
            }finally{PandoraOperation.next()}
        }
        return LocalFileOperations.Report(completed,errors,retry.toList())
    }

    /** Selection is made in a single virtual directory. Preserve chosen folder trees. */
    fun stageSelection(archive:File,folder:String,names:List<String>,stage:File):List<File>{
        if(PandoraArchiveFormats.special(archive))return PandoraArchiveFormats.stage(archive,folder,names,stage)
        checkZip(archive)
        if(folder.isNotEmpty())PandoraZipOperations.safeEntryParts(folder)
        require(names.isNotEmpty()&&names.size<=MAX_ENTRIES){"Seleção inválida."}
        val wanted=names.toSet()
        wanted.forEach{PandoraPathPolicy.validateSegment(it)}
        val prefix=if(folder.isEmpty())"" else "$folder/"
        ZipFile(archive, PandoraArchiveEncoding.charset(archive)).use{zip->
            require(zip.size()<=MAX_ENTRIES){"ZIP contém itens demais."}
            val selected=mutableListOf<Pair<ZipEntry,List<String>>>()
            val found=hashSetOf<String>()
            val paths=hashSetOf<String>()
            var total=0L
            val entries=zip.entries()
            while(entries.hasMoreElements()){
                PandoraOperation.check()
                val entry=entries.nextElement()
                val path=entry.name
                if(!path.startsWith(prefix)||path==prefix)continue
                val relative=path.removePrefix(prefix)
                val top=relative.substringBefore('/')
                if(top !in wanted)continue
                val parts=PandoraZipOperations.safeEntryParts(path).drop(if(folder.isEmpty())0 else folder.split('/').size)
                require(parts.isNotEmpty()&&parts.first()==top){"Caminho interno inválido."}
                require(paths.add(parts.joinToString("/"))){"Nome duplicado no ZIP."}
                found.add(top)
                if(!entry.isDirectory){
                    require(entry.size in 0..MAX_ONE){"Arquivo interno grande demais."}
                    total=Math.addExact(total,entry.size)
                    require(total<=MAX_TOTAL){"Seleção ultrapassa limite de extração."}
                    if(entry.size>100_000_000L&&entry.compressedSize>0)
                        require(entry.size/entry.compressedSize<=1000){"Possível ZIP de expansão excessiva."}
                }
                selected.add(entry to parts)
            }
            require(found==wanted){"Um ou mais itens não existem mais no ZIP."}
            PandoraStorageErrors.requireSpace(stage,total)
            PandoraOperation.total(selected.size)
            var written=0L
            for((entry,parts) in selected){
                PandoraOperation.check()
                val target=parts.fold(stage){parent,part->File(parent,part)}
                require(PandoraPathPolicy.isChild(stage.canonicalPath,target.canonicalPath)){"Destino inválido."}
                if(entry.isDirectory){require(target.isDirectory||target.mkdirs()){"Não foi possível criar pasta."}}
                else{written+=copy(zip,entry,target,minOf(MAX_ONE,MAX_TOTAL-written),true)}
                PandoraOperation.next()
            }
        }
        return names.distinct().map{File(stage,it)}
    }
}
