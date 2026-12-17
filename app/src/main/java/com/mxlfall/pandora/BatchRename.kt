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

    fun apply(plan: List<RenamePlan>): String {
        require(plan.isNotEmpty()) { "Nenhuma alteração programada." }
        val originals = plan.map { it.source.canonicalPath }.toSet()
        require(originals.size == plan.size) { "Seleção duplicada." }
        for (item in plan) {
            require(item.source.exists() && item.source.canWrite()) { "Origem inacessível: " + item.source.name }
            require(!item.target.exists() || item.target.canonicalPath in originals) {
                "O nome já existe: " + item.target.name
            }
        }
        data class Move(val original: File, val temporary: File, val final: File)
        val staged = mutableListOf<Move>()
        var completed = 0
        try {
            for (item in plan) {
                val temporary = File(item.source.parentFile, ".pandora-rename-" + UUID.randomUUID())
                require(item.source.renameTo(temporary)) { "Falha ao preparar " + item.source.name }
                staged.add(Move(item.source, temporary, item.target))
            }
            for (item in staged) {
                require(item.temporary.renameTo(item.final)) {
                    "Falha ao renomear para " + item.final.name
                }
                completed++
            }
        } catch (error: Exception) {
            for (item in staged.asReversed()) {
                val active = if (item.final.exists() && !item.temporary.exists()) item.final else item.temporary
                if (active.exists()) active.renameTo(item.original)
            }
            throw IllegalStateException(
                "Renomeação interrompida; verifique os nomes na pasta. " + (error.message ?: ""), error
            )
        }
        return completed.toString() + " item(ns) renomeado(s)."
    }
}
