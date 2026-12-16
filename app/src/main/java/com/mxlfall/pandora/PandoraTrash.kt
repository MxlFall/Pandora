package com.mxlfall.pandora

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.nio.file.Files

internal data class TrashEntry(
    val id: String,
    val name: String,
    val originalPath: String,
    val storedPath: String,
    val deletedAt: Long
)

internal data class TrashReport(val succeeded: Int, val failures: List<String>) {
    fun summary(action: String): String {
        val ok = succeeded.toString() + " item(ns) " + action + "."
        return if (failures.isEmpty()) ok else ok + " Erros: " + failures.take(2).joinToString("; ")
    }
}

/** A recoverable, app-owned trash bin. Records live in app-private storage. */
internal class PandoraTrash(private val root:File,private val index:File) {
    constructor(context:Context):this(
        File(context.getExternalFilesDir(null) ?: context.filesDir,"pandora-trash"),
        File(context.filesDir,"pandora-trash-index.json")
    )

    companion object {private val indexLock=Any()}
    fun list(): List<TrashEntry> = synchronized(indexLock){
        if (!index.exists()) return@synchronized emptyList()
        val json = JSONArray(index.readText())
        (0 until json.length()).map { i ->
            val item = json.getJSONObject(i)
            TrashEntry(
                item.getString("id"),
                item.getString("name"),
                item.getString("original"),
                item.getString("stored"),
                item.getLong("date")
            )
        }.sortedByDescending { it.deletedAt }
    }

