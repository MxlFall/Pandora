package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

/**
 * Only previews an RPG Maker MV/MZ picture after its owner supplies a valid
 * 128-bit project resource key. This module never searches or guesses keys,
 * never modifies the source and never persists a supplied key on disk.
 */
internal object PandoraRpgImage {
    private const val MAX_RESOURCE_BYTES = 48L * 1024 * 1024
    private val pngHeader = byteArrayOf(
        0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a
    )

    fun isPlainPng(file: File): Boolean = try {
        if (!file.isFile || !file.canRead() || file.length() !in 8L..MAX_RESOURCE_BYTES)
            false
        else FileInputStream(file).use { input ->
            val header = ByteArray(8)
            input.read(header) == 8 && header.contentEquals(pngHeader)
        }
    } catch (_: Exception) { false }

    fun open(file: File, hexKey: String? = null): ByteArray {
        require(file.length() in 8L..MAX_RESOURCE_BYTES) {
            "Recurso de imagem grande demais ou inválido."
        }
        return if (isPlainPng(file)) FileInputStream(file).use { it.readBytes() }
        else decode(file, hexKey ?: error("Informe a chave legítima do projeto."))
    }

    fun decode(file: File, hexKey: String): ByteArray {
        require(file.extension.lowercase() in setOf("rpgmvp", "png_")) {
            "Este recurso não é uma imagem RPG Maker reconhecida."
        }
        require(hexKey.matches(Regex("[a-fA-F0-9]{32}"))) {
            "Informe a chave de 32 dígitos hexadecimais do seu projeto."
        }
        require(file.isFile && file.canRead() && file.length() in 25L..MAX_RESOURCE_BYTES) {
            "Imagem RPG Maker indisponível ou muito grande."
        }
        val key = ByteArray(16) { i ->
            hexKey.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        val bytes = FileInputStream(file).use { it.readBytes() }
        val signature = bytes.copyOfRange(0, 5).toString(Charsets.US_ASCII)
        require(signature == "RPGMV" || signature == "RPGMZ") {
            "Cabeçalho de recurso RPG Maker inválido."
        }
        val image = bytes.copyOfRange(16, bytes.size)
        for (i in 0 until minOf(16, image.size)) {
            image[i] = (image[i].toInt() xor key[i].toInt()).toByte()
        }
        require(image.size >= 24 && image.take(8).toByteArray().contentEquals(pngHeader)) {
            "Chave incorreta ou arquivo de imagem RPG Maker inválido."
        }
        return image
    }

    fun thumbnail(file: File, key: String? = null): ByteArray {
        val png = open(file, key)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, options)
        require(options.outWidth > 0 && options.outHeight > 0) {
            "Não foi possível decodificar a imagem RPG Maker."
        }
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample > 512) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val bitmap = BitmapFactory.decodeByteArray(png, 0, png.size, options)
            ?: error("Não foi possível gerar miniatura.")
        return try {
            val stream = ByteArrayOutputStream()
            require(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                "Miniatura indisponível."
            }
            stream.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
