package com.mxlfall.pandora

import android.content.Intent
import android.media.ThumbnailUtils
import android.util.LruCache
import android.util.Size
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileInputStream
import java.io.FilterInputStream
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Backend of the offline Hatchable layout. Only root-relative paths are accepted.
 * It is deliberately NEVER available to arbitrary external web pages.
 */
internal class PandoraNativeBridge(private val activity: ComponentActivityWithWeb) {
    companion object {
        const val ORIGIN = "https://appassets.androidplatform.net"
    }

    private val mediaFiles = ConcurrentHashMap<String, File>()
    private val rpgSessionKeys = ConcurrentHashMap<String, String>()
    private fun rpgKeyScope(file: File): String {
        var parent = file.parentFile
        while (parent != null) {
            if (parent.name.equals("img", ignoreCase = true) && parent.parentFile != null)
                return parent.parentFile.canonicalPath
            parent = parent.parentFile
        }
        return file.parentFile?.canonicalPath ?: file.canonicalPath
    }
    private fun registerThumbnail(
        file: File, modified: Long = file.lastModified(), size: Long = file.length()
    ): String {
        val key = UUID.nameUUIDFromBytes(
            (file.absolutePath + ":" + modified + ":" + size)
                .toByteArray(Charsets.UTF_8)
        ).toString()
        mediaFiles[key] = file
        return "$ORIGIN/thumb/$key"
    }
    private val thumbnails = object : LruCache<String, ByteArray>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray): Int = value.size
    }
    private val workers = Executors.newSingleThreadExecutor()
    // Large gallery indexing must never block real file operations or opening.
    private val mediaWorker = Executors.newSingleThreadExecutor()
    @Volatile private var responder: ((String, String) -> Unit)? = null

    internal fun setResponder(callback: (String, String) -> Unit) {
        responder = callback
    }

    internal fun close() {
        responder = null
        workers.shutdownNow()
        mediaWorker.shutdownNow()
        mediaFiles.clear()
        rpgSessionKeys.clear()
        thumbnails.evictAll()
    }

    @JavascriptInterface
    fun rotateVideoScreen() { activity.runOnUiThread { (activity as? PandoraWebActivity)?.rotateVideoScreen() } }

    @JavascriptInterface
    fun setVideoAutoRotate(enabled: Boolean) {
        activity.runOnUiThread { (activity as? PandoraWebActivity)?.setVideoAutoRotate(enabled) }
    }

    @JavascriptInterface
    fun resetVideoScreen() { activity.runOnUiThread { (activity as? PandoraWebActivity)?.resetVideoScreen() } }

    @JavascriptInterface
    fun enterVideoPip(width: Int, height: Int) {
        activity.runOnUiThread { (activity as? PandoraWebActivity)?.enterVideoPip(width, height) }
    }

    @JavascriptInterface
    fun appVersion(): String = runCatching {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: ""
    }.getOrDefault("")

    @JavascriptInterface
    fun submit(id: String, command: String, requestJson: String) {
        if (!id.matches(Regex("[a-zA-Z0-9_-]{1,40}"))) return
        val queue = if (command == "mediaIndex" || command == "mediaIndexFull")
            mediaWorker else workers
        queue.execute {
            val answer = action(command, requestJson)
            activity.runOnUiThread { responder?.invoke(id, answer) }
        }
    }
    private val trash by lazy { PandoraTrash(activity) }
    @Volatile private var cachedRoots: Map<String, File>? = null

    internal fun invalidateStorageRoots() {
        cachedRoots = null
        mediaFiles.clear()
        synchronized(thumbnails) { thumbnails.evictAll() }
    }

    private val rootFiles: Map<String, File>
        get() {
            cachedRoots?.let { return it }
            val found = linkedMapOf<String, File>()
            val internal = Environment.getExternalStorageDirectory()
            if (internal.isDirectory && internal.canRead()) {
                found["Armazenamento interno"] = internal
            }
            val others = activity.getExternalFilesDirs(null).drop(1)
                .mapNotNull { it?.absolutePath?.substringBefore("/Android/")?.let(::File) }
                .distinctBy { it.absolutePath }
                .filter { it.isDirectory && it.canRead() }
            if (others.isNotEmpty()) found["Cartão SD"] = others.first()
            if (others.size > 1) found["Pendrive USB"] = others[1]
            cachedRoots = found
            return found
        }
    // Full file recognition is shared with Hatchable formats.js via Gradle.
    private val formats by lazy { PandoraFileCatalog(activity) }
    // Only a subset of recognized formats can be decoded by Android's image
    // and video pipelines. Unsupported ones retain their category icon.
    private val imageExtensions = setOf(
        "jpg", "jpeg", "jpe", "png", "webp", "gif", "bmp",
        "heic", "heif", "avif", "apng", "svg", "svgz", "psd", "psb", "rpgmvp", "png_"
    )
    private val videoExtensions = setOf(
        "mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v"
    )
    private fun fileType(file: File): String = formats.type(file)

    @JavascriptInterface
    fun formatCatalogInfo(): String = try {
        JSONObject().put("ok", true)
            .put("categories", formats.categoryCount)
            .put("extensions", formats.extensionCount)
            .toString()
    } catch (e: Exception) { failureJson(e) }

    private fun checkName(value: String): String = PandoraPathPolicy.validateSegment(value)

    internal fun resolve(parts: JSONArray): File {
        require(parts.length() in 1..64) { "Localização inválida." }
        val alias = parts.getString(0)
        val root = rootFiles[alias] ?: error("Armazenamento não disponível: $alias")
        val rootPath = root.canonicalPath
        var path = root
        for (i in 1 until parts.length()) {
            path = File(path, checkName(parts.getString(i)))
            val canonical = path.canonicalPath
            require(PandoraPathPolicy.isChild(rootPath, canonical)) {
                "Tentativa de acesso fora do armazenamento autorizado."
            }
        }
        return path
    }

    private fun selected(request: JSONObject): List<File> {
        val folder = resolve(request.getJSONArray("folder"))
        require(folder.isDirectory) { "Pasta de origem indisponível." }
        val names = request.getJSONArray("names")
        require(names.length() in 1..10000) { "Seleção inválida." }
        val files = (0 until names.length()).map { index ->
            val name = checkName(names.getString(index))
            val file = File(folder, name)
            require(PandoraPathPolicy.isChild(folder.canonicalPath, file.canonicalPath)) {
                "Caminho inválido."
            }
            require(file.exists()) { "Arquivo não encontrado: $name" }
            file
        }
        require(files.distinctBy { it.canonicalPath }.size == files.size) {
            "Seleção contém itens repetidos."
        }
        return files
    }

    private fun success(message: String): String =
        JSONObject().put("ok", true).put("message", message).toString()

    private fun failureJson(t: Throwable): String =
        JSONObject().put("ok", false).put("message", t.message ?: "Operação não permitida.").toString()

    @JavascriptInterface
    fun roots(): String = try {
        val list = JSONArray()
        rootFiles.forEach { (alias, folder) ->
            val stat = StatFs(folder.absolutePath)
            val bytes = stat.totalBytes.coerceAtLeast(0L)
            val remaining = stat.availableBytes.coerceIn(0L, bytes)
            list.put(JSONObject()
                .put("name", alias)
                .put("label", when(alias) {
                    "Armazenamento interno" -> "Armazenamento Interno"
                    "Cartão SD" -> "Cartão SD"
                    else -> alias
                })
                .put("icon", when(alias) {
                    "Cartão SD" -> "sd"
                    "Pendrive USB" -> "usb"
                    else -> "storage"
                })
                .put("total", bytes.toDouble() / 1e9)
                .put("free", remaining.toDouble() / 1e9))
        }
        JSONObject().put("ok", true).put("roots", list).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun listDirectory(pathJson: String): String = try {
        val path = resolve(JSONArray(pathJson))
        require(path.isDirectory && path.canRead()) { "Pasta inacessível." }
        val children = path.listFiles() ?: error("Não foi possível ler esta pasta.")
        val items = JSONArray()
        children.take(3000).forEach { file ->
            items.put(JSONArray()
                .put(file.name).put(fileType(file))
                .put(if(file.isFile) file.length() else 0L)
                .put(file.lastModified())
                .put(if (file.isFile && (file.extension.lowercase() in imageExtensions ||
                        file.extension.lowercase() in videoExtensions))
                    registerThumbnail(file) else JSONObject.NULL))
        }
        JSONObject().put("ok", true)
            .put("items", items).put("truncated", children.size > 3000).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun metadata(pathJson: String): String = try {
        val file = resolve(JSONArray(pathJson))
        require(file.exists() && file.canRead()) { "Arquivo inacessível." }
        JSONObject().put("ok", true)
            .put("name", file.name)
            .put("type", fileType(file))
            .put("model", formats.describe(file)?.description ?: JSONObject.NULL)
            .put("category", formats.describe(file)?.category ?: JSONObject.NULL)
            .put("viewer", formats.describe(file)?.viewer ?: JSONObject.NULL)
            .put("recognized", formats.describe(file) != null)
            .put("size", if(file.isFile) file.length() else 0L)
            .put("created", JSONObject.NULL)
            .put("modified", file.lastModified())
            .put("readable", file.canRead())
            .put("writable", file.canWrite())
            .toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun properties(pathsJson: String): String = try {
        val json = JSONArray(pathsJson)
        require(json.length() in 1..10000) { "Seleção inválida." }
        val files = (0 until json.length()).map { resolve(json.getJSONArray(it)) }
        val stats = FileStatistics.calculate(files)
        JSONObject().put("ok", true)
            .put("bytes", stats.bytes).put("folders", stats.folders)
            .put("files", stats.files).put("inaccessible", stats.inaccessible)
            .put("truncated", stats.truncated).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun trashList(): String = try {
        val entries = JSONArray()
        trash.list().forEach { entry ->
            entries.put(JSONObject()
                .put("id", entry.id).put("name", entry.name)
                .put("type", fileType(File(entry.storedPath)))
                .put("date", entry.deletedAt))
        }
        JSONObject().put("ok", true).put("entries", entries).toString()
    } catch (t: Exception) { failureJson(t) }

    @JavascriptInterface
    fun mediaUrl(pathJson: String): String = try {
        val file = resolve(JSONArray(pathJson))
        require(file.isFile && file.canRead() &&
            (file.extension.lowercase() in imageExtensions ||
                file.extension.lowercase() in videoExtensions)) {
            "Prévia de mídia indisponível."
        }
        val key = UUID.nameUUIDFromBytes(
            (file.canonicalPath + ":" + file.lastModified()).toByteArray(Charsets.UTF_8)
        ).toString()
        mediaFiles[key] = file
        "$ORIGIN/media/$key"
    } catch (_: Exception) { "" }

    @JavascriptInterface
    fun thumbnailUrl(pathJson: String): String = try {
        val file = resolve(JSONArray(pathJson))
        require(file.isFile && file.canRead() &&
            (file.extension.lowercase() in imageExtensions ||
                file.extension.lowercase() in videoExtensions)) { "Miniatura não disponível." }
        registerThumbnail(file)
    } catch (_: Exception) { "" }

    private fun mediaAllowed(file: File): Boolean =
        file.isFile && file.canRead() &&
        rootFiles.values.any { root ->
            runCatching {
                PandoraPathPolicy.isChild(root.canonicalPath, file.canonicalPath)
            }.getOrDefault(false)
        }

    internal fun thumbnailResponse(key: String): WebResourceResponse? {
        val file = mediaFiles[key] ?: return null
        if (!mediaAllowed(file)) return null
        try {
            val ext = file.extension.lowercase()
            if (ext == "rpgmvp" || ext == "png_") {
                val keyValue = rpgSessionKeys[rpgKeyScope(file)]
                return WebResourceResponse("image/png", null,
                    ByteArrayInputStream(PandoraRpgImage.thumbnail(file, keyValue)))
            }
            if (ext == "svg" || ext == "svgz") return PandoraSvgPreview.response(file)
            if (ext == "psd" || ext == "psb") {
                val bytes = PandoraPsdPreview.png(file, 288)
                return WebResourceResponse(
                    "image/png", null, ByteArrayInputStream(bytes)
                )
            }
            val cached = synchronized(thumbnails) { thumbnails.get(key) }
            if (cached != null)
                return WebResourceResponse("image/jpeg", null, ByteArrayInputStream(cached))
            val bitmap = when (file.extension.lowercase()) {
                in videoExtensions -> ThumbnailUtils.createVideoThumbnail(file, Size(288, 288), null)
                in imageExtensions -> ThumbnailUtils.createImageThumbnail(file, Size(288, 288), null)
                else -> return null
            }
            val bytes = ByteArrayOutputStream().use { output ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 81, output)
                output.toByteArray()
            }
            bitmap.recycle()
            synchronized(thumbnails) { thumbnails.put(key, bytes) }
            return WebResourceResponse("image/jpeg", null, ByteArrayInputStream(bytes))
        } catch (_: Exception) {
            return null
        }
    }

    internal fun mediaResponse(key: String, rangeHeader: String? = null): WebResourceResponse? {
        val file = mediaFiles[key] ?: return null
        if (!mediaAllowed(file) || (file.extension.lowercase() !in imageExtensions &&
                file.extension.lowercase() !in videoExtensions)) return null
        return try {
            val ext = file.extension.lowercase()
            if (ext == "svg" || ext == "svgz") return PandoraSvgPreview.response(file)
            if (ext == "psd" || ext == "psb") return WebResourceResponse(
                "image/png", null,
                ByteArrayInputStream(PandoraPsdPreview.png(file, 3000))
            )
            if (ext == "rpgmvp" || ext == "png_") {
                val keyValue = rpgSessionKeys[rpgKeyScope(file)]
                return WebResourceResponse("image/png", null,
                    ByteArrayInputStream(PandoraRpgImage.open(file, keyValue)))
            }
            val mime = MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(file.extension.lowercase())
                ?: if (file.extension.lowercase() in videoExtensions) "video/mp4" else "image/jpeg"
            val total = file.length()
            val headers = mapOf("Accept-Ranges" to "bytes", "Content-Length" to total.toString())
            if (rangeHeader.isNullOrBlank()) {
                WebResourceResponse(mime, null, 200, "OK", headers, file.inputStream())
            } else {
                val range = Regex("""bytes=(\d*)-(\d*)""", RegexOption.IGNORE_CASE).matchEntire(rangeHeader.trim())
                val first = range?.groupValues?.get(1)?.toLongOrNull()
                val end = range?.groupValues?.get(2)?.toLongOrNull()
                val start = first ?: if (end != null && end > 0) (total - end).coerceAtLeast(0L) else -1L
                val last = if (first == null) total - 1 else minOf(total - 1, end ?: total - 1)
                if (range == null || start < 0 || start >= total || last < start) {
                    return WebResourceResponse(mime, null, 416, "Range Not Satisfiable",
                        mapOf("Accept-Ranges" to "bytes", "Content-Range" to "bytes */$total",
                            "Content-Length" to "0"), ByteArrayInputStream(ByteArray(0)))
                }
                val size = last - start + 1
                val input = FileInputStream(file)
                input.channel.position(start)
                val limited = object : FilterInputStream(input) {
                    var remaining = size
                    override fun read(): Int {
                        if (remaining <= 0) return -1
                        val read = super.read()
                        if (read >= 0) remaining--
                        return read
                    }
                    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                        if (length == 0) return 0
                        if (remaining <= 0) return -1
                        val read = super.read(buffer, offset, minOf(length.toLong(), remaining).toInt())
                        if (read > 0) remaining -= read
                        return read
                    }
                    override fun skip(n: Long): Long {
                        val skipped = super.skip(n.coerceIn(0L, remaining))
                        remaining -= skipped
                        return skipped
                    }
                    override fun available(): Int = minOf(super.available().toLong(), remaining).toInt()
                }
                WebResourceResponse(mime, null, 206, "Partial Content", mapOf(
                    "Accept-Ranges" to "bytes",
                    "Content-Range" to "bytes " + start + "-" + last + "/" + total,
                    "Content-Length" to size.toString()
                ), limited)
            }
        } catch (_: Exception) { null }
    }

    @JavascriptInterface
    fun action(command: String, requestJson: String): String = try {
        val request = JSONObject(requestJson)
        when (command) {
            "mediaIndex" -> PandoraMediaIndex.preview(activity, rootFiles, ::registerThumbnail)
            "mediaIndexFull" -> PandoraMediaIndex.full(
                activity, rootFiles, ::registerThumbnail,
                request.optBoolean("force", false)
            )
            "saveEditedImage" -> {
                val name = checkName(request.getString("name"))
                require(name.matches(Regex("[A-Za-z0-9_ -]{1,100}\\.png"))) { "Nome da imagem inválido." }
                val encoded = request.getString("png")
                require(encoded.length in 12..(64 * 1024 * 1024)) { "Imagem muito grande ou vazia." }
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
                require(bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(signature)) { "Imagem PNG inválida." }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    val resolver = activity.contentResolver
                    val values = android.content.ContentValues().apply {
                        put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/png")
                        put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Pandora/Imagens editadas")
                        put(android.provider.MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Não foi possível criar a imagem na galeria.")
                    try {
                        resolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Não foi possível abrir o destino da imagem.")
                        val published = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.MediaColumns.IS_PENDING, 0)
                        }
                        require(resolver.update(uri, published, null, null) > 0) {
                            "Não foi possível publicar a imagem."
                        }
                    } catch (error: Exception) {
                        resolver.delete(uri, null, null)
                        throw error
                    }
                    success("Imagem salva em Pictures/Pandora/Imagens editadas.")
                } else {
                    val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).canonicalFile
                    val folder = File(pictures, "Pandora/Imagens editadas").canonicalFile
                    require(folder.path.startsWith(pictures.path + File.separator)) { "Destino inválido." }
                    require((folder.isDirectory || folder.mkdirs()) && folder.canWrite()) { "Sem acesso à pasta de imagens editadas." }
                    var target = File(folder, name)
                    var suffix = 1
                    val base = name.removeSuffix(".png")
                    while (target.exists() && suffix <= 999) {
                        target = File(folder, "${base}_${suffix++}.png")
                    }
                    require(!target.exists() && target.createNewFile()) { "Não foi possível criar a imagem." }
                    try { target.writeBytes(bytes) } catch (error: Exception) { target.delete(); throw error }
                    android.media.MediaScannerConnection.scanFile(activity, arrayOf(target.absolutePath), arrayOf("image/png"), null)
                    success("Imagem salva em Pictures/Pandora/Imagens editadas.")
                }
            }
            "saveVideoFrame" -> {
                val name = checkName(request.getString("name"))
                require(name.matches(Regex("Quadro_[A-Za-z0-9_-]+\\.png"))) { "Nome da captura inválido." }
                val encoded = request.getString("png")
                require(encoded.length in 12..(64 * 1024 * 1024)) { "Captura muito grande ou vazia." }
                val bytes = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT)
                val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
                require(bytes.size > 8 && bytes.copyOfRange(0, 8).contentEquals(signature)) { "Captura PNG inválida." }
                val documents = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).canonicalFile
                val folder = File(documents, "Pandora/Capturas de vídeo").canonicalFile
                require(folder.path.startsWith(documents.path + File.separator)) { "Destino inválido." }
                require((folder.isDirectory || folder.mkdirs()) && folder.canWrite()) { "Sem acesso à pasta de capturas." }
                val target = File(folder, name)
                require(target.createNewFile()) { "Já existe uma captura com esse nome." }
                try {
                    target.writeBytes(bytes)
                } catch (error: Exception) {
                    target.delete()
                    throw error
                }
                android.media.MediaScannerConnection.scanFile(activity, arrayOf(target.absolutePath), arrayOf("image/png"), null)
                success("Captura salva em Documents/Pandora/Capturas de vídeo.")
            }
            "create" -> {
                val folder = resolve(request.getJSONArray("folder"))
                require(folder.isDirectory && folder.canWrite()) { "Pasta sem permissão para escrita." }
                val name = checkName(request.getString("name"))
                val file = File(folder, name)
                require(!file.exists()) { "Já existe um item com esse nome." }
                val kind = request.getString("kind")
                val created = when(kind) {
                    "folder" -> file.mkdir()
                    "text", "file" -> file.createNewFile()
                    else -> error("Tipo de criação não permitido.")
                }
                require(created) { "Não foi possível criar o item." }
                if (kind == "text" && request.has("content")) {
                    val content = request.getString("content")
                    require(content.length <= 1024 * 1024) { "Texto muito grande." }
                    file.writeText(content)
                }
                success("Criado: $name")
            }
            "rename" -> {
                val folder = resolve(request.getJSONArray("folder"))
                val changes = request.getJSONArray("changes")
                require(changes.length() in 1..5000) { "Quantidade de alterações inválida." }
                val plan = (0 until changes.length()).map { i ->
                    val change = changes.getJSONObject(i)
                    val original = File(folder, checkName(change.getString("old")))
                    val target = File(folder, checkName(change.getString("name")))
                    require(original.exists()) { "Arquivo original não encontrado." }
                    RenamePlan(original, target)
                }
                success(BatchRename.apply(plan))
            }
            "transfer" -> {
                val sources = selected(request)
                val destination = resolve(request.getJSONArray("destination"))
                val move = request.optBoolean("move", false)
                val report = LocalFileOperations.transfer(sources, destination, move)
                JSONObject().put("ok", report.errors.isEmpty())
                    .put("completed", report.completed)
                    .put("message", report.summary()).toString()
            }
            "rpgImagePrepare" -> {
                val file = resolve(request.getJSONArray("path"))
                require(file.extension.lowercase() in setOf("rpgmvp", "png_")) {
                    "Formato inválido."
                }
                if (PandoraRpgImage.isPlainPng(file)) {
                    success("Recurso PNG pronto para abrir.")
                } else {
                    val key = rpgSessionKeys[rpgKeyScope(file)]
                    if (key != null && runCatching {
                        PandoraRpgImage.decode(file, key)
                    }.isSuccess) {
                        success("Recurso autorizado pronto para abrir.")
                    } else {
                        JSONObject().put("ok", false).put("needsKey", true)
                            .put("message", "Informe a chave do projeto uma vez para abrir estas imagens.")
                            .toString()
                    }
                }
            }
            "rpgImageKey" -> {
                val file = resolve(request.getJSONArray("path"))
                val keyValue = request.getString("key")
                // Validate the actual resource before accepting the key.
                PandoraRpgImage.decode(file, keyValue)
                rpgSessionKeys[rpgKeyScope(file)] = keyValue
                success("Chave autorizada para as imagens deste projeto durante a sessão.")
            }
            "archiveCreate" -> {
                val inputs = selected(request)
                val folder = resolve(request.getJSONArray("folder"))
                val name = checkName(request.getString("name"))
                val level = request.optInt("level", 6)
                PandoraZipOperations.create(inputs, folder, name, level).toString()
            }
            "archiveList" -> {
                val archive = resolve(request.getJSONArray("path"))
                if (PandoraContainers.supports(archive))
                    PandoraContainerOperations.list(archive, request.optString("parent"), request.optInt("start")).toString()
                else PandoraZipOperations.list(archive).toString()
            }
            "containerPreview" -> {
                val archive = resolve(request.getJSONArray("path"))
                PandoraContainerOperations.preview(archive, request.optString("entry").takeIf { it.isNotEmpty() }).toString()
            }
            "containerExtract" -> {
                val archive = resolve(request.getJSONArray("path"))
                PandoraContainerOperations.extract(archive, archive.parentFile ?: error("Destino indisponível."),
                    request.optString("entry").takeIf { it.isNotEmpty() }).toString()
            }
            "archiveExtract" -> {
                val inputs = selected(request)
                val folder = resolve(request.getJSONArray("destination"))
                PandoraZipOperations.extract(
                    inputs, folder, request.optBoolean("separate", true)
                ).toString()
            }
            "trash" -> {
                val report = trash.moveToTrash(selected(request))
                JSONObject().put("ok", report.failures.isEmpty())
                    .put("completed", report.succeeded)
                    .put("message", report.summary("movido(s) para a lixeira")).toString()
            }
            "restore", "erase" -> {
                val id = request.getString("id")
                val entry = trash.list().firstOrNull { it.id == id }
                    ?: error("Item não encontrado na lixeira.")
                success(if (command == "restore") trash.restore(entry) else trash.eraseForever(entry))
            }
            "open" -> {
                val file = resolve(request.getJSONArray("path"))
                require(file.isFile && file.canRead()) { "Arquivo inacessível." }
                activity.runOnUiThread {
                    try {
                        val uri = FileProvider.getUriForFile(
                            activity, activity.packageName + ".files", file)
                        val mime = MimeTypeMap.getSingleton()
                            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "*/*"
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        activity.startActivity(Intent.createChooser(intent, "Abrir com"))
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Não foi possível abrir.", Toast.LENGTH_LONG).show()
                    }
                }
                success("Abrindo arquivo.")
            }
            "share" -> {
                val chosen = selected(request)
                require(chosen.all { it.isFile && it.canRead() }) {
                    "O compartilhamento requer arquivos legíveis."
                }
                activity.runOnUiThread {
                    try {
                        val uris = ArrayList(chosen.map {
                            FileProvider.getUriForFile(activity,
                                activity.packageName + ".files", it)
                        })
                        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply {
                            type = "*/*"
                            putExtra(Intent.EXTRA_STREAM, uris[0])
                        } else Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                            type = "*/*"
                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                        }
                        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        activity.startActivity(Intent.createChooser(intent, "Compartilhar"))
                    } catch (e: Exception) {
                        Toast.makeText(activity, e.message ?: "Falha ao compartilhar.",
                            Toast.LENGTH_LONG).show()
                    }
                }
                success("Compartilhamento solicitado.")
            }
            "classic" -> {
                val file = resolve(request.getJSONArray("path"))
                val root = rootFiles[request.getJSONArray("path").getString(0)]!!
                activity.runOnUiThread {
                    activity.startActivity(
                        Intent(activity, LocalExplorerActivity::class.java)
                            .putExtra(LocalExplorerActivity.EXTRA_ROOT, root.absolutePath)
                    )
                }
                success("Explorador clássico.")
            }
            else -> error("Ação desconhecida ou ainda não implementada.")
        }
    } catch (t: Exception) { failureJson(t) }
}

/** Activity abstraction only so the native bridge stays testable without WebView. */
internal typealias ComponentActivityWithWeb = androidx.activity.ComponentActivity

