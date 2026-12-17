package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

/** Publish text only after a successful write; never intentionally replace an item. */
internal object PandoraLocalCreate {
    fun create(folder: File, name: String, kind: String, content: String = "") {
        require(folder.isDirectory && folder.canWrite()) { "Pasta sem permissão para escrita." }
        PandoraPathPolicy.validateSegment(name)
        require(name.toByteArray(Charsets.UTF_8).size <= 255) { "Nome de destino muito longo." }
        require(kind in setOf("folder", "file", "text")) { "Tipo de criação não permitido." }
        if (kind == "text") require(content.length <= 1024 * 1024) { "Texto muito grande." }
        val target = File(folder, name)
        require(!Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Já existe um item com esse nome." }
        if (kind != "text") {
            val created = if (kind == "folder") target.mkdir() else target.createNewFile()
            require(created) { "Não foi possível criar o item." }
            return
        }
        val bytes = content.toByteArray(Charsets.UTF_8)
        PandoraStorageErrors.requireSpace(folder, bytes.size.toLong())
        val temporary = Files.createTempFile(folder.toPath(), ".pandora-text-", ".tmp")
        try {
            Files.write(temporary, bytes)
            require(!Files.exists(target.toPath(), LinkOption.NOFOLLOW_LINKS)) { "Já existe um item com esse nome." }
            Files.move(temporary, target.toPath())
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
