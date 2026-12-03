package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.FileVisitResult
import java.nio.file.attribute.BasicFileAttributes

internal object PandoraTrashPaths {
    fun child(root:File,parts:List<String>):File{
        var result=root
        require(!Files.isSymbolicLink(result.toPath())){"Link simbólico não permitido."}
        for(part in parts){
            PandoraPathPolicy.validateSegment(part)
            result=File(result,part)
            require(!Files.isSymbolicLink(result.toPath())){"Link simbólico não permitido."}
            require(PandoraPathPolicy.isChild(root.canonicalPath,result.canonicalPath)){"Caminho inválido."}
        }
        return result
    }
    /** Never traverse symbolic links while permanently deleting a tree. */
    fun remove(file:File){
        if(!Files.exists(file.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))return
        Files.walkFileTree(file.toPath(),object:SimpleFileVisitor<Path>(){
            override fun visitFile(path:Path,attrs:BasicFileAttributes):FileVisitResult{
                Files.delete(path);return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(path:Path,error:java.io.IOException?):FileVisitResult{
                if(error!=null)throw error
                Files.delete(path);return FileVisitResult.CONTINUE
            }
        })
    }
}
