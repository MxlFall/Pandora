package com.mxlfall.pandora

import java.io.File
import java.util.UUID

internal enum class RenameMode { NAME_NUMBER, PREFIX_ORIGINAL }

internal data class RenamePlan(val source: File, val target: File)

/**
 * Ordenação natural: sequências de dígitos são comparadas pelo valor numérico,
 * de forma que IMG_2 venha antes de IMG_10. Espaços e maiúsculas são ignorados.
 */
internal fun naturalCompare(left: String, right: String): Int {
    var i = 0
    var j = 0
    while (i < left.length && j < right.length) {
        val a = left[i]
        val b = right[j]
        if (a in '0'..'9' && b in '0'..'9') {
            val startA = i
            while (i < left.length && left[i] in '0'..'9') i++
            val startB = j
            while (j < right.length && right[j] in '0'..'9') j++
            val digitsA = left.substring(startA, i).trimStart('0')
            val digitsB = right.substring(startB, j).trimStart('0')
            if (digitsA.length != digitsB.length) return digitsA.length.compareTo(digitsB.length)
            val compared = digitsA.compareTo(digitsB)
            if (compared != 0) return compared
        } else {
            val compared = a.lowercaseChar().compareTo(b.lowercaseChar())
            if (compared != 0) return compared
            i++
            j++
        }
    }
    return (left.length - i).compareTo(right.length - j)
}

internal object BatchRename {
    private fun validate(text: String) {
        require(text.isNotBlank() && '/' !in text && '\\' !in text &&
            text != "." && text != "..") { "Nome ou prefixo inválido." }
    }

    fun plan(files: List<File>, mode: RenameMode, text: String, first: Int): List<RenamePlan> {
        validate(text)
        require(first >= 0) { "Número inicial deve ser positivo." }
        require(files.isNotEmpty()) { "Nenhum arquivo selecionado." }
        require(files.size <= 5000) { "Selecione no máximo 5.000 itens por operação." }
        val paths = files.map { it.canonicalPath }.toSet()
        require(paths.size == files.size) { "Seleção duplicada." }
        val ordered = files.sortedWith(Comparator<File> { a, b -> naturalCompare(a.name, b.name) })
        val proposed = ordered.mapIndexed { index, source ->
            val extension = if (source.isFile && source.name.lastIndexOf('.') > 0)
                source.name.substring(source.name.lastIndexOf('.')) else ""
            val newName = when (mode) {
                RenameMode.NAME_NUMBER -> text + (first + index) + extension
                RenameMode.PREFIX_ORIGINAL -> text + source.name
            }
            validate(newName)
            RenamePlan(source, File(source.parentFile, newName))
        }
        require(proposed.map { it.target.canonicalPath }.toSet().size == proposed.size) {
            "Os nomes de destino são repetidos."
        }
        for (item in proposed) {
            require(!item.target.exists() || item.target.canonicalPath in paths) {
                "Já existe outro item chamado " + item.target.name
            }
        }
        return proposed
    }

    private fun occupied(file: File): Boolean =
        java.nio.file.Files.exists(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)

    fun apply(plan: List<RenamePlan>): String = applyInternal(plan,true) { from,to ->
        java.nio.file.Files.move(from.toPath(),to.toPath())
    }

    // The injectable mover permits deterministic tests of failures after staging.
    fun apply(plan: List<RenamePlan>, move: (File, File) -> Unit): String = applyInternal(plan,false,move)

    private fun applyInternal(plan: List<RenamePlan>, directSingle:Boolean, move: (File,File)->Unit):String {
        require(plan.isNotEmpty()) { "Nenhuma alteração programada." }
        require(plan.size <= 5000) { "Selecione no máximo 5.000 itens por operação." }
        val originals = plan.map { it.source.canonicalPath }.toSet()
        require(originals.size == plan.size) { "Seleção duplicada." }
        require(plan.map { it.target.canonicalPath }.toSet().size == plan.size) {
            "Os nomes de destino são repetidos."
        }
        for (item in plan) {
            require(item.source.exists() && item.source.canWrite()) { "Origem inacessível: " + item.source.name }
            require(!java.nio.file.Files.isSymbolicLink(item.source.toPath())) { "Links simbólicos não são permitidos." }
            require(item.source.parentFile?.canonicalPath == item.target.parentFile?.canonicalPath) {
                "Renomear não permite mudar de pasta."
            }
            PandoraPathPolicy.validateSegment(item.target.name)
            require(item.target.name.toByteArray(Charsets.UTF_8).size <= 255) { "Nome de destino muito longo." }
            require(!occupied(item.target) || item.target.canonicalPath in originals) {
                "O nome já existe: " + item.target.name
            }
            var parent = item.source.parentFile
            while (parent != null) {
                require(parent.canonicalPath !in originals) { "Não selecione uma pasta e seus itens ao mesmo tempo." }
                parent = parent.parentFile
            }
        }
        // Ordinary single-file or directory renames need only one metadata
        // operation. Swaps, cycles and case-only names keep staged rollback.
        if(directSingle&&plan.size==1){
            val item=plan.single()
            if(item.source.absolutePath==item.target.absolutePath)return "0 item(ns) renomeado(s)."
            if(!occupied(item.target)){
                move(item.source,item.target)
                return "1 item(ns) renomeado(s)."
            }
        }
        data class Move(val original: File, val temporary: File, val final: File, var active: File)
        val staged = mutableListOf<Move>()
        fun moveUnique(from: File, to: File) {
            require(!occupied(to)) { "O nome já existe: " + to.name }
            move(from, to)
        }
        try {
            for (item in plan.filter { it.source.absolutePath != it.target.absolutePath }) {
                val temporary = File(item.source.parentFile, ".pandora-rename-" + UUID.randomUUID())
                moveUnique(item.source, temporary)
                staged.add(Move(item.source, temporary, item.target, temporary))
            }
            for (item in staged) {
                moveUnique(item.active, item.final)
                item.active = item.final
            }
        } catch (error: Exception) {
            // Vacate published names FIRST, including swaps and longer cycles.
            // Never overwrite an occupied name, even if recovery itself fails.
            for (item in staged) {
                if (item.active != item.temporary) {
                    runCatching {
                        moveUnique(item.active, item.temporary)
                        item.active = item.temporary
                    }
                }
            }
            for (item in staged) {
                runCatching {
                    if (item.active != item.original) {
                        moveUnique(item.active, item.original)
                        item.active = item.original
                    }
                }
            }
            val pending = staged.filter { it.active != it.original }
            val recovery = if (pending.isEmpty()) "Nomes originais restaurados."
                else "Recuperação parcial; arquivos preservados em: " +
                    pending.take(5).joinToString("; ") { it.active.absolutePath } +
                    if (pending.size > 5) " (e mais " + (pending.size - 5) + ")" else ""
            throw IllegalStateException(
                "Renomeação interrompida. " + recovery + " " + (error.message ?: ""), error
            )
        }
        return staged.size.toString() + " item(ns) renomeado(s)."
    }
}
