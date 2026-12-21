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

/**
 * Miniaturas sob demanda, sem carregar imagens grandes na thread da interface.
 * Cache único compartilhado com a Galeria, os módulos e o WebView: mesmo
 * diretório (pandora-thumbs-v3), mesma chave de identidade do arquivo e política
 * LRU por espaço ocupado. Pedidos acima de 192 px usam a variante .pxN no mesmo
 * cache; SVG/SVGZ mantêm variante própria porque o WebView rasteriza separadamente.
 * Mudanças no original invalidam a miniatura automaticamente.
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
private val documentTypes = setOf("pdf", "cbz", "cbr", "cb7", "cbt", "epub", "docx")

/** Evita reconverter repetidamente arquivos cujo decode já falhou. */
private val thumbnailCooldown = PandoraThumbnailCooldown()

private const val SHARED_THUMB_PX = 192

/** Mesma regra de formato MIME do cache nativo para não divergir no WebView. */
private val pngThumbnailExtensions = setOf("png", "webp", "gif", "apng", "apk", "xapk", "psd", "psb", "ipv", "rpgmvp", "png_")
private val sharedThumbName = Regex("[a-f0-9-]{36}(\\.px\\d+)?")

/** Diretório único de miniaturas persistentes de todo o aplicativo. */
internal fun pandoraThumbnailDir(ctx: Context): File = File(ctx.cacheDir, "pandora-thumbs-v3")

private var legacyCacheCleared = false

/** Remove o cache antigo do explorador para restar um único cache no aparelho. */
private fun clearLegacyCache(ctx: Context) {
    if (legacyCacheCleared) return
    legacyCacheCleared = true
    runCatching { File(ctx.cacheDir, "pandora-thumbs").deleteRecursively() }
}

/** LRU único: mesma regra e limite do cache nativo, incluindo as variantes. */
private fun trimSharedCache(ctx: Context) {
    val prefs = ctx.getSharedPreferences("pandora.thumbnail.cache", 0)
    val limitMb = PandoraMediaBudget.thumbnailLimitMb(prefs.getInt("limitMb", 64))
    if (limitMb == 0) return
    val limit = PandoraMediaBudget.thumbnailDiskBytes(limitMb)
    val files = pandoraThumbnailDir(ctx).listFiles()
        ?.filter { it.isFile && sharedThumbName.matches(it.name) }
        ?.sortedBy { it.lastModified() }.orEmpty()
    var size = files.sumOf { it.length() }
    var count = files.size
    for (file in files) {
        if (size <= limit && count <= 1800) break
        val bytes = file.length()
        if (file.delete()) { size -= bytes; count-- }
    }
}

/** Gravação atômica; o primeiro gravador define o conteúdo, como no cache nativo. */
private fun saveSharedAtomic(ctx: Context, key: String, bytes: ByteArray) {
    if (bytes.isEmpty() || bytes.size > 2_000_000L) return
    val dir = pandoraThumbnailDir(ctx)
    dir.mkdirs()
    val target = File(dir, key)
    if (target.exists()) return
    val temp = File(dir, key + ".tmp")
    runCatching {
        temp.writeBytes(bytes)
        if (!temp.renameTo(target)) temp.delete()
    }
    trimSharedCache(ctx)
}

private fun compressThumb(bitmap: Bitmap, png: Boolean): ByteArray? = try {
    ByteArrayOutputStream().use { output ->
        if (bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, output)) output.toByteArray() else null
    }
} catch (_: Exception) { null }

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
    val ext = file.extension.lowercase()
    val modified = lastModified.takeIf { it > 0L } ?: file.lastModified()
    val fileLength = fileSize.takeIf { it > 0L } ?: file.length()
    val baseKey = pandoraThumbnailKey(file, modified, fileLength)
    val sharedBase = ext !in setOf("svg", "svgz")
    val generationPx = if (sharedBase && requestedPx <= SHARED_THUMB_PX) SHARED_THUMB_PX else requestedPx
    val diskKey = if (sharedBase && requestedPx <= SHARED_THUMB_PX) baseKey else baseKey + ".px" + generationPx
    val cacheKey = remember(file.absolutePath, fileLength, modified, requestedPx) {
        listOf(
            file.absolutePath, fileLength.toString(), modified.toString(),
            requestedPx.toString(), diskKey
        ).joinToString("|")
    }
    var bitmap by remember(cacheKey) { mutableStateOf(PreviewCache.get(cacheKey)) }
    LaunchedEffect(cacheKey) {
        if (bitmap != null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            clearLegacyCache(context)
            if (thumbnailCooldown.blocked(diskKey)) return@withContext null
            val disk = File(pandoraThumbnailDir(context), diskKey)
            val fromDisk = if (disk.isFile && disk.length() in 1L..2_000_000L) {
                BitmapFactory.decodeFile(disk.absolutePath)?.also {
                    disk.setLastModified(System.currentTimeMillis())
                }
            } else null
            val result = fromDisk ?: ThumbLoader.load(diskKey) {
                val produced = loadBitmap(context, file, isDirectory, generationPx)
                if (produced == null) thumbnailCooldown.record(diskKey)
                produced
            }
            if (result != null) {
                if (fromDisk == null) {
                    val png = diskKey != baseKey || ext in pngThumbnailExtensions
                    compressThumb(result, png)?.let { saveSharedAtomic(context, diskKey, it) }
                }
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
