package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class PandoraDocumentQueueTest {
    private fun touch(dir: File, name: String): File = File(dir, name).apply { writeText("x") }
    private fun tempDir(): File = Files.createTempDirectory("pandora-queue").toFile()

    @Test fun queueOrdenaNaturaisEMesmoTipo() {
        val dir = tempDir()
        try {
            val cap1 = touch(dir, "cap1.cbz")
            touch(dir, "cap2.cbz")
            touch(dir, "cap3.cbr")
            touch(dir, "cap10.cbz")
            touch(dir, "outro.pdf")
            touch(dir, "notas.txt")
            val queue = PandoraDocumentFormats.documentQueue(dir, cap1, "cbz")
            assertEquals(listOf("cap1.cbz", "cap2.cbz", "cap3.cbr", "cap10.cbz"), queue.map { it.name })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun queueMantemArquivoAtualNaPosicao() {
        val dir = tempDir()
        try {
            touch(dir, "cap1.cbz")
            val cap2 = touch(dir, "cap2.cbz")
            touch(dir, "cap10.cbz")
            val queue = PandoraDocumentFormats.documentQueue(dir, cap2, "cbz")
            assertEquals(1, queue.indexOf(cap2))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun queueSemPastaOuTipoDiferenteFicaSomenteAtual() {
        val dir = tempDir()
        try {
            val pdf = touch(dir, "doc.pdf")
            touch(dir, "cap1.cbz")
            assertEquals(listOf(pdf), PandoraDocumentFormats.documentQueue(dir, pdf, "pdf"))
            assertEquals(listOf(pdf), PandoraDocumentFormats.documentQueue(null, pdf, "pdf"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun queueRespeitaLimite() {
        val dir = tempDir()
        try {
            val files = (1..10).map { touch(dir, "cap$it.cbz") }
            val queue = PandoraDocumentFormats.documentQueue(dir, files[0], "cbz", limit = 3)
            assertEquals(3, queue.size)
            assertEquals(files[0], queue[0])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun queueIncluiVolumeAlemDoLimiteENaoDuplica(){
        val files=(1..650).map{File("cap$it.cbz")}
        val selected=files[620]
        val queue=PandoraDocumentFormats.queueWindow(files+selected,selected)
        assertEquals(500,queue.size)
        assertEquals(selected,queue.first{it==selected})
        assertEquals(1,queue.count{it==selected})
        assertEquals(files.last(),queue.last())
    }

    @Test fun queueDeFb2ReconheceArquivoCompactado(){
        val dir=tempDir()
        try{
            val first=touch(dir,"livro1.fb2")
            val second=touch(dir,"livro2.FB2.ZIP")
            touch(dir,"arquivo.zip")
            assertEquals(listOf(first,second),PandoraDocumentFormats.documentQueue(dir,first,"fb2"))
        }finally{dir.deleteRecursively()}
    }
}
