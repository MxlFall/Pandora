package com.mxlfall.pandora

import java.io.File
import java.io.IOException
import java.util.Locale

internal object PandoraStorageErrors {
    fun describe(error:Throwable):String{
        val messages=generateSequence(error){it.cause?.takeIf{c->c!==it}}.take(8).mapNotNull{it.message?.takeIf(String::isNotBlank)}.distinct().toList()
        val details=messages.joinToString(" · ").ifBlank{"Erro sem detalhes informado pelo sistema."}
        val lower=details.lowercase(Locale.ROOT)
        val reason=when{
            listOf("enospc","no space left","disk full","not enough space","espaço insuficiente","sem espaço","edquot","quota exceeded").any{it in lower}->"Memória cheia ou espaço insuficiente no armazenamento."
            listOf("eacces","eperm","permission denied","access denied","sem permissão","read-only","erofs").any{it in lower}->"Sem permissão de escrita ou armazenamento somente leitura."
            listOf("enoent","no such file","não encontrado","não existe").any{it in lower}->"Arquivo ou pasta não encontrado."
            listOf("efbig","file too large","arquivo grande demais").any{it in lower}->"Arquivo acima do limite do armazenamento ou formato."
            listOf("eio","input/output error","i/o error").any{it in lower}->"Erro de leitura/gravação do armazenamento. Confira o cartão SD."
            listOf("eexist","already exists","já existe","passou a existir").any{it in lower}->"Já existe um item com esse nome."
            else->null
        }
        return if(reason==null||details.startsWith(reason))details else "$reason\n$details"
    }
    fun requireSpace(folder:File,bytes:Long){
        if(bytes<=0)return
        val total=folder.totalSpace;val free=folder.usableSpace
        if(total>0&&free>=0&&bytes>free)throw IOException("Espaço insuficiente: necessários $bytes bytes; disponíveis $free bytes.")
    }
}
