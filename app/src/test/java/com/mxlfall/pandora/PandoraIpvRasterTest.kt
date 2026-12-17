package com.mxlfall.pandora

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PandoraIpvRasterTest {
    private fun bytes(write: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().let { out -> DataOutputStream(out).use { it.write() }; out.toByteArray() }

    private fun DataOutputStream.record(type: Int, body: ByteArray) {
        writeInt(type); writeInt(body.size); write(body); writeInt(-body.size - 8)
    }

    private fun image(runs: IntArray = intArrayOf(1, 3, 1, 1)): ByteArray {
        // Geometry only: the image decoder is supplied by the caller of expand.
        val pngHeader = bytes {
            writeLong(0x89504e470d0a1a0aUL.toLong())
            writeInt(13); writeInt(0x49484452); writeInt(3); writeInt(2)
            write(ByteArray(9))
        }
        val raster = bytes {
            writeInt(0x52504e47); writeInt(45); writeInt(0); writeByte(4)
            writeInt(5); writeInt(6); writeInt(3); writeInt(2)
            writeInt(1); writeInt(2)
            writeInt(3); writeInt(2); writeInt(2); writeInt(0xffffff00.toInt())
            writeInt(runs.size * 2); runs.forEach { writeShort(it) }
            writeInt(pngHeader.size); write(pngHeader)
        }
        return bytes {
            writeLong(0); writeInt(7); writeInt(1); writeShort(0x0400)
            writeInt(raster.size); write(raster)
        }
    }

    private fun fixture(body: ByteArray = image(), historicalOnly: Boolean = false): File {
        val file = File.createTempFile("ipv-raster", ".ipv")
        file.writeBytes(bytes {
            record(0x01000100, byteArrayOf())
            record(0x01000500, body)
            if (historicalOnly) record(0x02000100, byteArrayOf())
            record(0x01000600, byteArrayOf())
        })
        return file
    }

    @Test fun expandsBottomUpAcrossBothRowBoundaries() {
        val file = fixture()
        try {
            val raster = PandoraIpvRaster.read(file).single()
            assertEquals(7, raster.id)
            assertEquals(1, raster.left)
            assertEquals(2, raster.top)
            val emitted = mutableMapOf<Int, IntArray>()
            val packed = arrayOf(intArrayOf(4, 99, 99), intArrayOf(1, 2, 3))
            PandoraIpvRaster.expand(raster, { y, row -> packed[y].copyInto(row) },
                { x, y, row -> assertEquals(1, x); emitted[y] = row.copyOf() })
            assertArrayEquals(intArrayOf(0x00ffffff, 1, 2), emitted.getValue(3))
            assertArrayEquals(intArrayOf(3, 0x00ffffff, 4), emitted.getValue(2))
        } finally { file.delete() }
    }

    @Test fun rejectsRunsThatDoNotCoverBoundingBox() {
        val file = fixture(image(intArrayOf(1, 2, 1, 1)))
        try {
            assertTrue(runCatching { PandoraIpvRaster.read(file) }.isFailure)
        } finally { file.delete() }
    }

    @Test fun excludesImageRecordsBeforeLaterHistory() {
        val file = fixture(historicalOnly = true)
        try {
            assertTrue(PandoraIpvRaster.read(file).isEmpty())
        } finally { file.delete() }
    }

    @Test fun rejectsTruncatedFooter() {
        val file = fixture()
        try {
            file.writeBytes(file.readBytes().dropLast(1).toByteArray())
            assertTrue(runCatching { PandoraIpvRaster.read(file) }.isFailure)
        } finally { file.delete() }
    }
}
