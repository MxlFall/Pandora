package com.mxlfall.pandora

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Offline ZIP writer/reader. No overwrites, no symlink traversal, no extraction
 * outside the selected directory, and no success notice before files exist.
 * Heavy operations run on the native worker thread.
 */
internal object PandoraZipOperations {
    private const val MAX_ENTRIES = 25000
    private const val MAX_DEPTH = 32
    private const val MAX_BYTES = 6L * 1024 * 1024 * 1024
    private const val MAX_ONE_FILE = 2L * 1024 * 1024 * 1024
    private const val BUFFER_SIZE = 128 * 1024

    internal fun safeEntryParts(entry: String): List<String> {
        require(entry.isNotEmpty() && !entry.startsWith('/') &&
            '\\' !in entry && '\u0000' !in entry && ':' !in entry
        ) { "Nome perigoso dentro do arquivo ZIP." }
        val parts = entry.trimEnd('/').split('/')
        require(parts.size in 1..MAX_DEPTH) { "Muitas pastas aninhadas no ZIP." }
        parts.forEach { PandoraPathPolicy.validateSegment(it) }
        return parts
    }

    private fun checkNoLinks(file: File) {
        require(!Files.isSymbolicLink(file.toPath())) { "Links simbólicos não são permitidos." }
    }

    fun create(files: List<File>, folder: File, name: String, level: Int, rootContents:Boolean=false, trackRoots:Boolean=true): JSONObject {
        PandoraPathPolicy.validateSegment(name)
        require(name.lowercase().endsWith(".zip")) { "Escolha um nome terminado em .zip." }
        require(folder.isDirectory && folder.canWrite()) { "Destino indisponível." }
        require(files.isNotEmpty()) { "Selecione ao menos um arquivo." }
        require(level in 0..9) { "Nível de compactação inválido." }
        val output = File(folder, name)
        require(!output.exists()) { "Já existe um arquivo com esse nome." }
        val temp = File(folder, ".pandora-zip-" + UUID.randomUUID() + ".part")
        if(trackRoots)PandoraOperation.total(files.size)
        if(rootContents){require(files.size==1&&files.single().isDirectory){"Selecione uma pasta."};checkNoLinks(files.single())}
        var count = 0
        var total = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        try {
            ZipOutputStream(BufferedOutputStream(FileOutputStream(temp)), Charsets.UTF_8).use { zip ->
                zip.setLevel(level)
                val names = hashSetOf<String>()
                fun add(file: File, relative: String) {
                    PandoraOperation.check()
                    checkNoLinks(file)
                    require(count++ < MAX_ENTRIES) { "Muitos itens para compactar." }
                    safeEntryParts(relative)
                    require(names.add(relative)) { "Arquivo repetido no ZIP." }
                    if (file.isDirectory) {
                        zip.putNextEntry(ZipEntry(relative.trimEnd('/') + "/"))
                        zip.closeEntry()
                        (file.listFiles() ?: error("Não foi possível ler a pasta " + file.name))
                            .forEach { child -> add(child, relative.trimEnd('/') + "/" + child.name) }
                    } else {
                        require(file.isFile && file.canRead()) {
                            "Arquivo inacessível: " + file.name
                        }
                        val length = file.length()
                        require(length <= MAX_ONE_FILE && total + length <= MAX_BYTES) {
                            "A seleção ultrapassa o limite de segurança."
                        }
                        total += length
                        zip.setLevel(PandoraArchiveCompression.zipLevel(relative,level))
                        zip.putNextEntry(ZipEntry(relative))
                        BufferedInputStream(FileInputStream(file),BUFFER_SIZE).use { input ->
                            PandoraOperation.item(file.name,length)
                            while(true){PandoraOperation.check();val n=input.read(buffer);if(n<0)break;zip.write(buffer,0,n);PandoraOperation.advance(n)}
                        }
                        zip.closeEntry()
                    }
                }
                if(rootContents){
                    val root=files.single()
                    (root.listFiles()?:error("Não foi possível ler a pasta "+root.name)).forEach{add(it,it.name)}
                    if(trackRoots)PandoraOperation.next()
                }else files.forEach { add(it, it.name);if(trackRoots)PandoraOperation.next() }
            }
            PandoraOperation.check()
            require(!output.exists()) { "Já existe um arquivo com esse nome." }
            Files.move(temp.toPath(), output.toPath())
            return JSONObject().put("ok", true).put("completed", files.size)
                .put("bytes", output.length()).put("message", "ZIP criado: " + output.name)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun list(archive: File): JSONObject {
        require(archive.isFile && archive.canRead() &&
            archive.extension.equals("zip", ignoreCase = true)
        ) { "Selecione um arquivo ZIP acessível." }
        val result = JSONArray()
        var count = 0
        ZipFile(archive, PandoraArchiveEncoding.charset(archive)).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                safeEntryParts(entry.name)
                count++
                if (result.length() < 500) result.put(
                    JSONObject().put("name", entry.name)
                        .put("folder", entry.isDirectory)
                        .put("size", entry.size.coerceAtLeast(0))
                )
                require(count <= MAX_ENTRIES) { "ZIP contém itens demais." }
            }
        }
        return JSONObject().put("ok", true).put("count", count).put("entries", result)
            .put("message", "Conteúdo do ZIP.")
    }

