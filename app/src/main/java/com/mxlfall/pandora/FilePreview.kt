package com.mxlfall.pandora

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image as ImageIcon
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/**
 * Miniaturas sob demanda, sem carregar imagens grandes na thread da interface.
 * Cache em memória de até 12 MiB e cache persistente em disco no diretório
 * interno do aplicativo, reutilizado entre aberturas do explorador.
 */
private object PreviewCache : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount
}

private val photoTypes = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif")
private val videoTypes = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
private val audioTypes = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac")
private val archiveTypes = setOf("zip", "rar", "7z", "tar", "gz", "cbr", "cbz", "cb7")
private val documentTypes = setOf("pdf", "cbz", "cbr", "cb7", "cbt")

/** Evita reconverter repetidamente arquivos cujo decode já falhou. */
private val thumbnailCooldown = PandoraThumbnailCooldown()

private fun decodeScaled(file: File): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    val largest = maxOf(opts.outHeight, opts.outWidth)
    if (largest <= 0) return null
    val sample = if (largest <= 160) 1 else Integer.highestOneBit(largest / 160).coerceAtLeast(1)
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
    )
}

private fun decodeBytes(bytes: ByteArray?): Bitmap? {
    if (bytes.isNullOrEmpty()) return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    val largest = maxOf(opts.outHeight, opts.outWidth)
    if (largest <= 0) return null
    val sample = if (largest <= 320) 1 else Integer.highestOneBit(largest / 320).coerceAtLeast(1)
    return BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sample }
    )
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    val result = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    drawable.setBounds(0, 0, 128, 128)
    drawable.draw(canvas)
    return result
}

private fun apkIcon(ctx: Context, file: File): Bitmap? {
    val pm = ctx.packageManager
    @Suppress("DEPRECATION")
    val info = pm.getPackageArchiveInfo(file.absolutePath, 0) ?: return null
    val app = info.applicationInfo ?: return null
    app.sourceDir = file.absolutePath
    app.publicSourceDir = file.absolutePath
    return drawableToBitmap(app.loadIcon(pm))
}

private fun apkPng(ctx: Context, file: File): ByteArray? {
    val bitmap = apkIcon(ctx, file) ?: return null
    return try {
        ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, output)
            output.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}

private fun loadBitmap(ctx: Context, file: File, isDirectory: Boolean): Bitmap? {
    if (isDirectory) return null
    val ext = file.extension.lowercase()
    return try {
        when {
            ext in photoTypes -> decodeScaled(file)
            ext in videoTypes -> ThumbnailUtils.createVideoThumbnail(file, Size(160, 160), null)
            ext in audioTypes -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.embeddedPicture?.let {
                        BitmapFactory.decodeByteArray(it, 0, it.size)
                    }
                } finally {
                    retriever.release()
                }
            }
            ext == "apk" -> apkIcon(ctx, file)
            ext == "xapk" -> decodeBytes(PandoraXapkPreview.icon(file, ctx.cacheDir) { apkPng(ctx, it) })
            ext == "psd" || ext == "psb" ->
                decodeBytes(runCatching { PandoraPsdPreview.png(file, 288) }.getOrNull())
            ext in documentTypes -> PandoraBookCover.render(file)
            else -> null
        }
    } catch (_: Exception) { null }
}

private fun diskThumbFile(ctx: Context, key: String): File {
    val dir = File(ctx.cacheDir, "pandora-thumbs")
    dir.mkdirs()
    val digest = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
    val name = digest.joinToString("") { "%02x".format(it) }
    return File(dir, "$name.png")
}

/** Limita o cache em disco a 240 miniaturas, removendo as mais antigas. */
private fun trimDiskCache(dir: File?) {
    val files = dir?.listFiles() ?: return
    if (files.size <= 240) return
    files.sortBy { it.lastModified() }
    files.take(files.size - 240).forEach { it.delete() }
}

private fun saveDisk(ctx: Context, key: String, bitmap: Bitmap) {
    val file = diskThumbFile(ctx, key)
    runCatching {
        file.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 85, it) }
    }
    trimDiskCache(file.parentFile)
}

@Composable
internal fun FilePreview(
    file: File,
    size: Dp,
    modifier: Modifier = Modifier,
    lastModified: Long = 0L,
    isDirectory: Boolean = false
) {
    val context = LocalContext.current
    val cacheKey = file.absolutePath + ":" + lastModified
    var bitmap by remember(cacheKey) { mutableStateOf(PreviewCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (bitmap != null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            if (thumbnailCooldown.blocked(cacheKey)) return@withContext null
            val disk = diskThumbFile(context, cacheKey)
            val fromDisk = if (disk.isFile) BitmapFactory.decodeFile(disk.absolutePath) else null
            val result = fromDisk ?: loadBitmap(context, file, isDirectory)
            if (result == null) {
                thumbnailCooldown.record(cacheKey)
            } else {
                if (fromDisk == null) saveDisk(context, cacheKey, result)
                PreviewCache.put(cacheKey, result)
            }
            result
        }
    }
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            val ext = file.extension.lowercase()
            val icon = when {
                isDirectory -> Icons.Outlined.Folder
                ext in photoTypes || ext == "psd" || ext == "psb" -> Icons.Outlined.ImageIcon
                ext in videoTypes -> Icons.Outlined.Movie
                ext in audioTypes -> Icons.Outlined.AudioFile
                ext == "apk" || ext == "xapk" -> Icons.Outlined.Android
                ext == "pdf" -> Icons.Outlined.PictureAsPdf
                ext in archiveTypes -> Icons.Outlined.Archive
                ext in setOf("txt", "doc", "docx", "epub", "md") -> Icons.Outlined.Description
                else -> Icons.Outlined.InsertDriveFile
            }
            Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.64f))
        }
    }
}
