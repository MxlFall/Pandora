package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

/** Detect ordinary external edits to a source tree before removing a verified copy.
 * This is a metadata guard, not a filesystem transaction or a second content hash. */
internal object PandoraSourceStamp {
    data class Stamp(val folder:Boolean,val size:Long,val modified:Long,val key:String?)
    fun capture(root:File):Map<String,Stamp>{
        val result=linkedMapOf<String,Stamp>()
        fun walk(file:File,path:String,depth:Int){
            PandoraOperation.check()
            require(depth<48&&result.size<100000){"Origem grande demais para conferir com segurança."}
            val attrs=Files.readAttributes(file.toPath(),BasicFileAttributes::class.java,LinkOption.NOFOLLOW_LINKS)
            require(attrs.isDirectory||attrs.isRegularFile){"Origem contém um link simbólico ou item especial."}
            result[path]=Stamp(attrs.isDirectory,if(attrs.isDirectory)0L else attrs.size(),attrs.lastModifiedTime().toMillis(),attrs.fileKey()?.toString())
            if(attrs.isDirectory){
                val children=file.listFiles()?:error("Não foi possível conferir a pasta de origem.")
                children.forEach{walk(it,if(path.isEmpty())it.name else "$path/"+it.name,depth+1)}
            }
        }
        walk(root,"",0)
        return result
    }
    fun requireUnchanged(root:File,expected:Map<String,Stamp>){
        require(capture(root)==expected){"Origem mudou durante a operação; a cópia foi mantida e a origem não será apagada."}
    }
}
