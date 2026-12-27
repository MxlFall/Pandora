package com.mxlfall.pandora

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.max

/**
 * Reads the merged/composite bitmap embedded in an 8-bit Photoshop PSD/PSB.
 * Layers, effects and smart objects are NOT editable. Only RGB and grayscale
 * composites with RAW or PackBits (RLE) encoding are supported initially.
 *
 * Strict dimension/byte checks prevent untrusted PSD files from exhausting
 * the phone's memory. Larger files require a future tiled native decoder.
 */
internal object PandoraPsdPreview {
    private const val MAX_PIXELS = 6_000_000L
    private const val MAX_CHANNELS = 6

    private fun skip(raf: RandomAccessFile, count: Long) {
        require(count >= 0 && count <= raf.length() - raf.filePointer) {
            "Arquivo Photoshop truncado."
        }
        raf.seek(raf.filePointer + count)
    }

    private fun packbits(data: ByteArray, width: Int): ByteArray {
        val out = ByteArray(width)
        var source = 0
        var written = 0
        while (source < data.size && written < width) {
            val count = data[source++].toInt()
            when {
                count in 0..127 -> {
                    val n = count + 1
                    require(source + n <= data.size && written + n <= width) {
                        "Linha RLE inválida."
                    }
                    data.copyInto(out, written, source, source + n)
                    source += n
                    written += n
                }
                count in -127..-1 -> {
                    val n = 1 - count
                    require(source < data.size && written + n <= width) {
                        "Linha RLE inválida."
                    }
                    out.fill(data[source++], written, written + n)
                    written += n
                }
                else -> Unit // -128 is a no-op in PackBits
            }
        }
        require(written == width) { "Linha RLE incompleta." }
        return out
    }

    /**
     * Layer metadata from the PSD/PSB layer records. This does not decode
     * individual layer pixels or imply support for editing layer effects.
     */
    data class LayerInfo(
        val name: String,
        val top: Int,
        val left: Int,
        val bottom: Int,
        val right: Int,
        val visible: Boolean,
        val opacity: Int,
        val blendMode: String
    )

    fun layers(file: File): List<LayerInfo> = RandomAccessFile(file, "r").use { raf ->
        require(raf.readInt() == 0x38425053) { "Assinatura PSD inválida." }
        val version = raf.readUnsignedShort()
        require(version == 1 || version == 2) { "Versão Photoshop incompatível." }
        skip(raf, 6)
        val channels = raf.readUnsignedShort()
        val height = raf.readInt()
        val width = raf.readInt()
        val bits = raf.readUnsignedShort()
        val colorMode = raf.readUnsignedShort()
        require(channels in 1..MAX_CHANNELS && height in 1..30000 &&
            width in 1..30000 && bits in setOf(1, 8, 16, 32) &&
            colorMode in 0..9) { "Cabeçalho Photoshop inválido." }
        skip(raf, raf.readInt().toLong() and 0xffffffffL)
        skip(raf, raf.readInt().toLong() and 0xffffffffL)
        val sectionSize = if (version == 2) raf.readLong()
            else raf.readInt().toLong() and 0xffffffffL
        require(sectionSize >= 0 && sectionSize <= raf.length() - raf.filePointer) {
            "Seção de camadas Photoshop inválida."
        }
        val sectionEnd = raf.filePointer + sectionSize
        if (sectionSize == 0L) return@use emptyList()
        val infoSize = if (version == 2) raf.readLong()
            else raf.readInt().toLong() and 0xffffffffL
        require(infoSize >= 0 && infoSize <= sectionEnd - raf.filePointer) {
            "Dados de camadas Photoshop truncados."
        }
        if (infoSize == 0L) return@use emptyList()
        val infoEnd = raf.filePointer + infoSize
        val signedCount = raf.readShort().toInt()
        val count = kotlin.math.abs(signedCount)
        require(count <= 2048) { "Quantidade de camadas acima do limite." }
        val result = ArrayList<LayerInfo>(count)
        repeat(count) { index ->
            require(infoEnd - raf.filePointer >= 18) { "Registro de camada truncado." }
            val top = raf.readInt()
            val left = raf.readInt()
            val bottom = raf.readInt()
            val right = raf.readInt()
            val channelCount = raf.readUnsignedShort()
            require(channelCount <= 64 && bottom >= top && right >= left) {
                "Dimensões ou canais de camada inválidos."
            }
            skip(raf, channelCount.toLong() * if (version == 2) 10 else 6)
            require(raf.readInt() == 0x3842494d) { "Assinatura de camada inválida." }
            val blend = ByteArray(4).also { raf.readFully(it) }.toString(Charsets.US_ASCII)
            val opacity = raf.readUnsignedByte()
            raf.readUnsignedByte() // clipping
            val flags = raf.readUnsignedByte()
            raf.readUnsignedByte() // filler
            val extraSize = raf.readInt().toLong() and 0xffffffffL
            require(extraSize <= infoEnd - raf.filePointer) { "Metadados de camada truncados." }
            val extraEnd = raf.filePointer + extraSize
            require(extraEnd - raf.filePointer >= 4) { "Máscara de camada truncada." }
            skip(raf, raf.readInt().toLong() and 0xffffffffL)
            require(extraEnd - raf.filePointer >= 4) { "Mistura de camada truncada." }
            skip(raf, raf.readInt().toLong() and 0xffffffffL)
            require(raf.filePointer < extraEnd) { "Nome de camada ausente." }
            val nameLength = raf.readUnsignedByte()
            require(nameLength <= extraEnd - raf.filePointer) { "Nome de camada truncado." }
            val nameBytes = ByteArray(nameLength).also { raf.readFully(it) }
            val padded = ((nameLength + 1 + 3) / 4) * 4
            skip(raf, (padded - 1 - nameLength).toLong())
            var name = nameBytes.toString(Charsets.ISO_8859_1)
            // Unicode layer name ('luni') is preferred when present.
            while (extraEnd - raf.filePointer >= 12) {
                val signature = raf.readInt()
                val key = raf.readInt()
                val length = if (version == 2 && key in setOf(0x4c723136, 0x4c723332, 0x4c61796f))
                    raf.readLong() else (raf.readInt().toLong() and 0xffffffffL)
                require(length >= 0 && length <= extraEnd - raf.filePointer) {
                    "Bloco adicional de camada inválido."
                }
                val blockEnd = raf.filePointer + length
                if (signature == 0x3842494d && key == 0x6c756e69 && length >= 4) {
                    val chars = raf.readInt()
                    if (chars in 0..1024 && chars.toLong() * 2 <= blockEnd - raf.filePointer) {
                        val unicode = CharArray(chars) { raf.readUnsignedShort().toChar() }
                        name = String(unicode).trimEnd('\u0000')
                    }
                }
                raf.seek(blockEnd)
                if (raf.filePointer < extraEnd && (length and 1L) != 0L) skip(raf, 1)
            }
            raf.seek(extraEnd)
            result.add(LayerInfo(name.ifBlank { "Camada ${index + 1}" },
                top, left, bottom, right, flags and 2 == 0, opacity, blend))
        }
        result
    }

