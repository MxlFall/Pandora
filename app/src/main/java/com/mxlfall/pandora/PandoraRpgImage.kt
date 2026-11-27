package com.mxlfall.pandora

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream

/**
 * Opens PNG resources with RPG Maker MV/MZ wrappers. The standard wrapper
 * obscures only the fixed first sixteen PNG bytes; restore that header and
 * validate the PNG chunks. No key is searched or guessed, no source modified.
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
        else if (hexKey != null) decode(file, hexKey) else restorePng(file)
    }

    fun restorePng(file: File): ByteArray {
        require(file.extension.lowercase() in setOf("rpgmvp", "png_")) { "Recurso RPG Maker inválido." }
        require(file.isFile && file.canRead() && file.length() in 49L..MAX_RESOURCE_BYTES) { "Recurso inválido." }
        val wrapped = file.readBytes()
        require(wrapped.copyOfRange(0,5).toString(Charsets.US_ASCII) in setOf("RPGMV","RPGMZ")) { "Cabeçalho RPG Maker não reconhecido." }
        val image = wrapped.copyOfRange(16, wrapped.size)
        pngHeader.copyInto(image)
        byteArrayOf(0,0,0,13,0x49,0x48,0x44,0x52).copyInto(image,8)
        val input = java.nio.ByteBuffer.wrap(image)
        var position=8
        var sawData=false
        var sawEnd=false
        while(position<=image.size-12){
            val length=input.getInt(position)
            require(length>=0 && length<=image.size-position-12) { "Chunk PNG inválido." }
            val type=String(image,position+4,4,Charsets.US_ASCII)
            val crc=java.util.zip.CRC32().apply{update(image,position+4,length+4)}
            require(crc.value==(input.getInt(position+8+length).toLong() and 0xffffffffL)) { "Integridade PNG inválida." }
            if(position==8){
                require(type=="IHDR"&&length==13&&input.getInt(16)>0&&input.getInt(20)>0) { "IHDR inválido." }
            }
            if(type=="IDAT")sawData=true
            if(type=="IEND"){require(length==0){"IEND inválido."};sawEnd=true;break}
            position+=length+12
        }
        require(sawData&&sawEnd) { "PNG incompleto." }
        return image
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
