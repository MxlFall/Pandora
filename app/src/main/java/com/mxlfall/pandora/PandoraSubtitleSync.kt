package com.mxlfall.pandora

import java.util.Locale

/** Offset external SRT only. Never mutate the selected source. */
internal object PandoraSubtitleSync {
    private val time=Regex("""^(\d{1,3}):(\d{2}):(\d{2})[,.](\d{3})$""")
    private val timing=Regex("""^(\s*)(\d{1,3}:\d{2}:\d{2}[,.]\d{3})\s*-->\s*(\d{1,3}:\d{2}:\d{2}[,.]\d{3})(.*)$""")
    private fun parse(s:String):Long{
        val v=time.matchEntire(s)?.groupValues?:error("Tempo SRT inválido.")
        val hours=v[1].toLong();val minutes=v[2].toLong();val seconds=v[3].toLong()
        require(minutes<60&&seconds<60){"Tempo SRT inválido."}
        return ((hours*60+minutes)*60+seconds)*1000+v[4].toLong()
    }
    private fun format(ms:Long)=String.format(Locale.ROOT,"%02d:%02d:%02d,%03d",ms/3600000,ms/60000%60,ms/1000%60,ms%1000)
    fun shiftSrt(input:String,offset:Long):String{
        require(offset in -60000L..60000L){"Ajuste inválido."}
        val blocks=input.removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n').trim().split(Regex("\\n[ \\t]*\\n+"))
        var found=0
        val result=mutableListOf<String>()
        for(block in blocks){
            val lines=block.lines();val index=lines.indexOfFirst{timing.matches(it)}
            require(index in 0..1){"Estrutura SRT inválida."}
            val match=timing.matchEntire(lines[index])!!
            val start=parse(match.groupValues[2]);val end=parse(match.groupValues[3])
            require(end>start){"Intervalo SRT inválido."}
            found++
            if(end+offset<=0)continue
            val updated=lines.toMutableList()
            updated[index]=format((start+offset).coerceAtLeast(0))+" --> "+format(end+offset)+match.groupValues[4]
            result.add(updated.joinToString("\n"))
        }
        require(found>0&&result.isNotEmpty()){"Nenhuma legenda disponível nesse intervalo."}
        return result.joinToString("\n\n")+"\n"
    }
}
