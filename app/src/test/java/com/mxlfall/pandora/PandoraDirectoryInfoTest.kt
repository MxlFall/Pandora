package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class PandoraDirectoryInfoTest {
    @Test fun matchesFileMetadataAndZeroSizedFolders() {
        val root = Files.createTempDirectory("pandora-list").toFile()
        try {
            val file = File(root, "img.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val info = PandoraDirectoryInfo.read(file)
            assertTrue(info.regularFile)
            assertFalse(info.directory)
            assertEquals(3L, info.size)
            assertEquals(file.lastModified(), info.modified)
            val folder = PandoraDirectoryInfo.read(root)
            assertTrue(folder.directory)
            assertFalse(folder.regularFile)
            assertEquals(0L, folder.size)
        } finally { root.deleteRecursively() }
    }

    @Test fun missingFileReturnsSafeMetadata() {
        val root = Files.createTempDirectory("pandora-missing").toFile()
        try {
            val info = PandoraDirectoryInfo.read(File(root, "missing"))
            assertFalse(info.directory)
            assertFalse(info.regularFile)
            assertEquals(0L, info.size)
            assertEquals(0L, info.modified)
        } finally { root.deleteRecursively() }
    }
}
