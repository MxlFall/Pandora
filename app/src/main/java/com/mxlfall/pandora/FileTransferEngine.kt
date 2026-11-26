package com.mxlfall.pandora

import android.content.ContentResolver
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.security.MessageDigest

/** Cópia com verificação SHA-256; nunca substitui destino existente. */
internal object FileTransferEngine {
    data class Report(val completed: Int, val errors: List<String>) {
        fun summary(): String = completed.toString() + " operação(ões) concluída(s)." +
            if (errors.isEmpty()) "" else " Erros: " + errors.take(3).joinToString("; ")
    }

    fun execute(
        resolver: ContentResolver,
        sources: List<DocumentFile>,
        destination: DocumentFile,
        move: Boolean,
        ancestors: Set<Uri>
    ): Report {
        if (!destination.isDirectory || !destination.canWrite())
            return Report(0, listOf("Destino sem permissão de escrita"))
        var completed = 0
        val errors = mutableListOf<String>()
        for (source in sources) {
            val name = source.name ?: "Sem nome"
            try {
                require(source.exists()) { "Origem indisponível" }
                require(!move || source.isFile) { "Por segurança, mover pastas ainda não está disponível; use Copiar." }
                require(source.canRead()) { "Origem sem permissão de leitura" }
                require(source.uri != destination.uri) { "Origem e destino são iguais" }
                require(!source.isDirectory || source.uri !in ancestors) {
                    "Não é possível copiar uma pasta para dentro dela mesma"
                }
                require(destination.findFile(name) == null) { "Nome já existe no destino" }
                copyRecursively(resolver, source, destination, 0)
                if (move && !source.delete()) {
                    errors.add(name + ": cópia verificada, mas origem não removida; ambos foram mantidos")
                } else completed++
            } catch (e: Exception) {
                errors.add(name + ": " + (e.message ?: "falha na operação"))
            }
        }
        return Report(completed, errors)
    }

    private fun copyRecursively(
        resolver: ContentResolver, source: DocumentFile, destination: DocumentFile, depth: Int
    ) {
        require(depth < 40) { "Limite de profundidade excedido" }
        val name = source.name ?: error("Arquivo sem nome")
        require(destination.findFile(name) == null) { "Nome duplicado" }
        if (source.isDirectory) {
            val created = destination.createDirectory(name) ?: error("Não foi possível criar diretório")
            try {
                source.listFiles().forEach { copyRecursively(resolver, it, created, depth + 1) }
            } catch (e: Exception) {
                if (!created.delete())
                    error("Cópia parcial não pôde ser removida de " + name)
                throw e
            }
        } else {
            require(source.isFile) { "Tipo de arquivo desconhecido" }
            val created = destination.createFile(source.type ?: "application/octet-stream", name)
                ?: error("Não foi possível criar arquivo")
            try {
                val sourceDigest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                (resolver.openInputStream(source.uri) ?: error("Não foi possível ler origem")).use { input ->
                    (resolver.openOutputStream(created.uri, "w") ?: error("Não foi possível gravar destino")).use { output ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (n == 0) continue
                            output.write(buffer, 0, n)
                            sourceDigest.update(buffer, 0, n)
                            written += n
                        }
                        output.flush()
                    }
                }
                val destinationDigest = MessageDigest.getInstance("SHA-256")
                var verified = 0L
                (resolver.openInputStream(created.uri) ?: error("Não foi possível verificar destino")).use { input ->
                    val buffer = ByteArray(65536)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        destinationDigest.update(buffer, 0, n)
                        verified += n
                    }
                }
                check(written == verified && sourceDigest.digest().contentEquals(destinationDigest.digest())) {
                    "Falha na verificação de integridade"
                }
            } catch (e: Exception) {
                if (!created.delete()) error("Arquivo parcial não pôde ser removido do destino: " + name)
                throw e
            }
        }
    }
}
