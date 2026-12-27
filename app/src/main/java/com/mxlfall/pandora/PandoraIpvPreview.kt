package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile

/** Read only the complete final PNG snapshot in supported IPV record streams.
 * Historical and per-layer PNGs are never mistaken for the merged preview. */
internal object PandoraIpvPreview {
    private const val MAX_FILE = 64L * 1024 * 1024
    private const val MAX_PIXELS = 16_000_000L

    fun merged(file: File): ByteArray = RandomAccessFile(file, "r").use { r ->
        require(r.length() in 32..MAX_FILE) { "IPV acima do limite de leitura." }
        var width = 0
        var height = 0
        var finalPng: ByteArray? = null
        var footer = false
        var count = 0
        while (r.filePointer < r.length()) {
            require(++count <= 500_000 && r.length() - r.filePointer >= 12) { "Registro IPV inválido." }
            val type = r.readInt()
            val length = r.readInt().toLong() and 0xffffffffL
            val start = r.filePointer
            require(length <= r.length() - start - 4) { "Registro IPV truncado." }
            val end = start + length
            if (count == 1) {
                require(type == 0x01000100 && length >= 16) { "Cabeçalho IPV desconhecido." }
                r.skipBytes(8)
                width = r.readInt()
                height = r.readInt()
                require(width > 0 && height > 0 && width.toLong() * height <= MAX_PIXELS) { "IPV grande demais." }
            } else if (type == 0x01000500 && length >= 22) {
                r.skipBytes(8)
                val id = r.readInt()
                val encoding = r.readInt()
                if (id == -1 && encoding == 0) {
                    r.skipBytes(2)
                    val size = r.readInt()
                    require(size in 33..(end - r.filePointer).toInt()) { "Prévia IPV truncada." }
                    val png = ByteArray(size).also { r.readFully(it) }
                    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
                    require(png.copyOfRange(0, 8).contentEquals(signature)) { "Prévia IPV inválida." }
                    val b = java.nio.ByteBuffer.wrap(png)
                    require(b.getInt(16) == width && b.getInt(20) == height) { "Dimensões IPV divergentes." }
                    finalPng = png
                }
            } else if (type == 0x01000600) footer = true
            r.seek(end)
            require(r.readInt().toLong() == -(length + 8)) { "Registro IPV inválido." }
        }
        require(footer) { "IPV incompleto." }
        finalPng ?: error("IPV sem prévia final compatível.")
    }

    fun png(file: File, maxSide: Int): ByteArray {
        val png = merged(file)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
            bounds.outWidth.toLong() * bounds.outHeight <= MAX_PIXELS)
        if (maxOf(bounds.outWidth, bounds.outHeight) <= maxSide) return png
        val ratio = maxSide.toDouble() / maxOf(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val original = BitmapFactory.decodeByteArray(png, 0, png.size,
            BitmapFactory.Options().apply { inSampleSize = sample }) ?: error("Prévia IPV inválida.")
        try {
            val scaled = Bitmap.createScaledBitmap(original, maxOf(1, (bounds.outWidth * ratio).toInt()),
                maxOf(1, (bounds.outHeight * ratio).toInt()), true)
            try {
                return ByteArrayOutputStream().use { out ->
                    require(scaled.compress(Bitmap.CompressFormat.PNG, 100, out))
                    out.toByteArray()
                }
            } finally { if (scaled !== original) scaled.recycle() }
        } finally { original.recycle() }
    }
}
