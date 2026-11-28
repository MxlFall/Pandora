package com.mxlfall.pandora

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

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
internal class PandoraTrash(context: Context) {
    private val root = File(context.getExternalFilesDir(null) ?: context.filesDir, "pandora-trash")
    private val index = File(context.filesDir, "pandora-trash-index.json")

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

    fun moveToTrash(files: List<File>,deleteViaSaf:((File)->Boolean)?=null): TrashReport {
        var done = 0
        val errors = mutableListOf<String>()
        require(root.exists() || root.mkdirs()) { "Não foi possível preparar a lixeira." }
        PandoraOperation.total(files.distinctBy{it.absolutePath}.size)
        for (source in files.distinctBy { it.absolutePath }) {
            if(PandoraOperation.current.get()?.cancelled==true)break
            try {
                PandoraOperation.item(source.name,source.length())
                require(source.exists() && source.canRead()) { "Origem indisponível." }
                require(!source.canonicalPath.startsWith(root.canonicalPath + File.separator)) {
                    "Este item já está na lixeira."
                }
                val id = UUID.randomUUID().toString()
                val slot = File(root, id)
                require(slot.mkdir()) { "Não foi possível criar espaço para o arquivo." }
                val stored = File(slot, source.name)
                val original = source.absolutePath
                try {
                    val moved = deleteViaSaf==null&&source.renameTo(stored)
                    val record = TrashEntry(id, source.name, original, stored.absolutePath, System.currentTimeMillis())
                    if(moved)synchronized(indexLock){writeIndex(list()+record)}
                    val sourceWasRemoved = if (moved) true else {
                        val operation=PandoraOperation.current.get()
                        val previousDone=operation?.done?:0
                        val previousTotal=operation?.total?:0
                        val copy = try{LocalFileOperations.transfer(listOf(source), slot, false)}
                        finally{if(operation!=null){operation.done=previousDone;operation.total=previousTotal}}
                        require(copy.completed == 1) {
                            copy.errors.firstOrNull() ?: "Não foi possível copiar para a lixeira."
                        }
                        // Register a verified copy before any deletion, including SAF.
                        synchronized(indexLock){writeIndex(list()+record)}
                        if(deleteViaSaf!=null)deleteViaSaf(source)else source.deleteRecursively()
                    }
                    if (sourceWasRemoved) done++
                    else errors.add(source.name + ": cópia registrada na lixeira, mas a origem não pôde ser totalmente removida.")
                } catch (e: Exception) {
                    // Never remove a completed copy if something failed after the source was removed.
                    if (source.exists() && stored.exists()) {
                        // Leave the intact copy accessible in the trash slot for manual recovery.
                    } else if (source.exists()) {
                        slot.deleteRecursively()
                    }
                    throw e
                }
            } catch (e: Exception) {
                errors.add(source.name + ": " + PandoraStorageErrors.describe(e))
            } finally { PandoraOperation.next() }
        }
        if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; itens concluídos permanecem na lixeira.")
        return TrashReport(done, errors)
    }

    fun restore(entry: TrashEntry,copyViaSaf:((File,File)->Unit)?=null): String {
        require(list().any { it.id == entry.id }) { "Item não está mais registrado na lixeira." }
        val source = File(entry.storedPath)
        val original = File(entry.originalPath)
        require(source.exists()) { "Arquivo original da lixeira está ausente." }
        require(original.parentFile?.isDirectory == true) {
            "A pasta original não existe. Não foi possível restaurar automaticamente."
        }
        require(!original.exists()) { "Já existe um item com o mesmo nome na pasta original." }
        if (copyViaSaf!=null||!source.renameTo(original)) {
            if(copyViaSaf!=null)copyViaSaf(source,original.parentFile!!)
            else{
                val result = LocalFileOperations.transfer(listOf(source), original.parentFile!!, false)
                require(result.completed == 1) { result.errors.firstOrNull() ?: "Falha ao restaurar." }
            }
            require(source.deleteRecursively()) {
                "O item foi restaurado, mas a cópia da lixeira não pôde ser removida."
            }
        }
        synchronized(indexLock){writeIndex(list().filterNot { it.id == entry.id })}
        File(root, entry.id).delete()
        return "Restaurado: " + entry.name
    }

    fun eraseForever(entry: TrashEntry): String {
        require(list().any { it.id == entry.id }) { "Item já não consta na lixeira." }
        val file = File(entry.storedPath)
        require(!file.exists() || file.deleteRecursively()) {
            "Não foi possível apagar definitivamente todo o conteúdo."
        }
        synchronized(indexLock){writeIndex(list().filterNot { it.id == entry.id })}
        File(root, entry.id).delete()
        return "Excluído definitivamente: " + entry.name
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
        temporary.writeText(json.toString())
        check(temporary.renameTo(index)) { "Não foi possível atualizar os registros da lixeira." }
    }
}
