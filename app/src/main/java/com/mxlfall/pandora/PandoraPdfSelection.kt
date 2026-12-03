package com.mxlfall.pandora

/** Parse one-based pages and ranges, preserve document order, eliminate duplicates. */
internal object PandoraPdfSelection {
    fun parse(input:String,count:Int):List<Int>{
        require(count in 1..100000){"Quantidade de páginas não suportada."}
        require(input.isNotBlank()&&input.length<=4096){"Informe as páginas (ex.: 1, 3-5)."}
        val result=sortedSetOf<Int>()
        for(part in input.split(',')){
            val match=Regex("""\s*(\d+)\s*(?:-\s*(\d+)\s*)?""").matchEntire(part)
                ?:error("Intervalo inválido: "+part.trim())
            val start=match.groupValues[1].toIntOrNull()?:error("Página inválida.")
            val end=match.groupValues[2].ifEmpty{match.groupValues[1]}.toIntOrNull()?:error("Página inválida.")
            require(start in 1..count&&end in start..count){"Páginas fora do intervalo 1–$count."}
            for(n in start..end)result.add(n-1)
        }
        require(result.isNotEmpty()){"Selecione pelo menos uma página."}
        return result.toList()
    }
}
