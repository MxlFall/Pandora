package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PandoraArchiveBrowserTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun implicitFoldersAndPaginationWithoutExtraction() {
        val archive = temp.newFile("sample.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            for (i in 0 until 701) {
                zip.putNextEntry(ZipEntry("Fotos/sub/$i.txt"))
                zip.write("hello".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("vazia/"))
            zip.closeEntry()
        }
        val root = PandoraArchiveBrowser.children(archive, "", 0)
        assertEquals(listOf("Fotos", "vazia"), root.items.map { it.name })
        assertTrue(root.items.all { it.folder })
        assertEquals("sub", PandoraArchiveBrowser.children(archive, "Fotos", 0).items.single().name)
        assertEquals(701, PandoraArchiveBrowser.children(archive, "Fotos/sub", 0).total)
        assertEquals(100, PandoraArchiveBrowser.children(archive, "Fotos/sub", 0).items.size)
        assertEquals(1, PandoraArchiveBrowser.children(archive, "Fotos/sub", 700).items.size)
        assertEquals(500, PandoraArchiveBrowser.children(archive, "Fotos/sub", 0, 500).items.size)
        assertEquals(201, PandoraArchiveBrowser.children(archive, "Fotos/sub", 500, 500).items.size)
        assertTrue(PandoraArchiveBrowser.children(archive, "vazia", 0).items.isEmpty())
        PandoraArchiveBrowser.requireFileEntry(archive,"Fotos/sub/0.txt")
        assertThrows(IllegalArgumentException::class.java){PandoraArchiveBrowser.requireFileEntry(archive,"Fotos/sub")}
        assertThrows(IllegalArgumentException::class.java){PandoraArchiveBrowser.requireFileEntry(archive,"missing.txt")}
        assertEquals("hello" to false, PandoraArchiveBrowser.textPreview(archive, "Fotos/sub/0.txt"))
        assertEquals(listOf("sample.zip"), temp.root.list()!!.toList())
    }

    @Test fun unsafeZipIsRejected() {
        val archive = temp.newFile("unsafe.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("../escape.txt"))
            zip.write(1)
            zip.closeEntry()
        }
        assertThrows(IllegalArgumentException::class.java) {
            PandoraArchiveBrowser.children(archive, "", 0)
        }
    }

    @Test fun textPreviewIsBounded() {
        val archive = temp.newFile("large.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("large.txt"))
            zip.write(ByteArray(200000) { 65 })
            zip.closeEntry()
        }
        val preview = PandoraArchiveBrowser.textPreview(archive, "large.txt")
        assertEquals(128 * 1024, preview.first.length)
        assertTrue(preview.second)
    }

    @Test fun naturalOrderKeepsFoldersFirst() {
        val archive=temp.newFile("natural.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            for(name in listOf("page10.jpg","page2.jpg","page01.jpg","folder10/","folder2/")){
                zip.putNextEntry(ZipEntry(name))
                if(!name.endsWith("/"))zip.write(1)
                zip.closeEntry()
            }
        }
        assertEquals(listOf("folder2","folder10","page01.jpg","page2.jpg","page10.jpg"),
            PandoraArchiveBrowser.children(archive,"",0).items.map{it.name})
    }
}
