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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import com.caverock.androidsvg.SVG
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/**
 * Miniaturas sob demanda, sem carregar imagens grandes na thread da interface.
 * Cache em memória limitado em bytes e cache persistente em disco com política
 * LRU por espaço ocupado. A chave inclui identidade do arquivo, tamanho, data de
 * modificação, dimensão solicitada e versão do gerador, então mudanças no
 * original invalidam a miniatura automaticamente.
 */
private object PreviewCache : LruCache<String, Bitmap>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, bitmap: Bitmap): Int = bitmap.byteCount
}

/** Decodificações simultâneas limitadas e geraçao única por chave em andamento. */
private object ThumbLoader {
    private val lock = Mutex()
    private val inFlight = mutableMapOf<String, Deferred<Bitmap?>>()
    private val decodes = Semaphore(2)

    suspend fun load(key: String, producer: suspend () -> Bitmap?): Bitmap? = coroutineScope {
        val running = lock.withLock { inFlight[key] }
        if (running != null) return@coroutineScope running.await()
        val task = async(start = CoroutineStart.LAZY) {
            try {
                decodes.withPermit { producer() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        lock.withLock { inFlight[key] = task }
        try {
            task.start()
            task.await()
        } finally {
            lock.withLock { inFlight.remove(key) }
        }
    }
}

private val photoTypes = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "avif")
private val videoTypes = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
private val audioTypes = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac")
private val archiveTypes = setOf("zip", "rar", "7z", "tar", "gz", "cbr", "cbz", "cb7")
private val documentTypes = setOf("pdf", "cbz", "cbr", "cb7", "cbt")

/** Evita reconverter repetidamente arquivos cujo decode já falhou. */
private val thumbnailCooldown = PandoraThumbnailCooldown()

private const val THUMB_GENERATOR_VERSION = 2
private const val DISK_CACHE_LIMIT_BYTES = 32L * 1024 * 1024
private const val GALLERY_DISK_THUMB_MAX_PX = 192

private fun decodeScaled(file: File, requestedPx: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, opts)
    val largest = maxOf(opts.outHeight, opts.outWidth)
    if (largest <= 0) return null
    val sample = if (largest <= requestedPx) 1
    else Integer.highestOneBit(largest / requestedPx).coerceAtLeast(1)
    return BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample }
    )
}

