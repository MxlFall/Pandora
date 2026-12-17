package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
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
        for (source in sources) {
            try {
                require(source.exists() && source.canRead()) { "Origem inacessível." }
                val sourcePath = source.canonicalPath
                val destPath = destination.canonicalPath
                require(sourcePath != destPath) { "Origem e destino coincidem." }
                require(!source.isDirectory || !destPath.startsWith(sourcePath + File.separator)) {
                    "Não é permitido copiar uma pasta para dentro dela mesma."
                }
                val target = File(destination, source.name)
                require(!target.exists()) { "Nome já existente no destino." }
                // Same-filesystem moves need not copy or hash the file contents.
                // No REPLACE_EXISTING: never overwrite a conflicting destination.
                if (move && tryLocalMove(source, target)) {
                    complete++
                    continue
                }
                copyChecked(source, target, 0)
                if (move && !source.deleteRecursively()) {
                    errors.add(source.name + ": cópia verificada, mas a origem não foi totalmente removida.")
                } else {
                    complete++
                }
            } catch (e: Exception) {
                errors.add(source.name + ": " + (e.message ?: "erro ao transferir"))
            }
        }
        return Report(complete, errors)
    }

    private fun tryLocalMove(source: File, target: File): Boolean {
        val sameStore = runCatching {
            Files.getFileStore(source.toPath()) == Files.getFileStore(target.parentFile.toPath())
        }.getOrDefault(false)
        if (!sameStore) return false
        return try {
            Files.move(source.toPath(), target.toPath())
            true
        } catch (e: java.io.IOException) {
            // Fall back only if the failed operation did not alter either path.
            if (!source.exists() || target.exists()) throw e
            false
        }
    }

    private fun copyChecked(source: File, target: File, depth: Int) {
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
            val temp = File(target.parentFile, "." + target.name + ".pandora-" + UUID.randomUUID() + ".tmp")
            try {
                val sourceHash = MessageDigest.getInstance("SHA-256")
                var copied = 0L
                source.inputStream().buffered().use { input ->
                    temp.outputStream().buffered().use { output ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            val n = input.read(buffer)
                            if (n == -1) break
                            if (n == 0) continue
                            output.write(buffer, 0, n)
                            sourceHash.update(buffer, 0, n)
                            copied += n
                        }
                        output.flush()
                    }
                }
                val destinationHash = MessageDigest.getInstance("SHA-256")
                var verified = 0L
                temp.inputStream().buffered().use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        if (n == 0) continue
                        destinationHash.update(buffer, 0, n)
                        verified += n
                    }
                }
                check(copied == verified && sourceHash.digest().contentEquals(destinationHash.digest())) {
                    "A verificação de integridade falhou."
                }
                check(!target.exists()) { "O destino passou a existir durante a operação." }
                check(temp.renameTo(target)) { "Não foi possível finalizar a cópia." }
            } finally {
                // Não apaga target; apaga somente arquivo temporário conhecido.
                if (temp.exists()) temp.delete()
            }
        }
    }
}
