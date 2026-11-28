package com.mxlfall.pandora

import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Motor local de cópia e movimentação. Nunca substitui um item existente.
 * Copia para temporário, verifica SHA-256 e renomeia no destino antes de remover
 * a origem. Pastas também podem ser movidas após verificação da cópia.
 */
internal object LocalFileOperations {
    internal data class Report(val completed: Int, val errors: List<String>) {
        fun summary(): String =
            completed.toString() + " concluído(s)." +
                if (errors.isEmpty()) "" else " Erros: " + errors.take(3).joinToString("; ")
    }

    fun transfer(sources: List<File>, destination: File, move: Boolean): Report {
        require(destination.isDirectory && destination.canWrite()) { "Pasta de destino sem acesso." }
        var complete = 0
        val errors = mutableListOf<String>()
        PandoraOperation.total(sources.size)
        for (source in sources) {
            if(PandoraOperation.current.get()?.cancelled==true)break
            try {
                require(!java.nio.file.Files.isSymbolicLink(source.toPath())){"Links simbólicos não são permitidos."}
                require(source.exists() && source.canRead()) { "Origem inacessível." }
                val sourcePath = source.canonicalPath
                val destPath = destination.canonicalPath
                require(sourcePath != destPath) { "Origem e destino coincidem." }
                require(!source.isDirectory || !destPath.startsWith(sourcePath + File.separator)) {
                    "Não é permitido copiar uma pasta para dentro dela mesma."
                }
                PandoraOperation.item(source.name,if(source.isFile)source.length() else 0L)
                val target = PandoraOperation.target(source,destination)
                    ?: error("Nome já existente no destino; item ignorado.")
                require(source.canonicalPath!=target.canonicalPath){"Origem e destino coincidem."}
                PandoraOperation.check()
                PandoraFileTasks.locks.withPaths(listOf(target.canonicalPath)){
                    require(!target.exists()){"O destino passou a existir."}
                    val movedDirectly = move && source.isFile && tryLocalMove(source, target)
                    if (!movedDirectly) copyChecked(source, target, 0)
                    // Once a verified copy is committed, finish the move before honoring cancel.
                    if (move && !movedDirectly && !source.deleteRecursively()) {
                        errors.add(source.name + ": cópia verificada, mas a origem não foi totalmente removida.")
                    } else complete++
                }
            } catch (e: Exception) {
                errors.add(source.name + ": " + PandoraStorageErrors.describe(e))
            } finally { PandoraOperation.next() }
        }
        if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; itens já concluídos foram mantidos.")
        return Report(complete, errors)
    }

    /** Fast path only for regular files on the same filesystem. Folder copies
     * retain recursive validation and SAF transfers retain their own engine. */
    private fun tryLocalMove(source: File, target: File): Boolean {
        val sameStore = runCatching {
            java.nio.file.Files.getFileStore(source.toPath()) ==
                java.nio.file.Files.getFileStore(target.parentFile.toPath())
        }.getOrDefault(false)
        if (!sameStore) return false
        PandoraOperation.check()
        return try {
            java.nio.file.Files.move(source.toPath(), target.toPath())
            true
        } catch (e: java.io.IOException) {
            if (!source.exists() || target.exists()) throw e
            false
        }
    }

    private fun copyChecked(source: File, target: File, depth: Int) {
        PandoraOperation.check()
        require(!java.nio.file.Files.isSymbolicLink(source.toPath())){"Links simbólicos não são permitidos."}
        require(depth < 48) { "Profundidade máxima excedida." }
        require(!target.exists()) { "O destino já existe." }
        if (source.isDirectory) {
            require(target.mkdir()) { "Não foi possível criar a pasta de destino." }
            try {
                val children = source.listFiles() ?: error("Não foi possível ler uma subpasta.")
                for (child in children) copyChecked(child, File(target, child.name), depth + 1)
            } catch (e: Exception) {
                // Esta pasta acabou de ser criada pela operação: pode ser limpa em caso de falha.
                if (!target.deleteRecursively()) error("Cópia parcial na pasta " + target.name + ".")
                throw e
            }
        } else {
            PandoraStorageErrors.requireSpace(target.parentFile?:error("Destino inválido."),source.length())
            val temp = File(target.parentFile, "." + target.name + ".pandora-" + UUID.randomUUID() + ".tmp")
            try {
                PandoraOperation.item(source.name,source.length())
                val sourceHash = MessageDigest.getInstance("SHA-256")
                val expectedLength=source.length();val expectedModified=source.lastModified()
                var copied = 0L
                source.inputStream().buffered().use { input ->
                    temp.outputStream().buffered().use { output ->
                        val buffer = ByteArray(65536)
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
                        output.flush()
                    }
                }
                PandoraOperation.current.get()?.phase="Verificando integridade"
                val destinationHash = MessageDigest.getInstance("SHA-256")
                var verified = 0L
                temp.inputStream().buffered().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        PandoraOperation.check()
                        val n = input.read(buffer)
                        if (n == -1) break
                        if (n == 0) continue
                        destinationHash.update(buffer, 0, n)
                        verified += n
                    }
                }
                check(copied == expectedLength && source.length()==expectedLength && source.lastModified()==expectedModified && copied == verified && sourceHash.digest().contentEquals(destinationHash.digest())) {
                    "A verificação de integridade falhou."
                }
                PandoraOperation.check()
                check(!target.exists()) { "O destino passou a existir durante a operação." }
                java.nio.file.Files.move(temp.toPath(),target.toPath())
            } finally {
                // Não apaga target; apaga somente arquivo temporário conhecido.
                if (temp.exists()) temp.delete()
            }
        }
    }
}
