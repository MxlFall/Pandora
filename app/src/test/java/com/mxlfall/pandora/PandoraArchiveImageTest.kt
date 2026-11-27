package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PandoraArchiveImageTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun zipEntryValidationPreventsPathTraversal() {
        assertEquals(listOf("Fotos", "teste.png"),
            PandoraZipOperations.safeEntryParts("Fotos/teste.png"))
        assertEquals(listOf("Pasta"), PandoraZipOperations.safeEntryParts("Pasta/"))
        for (invalid in listOf(
            "../secreto", "Fotos/../../segredo", "/absoluto",
            "C:\\Windows\\test.txt", "C:/Windows/test.txt", "folder//name",
            "./name", "", "name\u0000.txt", "a/".repeat(35) + "x"
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                PandoraZipOperations.safeEntryParts(invalid)
            }
        }
    }

    @Test fun authorizedRpgMakerResourceUsesOnlySuppliedKey() {
        val plain = byteArrayOf(
            0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
            0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52,
            0, 0, 0, 1, 0, 0, 0, 1
        )
        val key = "00112233445566778899aabbccddeeff"
        val bytes = "RPGMV\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0000"
            .toByteArray(Charsets.US_ASCII).copyOf(16) + plain.clone()
        for (i in 0 until 16) {
            bytes[16+i] = (bytes[16+i].toInt() xor
                key.substring(i*2,i*2+2).toInt(16)).toByte()
        }
        val file = temp.newFile("hero.rpgmvp")
        file.writeBytes(bytes)
        assertArrayEquals(plain, PandoraRpgImage.decode(file, key))
        assertThrows(IllegalArgumentException::class.java) {
            PandoraRpgImage.decode(file, "ffeeddccbbaa99887766554433221100")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PandoraRpgImage.decode(file, "short")
        }
    }

    @Test fun standardWrappedPngOpensWithoutKeyAndRejectsDamage() {
        val png=java.util.Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jfZkAAAAASUVORK5CYII=")
        // Build a valid PNG with Java CRCs, rather than relying on a fixture encoder.
        val stream=java.io.ByteArrayOutputStream()
        val out=java.io.DataOutputStream(stream)
        out.write(png.copyOfRange(0,8))
        fun chunk(type:String, data:ByteArray){
            val t=type.toByteArray(Charsets.US_ASCII)
            val crc=java.util.zip.CRC32().apply{update(t);update(data)}
            out.writeInt(data.size);out.write(t);out.write(data);out.writeInt(crc.value.toInt())
        }
        chunk("IHDR",byteArrayOf(0,0,0,1,0,0,0,1,8,0,0,0,0))
        val compressed=java.io.ByteArrayOutputStream()
        java.util.zip.DeflaterOutputStream(compressed).use{it.write(byteArrayOf(0,0))}
        chunk("IDAT",compressed.toByteArray());chunk("IEND",byteArrayOf())
        val valid=stream.toByteArray()
        val encrypted="RPGMV".toByteArray().copyOf(16)+valid
        for(i in 0 until 16)encrypted[16+i]=(encrypted[16+i].toInt() xor (i*13+1)).toByte()
        val file=temp.newFile("test.rpgmvp");file.writeBytes(encrypted)
        assertArrayEquals(valid,PandoraRpgImage.open(file))
        encrypted[40]=(encrypted[40].toInt() xor 1).toByte();file.writeBytes(encrypted)
        assertThrows(IllegalArgumentException::class.java){PandoraRpgImage.open(file)}
    }

    @Test fun unencryptedRpgResourceOpensWithoutPromptOrKey() {
        val content = byteArrayOf(
            0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a,
            0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52
        )
        val resource = temp.newFile("icon.rpgmvp")
        resource.writeBytes(content)
        assertTrue(PandoraRpgImage.isPlainPng(resource))
        assertArrayEquals(content, PandoraRpgImage.open(resource))
    }

    @Test fun svgDisallowsScriptsAndExternalResources() {
        val svg = temp.newFile("image.svg")
        svg.writeText("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 20 20\"><path d=\"M0 0L20 20\"/></svg>")
        assertTrue(PandoraSvgPreview.sanitized(svg).isNotEmpty())
        svg.writeText("<svg><script>alert(1)</script></svg>")
        assertThrows(IllegalArgumentException::class.java) {
            PandoraSvgPreview.sanitized(svg)
        }
        svg.writeText("<svg><image href=\"https://example.com/test.png\"/></svg>")
        assertThrows(IllegalArgumentException::class.java) {
            PandoraSvgPreview.sanitized(svg)
        }
    }
}