    /** Full extraction for the same formats as the internal archive browser.
     * All archives are staged before publishing, including multiple selections. */
    private fun extractFormats(files:List<File>,target:File,separate:Boolean):JSONObject{
        val selections=files.map{file->
            require(file.isFile&&file.canRead()){"Compactado indisponível."}
            if(separate)PandoraArchiveFormats.outputName(file)
            val items=PandoraArchiveBrowser.allItems(file)
            require(items.isNotEmpty()){"Compactado vazio."}
            Triple(file,items.filter{!it.path.contains('/')}.map{it.name},items)
        }
        val totalEntries=selections.sumOf{it.third.size}
        val declared=selections.sumOf{it.third.filterNot{item->item.folder}.sumOf{item->item.size.coerceAtLeast(0)}}
        require(totalEntries<=MAX_ENTRIES&&declared<=MAX_BYTES){"Seleção ultrapassa limites de extração."}
        PandoraStorageErrors.requireSpace(target,declared)
        val staging=Files.createTempDirectory(target.toPath(),".pandora-unpack-").toFile()
        val output=File(staging,"output").apply{check(mkdir())}
        val committed=mutableListOf<File>();var written=0L
        try{
            selections.forEachIndexed{index,(archive,names,_)->
                PandoraOperation.check()
                val local=File(staging,"archive-$index").apply{check(mkdir())}
                val roots=if(PandoraArchiveFormats.special(archive))PandoraArchiveFormats.stage(archive,"",names,local,MAX_BYTES-written)
                    else PandoraArchiveAccess.stageSelection(archive,"",names,local)
                for(root in roots){
                    root.walkTopDown().forEach{entry->
                        PandoraOperation.check()
                        checkNoLinks(entry)
                        if(entry.isFile){written=Math.addExact(written,entry.length());require(written<=MAX_BYTES){"Seleção ultrapassa limite de extração."}}
                    }
                }
                if(separate){
                    val dest=File(output,PandoraArchiveFormats.outputName(archive))
                    require(!dest.exists()){"Nome de pasta duplicado na extração."}
                    Files.move(local.toPath(),dest.toPath())
                }else for(root in roots){
                    val dest=File(output,root.name)
                    require(!dest.exists()){"Nome duplicado na extração: "+root.name}
                    Files.move(root.toPath(),dest.toPath())
                }
            }
            val top=output.listFiles()?:error("Resultado indisponível.")
            require(top.isNotEmpty()){"Compactado vazio."}
            top.forEach{require(!File(target,it.name).exists()&&!Files.isSymbolicLink(File(target,it.name).toPath())){"Já existe "+it.name+" no destino. Nada foi substituído."}}
            try{
                top.forEach{PandoraOperation.check();val dest=File(target,it.name);Files.move(it.toPath(),dest.toPath());committed.add(dest)}
            }catch(e:Exception){committed.asReversed().forEach{it.deleteRecursively()};throw e}
            return JSONObject().put("ok",true).put("completed",files.size).put("entries",totalEntries).put("bytes",written)
                .put("message","Compactados extraídos: "+totalEntries+" item(ns).")
        }finally{staging.deleteRecursively()}
    }

