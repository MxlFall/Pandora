package com.mxlfall.pandora

import java.io.File
import java.io.RandomAccessFile
import java.io.InterruptedIOException

/**
 * Read-only RPNG raster geometry observed in ibisPaint 14.1.1.
 * The returned records are pixel sources, NOT a complete document layer tree.
 * Layer order, visibility, opacity and blend modes must be resolved separately.
 */
internal object PandoraIpvRaster {
    private const val HEADER = 0x01000100
    private const val IMAGE = 0x01000500
    private const val END = 0x01000600
    private const val RPNG = 0x52504e47
    private const val MAX_RUN_BYTES = 8 * 1024 * 1024
    private const val MAX_PNG_BYTES = 96 * 1024 * 1024
    private const val MAX_PIXELS = 300_000_000L

    data class Raster(
        val id: Int, val canvasWidth: Int, val canvasHeight: Int,
        val left: Int, val top: Int, val width: Int, val height: Int,
        val packedWidth: Int, val packedHeight: Int,
        val fillArgb: Int, val pngOffset: Long, val pngSize: Int,
        internal val runs: IntArray
    )

    /** Only the contiguous saved-image section immediately before the final record. */
    fun read(file: File): List<Raster> = RandomAccessFile(file, "r").use { input ->
        if (input.length() < 12 || input.readInt() != HEADER) return@use emptyList()
        val length = input.length()
        val modified = file.lastModified()
        val result = mutableListOf<Raster>()
        var at = 0L
        var records = 0
        var runBudget = MAX_RUN_BYTES.toLong()
        var lastType = 0
        while (at < length) {
            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
            require(++records <= 2_000_000 && length - at >= 12)
            input.seek(at)
            val type = input.readInt()
            val size = input.readInt()
            require(type ushr 24 in 1..3 && type and 255 == 0 &&
                size >= 0 && size <= Int.MAX_VALUE - 8 && size.toLong() <= length - at - 12)
            val payload = at + 8
            val end = payload + size
            if (type == IMAGE && size >= 22) {
                input.seek(payload + 8)
                val id = input.readInt()
                val flag = input.readInt()
                val encoding = input.readUnsignedShort()
                val bytes = input.readInt()
                if (id >= 0 && flag == 1 && encoding == 0x0400 && bytes >= 4 &&
                    bytes.toLong() == size.toLong() - 22 && input.readInt() == RPNG) {
                    val raster = readRaster(input, id, end, runBudget)
                    require(result.size < 512 && result.none { it.id == id })
                    runBudget -= raster.runs.size.toLong() * 4
                    result.add(raster)
                }
            } else if (type != END) {
                result.clear()
                runBudget = MAX_RUN_BYTES.toLong()
            }
            input.seek(end)
            require(input.readInt() == -(size + 8))
            at = end + 4
            lastType = type
        }
        require(lastType == END && input.length() == length && file.lastModified() == modified)
        result.toList()
    }

    private fun readRaster(input: RandomAccessFile, id: Int, end: Long, budget: Long): Raster {
        require(end - input.filePointer >= 57)
        require(input.readInt() == 45 && input.readInt() == 0) { "Cabeçalho RPNG não suportado." }
        val kind = input.readUnsignedByte()
        require(kind == 0 || kind == 4) { "Modo RPNG não suportado." }
        val cw = input.readInt()
        val ch = input.readInt()
        val w = input.readInt()
        val h = input.readInt()
        val x = input.readInt()
        val bottom = input.readInt()
        val pw = input.readInt()
        val ph = input.readInt()
        val padding = input.readInt()
        val rgba = input.readInt()
        val fill = (rgba ushr 8) or (rgba shl 24)
        require(cw in 1..32768 && ch in 1..32768 && cw.toLong() * ch <= MAX_PIXELS)
        require(w in 1..cw && h in 1..ch && x in 0..cw-w && bottom in 0..ch-h)
        require(pw in 1..32768 && ph in 1..32768 && pw.toLong() * ph <= MAX_PIXELS)
        require(padding >= 0 && padding.toLong() < pw.toLong() * ph)
        val runBytes = input.readInt()
        require(runBytes in 2..MAX_RUN_BYTES && runBytes % 2 == 0 &&
            runBytes.toLong() * 2 <= budget && runBytes.toLong() <= end - input.filePointer - 4)
        val runs = IntArray(runBytes / 2)
        var total = 0L
        var stored = 0L
        for (i in runs.indices) {
            val n = input.readUnsignedShort()
            runs[i] = n
            total += n
            if (i % 2 == 1) stored += n
            require(total <= w.toLong() * h)
        }
        require(total == w.toLong() * h && stored + padding == pw.toLong() * ph)
        val size = input.readInt()
        val offset = input.filePointer
        require(size in 33..MAX_PNG_BYTES && size.toLong() == end - offset)
        require(input.readLong() == 0x89504e470d0a1a0aUL.toLong())
        require(input.readInt() == 13 && input.readInt() == 0x49484452)
        require(input.readInt() == pw && input.readInt() == ph)
        return Raster(id, cw, ch, x, ch-bottom-h, w, h, pw, ph, fill, offset, size, runs)
    }

    /**
     * Expand runs bottom-to-top without allocating a full canvas. The packed PNG
     * is also consumed bottom-to-top, left-to-right; padding is never emitted.
     * [readPackedRow] must decode a complete PNG row in normal top-down coordinates.
     * [emitRow] receives a reused row buffer and absolute canvas coordinates.
     */
    fun expand(raster: Raster, readPackedRow: (Int, IntArray) -> Unit,
               emitRow: (Int, Int, IntArray) -> Unit) {
        val packed = IntArray(raster.packedWidth)
        val row = IntArray(raster.width)
        var packedY = raster.packedHeight
        var packedX = raster.packedWidth
        var rowX = 0
        var rowY = raster.top + raster.height - 1
        raster.runs.forEachIndexed { index, count ->
            var left = count
            while (left > 0) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val stored = index % 2 == 1
                if (stored && packedX == raster.packedWidth) {
                    require(--packedY >= 0)
                    readPackedRow(packedY, packed)
                    packedX = 0
                }
                val take = minOf(left, raster.width - rowX,
                    if (stored) raster.packedWidth - packedX else Int.MAX_VALUE)
                if (stored) {
                    packed.copyInto(row, rowX, packedX, packedX + take)
                    packedX += take
                } else {
                    row.fill(raster.fillArgb, rowX, rowX + take)
                }
                rowX += take
                left -= take
                if (rowX == raster.width) {
                    emitRow(raster.left, rowY--, row)
                    rowX = 0
                }
            }
        }
        require(rowX == 0 && rowY == raster.top - 1)
    }
}
