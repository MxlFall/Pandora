package com.mxlfall.pandora

/**
 * Lógica pura de seleção do explorador, sem dependências Android,
 * para permitir testes unitários de intervalo, inversão e limpeza.
 */
internal object ExplorerSelection {

    /**
     * Seleciona todos os itens entre [anchor] e [target], inclusive,
     * respeitando a ordem atual da lista visível. Se um dos extremos
     * não estiver na lista, seleciona apenas [target].
     */
    fun range(paths: List<String>, anchor: String, target: String): Set<String> {
        val start = paths.indexOf(anchor)
        val end = paths.indexOf(target)
        if (start < 0 || end < 0) return linkedSetOf(target)
        val from = minOf(start, end)
        val to = maxOf(start, end)
        return paths.subList(from, to + 1).toCollection(LinkedHashSet())
    }

    /**
     * Seleciona o intervalo [anchor, target] preservando os itens que já
     * estavam selecionados. A ordem usada é a [paths] recebida, que deve
     * refletir a ordem efetivamente exibida na interface no momento do toque.
     */
    fun rangeUnion(selected: Set<String>, paths: List<String>, anchor: String, target: String): Set<String> =
        (selected + range(paths, anchor, target)).toCollection(LinkedHashSet())

    /** Inverte a seleção considerando apenas os itens atualmente visíveis. */
    fun invert(paths: List<String>, selected: Set<String>): Set<String> =
        paths.filterTo(LinkedHashSet()) { it !in selected }
}
