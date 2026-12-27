package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64

class PandoraImageExportTest {
    @get:Rule val temp = TemporaryFolder()
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jYv0AAAAASUVORK5CYII="
    )
    private fun encoded(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

    @Test fun chunkedCopyIsPublishedOnlyAfterValidation() {
        val folder = temp.newFolder()
        val source = File(folder, "original.png").apply { writeBytes(png) }
        val export = PandoraImageExport()
        val session = export.begin(folder, "copia.png", "image/png", png.size.toLong(), 1, 1)
        assertFalse(File(folder, "copia.png").exists())
        assertEquals(8L, export.append(session, 0, encoded(png.copyOfRange(0, 8))))
        assertEquals(png.size.toLong(), export.append(session, 8, encoded(png.copyOfRange(8, png.size))))
        val saved = export.finish(session) { file, mime, width, height ->
            file.readBytes().contentEquals(png) && mime == "image/png" && width == 1 && height == 1
        }
        assertArrayEquals(png, saved.readBytes())
        assertArrayEquals(png, source.readBytes())
        assertEquals(setOf("original.png", "copia.png"), folder.list()!!.toSet())
    }

    @Test fun collisionAtStartAndFinishDoesNotOverwriteOriginal() {
        val folder = temp.newFolder()
        val export = PandoraImageExport()
        val original = File(folder, "original.png").apply { writeBytes(png) }
        assertThrows(IllegalArgumentException::class.java) {
            export.begin(folder, original.name, "image/png", png.size.toLong(), 1, 1)
        }
        val id = export.begin(folder, "race.png", "image/png", png.size.toLong(), 1, 1)
        export.append(id, 0, encoded(png))
        val collision = File(folder, "race.png").apply { writeText("intacto") }
        assertThrows(IllegalArgumentException::class.java) { export.finish(id) { _, _, _, _ -> true } }
        assertEquals("intacto", collision.readText())
        assertArrayEquals(png, original.readBytes())
        assertFalse(folder.list()!!.any { it.startsWith(".pandora-edit-") })
    }

    @Test fun incompleteBadSignatureAndAbortLeaveNoPartialCopy() {
        val folder = temp.newFolder()
        val export = PandoraImageExport()
        val first = export.begin(folder, "incompleta.png", "image/png", png.size.toLong(), 1, 1)
        assertThrows(IllegalArgumentException::class.java) { export.append(first, 2, encoded(png)) }
        assertThrows(IllegalArgumentException::class.java) { export.finish(first) { _, _, _, _ -> true } }
        val second = export.begin(folder, "falsa.png", "image/png", 12, 1, 1)
        export.append(second, 0, encoded(ByteArray(12)))
        assertThrows(IllegalArgumentException::class.java) { export.finish(second) { _, _, _, _ -> true } }
        val third = export.begin(folder, "cancelada.png", "image/png", png.size.toLong(), 1, 1)
        export.append(third, 0, encoded(png))
        export.abort(third)
        assertTrue(folder.list()!!.isEmpty())
    }

    @Test fun rejectsUnsafeNamesAndOversizedOutput() {
        val folder = temp.newFolder()
        val export = PandoraImageExport()
        for (name in listOf("../a.png", "a.jpg", ".a.png")) {
            assertThrows(IllegalArgumentException::class.java) {
                export.begin(folder, name, "image/png", 10, 1, 1)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            export.begin(folder, "a.png", "image/png", 10, 8192, 8192)
        }
        assertTrue(folder.list()!!.isEmpty())
    }
}
