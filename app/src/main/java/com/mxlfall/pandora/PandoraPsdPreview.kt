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
    private const val MAX_PIXELS = 300_000_000L
    private const val MAX_PREVIEW_PIXELS = 6_000_000.0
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

            val scale = minOf(1.0,maxSide.toDouble()/max(width,height),kotlin.math.sqrt(MAX_PREVIEW_PIXELS/(width.toDouble()*height)))
            val outW=max(1,(width*scale).toInt());val outH=max(1,(height*scale).toInt())
            val pixels=IntArray(outW*outH){0xff000000.toInt()}
            val sampleX=IntArray(outW){(it.toLong()*width/outW).toInt()}
            for (channel in 0 until channels) {
                var nextRow=0
                for (row in 0 until height) {
                    val needed=nextRow<outH&&(nextRow.toLong()*height/outH).toInt()==row
                    if(!needed){
                        skip(raf,if(compression==0)width.toLong()else lengths[channel*height+row])
                        continue
                    }
                    val data = if (compression == 0) {
                        ByteArray(width).also { raf.readFully(it) }
                    } else {
                        val count = lengths[channel * height + row]
                        require(count >= 0 && count <= width.toLong() * 2 + 1024 &&
                            count <= raf.length() - raf.filePointer
                        ) { "Linha Photoshop compactada inválida." }
                        packbits(ByteArray(count.toInt()).also { raf.readFully(it) }, width)
                    }
                    for (x in 0 until outW) {
                        val idx = nextRow * outW + x
                        val value = data[sampleX[x]].toInt() and 255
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
                    nextRow++
                }
            }
            val bitmap = Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
            try {
                ByteArrayOutputStream().use { stream ->
                    require(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream)){"Não foi possível renderizar Photoshop."}
                    stream.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }
    }
}
