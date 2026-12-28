package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.UUID

/**
 * Motor local de cópia e movimentação. Nunca substitui um item existente.
 * Copia para temporário, verifica SHA-256 e renomeia no destino antes de remover
 * a origem. No mesmo sistema de arquivos, a movimentação pode preservar a
 * própria entrada (sem copiar bytes); entre volumes a cópia continua verificada.
 */
internal object LocalFileOperations {
    // One lazy buffer per operation, reused for each file and each hash pass.
    // Concurrent transfers own independent buffers.
    private class CopyWorkspace { val buffer by lazy { ByteArray(128*1024) } }
    private fun entryExists(file:File)=Files.exists(file.toPath(),LinkOption.NOFOLLOW_LINKS)

    internal data class Report(val completed: Int, val errors: List<String>,val retryNames:List<String> = emptyList(),val destinations:Map<String,String> = emptyMap()) {
        fun summary(): String =
            completed.toString() + " concluído(s)." +
                if (errors.isEmpty()) "" else " Erros: " + errors.take(3).joinToString("; ")
    }

    fun transfer(sources: List<File>, destination: File, move: Boolean, allowDirectMove:Boolean=true, sharedMount:(File,File)->Boolean={_,_->false}): Report {
        require(destination.isDirectory && destination.canWrite()) { "Pasta de destino sem acesso." }
        val workspace=CopyWorkspace()
        var complete = 0
        val errors = mutableListOf<String>()
        val destinations=mutableMapOf<String,String>()
        val retry= sources.map{it.name}.toMutableSet()
        PandoraOperation.total(sources.size)
        for (source in sources) {
            if(PandoraOperation.current.get()?.cancelled==true)break
            try {
                require(!java.nio.file.Files.isSymbolicLink(source.toPath())){"Links simbólicos não são permitidos."}
                require(source.exists() && source.canRead()) { "Origem inacessível." }
                val sourcePath = source.canonicalPath
                val destPath = destination.canonicalPath
                require(sourcePath != destPath&&source.parentFile?.canonicalPath!=destPath) { "Origem e destino coincidem." }
                require(!source.isDirectory || !destPath.startsWith(sourcePath + File.separator)) {
                    "Não é permitido copiar uma pasta para dentro dela mesma."
                }
                PandoraOperation.item(source.name,if(source.isFile)source.length() else 0L)
                val target = PandoraOperation.target(source,destination)
                    ?: error("Nome já existente no destino; item ignorado.")
                require(source.canonicalPath!=target.canonicalPath){"Origem e destino coincidem."}
                PandoraOperation.check()
                val writePaths=if(move)listOf(sourcePath,target.canonicalPath)else listOf(target.canonicalPath)
                val readPaths=if(move)emptyList()else listOf(sourcePath)
                PandoraFileTasks.locks.withAccess(readPaths,writePaths){
                    require(!entryExists(target)){"O destino passou a existir."}
                    // Android's verified emulated mount supports a metadata-only
                    // rename without walking thousands of descendants. Other
                    // filesystems retain the original no-link tree validation.
                    val verifiedMount=move&&allowDirectMove&&sharedMount(source,destination)
                    val folderStamp=if(move&&source.isDirectory&&!verifiedMount)PandoraSourceStamp.capture(source)else null
                    val movedDirectly = move && allowDirectMove &&
                        (source.isFile||folderStamp!=null||verifiedMount) && tryLocalMove(source, target,verifiedMount)
                    val original=if(move&&!movedDirectly)folderStamp?:PandoraSourceStamp.capture(source)else null
                    if (!movedDirectly) copyRoot(source,target,workspace)
                    // Do not offer a retry of a source whose verified destination already exists.
                    retry.remove(source.name)
                    if (move && !movedDirectly) {
                        try{PandoraSourceStamp.requireUnchanged(source,original!!);PandoraTrashPaths.remove(source);complete++}
                        catch(e:Exception){errors.add(source.name+": cópia verificada; origem não removida por completo. "+PandoraStorageErrors.describe(e))}
                    }else complete++
                    if(!move||!source.exists())destinations[source.name]=target.name
                }
            } catch (e: Exception) {
                errors.add(source.name + ": " + PandoraStorageErrors.describe(e))
            } finally { PandoraOperation.next() }
        }
        if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; itens já concluídos foram mantidos.")
        return Report(complete, errors,retry.toList(),destinations)
    }

