package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class PandoraTrashPathsTest {
    @Test fun childValidation(){
        val root=Files.createTempDirectory("trash-test").toFile()
        try{
            assertEquals(File(root,"folder/a.txt"),PandoraTrashPaths.child(root,listOf("folder","a.txt")))
            for(value in listOf("..",".","a/b","a\\b","")){
                assertTrue(value,runCatching{PandoraTrashPaths.child(root,listOf(value))}.isFailure)
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun deletionDoesNotFollowSymlink(){
        val root=Files.createTempDirectory("trash-test").toFile()
        try{
            val outside=File(root,"outside").apply{mkdir()}
            val safe=File(outside,"keep.txt").apply{writeText("keep")}
            val bin=File(root,"bin").apply{mkdir()}
            Files.createSymbolicLink(File(bin,"link").toPath(),outside.toPath())
            assertTrue(runCatching{PandoraTrashPaths.child(bin,listOf("link"))}.isFailure)
            PandoraTrashPaths.remove(bin)
            assertFalse(bin.exists());assertEquals("keep",safe.readText())
        }finally{root.deleteRecursively()}
    }
}
