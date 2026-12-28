package com.mxlfall.pandora

import org.json.JSONArray
import org.json.JSONObject
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.UUID

internal object PandoraContainerOperations {
    private const val PREVIEW_LIMIT = 8 * 1024 * 1024
    private const val HEX_LIMIT = 4096
    fun list(file: File, parent: String, start: Int): JSONObject {
        val entries = PandoraContainers.read(file)
        require(parent.isEmpty() || entries.any { it.name == parent && it.folder }) { "Pasta inválida." }
        val prefix = if (parent.isEmpty()) "" else "$parent/"
        val children = entries.filter { it.name.startsWith(prefix) && '/' !in it.name.removePrefix(prefix) }
            .sortedWith(compareBy<PandoraContainers.Entry> { !it.folder }.thenBy { it.name.lowercase() })
        require(start in 0..children.size)
        val page = JSONArray()
        children.drop(start).take(200).forEach { e ->
            page.put(JSONObject().put("name", e.name).put("folder", e.folder).put("size", e.size))
        }
        return JSONObject().put("ok", true).put("entries", page).put("count", children.size)
    }
    fun preview(file: File, entry: String?): JSONObject {
        require(file.isFile && file.canRead()) { "Arquivo inacessível." }
        val item = entry?.let { name -> PandoraContainers.read(file).firstOrNull { it.name == name && !it.folder }
            ?: error("Entrada não encontrada.") }
        val name = item?.name ?: file.name
        val size = item?.size ?: file.length()
        val ext = name.substringAfterLast('.', "").lowercase()
        val result = JSONObject().put("ok", true).put("name", name).put("size", size)
        val mimes = mapOf("png" to "image/png","jpg" to "image/jpeg","jpeg" to "image/jpeg",
            "gif" to "image/gif","webp" to "image/webp","bmp" to "image/bmp",
            "mp3" to "audio/mpeg","ogg" to "audio/ogg","wav" to "audio/wav",
            "mp4" to "video/mp4","webm" to "video/webm")
        val text = ext in setOf("txt","ini","xml","json","csv","log","rpy","ks","lua","js","md","cfg")
        val mime = mimes[ext]
        val limit = when { mime != null && size <= PREVIEW_LIMIT -> PREVIEW_LIMIT; text -> 65536; else -> HEX_LIMIT }
        val data = if (item != null) ByteArrayOutputStream().use {
            PandoraContainers.copy(file, item, it, limit.toLong()); it.toByteArray()
        } else file.inputStream().use { input ->
            val bytes = ByteArray(minOf(size,limit.toLong()).toInt())
            java.io.DataInputStream(input).readFully(bytes); bytes
        }
        if (mime != null && size <= PREVIEW_LIMIT) return result.put("kind",mime.substringBefore('/'))
            .put("url","data:$mime;base64,"+Base64.encodeToString(data,Base64.NO_WRAP))
        if (text) return result.put("kind","text").put("body",String(data, Charsets.UTF_8))
            .put("truncated",size > data.size)
        if (ext == "sfo" && size <= PREVIEW_LIMIT) {
            val sfo = if (item != null) ByteArrayOutputStream().use {
                PandoraContainers.copy(file,item,it,PREVIEW_LIMIT.toLong()); it.toByteArray()
            } else file.readBytes()
            val fields = runCatching { sfoFields(sfo) }.getOrNull()
            if (fields != null) return result.put("kind","text").put("body",fields)
        }
        val signature = when {
            data.size >= 4 && data[0] == 0x7f.toByte() && String(data,1,3,Charsets.US_ASCII) == "ELF" -> "ELF (executável; não executado)"
            data.size >= 4 && String(data,0,4,Charsets.US_ASCII) == "~PSP" -> "Módulo PSP"
            data.size >= 4 && String(data,0,4,Charsets.US_ASCII) == "PSMF" -> "Vídeo PSP (PSMF; sem decodificador)"
            data.size >= 4 && String(data,0,4,Charsets.US_ASCII) == "RIFF" -> "Contêiner RIFF"
            data.size >= 4 && data[0] == 0.toByte() && String(data,1,3,Charsets.US_ASCII) == "PSF" -> "Metadados SFO"
            else -> "Dados binários"
        }
        val hex = data.asList().chunked(16).mapIndexed { i, row ->
            "%08X  ".format(i*16) + row.joinToString(" ") { "%02X".format(it.toInt() and 255) }.padEnd(47) +
                "  " + row.map { if ((it.toInt() and 255) in 32..126) it.toInt().toChar() else '.' }.joinToString("")
        }.joinToString("\n")
        return result.put("kind","text").put("body",signature+"\n\n"+hex).put("truncated",size>data.size)
    }
    private fun sfoFields(data: ByteArray): String {
        require(data.size >= 20 && data[0] == 0.toByte() && String(data,1,3,Charsets.US_ASCII) == "PSF")
        val b = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val keys = b.getInt(8); val values = b.getInt(12); val count = b.getInt(16)
        require(count in 0..1024 && 20+16*count <= keys && keys <= values && values <= data.size)
        return (0 until count).joinToString("\n") { i ->
            val p=20+i*16
            val key = keys+(b.getShort(p).toInt() and 65535)
            val format = b.getShort(p+2).toInt() and 65535
            val len=b.getInt(p+4); val offset=b.getInt(p+12)
            require(key in keys until values && offset >= 0 && len >= 0 && offset <= data.size-values && len <= data.size-values-offset)
            var end=key; while(end<values && data[end]!=0.toByte())end++
            require(end<values && end-key<=256)
            val label=String(data,key,end-key,Charsets.UTF_8)
            val value=when(format) {
                0x0204 -> String(data,values+offset,len,Charsets.UTF_8).trimEnd('\u0000')
                0x0404 -> { require(len==4); b.getInt(values+offset).toString() }
                else -> "[dados binários, $len bytes]"
            }
            "$label: $value"
        }
    }
    fun extract(file: File, target: File, entry: String?): JSONObject {
        require(target.isDirectory && target.canWrite()) { "Destino indisponível." }
        val all = PandoraContainers.read(file)
        val chosen = if (entry == null) all else all.filter { it.name == entry || it.name.startsWith("$entry/") }
        require(chosen.isNotEmpty()) { "Nenhuma entrada encontrada." }
        var bytes = 0L
        chosen.forEach { require(it.size <= PandoraContainers.MAX_EXTRACT - bytes) { "Extração grande demais." }; bytes += it.size }
        require(bytes <= target.usableSpace) { "Espaço insuficiente." }
        val name = if (entry == null) file.nameWithoutExtension else entry.substringAfterLast('/')
        PandoraPathPolicy.validateSegment(name)
        val destination = File(target,name)
        require(!destination.exists() && !Files.isSymbolicLink(destination.toPath())) { "O destino já existe. Nada foi substituído." }
        val stage = File(target,".pandora-container-"+UUID.randomUUID())
        val single = entry != null && chosen.size == 1 && !chosen[0].folder
        try {
            if (single) {
                require(stage.createNewFile())
                stage.outputStream().buffered().use { PandoraContainers.copy(file,chosen[0],it,chosen[0].size) }
            } else {
                require(stage.mkdir())
                chosen.sortedBy { it.name.count { c -> c=='/' } }.forEach { e ->
                    val relative = if (entry == null) e.name else e.name.removePrefix(entry).trimStart('/')
                    if (relative.isNotEmpty()) {
                        val out = File(stage,relative)
                        require(PandoraPathPolicy.isChild(stage.canonicalPath,out.canonicalPath))
                        if(e.folder) require(out.isDirectory || out.mkdirs()) else {
                            require(out.parentFile.isDirectory || out.parentFile.mkdirs())
                            require(out.createNewFile())
                            out.outputStream().buffered().use { PandoraContainers.copy(file,e,it,e.size) }
                        }
                    }
                }
            }
            Files.move(stage.toPath(),destination.toPath())
            return JSONObject().put("ok",true).put("message","Extraído: "+destination.name)
        } finally { stage.deleteRecursively() }
    }
}