    /** Same-filesystem, no-replace move. A folder has already passed the
     * bounded, no-symlink source validation. Cross-volume/SAF copies continue
     * to compare SHA-256 and remove only verified origins. */
    private fun tryLocalMove(source: File, target: File, verifiedMount:Boolean): Boolean {
        val sameStore = verifiedMount || runCatching {
            java.nio.file.Files.getFileStore(source.toPath()) ==
                java.nio.file.Files.getFileStore(target.parentFile.toPath())
        }.getOrDefault(false)
        if (!sameStore) return false
        PandoraOperation.check()
        require(!entryExists(target)){"O destino passou a existir."}
        require(!Files.isSymbolicLink(source.toPath())&&(source.isFile||source.isDirectory)){"Origem mudou ou contém link simbólico."}
        PandoraOperation.current.get()?.phase="Movendo no armazenamento"
        return try {
            Files.move(source.toPath(), target.toPath())
            true
        } catch (e: java.io.IOException) {
            if (!entryExists(source) || entryExists(target)) throw e
            false
        }
    }

    private fun copyRoot(source:File,target:File,workspace:CopyWorkspace){
        if(!source.isDirectory){copyChecked(source,target,0,workspace);return}
        // A folder is published only after every child has been verified.
        val pending=File(target.parentFile,".pandora-folder-"+UUID.randomUUID())
        try{
            copyChecked(source,pending,0,workspace)
            PandoraOperation.check()
            require(!entryExists(target)){"O destino passou a existir."}
            java.nio.file.Files.move(pending.toPath(),target.toPath())
        }finally{if(pending.exists())runCatching{PandoraTrashPaths.remove(pending)}}
    }

    private fun copyChecked(source: File, target: File, depth: Int, workspace:CopyWorkspace) {
        PandoraOperation.check()
        require(!java.nio.file.Files.isSymbolicLink(source.toPath())){"Links simbólicos não são permitidos."}
        require(depth < 48) { "Profundidade máxima excedida." }
        require(!entryExists(target)) { "O destino já existe." }
        if (source.isDirectory) {
            require(target.mkdir()) { "Não foi possível criar a pasta de destino." }
            try {
                val children = source.listFiles() ?: error("Não foi possível ler uma subpasta.")
                for (child in children) copyChecked(child, File(target, child.name), depth + 1,workspace)
            } catch (e: Exception) {
                // Esta pasta acabou de ser criada pela operação: pode ser limpa em caso de falha.
                try{PandoraTrashPaths.remove(target)}catch(cleanup:Exception){throw java.io.IOException("Cópia temporária parcial na pasta "+target.name+".",e)}
                throw e
            }
        } else {
            val original=PandoraDirectoryInfo.read(source)
            require(original.regularFile){"Origem não é um arquivo regular."}
            val expectedLength=original.size
            val expectedModified=original.modified
            PandoraStorageErrors.requireSpace(target.parentFile?:error("Destino inválido."),expectedLength)
            val temp = File(target.parentFile, ".pandora-" + UUID.randomUUID() + ".tmp")
            try {
                PandoraOperation.item(source.name,expectedLength)
                val sourceHash = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                val buffer = workspace.buffer
                source.inputStream().use { input ->
                    temp.outputStream().use { output ->
                        while (true) {
                            PandoraOperation.check()
                            val n = input.read(buffer)
                            if (n == -1) break
                            if (n == 0) continue
                            output.write(buffer, 0, n)
                            sourceHash.update(buffer, 0, n)
                            copied += n
                            PandoraOperation.advance(n)
                        }
                        output.flush();output.fd.sync()
                    }
                }
                PandoraOperation.current.get()?.phase="Verificando integridade"
                val destinationHash = MessageDigest.getInstance("SHA-256")
                var verified = 0L
                temp.inputStream().use { input ->
                    while (true) {
                        PandoraOperation.check()
                        val n = input.read(buffer)
                        if (n == -1) break
                        if (n == 0) continue
                        destinationHash.update(buffer, 0, n)
                        verified += n
                    }
                }
                val current=PandoraDirectoryInfo.read(source)
                check(current.regularFile && !Files.isSymbolicLink(source.toPath()) && copied == expectedLength && current.size==expectedLength && current.modified==expectedModified && copied == verified && sourceHash.digest().contentEquals(destinationHash.digest())) {
                    "A verificação de integridade falhou."
                }
                PandoraOperation.check()
                check(!entryExists(target)) { "O destino passou a existir durante a operação." }
                java.nio.file.Files.move(temp.toPath(),target.toPath())
            } finally {
                // Não apaga target; apaga somente arquivo temporário conhecido.
                if (temp.exists()) temp.delete()
            }
        }
    }
}
