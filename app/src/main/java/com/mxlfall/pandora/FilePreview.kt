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
import java.io.File

/**
 * Miniaturas sob demanda, sem carregar imagens grandes na thread da interface.
 * Cache de até 12 MiB compartilhado pelos visualizadores.
 */
private object PreviewCache : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount
}

private val photoTypes = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif")
private val videoTypes = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
private val audioTypes = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac")
private val archiveTypes = setOf("zip", "rar", "7z", "tar", "gz", "cbr", "cbz", "cb7", "rpa", "iso")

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

/**
 * Decode embedded album art at thumbnail resolution. Some audio files embed
 * multi-megapixel covers; decoding them at full size wastes memory and can
 * evict every other preview from the shared 12 MiB cache.
 */
private fun decodeEmbeddedArtwork(bytes: ByteArray): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val largest = maxOf(bounds.outHeight, bounds.outWidth)
    if (largest <= 0) return null
    val sample = if (largest <= 160) 1
        else Integer.highestOneBit(largest / 160).coerceAtLeast(1)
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

private fun loadBitmap(ctx: Context, file: File): Bitmap? {
    if (file.isDirectory) return null
    val target = file
    val ext = target.extension.lowercase()
    return try {
        when {
            ext in photoTypes -> decodeScaled(target)
            ext == "psd" || ext == "psb" -> {
                val preview = PandoraPsdPreview.png(target, maxSide = 160)
                BitmapFactory.decodeByteArray(preview, 0, preview.size)
            }
            ext in videoTypes -> ThumbnailUtils.createVideoThumbnail(target, Size(160, 160), null)
            ext in audioTypes -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(target.absolutePath)
                    retriever.embeddedPicture?.let {
                        decodeEmbeddedArtwork(it)
                    }
                } finally {
                    retriever.release()
                }
            }
            ext == "apk" -> {
                val pm = ctx.packageManager
                @Suppress("DEPRECATION")
                val info = pm.getPackageArchiveInfo(target.absolutePath, 0)
                val app = info?.applicationInfo ?: return null
                app.sourceDir = target.absolutePath
                app.publicSourceDir = target.absolutePath
                drawableToBitmap(app.loadIcon(pm))
            }
            else -> null
        }
    } catch (_: Exception) { null }
}

@Composable
internal fun FilePreview(file: File, size: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cacheKey = file.absolutePath + ":" + file.lastModified() + ":" + file.length()
    var bitmap by remember(cacheKey) { mutableStateOf(PreviewCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (bitmap == null) {
            bitmap = withContext(Dispatchers.IO) { loadBitmap(context, file) }
            bitmap?.let { PreviewCache.put(cacheKey, it) }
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
                file.isDirectory -> Icons.Outlined.Folder
                ext in photoTypes || ext == "psd" || ext == "psb" -> Icons.Outlined.ImageIcon
                ext in videoTypes -> Icons.Outlined.Movie
                ext in audioTypes -> Icons.Outlined.AudioFile
                ext == "apk" -> Icons.Outlined.Android
                ext == "pdf" -> Icons.Outlined.PictureAsPdf
                ext in archiveTypes -> Icons.Outlined.Archive
                ext in setOf("txt", "doc", "docx", "epub", "md") -> Icons.Outlined.Description
                else -> Icons.Outlined.InsertDriveFile
            }
            Icon(icon, contentDescription = null, modifier = Modifier.size(size * 0.64f))
        }
    }
}