private fun decodeBytes(bytes: ByteArray?, requestedPx: Int): Bitmap? {
    if (bytes == null || bytes.size == 0) return null
    val data = bytes
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, opts)
    val largest = maxOf(opts.outHeight, opts.outWidth)
    if (largest <= 0) return null
    val sample = if (largest <= requestedPx) 1
    else Integer.highestOneBit(largest / requestedPx).coerceAtLeast(1)
    return BitmapFactory.decodeByteArray(
        data, 0, data.size,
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

/**
 * Rasteriza SVG validado por PandoraSvgPreview (sem recursos externos, tamanho
 * limitado) com androidsvg, já dependência do projeto. Não rasteriza o arquivo
 * inteiro em memória: o bitmap resultante é limitado à dimensão solicitada.
 */
private fun renderSvg(file: File, requestedPx: Int): Bitmap? {
    return try {
        val svg = SVG.getFromInputStream(PandoraSvgPreview.sanitized(file).inputStream())
        val docWidth = svg.documentWidth
        val docHeight = svg.documentHeight
        if (docWidth <= 0f || docHeight <= 0f) return null
        val scale = minOf(1f, requestedPx / maxOf(docWidth, docHeight))
        val width = (docWidth * scale).toInt().coerceAtLeast(1)
        val height = (docHeight * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        svg.renderToCanvas(canvas)
        bitmap
    } catch (_: Exception) { null }
}

private fun loadBitmap(ctx: Context, file: File, isDirectory: Boolean, requestedPx: Int): Bitmap? {
    if (isDirectory) return null
    val ext = file.extension.lowercase()
    return try {
        when {
            ext in photoTypes -> decodeScaled(file, requestedPx)
            ext in videoTypes ->
                ThumbnailUtils.createVideoThumbnail(file, Size(requestedPx, requestedPx), null)
            ext in audioTypes -> {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    retriever.embeddedPicture?.let { decodeBytes(it, requestedPx) }
                } finally {
                    retriever.release()
                }
            }
            ext == "apk" -> apkIcon(ctx, file)
            ext == "svg" || ext == "svgz" -> renderSvg(file, requestedPx)
            ext == "xapk" -> decodeBytes(
                PandoraXapkPreview.icon(file, ctx.cacheDir) { apkPng(ctx, it) }, requestedPx
            )
            ext == "psd" || ext == "psb" -> decodeBytes(
                runCatching { PandoraPsdPreview.png(file, requestedPx.coerceAtLeast(144)) }.getOrNull(),
                requestedPx
            )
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

/** Miniaturas de até 192 px geradas pela galeria (pandora-thumbs-v3) podem ser reutilizadas. */
private fun galleryDiskThumbFile(ctx: Context, file: File, modified: Long, size: Long): File? {
    val base = file.absolutePath + ":" + modified + ":" + size +
        if (file.extension.equals("xapk", true)) ":xapk-icon-v2" else ""
    val key = UUID.nameUUIDFromBytes(base.toByteArray(Charsets.UTF_8)).toString()
    val candidate = File(File(ctx.cacheDir, "pandora-thumbs-v3"), key)
    return candidate.takeIf { it.isFile && it.length() in 1L..2_000_000L }
}

/** LRU por espaço em disco: remove os mais antigos até caber no limite. */
private fun trimDiskCache(dir: File?) {
    val files = dir?.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.toMutableList() ?: return
    var total = files.sumOf { it.length() }
    while (total > DISK_CACHE_LIMIT_BYTES) {
        val oldest = files.minByOrNull { it.lastModified() } ?: break
        val length = oldest.length()
        if (!oldest.delete()) break
        total -= length
        files.remove(oldest)
    }
}

/** Gravação atômica: grava temporário na mesma pasta e renomeia. */
private fun saveDiskAtomic(ctx: Context, key: String, bitmap: Bitmap) {
    val target = diskThumbFile(ctx, key)
    val temp = File(target.parentFile, target.name + ".tmp")
    runCatching {
        temp.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 85, it) }
        if (target.exists() && !target.delete()) return@runCatching
        if (!temp.renameTo(target)) temp.delete()
    }
    trimDiskCache(target.parentFile)
}

@Composable
internal fun FilePreview(
    file: File,
    size: Dp,
    modifier: Modifier = Modifier,
    lastModified: Long = 0L,
    fileSize: Long = 0L,
    isDirectory: Boolean = false
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val requestedPx = with(density) { size.toPx() }.toInt().coerceAtLeast(24)
    val cacheKey = remember(file.absolutePath, fileSize, lastModified, requestedPx) {
        listOf(
            file.absolutePath, fileSize.toString(), lastModified.toString(),
            requestedPx.toString(), THUMB_GENERATOR_VERSION.toString()
        ).joinToString("|")
    }
    var bitmap by remember(cacheKey) { mutableStateOf(PreviewCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (bitmap != null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            if (thumbnailCooldown.blocked(cacheKey)) return@withContext null
            val disk = diskThumbFile(context, cacheKey)
            val fromDisk = if (disk.isFile) {
                BitmapFactory.decodeFile(disk.absolutePath)?.also {
                    disk.setLastModified(System.currentTimeMillis())
                }
            } else null
            val fromGallery = if (fromDisk == null && requestedPx <= GALLERY_DISK_THUMB_MAX_PX) {
                val modified = lastModified.takeIf { it > 0L } ?: file.lastModified()
                val size = fileSize.takeIf { it > 0L } ?: file.length()
                galleryDiskThumbFile(context, file, modified, size)?.let {
                    BitmapFactory.decodeFile(it.absolutePath)?.also { bitmap ->
                        it.setLastModified(System.currentTimeMillis())
                    }
                }
            } else null
            val result = fromDisk ?: fromGallery ?: ThumbLoader.load(cacheKey) {
                val produced = loadBitmap(context, file, isDirectory, requestedPx)
                if (produced == null) thumbnailCooldown.record(cacheKey)
                produced
            }
            if (result != null) {
                if (fromDisk == null && fromGallery == null) saveDiskAtomic(context, cacheKey, result)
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
                ext in photoTypes || ext == "psd" || ext == "psb" || ext == "svg" || ext == "svgz" ->
                    Icons.Outlined.ImageIcon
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
