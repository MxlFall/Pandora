package com.mxlfall.pandora
import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
class PandoraStorageAnalysisTest {
    @Test fun hashesActualContentNotNamesOrSizes(){
        val dir=Files.createTempDirectory("pandora-analysis-test").toFile()
        try{
            val a=dir.resolve("a");val b=dir.resolve("b");val c=dir.resolve("c")
            a.writeText("abc");b.writeText("abc");c.writeText("xyz")
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",PandoraStorageAnalysis.digest(a))
            assertEquals(PandoraStorageAnalysis.digest(a),PandoraStorageAnalysis.digest(b))
            assertNotEquals(PandoraStorageAnalysis.digest(a),PandoraStorageAnalysis.digest(c))
            assertNull(PandoraStorageAnalysis.digest(a){true})
        }finally{dir.deleteRecursively()}
    }
}
