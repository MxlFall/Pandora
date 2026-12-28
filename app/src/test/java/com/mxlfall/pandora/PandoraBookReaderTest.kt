package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PandoraBookReaderTest {
    private fun tempDir(): File = Files.createTempDirectory("pandora-book-test").toFile()

    private fun writeEpub(
        dir: File,
        chapters: List<String>,
        encrypted: Boolean = false,
        externalChapter: Boolean = false,
        titles: List<String>? = null
    ): File {
        val file = File(dir, "book.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun entry(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            entry("META-INF/container.xml",
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?><container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>")
            if (encrypted) entry("META-INF/encryption.xml", "<encryption/>")
            val manifest = chapters.indices.joinToString("") { i ->
                val href = if (externalChapter && i == 0) "https://evil.example/chap.xhtml" else "chap$i.xhtml"
                "<item id=\"c$i\" href=\"$href\" media-type=\"application/xhtml+xml\"/>"
            }
            val spine = chapters.indices.joinToString("") { i -> "<itemref idref=\"c$i\"/>" }
            entry("OEBPS/content.opf", "<package><manifest>$manifest</manifest><spine>$spine</spine></package>")
            chapters.forEachIndexed { i, text ->
                val head = titles?.let { "<head><title>${it[i]}</title></head>" }.orEmpty()
                entry("OEBPS/chap$i.xhtml", "<html>$head<body><p>$text</p></body></html>")
            }
        }
        return file
    }

    @Test fun epubPequenoLePaginasEmMemoria() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Primeiro capítulo", "Segundo capítulo"))
            val pages = PandoraBookReader.read(file, "epub", dir)
            assertEquals(2, pages.size)
            assertEquals("Primeiro capítulo", pages[0])
            assertEquals("Segundo capítulo", pages[1])
            assertFalse(pages is PandoraBookReader.DiskBackedPages)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubSemDiretorioTemporarioPermaneceCompativel() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Texto"))
            val pages = PandoraBookReader.read(file, "epub")
            assertEquals(1, pages.size)
            assertEquals("Texto", pages[0])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubGrandeDerramaParaDiscoELêPaginas() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Alpha", "Beta", "Gamma", "Delta"))
            val expected = PandoraBookReader.read(file, "epub", dir, Int.MAX_VALUE)
            val actual = PandoraBookReader.read(file, "epub", dir, 1)
            assertTrue(actual is PandoraBookReader.DiskBackedPages)
            assertEquals(expected.size, actual.size)
            for (i in expected.indices) assertEquals(expected[i], actual[i])
            (actual as PandoraBookReader.DiskBackedPages).close()
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".pages") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubCriptografadoRejeitado() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Texto"), encrypted = true)
            assertThrows(Exception::class.java) { PandoraBookReader.read(file, "epub", dir) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubComCapituloExternoRejeitado() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Texto"), externalChapter = true)
            assertThrows(Exception::class.java) { PandoraBookReader.read(file, "epub", dir) }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubExpoeCapitulosComTitulos() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Um", "Dois", "Três"), titles = listOf("Intro", "Meio", "Fim"))
            val chapters = mutableListOf<Pair<String, Int>>()
            val pages = PandoraBookReader.read(file, "epub", dir, chapterSink = { title, start -> chapters.add(title to start) })
            assertEquals(3, pages.size)
            assertEquals(3, chapters.size)
            assertEquals("Intro" to 0, chapters[0])
            assertEquals("Meio" to 1, chapters[1])
            assertEquals("Fim" to 2, chapters[2])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun epubSemTituloUsaRotuloNumerado() {
        val dir = tempDir()
        try {
            val file = writeEpub(dir, chapters = listOf("Um", "Dois"))
            val chapters = mutableListOf<Pair<String, Int>>()
            PandoraBookReader.read(file, "epub", dir, chapterSink = { title, start -> chapters.add(title to start) })
            assertEquals("Capítulo 1" to 0, chapters[0])
            assertEquals("Capítulo 2" to 1, chapters[1])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun docxGrandeDerramaParaDisco() {
        val dir = tempDir()
        try {
            val file = File(dir, "big.docx")
            val text = "x".repeat(20000)
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>$text</w:t></w:r></w:p></w:body></w:document>".toByteArray())
                zip.closeEntry()
            }
            val expected = PandoraBookReader.read(file, "docx", dir, Int.MAX_VALUE)
            val actual = PandoraBookReader.read(file, "docx", dir, 1)
            assertTrue(actual is PandoraBookReader.DiskBackedPages)
            assertEquals(expected.size, actual.size)
            for (i in expected.indices) assertEquals(expected[i], actual[i])
            (actual as PandoraBookReader.DiskBackedPages).close()
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".pages") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fb2GrandeDerramaParaDisco() {
        val dir = tempDir()
        try {
            val file = File(dir, "big.fb2")
            file.writeText("<FictionBook><body><section><p>${"y".repeat(20000)}</p></section></body></FictionBook>")
            val expected = PandoraBookReader.read(file, "fb2", dir, Int.MAX_VALUE)
            val actual = PandoraBookReader.read(file, "fb2", dir, 1)
            assertTrue(actual is PandoraBookReader.DiskBackedPages)
            assertEquals(expected.size, actual.size)
            for (i in expected.indices) assertEquals(expected[i], actual[i])
            (actual as PandoraBookReader.DiskBackedPages).close()
            assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".pages") })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun docxLeTexto() {
        val dir = tempDir()
        try {
            val file = File(dir, "book.docx")
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body><w:p><w:r><w:t>Olá documento</w:t></w:r></w:p></w:body></w:document>".toByteArray())
                zip.closeEntry()
            }
            val pages = PandoraBookReader.read(file, "docx", dir)
            assertEquals(1, pages.size)
            assertTrue(pages[0].contains("Olá documento"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fb2LeTextoEBuscaParesSubstitutos() {
        val dir = tempDir()
        try {
            val emojiText = "a".repeat(7999) + "😀" + "b".repeat(20)
            val file = File(dir, "book.fb2")
            file.writeText("<FictionBook><body><section><p>$emojiText</p></section></body></FictionBook>")
            val pages = PandoraBookReader.read(file, "fb2", dir)
            assertEquals(emojiText, pages.joinToString(""))
            for (page in pages) {
                assertFalse(page.isNotEmpty() && Character.isLowSurrogate(page[0]))
                assertFalse(page.isNotEmpty() && Character.isHighSurrogate(page.last()))
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun fb2CompactadoLeTextoECapaSemAlterarOriginal(){
        val dir=tempDir()
        try{
            val cover=byteArrayOf(1,2,3,4,5)
            val xml="""<FictionBook xmlns:xlink="http://www.w3.org/1999/xlink">
                <description><title-info><coverpage><image xlink:href="#capa"/></coverpage></title-info></description>
                <body><section><p>Leitura Pandora.</p></section></body>
                <binary id="outro" content-type="image/png">AAAA</binary>
                <binary id="capa" content-type="image/png">${java.util.Base64.getEncoder().encodeToString(cover)}</binary></FictionBook>"""
            val plain=File(dir,"livro.fb2").apply{writeText(xml)}
            val zipped=File(dir,"livro.FB2.ZIP")
            ZipOutputStream(zipped.outputStream()).use{zip->
                zip.putNextEntry(ZipEntry("livros/livro.fb2"));zip.write(xml.toByteArray());zip.closeEntry()
            }
            val original=zipped.readBytes()
            assertEquals("fb2",PandoraDocumentFormats.kind(zipped.name))
            assertEquals(PandoraBookReader.read(plain,"fb2"),PandoraBookReader.read(zipped,"fb2"))
            assertEquals(listOf("Leitura Pandora."),PandoraBookReader.read(zipped,"fb2"))
            org.junit.Assert.assertArrayEquals(cover,PandoraBookReader.fb2Cover(plain))
            org.junit.Assert.assertArrayEquals(cover,PandoraBookReader.fb2Cover(zipped))
            org.junit.Assert.assertArrayEquals(original,zipped.readBytes())
        }finally{dir.deleteRecursively()}
    }

    @Test fun fb2CompactadoRecusaCaminhosInvalidosEAmbiguidade(){
        val dir=tempDir()
        try{
            val xml="<FictionBook><body><p>Original</p></body></FictionBook>"
            fun book(name:String,entries:List<String>)=File(dir,name).also{file->
                ZipOutputStream(file.outputStream()).use{zip->for(entry in entries){
                    zip.putNextEntry(ZipEntry(entry));zip.write(xml.toByteArray());zip.closeEntry()
                }}
            }
            for(file in listOf(book("bad.fb2.zip",listOf("../bad.fb2")),book("many.fb2.zip",listOf("a.fb2","b.fb2")))){
                assertThrows(IllegalArgumentException::class.java){PandoraBookReader.read(file,"fb2")}
            }
        }finally{dir.deleteRecursively()}
    }
}