    fun png(file: File, maxSide: Int = 3000): ByteArray {
        require(maxSide in 64..4096) { "Tamanho de visualização inválido." }
        return RandomAccessFile(file, "r").use { raf ->
            require(raf.readInt() == 0x38425053) { "Assinatura PSD inválida." } // 8BPS
            val version = raf.readUnsignedShort()
            require(version == 1 || version == 2) { "Versão Photoshop incompatível." }
            skip(raf, 6)
            val channels = raf.readUnsignedShort()
            val height = raf.readInt()
            val width = raf.readInt()
            val bits = raf.readUnsignedShort()
            val colorMode = raf.readUnsignedShort()
            require(channels in 1..MAX_CHANNELS && width in 1..30000 &&
                height in 1..30000 && width.toLong() * height <= MAX_PIXELS) {
                "Documento Photoshop grande demais para a prévia integrada."
            }
            require(bits == 8 && (colorMode == 3 || colorMode == 1)) {
                "Prévia disponível para PSD/PSB RGB ou tons de cinza de 8 bits."
            }
            require(channels >= if (colorMode == 3) 3 else 1) {
                "Canais de imagem insuficientes."
            }
            skip(raf, raf.readInt().toLong() and 0xffffffffL) // color-mode section
            skip(raf, raf.readInt().toLong() and 0xffffffffL) // image resources
            skip(raf, if (version == 2) raf.readLong() else
                raf.readInt().toLong() and 0xffffffffL) // layer/mask section
            val compression = raf.readUnsignedShort()
            require(compression in 0..1) {
                "Método de compressão Photoshop ainda não suportado."
            }
            val lengths: LongArray = if (compression == 1) {
                val n = channels * height
                LongArray(n) {
                    if (version == 2) raf.readInt().toLong() and 0xffffffffL
                    else raf.readUnsignedShort().toLong()
                }
            } else LongArray(0)

            val pixels = IntArray(width * height) { 0xff000000.toInt() }
            for (channel in 0 until channels) {
                for (row in 0 until height) {
                    val data = if (compression == 0) {
                        ByteArray(width).also { raf.readFully(it) }
                    } else {
                        val count = lengths[channel * height + row]
                        require(count >= 0 && count <= width.toLong() * 2 + 1024 &&
                            count <= raf.length() - raf.filePointer
                        ) { "Linha Photoshop compactada inválida." }
                        packbits(ByteArray(count.toInt()).also { raf.readFully(it) }, width)
                    }
                    for (x in 0 until width) {
                        val idx = row * width + x
                        val value = data[x].toInt() and 255
                        val pixel = pixels[idx]
                        pixels[idx] = if (colorMode == 1) {
                            when (channel) {
                                0 -> (pixel and -0x1000000) or
                                    (value shl 16) or (value shl 8) or value
                                1 -> (pixel and 0x00ffffff) or (value shl 24)
                                else -> pixel
                            }
                        } else {
                            when (channel) {
                                0 -> (pixel and 0xff00ffff.toInt()) or (value shl 16)
                                1 -> (pixel and 0xffff00ff.toInt()) or (value shl 8)
                                2 -> (pixel and 0xffffff00.toInt()) or value
                                3 -> (pixel and 0x00ffffff) or (value shl 24)
                                else -> pixel
                            }
                        }
                    }
                }
            }
            val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            try {
                val scale = minOf(1.0, maxSide.toDouble() / max(width, height))
                val output = if (scale < 1) Bitmap.createScaledBitmap(
                    bitmap, max(1, (width * scale).toInt()),
                    max(1, (height * scale).toInt()), true
                ) else bitmap
                try {
                    ByteArrayOutputStream().use { stream ->
                        require(output.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                            "Não foi possível renderizar Photoshop."
                        }
                        stream.toByteArray()
                    }
                } finally {
                    if (output !== bitmap) output.recycle()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