    fun extract(files: List<File>, target: File, separate: Boolean): JSONObject {
        require(target.isDirectory && target.canWrite()) { "Destino indisponível." }
        require(files.isNotEmpty() && files.size <= 100) { "Seleção inválida." }
        if(files.any{PandoraArchiveFormats.special(it)})return extractFormats(files,target,separate)
        var totalEntries = 0
        var declaredBytes=0L
        for (file in files) {
            require(file.isFile && file.canRead() &&
                file.extension.equals("zip", ignoreCase = true)) {
                "Descompactação disponível atualmente para ZIP."
            }
            if (separate) PandoraArchiveFormats.outputName(file)
            ZipFile(file, PandoraArchiveEncoding.charset(file)).use { zip ->
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    safeEntryParts(entry.name)
                    if (entry.size >= 0) {
                        require(entry.size <= MAX_ONE_FILE) { "Entrada grande demais." }
                        if(!entry.isDirectory)declaredBytes=Math.addExact(declaredBytes,entry.size)
                        if (entry.compressedSize > 0 && entry.size > 100_000_000L) {
                            require(entry.size / entry.compressedSize <= 1000) {
                                "Possível ZIP de expansão excessiva."
                            }
                        }
                    }
                    require(++totalEntries <= MAX_ENTRIES) { "ZIP contém itens demais." }
                }
            }
        }
        PandoraStorageErrors.requireSpace(target,declaredBytes)
        PandoraOperation.total(totalEntries)
        val staging = File(target, ".pandora-unpack-" + UUID.randomUUID())
        require(staging.mkdir()) { "Não foi possível preparar o destino." }
        var writtenBytes = 0L
        val buffer = ByteArray(BUFFER_SIZE)
        var extracted = 0
        val committed = mutableListOf<File>()
        try {
            for (archive in files) {
                val prefix = if (separate) PandoraArchiveFormats.outputName(archive) else ""
                ZipFile(archive, PandoraArchiveEncoding.charset(archive)).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        PandoraOperation.check()
                        val entry = entries.nextElement()
                        PandoraOperation.item(entry.name,entry.size.coerceAtLeast(0))
                        val parts = safeEntryParts(entry.name)
                        val relative = if (separate) listOf(prefix) + parts else parts
                        val destination = relative.fold(staging) { dir, part -> File(dir, part) }
                        require(PandoraPathPolicy.isChild(
                            staging.canonicalPath, destination.canonicalPath
                        )) { "Entrada ZIP fora da pasta de destino." }
                        checkNoLinks(destination)
                        if (entry.isDirectory) {
                            require(destination.isDirectory || destination.mkdirs()) {
                                "Não foi possível criar pasta."
                            }
                        } else {
                            require(!destination.exists()) { "Nome duplicado na extração." }
                            require(destination.parentFile.isDirectory ||
                                destination.parentFile.mkdirs()) { "Não foi possível criar pasta." }
                            zip.getInputStream(entry).use { input ->
                                BufferedOutputStream(FileOutputStream(destination)).use { output ->
                                    var size = 0L
                                    val crc = java.util.zip.CRC32()
                                    while (true) {
                                        PandoraOperation.check()
                                        val read = input.read(buffer)
                                        if (read < 0) break
                                        size += read
                                        writtenBytes += read
                                        require(size <= MAX_ONE_FILE &&
                                            writtenBytes <= MAX_BYTES) {
                                            "ZIP ultrapassa os limites de segurança."
                                        }
                                        output.write(buffer, 0, read)
                                        crc.update(buffer, 0, read)
                                        PandoraOperation.advance(read)
                                    }
                                    require(size == entry.size && crc.value == entry.crc) { "Falha na integridade da entrada ZIP." }
                                }
                            }
                        }
                        extracted++;PandoraOperation.next()
                    }
                }
            }
            PandoraOperation.check()
            val top = staging.listFiles() ?: error("Não foi possível ler o resultado.")
            require(top.isNotEmpty()) { "Arquivo ZIP vazio." }
            top.forEach {
                require(!File(target, it.name).exists()) {
                    "Já existe " + it.name + " na pasta de destino. Nada foi substituído."
                }
            }
            try {
                top.forEach {
                    val destination = File(target, it.name)
                    Files.move(it.toPath(), destination.toPath())
                    committed.add(destination)
                }
            } catch (e: Exception) {
                committed.asReversed().forEach { it.deleteRecursively() }
                throw e
            }
            return JSONObject().put("ok", true).put("completed", files.size)
                .put("entries", extracted).put("bytes", writtenBytes)
                .put("message", "ZIP descompactado: " + extracted + " item(ns).")
        } finally {
            if (staging.exists()) staging.deleteRecursively()
        }
    }
}
