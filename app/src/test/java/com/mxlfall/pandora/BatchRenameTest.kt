package com.mxlfall.pandora

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRenameTest {
    @Test
    fun naturalOrderComparesNumbersByValue() {
        assertTrue(naturalCompare("IMG_2.jpg", "IMG_10.jpg") < 0)
        assertTrue(naturalCompare("IMG_10.jpg", "IMG_2.jpg") > 0)
        assertEquals(0, naturalCompare("IMG_01.jpg", "img_1.jpg"))
    }

    @Test
    fun numberingFollowsNaturalOrder() {
        val dir = Files.createTempDirectory("pandora-rename").toFile()
        try {
            val files = listOf("IMG_10.jpg", "IMG_2.jpg", "IMG_1.jpg").map { name ->
                File(dir, name).apply { writeText("x") }
            }
            val plan = BatchRename.plan(files, RenameMode.NAME_NUMBER, "Foto ", 1)
            assertEquals(listOf("IMG_1.jpg", "IMG_2.jpg", "IMG_10.jpg"), plan.map { it.source.name })
            assertEquals(listOf("Foto 1.jpg", "Foto 2.jpg", "Foto 3.jpg"), plan.map { it.target.name })
        } finally {
            dir.deleteRecursively()
        }
    }
}
