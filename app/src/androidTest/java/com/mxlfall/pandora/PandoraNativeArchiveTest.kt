package com.mxlfall.pandora

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Executar no Android: o JNI do libarchive não é carregável por JUnit de desktop. */
@RunWith(AndroidJUnit4::class)
class PandoraNativeArchiveTest {
    private lateinit var root: File
    @Before fun setup() {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        root = File(cache, "archive-test-" + java.util.UUID.randomUUID()).apply { check(mkdir()) }
    }
    @After fun cleanup() { root.deleteRecursively() }

    private fun fixture(name: String, base64: String): File =
        File(root, name).apply { writeBytes(Base64.decode(base64, Base64.DEFAULT)) }

    @Test fun realRar4AndRar5CanBeListedAndExtracted() {
        val rar4 = fixture("windows.RAR", RAR4)
        val rar5 = fixture("stored.rar", RAR5)
        val compressed = fixture("compressed.rar", RAR5_COMPRESSED)
        assertEquals(5, PandoraZipOperations.list(rar4).getInt("count"))
        assertEquals(1, PandoraZipOperations.list(rar5).getInt("count"))
        assertEquals(1, PandoraZipOperations.list(compressed).getInt("count"))
        val response = PandoraZipOperations.extract(listOf(rar4, rar5, compressed), root, true)
        assertTrue(response.getBoolean("ok"))
        assertEquals("test text file\r\n", File(root, "windows/testdir/test.txt").readText())
        assertTrue(File(root, "windows/testemptydir").isDirectory)
        assertEquals("hello libarchive test suite!\n", File(root, "stored/helloworld.txt").readText())
        val bytes = File(root, "compressed/test.bin").readBytes()
        assertEquals(1200, bytes.size)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }
        assertTrue(hash.startsWith("588870a2dade35c2"))
        assertTrue(listOf(rar4, rar5, compressed).all { it.exists() })
    }

    @Test fun roundTripZip7zTarGzAndNoOverwrite() {
        val source = File(root, "dados").apply { mkdir() }
        File(source, "áé.txt").writeText("Pandora")
        File(source, "vazia").mkdir()
        for (extension in listOf("zip", "7z", "tar.gz")) {
            val dest = File(root, extension.replace(".", "-")).apply { mkdir() }
            PandoraZipOperations.create(listOf(source), root, "arquivo.$extension", 1)
            val archive = File(root, "arquivo.$extension")
            assertEquals(3, PandoraZipOperations.list(archive).getInt("count"))
            assertTrue(PandoraZipOperations.extract(listOf(archive), dest, true).getBoolean("ok"))
            assertEquals("Pandora", File(dest, "arquivo/dados/áé.txt").readText())
            assertTrue(File(dest, "arquivo/dados/vazia").isDirectory)
            assertThrows(IllegalArgumentException::class.java) {
                PandoraZipOperations.extract(listOf(archive), dest, true)
            }
            assertEquals("Pandora", File(dest, "arquivo/dados/áé.txt").readText())
        }
    }

    @Test fun pathTraversalAndRarLinksFailWithoutPartialExtraction() {
        val badZip = File(root, "bad.zip")
        ZipOutputStream(badZip.outputStream()).use { zip ->
            for (name in listOf("safe.txt", "../escape.txt")) {
                zip.putNextEntry(ZipEntry(name)); zip.write(byteArrayOf(1)); zip.closeEntry()
            }
        }
        val links = fixture("links.rar", RAR4_LINKS)
        val dest = File(root, "dest").apply { mkdir() }
        for (archive in listOf(badZip, links)) {
            assertThrows(Exception::class.java) { PandoraZipOperations.extract(listOf(archive), dest, false) }
            assertTrue(dest.listFiles()!!.isEmpty())
        }
        assertFalse(File(root, "escape.txt").exists())
    }

    @Test fun damagedRarDoesNotLeaveFilesOrTemporaryFolder() {
        val archive = fixture("damaged.rar", RAR5_COMPRESSED)
        archive.writeBytes(archive.readBytes().copyOf(100))
        val dest = File(root, "dest").apply { mkdir() }
        assertThrows(Exception::class.java) { PandoraZipOperations.extract(listOf(archive), dest, true) }
        assertTrue(dest.listFiles()!!.isEmpty())
        assertTrue(archive.exists())
    }

    companion object {
        // Fixtures from libarchive's BSD-licensed test suite. See docs/TESTES_ARQUIVOS.md.
        private const val RAR4 = "UmFyIRoHAM+QcwAADQAAAAAAAACWn3QgkEMAEAAAABAAAAAC8RLWl2xhEj8UMBAAIAAAAHRlc3RkaXJcdGVzdC50eHTwv1PhC3VhEj/Dmn91YRI/w5p/dGVzdCB0ZXh0IGZpbGUNCkOCdCCQOwAQAAAAEAAAAALxEtaXbGESPxQwCAAgAAAAdGVzdC50eHSwv1PhC2NhEj/jnQZsYRI/U+ELdGVzdCB0ZXh0IGZpbGUNCo7NdCCQQwC5AQAAuQEAAAI311xbx2ESPxQwEAAgAAAAdGVzdHNob3J0Y3V0Lmxua/D/43kXuGESP7MCBF1MFz+yiYlMAAAAARQCAAAAAADAAAAAAAAARpsAAAAgAAAAY72qb8FdzAHTPjqDwV3MAVP/0XnBXcwBEAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAQgBAADIAEAAAABI/bYEgAHRlc3QudHh0AAAoAAMABADvvhI/ZIESP22BFAAAAHQAZQBzAHQALgB0AHgAdAAAABgAAABfAAAAHAAAAAEAAAAcAAAALQAAAAAAAABeAAAAEQAAAAMAAABbsOEkEAAAAABDOlxEb2N1bWVudHMgYW5kIFNldHRpbmdzXG93bmVyXERlc2t0b3BcdGVzdC50eHQAAAoALgBcAHQAZQBzAHQALgB0AHgAdAAnAEMAOgBcAEQAbwBjAHUAbQBlAG4AdABzACAAYQBuAGQAIABTAGUAdAB0AGkAbgBnAHMAXABvAHcAbgBlAHIAXABEAGUAcwBrAHQAbwBwAGAAAAADAACgWAAAAAAAAAB3aW54cC1kZXYAAAAAAAAA/B5Q+DAd5E277Sy5lcJZObTdVqGzyeARntQIACcOGcX8HlD4MB3kTbvtLLmVwlk5tN1WobPJ4BGe1AgAJw4ZxQAAAADFAXTgkDoAAAAAAAAAAAACAAAAAHVhEj8UMAcAEAAAAHRlc3RkaXLw/8Oaf3FhEj+TUXyBThc/WEEWKqx04JA/AAAAAAAAAAAAAgAAAAB5YRI/FDAMABAAAAB0ZXN0ZW1wdHlkaXKw/wPNYnlhEj8DzWKmThc/rRcyxD17AEAHAA=="
        private const val RAR5 = "UmFyIRoHAQAzkrXlCgEFBgAFAQGAgAA4MAZjLAIDC50ABJ0ApIMCtEOglYAAAQ5oZWxsb3dvcmxkLnR4dAoDE34Oq1tW6Q4aaGVsbG8gbGliYXJjaGl2ZSB0ZXN0IHN1aXRlIQodd1ZRAwUEAA=="
        private const val RAR5_COMPRESSED = "UmFyIRoHAQDz4YLrCwEFBwAGAQGAgIAAicZf2iYCAwvpAgSwCaSDAs1wynyABQEIdGVzdC5iaW4KAxOLV6xb+BitHsr0ZQEnZWBUH1V2Xb+UknHJz2WWWQxw2WWTGMWSE4ZCSSThkJCSSSQk45JJIQhJJCEJJJCSSEISEs21b3t9Mw6AfR0Drj+eup/3Qf732vfdea86X+gAQAEAyCCfn49vX08vHv7uzr6uno5+Xk4+Lh4N/d3NrZ19bV1NPS0M/NzMrJyMfGxcTDwb+9vLu5uLe2tbSzsrGvrq2rqqmnpaSjoqGgn52cm5mXlpSTSyUjIR6FAfjoyKiYc6cNmoaEgoB+fHt6eHZ0c3Jxb21raWdlY2FfXVtZV1VTITf1/I/QJT6JTn+ESXRYowZ5YXajgppimUF+ZC0XadRjLDOMCoR/+glMZpCl9lUKxWVguLAZFoNy4HdeEGwA8xBIyCeZhWNAumoZbYN5uHg4Bgcg+uYROgpnYYDwNt6Hu9h1fQjfxYQI0YMecKHk0Jg2L44OY6HCIEqeGFFjtjQ/nxUIBsIQ0IhNIxnJAvJQAdd1ZRAwUEAA=="
        private const val RAR4_LINKS = "UmFyIRoHAM+QcwAADQAAAAAAAACEUnQgkDIAFAAAABQAAAADQqLIvrd22j4UMAgApIEAAHRlc3QudHh0gAi3dto+t3baPnRlc3QgdGV4dCBkb2N1bWVudA0KnS90IJAyAAgAAAAIAAAAA3tEybbRTNg+FDAIAP+hAAB0ZXN0bGlua8AI0UzYPlBf2j50ZXN0LnR4dM3gdCCQOgAUAAAAFAAAAANCosi+Y3faPhQwEACkgQAAdGVzdGRpclx0ZXN0LnR4dMDMY3faPmN32j50ZXN0IHRleHQgZG9jdW1lbnQNCqHIdOCQMQAAAAAAAAAAAAMAAAAAY3faPhQwBwDtQQAAdGVzdGRpcsDMY3faPmR32j7m53TgkDYAAAAAAAAAAAADAAAAAJ2r1T4UMAwA7UEAAHRlc3RlbXB0eWRpcoDMnavVPsVd2j7EPXsAQAcA"
    }
}
