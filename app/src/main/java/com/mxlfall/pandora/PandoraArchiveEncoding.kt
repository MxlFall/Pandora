package com.mxlfall.pandora

import java.io.File
import java.nio.charset.Charset

/** Explicit, session-only fallback for ZIPs whose filename flag is not UTF-8.
 * UTF-8-marked entries are decoded by ZipFile according to the ZIP specification. */
internal object PandoraArchiveEncoding {
    private val allowed=setOf("UTF-8","CP437","windows-1252","Shift_JIS","GBK")
    private val overrides=linkedMapOf<String,String>()
    @Synchronized fun set(file:File,name:String){
        require(name in allowed){"Codificação não suportada."}
        Charset.forName(name)
        val path=file.canonicalPath
        if(name=="UTF-8")overrides.remove(path)
        else{
            if(!overrides.containsKey(path))require(overrides.size<64){"Limite de codificações nesta sessão."}
            overrides[path]=name
        }
    }
    @Synchronized fun name(file:File):String=overrides[file.canonicalPath]?:"UTF-8"
    fun charset(file:File):Charset=Charset.forName(name(file))
    fun revision(file:File):String=file.length().toString()+":"+file.lastModified()+":"+name(file)
}