    private fun currentEntry(entry:TrashEntry):TrashEntry=list().firstOrNull{it.id==entry.id}?:error("Item não está mais registrado na lixeira.")
    fun stored(entry:TrashEntry,parts:List<String> = emptyList()):File{
        val current=currentEntry(entry)
        require(runCatching{UUID.fromString(current.id).toString()==current.id}.getOrDefault(false)){"Registro inválido."}
        val expected=PandoraTrashPaths.child(root,listOf(current.id,current.name))
        require(expected.absolutePath==File(current.storedPath).absolutePath){"Registro da lixeira inválido."}
        return PandoraTrashPaths.child(expected,parts)
    }
    fun deleteSelection(files:List<File>, permanent:Boolean, deleteViaSaf:((File)->Boolean)?=null,
                        provider:(File)->Boolean={deleteViaSaf!=null}):TrashReport {
        val errors=mutableListOf<String>()
        var done=0
        val op=PandoraOperation.current.get()
        val unique=files.distinctBy{it.absolutePath}
        require(unique.isNotEmpty()){"Seleção vazia."}
        PandoraOperation.total(unique.size)
        for((index,file) in unique.withIndex()){
            if(op?.cancelled==true)break
            try{
                PandoraOperation.item(file.name,file.length())
                require(file.exists() && file.parentFile!=null && !Files.isSymbolicLink(file.toPath())){"Origem inválida."}
                require(!PandoraPathPolicy.isInside(file.canonicalPath,root.canonicalPath) &&
                    !PandoraPathPolicy.isInside(root.canonicalPath,file.canonicalPath)){"Origem reservada à lixeira."}
                val viaSaf=if(provider(file))requireNotNull(deleteViaSaf) else null
                if(permanent){
                    if(viaSaf!=null)check(viaSaf(file)){"O cartão SD recusou a exclusão."}
                    else {
                        require(file.parentFile?.canWrite()==true){"Sem permissão de escrita."}
                        PandoraTrashPaths.remove(file)
                        check(!file.exists()){"Não foi possível apagar o item."}
                    }
                    done++
                }else{
                    val result=moveToTrash(listOf(file),viaSaf,track=false)
                    done+=result.succeeded
                    errors.addAll(result.failures)
                }
            }catch(e:Exception){errors.add(file.name+" · "+PandoraStorageErrors.describe(e))}
            finally{if(op!=null){op.total=unique.size;op.done=index+1}}
        }
        if(op?.cancelled==true)errors.add("Cancelado. Os itens já processados foram mantidos no destino.")
        return TrashReport(done,errors)
    }
    fun moveToTrash(files: List<File>,deleteViaSaf:((File)->Boolean)?=null,track:Boolean=true): TrashReport {
        var done = 0
        val errors = mutableListOf<String>()
        require(root.exists() || root.mkdirs()) { "Não foi possível preparar a lixeira." }
        if(track)PandoraOperation.total(files.distinctBy{it.absolutePath}.size)
        for (source in files.distinctBy { it.absolutePath }) {
            if(PandoraOperation.current.get()?.cancelled==true)break
            try {
                PandoraOperation.item(source.name,source.length())
                require(source.exists() && source.canRead()&&!Files.isSymbolicLink(source.toPath())) { "Origem indisponível ou link simbólico." }
                require(!source.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                    "Este item já está na lixeira."
                }
                val id = UUID.randomUUID().toString()
                val slot = File(root, id)
                require(slot.mkdir()) { "Não foi possível criar espaço para o arquivo." }
                val stored = File(slot, source.name)
                val original = source.absolutePath
                val record = TrashEntry(id, source.name, original, stored.absolutePath, System.currentTimeMillis())
                val staging=File(slot,".stage-"+UUID.randomUUID())
                try {
                    // Publish the index before moving anything out of its original location.
                    synchronized(indexLock){writeIndex(list()+record)}
                    val moved = deleteViaSaf==null&&source.renameTo(stored)
                    val sourceWasRemoved = if (moved) true else {
                        val originalStamp=PandoraSourceStamp.capture(source)
                        val operation=PandoraOperation.current.get()
                        val previousDone=operation?.done?:0
                        val previousTotal=operation?.total?:0
                        require(staging.mkdir()){ "Não foi possível preparar a cópia temporária." }
                        val copy = try{LocalFileOperations.transfer(listOf(source), staging, false)}
                        finally{if(operation!=null){operation.done=previousDone;operation.total=previousTotal}}
                        require(copy.completed == 1) {
                            copy.errors.firstOrNull() ?: "Não foi possível copiar para a lixeira."
                        }
                        PandoraOperation.check()
                        Files.move(File(staging,source.name).toPath(),stored.toPath())
                        staging.delete()
                        PandoraSourceStamp.requireUnchanged(source,originalStamp)
                        if(deleteViaSaf!=null)deleteViaSaf(source)else {PandoraTrashPaths.remove(source);true}
                    }
                    if (sourceWasRemoved) done++
                    else errors.add(source.name + ": cópia registrada na lixeira, mas a origem não pôde ser totalmente removida.")
                } catch (e: Exception) {
                    // Keep every published copy. Clean only private staging if the original still exists.
                    if(source.exists()&&!stored.exists()){
                        runCatching{PandoraTrashPaths.remove(staging)}
                        runCatching{synchronized(indexLock){writeIndex(list().filterNot{it.id==id})}}
                        slot.delete()
                    }
                    throw e
                }
            } catch (e: Exception) {
                errors.add(source.name + ": " + PandoraStorageErrors.describe(e))
            } finally { if(track)PandoraOperation.next() }
        }
        if(track&&PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; itens concluídos permanecem na lixeira.")
        return TrashReport(done, errors)
    }

    fun restore(entry:TrashEntry,copyViaSaf:((File,File)->Unit)?=null,
                parts:List<String> = emptyList(),prepareParent:((File)->Unit)?=null):String{
        val current=currentEntry(entry)
        val source=stored(current,parts)
        require(source.exists()&&source.canRead()){"Arquivo da lixeira ausente ou inacessível."}
        val original=PandoraTrashPaths.child(File(current.originalPath),parts)
        val parent=original.parentFile?:error("Destino inválido.")
        prepareParent?.invoke(parent)
        require(parent.isDirectory){"A pasta original não existe. Restaure a pasta principal primeiro."}
        val operation=PandoraOperation.current.get()
        val previousDone=operation?.done?:0;val previousTotal=operation?.total?:0
        try{
            if(copyViaSaf!=null)copyViaSaf(source,parent)
            else{
                val report=LocalFileOperations.transfer(listOf(source),parent,false)
                require(report.completed==1){report.errors.firstOrNull()?:"Falha ao restaurar."}
            }
        }finally{if(operation!=null){operation.done=previousDone;operation.total=previousTotal}}
        // Destination is verified and committed. Never delete the trash item before then.
        PandoraTrashPaths.remove(source)
        if(parts.isEmpty())removeRecord(current)
        return "Restaurado: "+source.name
    }
    private fun removeRecord(entry:TrashEntry){
        synchronized(indexLock){writeIndex(list().filterNot{it.id==entry.id})}
        File(root,entry.id).delete()
    }
    fun eraseForever(entry:TrashEntry,parts:List<String> = emptyList()):String{
        val current=currentEntry(entry)
        val file=stored(current,parts)
        PandoraTrashPaths.remove(file)
        if(parts.isEmpty())removeRecord(current)
        return "Excluído definitivamente: "+file.name
    }

    private fun writeIndex(records: List<TrashEntry>) {
        val json = JSONArray()
        for (entry in records) {
            json.put(JSONObject().apply {
                put("id", entry.id)
                put("name", entry.name)
                put("original", entry.originalPath)
                put("stored", entry.storedPath)
                put("date", entry.deletedAt)
            })
        }
        val temporary = File(index.parentFile, index.name + ".tmp")
        temporary.outputStream().use{it.write(json.toString().toByteArray(Charsets.UTF_8));it.fd.sync()}
        check(temporary.renameTo(index)) { "Não foi possível atualizar os registros da lixeira." }
    }
}
