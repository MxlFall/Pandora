package com.mxlfall.pandora

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.Base64

class PandoraIpvPreviewTest {
    @get:Rule val temp = TemporaryFolder()
    private val png = Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jYv0AAAAASUVORK5CYII="
    )
    private fun data(block: DataOutputStream.() -> Unit): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use(block)
        return buffer.toByteArray()
    }
    private fun record(type: Int, bytes: ByteArray) = data {
        writeInt(type); writeInt(bytes.size); write(bytes); writeInt(-(bytes.size + 8))
    }
    private fun fixture(): ByteArray {
        val header = record(0x01000100, data { writeLong(0); writeInt(1); writeInt(1) })
        val history = record(0x03000600, png)
        val final = record(0x01000500, data {
            writeLong(0); writeInt(-1); writeInt(0); writeShort(0); writeInt(png.size); write(png)
        })
        return header + history + final + record(0x01000600, ByteArray(0))
    }
    @Test fun readsFinalSnapshotAndRejectsBrokenRecord() {
        val file = temp.newFile("sample.ipv")
        file.writeBytes(fixture())
        assertArrayEquals(png, PandoraIpvPreview.merged(file))
        val damaged = fixture().apply { this[lastIndex] = 0 }
        file.writeBytes(damaged)
        assertThrows(IllegalArgumentException::class.java) { PandoraIpvPreview.merged(file) }
    }
}
