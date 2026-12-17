package com.mxlfall.pandora

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.io.InterruptedIOException
import java.util.zip.CRC32
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/** Decode the plain, non-interlaced RGBA8 PNGs in recognized IPV records.
 * CRC verification and bounded zlib expansion; one row at a time. */
internal object PandoraIpvPng {
    private const val LIMIT = 96 * 1024 * 1024
    private data class Span(val offset: Long, val length: Int)
    fun read(file: File, offset: Long, size: Int, width: Int, height: Int,
             row: (Int, IntArray) -> Unit) {
        require(width in 1..32768 && height in 1..32768 &&
            width.toLong()*height <= 300_000_000L && size in 33..LIMIT)
        RandomAccessFile(file,"r").use { r ->
            require(offset >= 0 && offset <= r.length()-size)
            val end = offset+size
            r.seek(offset)
            require(r.readLong() == 0x89504e470d0a1a0aUL.toLong())
            val spans = ArrayList<Span>()
            val block = ByteArray(32768)
            var header = false
            var finished = false
            while (r.filePointer <= end-12) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                val n = r.readInt()
                val tag = ByteArray(4).also { r.readFully(it) }
                require(n >= 0 && n.toLong() <= end-r.filePointer-4)
                val type = String(tag, Charsets.US_ASCII)
                val crc = CRC32().apply { update(tag) }
                when (type) {
                    "IHDR" -> {
                        require(!header && n == 13 && r.filePointer == offset+16)
                        r.readFully(block,0,13)
                        crc.update(block,0,13)
                        val b = java.nio.ByteBuffer.wrap(block)
                        require(b.int == width && b.int == height)
                        require(block[8].toInt() == 8 && block[9].toInt() == 6 &&
                            block[10].toInt() == 0 && block[11].toInt() == 0 &&
                            block[12].toInt() == 0) { "PNG IPV não suportado." }
                        header = true
                    }
                    "IDAT" -> {
                        require(header && spans.size < 65536)
                        if (n > 0) spans.add(Span(r.filePointer,n))
                        var remaining = n
                        while (remaining > 0) {
                            if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                            val take = minOf(remaining,block.size)
                            r.readFully(block,0,take)
                            crc.update(block,0,take)
                            remaining -= take
                        }
                    }
                    "IEND" -> {
                        require(header && spans.isNotEmpty() && n == 0)
                        finished = true
                    }
                    else -> error("Chunk PNG IPV não suportado: " + type)
                }
                require(crc.value == (r.readInt().toLong() and 0xffffffffL)) { "CRC PNG IPV inválido." }
                if (finished) break
            }
            require(finished && r.filePointer == end) { "PNG IPV truncado." }
            val source = object : InputStream() {
                var span = 0
                var used = 0
                override fun read(): Int {
                    val a = ByteArray(1)
                    return if (read(a,0,1) == 1) a[0].toInt() and 255 else -1
                }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    require(off >= 0 && len >= 0 && off <= b.size-len)
                    if (len == 0) return 0
                    if (span >= spans.size) return -1
                    val current = spans[span]
                    val take = minOf(len,current.length-used)
                    r.seek(current.offset+used)
                    r.readFully(b,off,take)
                    used += take
                    if (used == current.length) { span++; used = 0 }
                    return take
                }
            }
            val inflater = Inflater()
            try {
                InflaterInputStream(source,inflater,32768).use { input ->
                    var previous = ByteArray(width*4)
                    var current = ByteArray(width*4)
                    val pixels = IntArray(width)
                    for (y in 0 until height) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                        val filter = input.read()
                        require(filter in 0..4) { "Filtro PNG IPV inválido." }
                        var position = 0
                        while (position < current.size) {
                            val n = input.read(current,position,current.size-position)
                            require(n > 0) { "Linha PNG IPV truncada." }
                            position += n
                        }
                        for (i in current.indices) {
                            val left = if (i >= 4) current[i-4].toInt() and 255 else 0
                            val up = previous[i].toInt() and 255
                            val corner = if (i >= 4) previous[i-4].toInt() and 255 else 0
                            val predictor = when (filter) {
                                1 -> left
                                2 -> up
                                3 -> (left+up)/2
                                4 -> paeth(left,up,corner)
                                else -> 0
                            }
                            current[i] = ((current[i].toInt() and 255)+predictor).toByte()
                        }
                        for (x in pixels.indices) {
                            val i = x*4
                            pixels[x] = ((current[i+3].toInt() and 255) shl 24) or
                                ((current[i].toInt() and 255) shl 16) or
                                ((current[i+1].toInt() and 255) shl 8) or (current[i+2].toInt() and 255)
                        }
                        row(y,pixels)
                        val tmp = previous
                        previous = current
                        current = tmp
                    }
                    require(input.read() == -1 && inflater.finished() && inflater.remaining == 0 &&
                        source.span == spans.size) { "Dados PNG IPV excedentes." }
                }
            } finally { inflater.end() }
        }
    }

    private fun paeth(a: Int,b: Int,c: Int): Int {
        val p = a+b-c
        val pa = kotlin.math.abs(p-a)
        val pb = kotlin.math.abs(p-b)
        val pc = kotlin.math.abs(p-c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }
}
