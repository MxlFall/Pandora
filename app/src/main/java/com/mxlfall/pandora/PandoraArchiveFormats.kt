package com.mxlfall.pandora

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.util.UUID
import java.nio.ByteBuffer
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import java.util.zip.GZIPInputStream
import net.lingala.zip4j.ZipFile as ProtectedZip
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.json.JSONArray
import org.json.JSONObject

/** Read-only backends. Never create links or execute archive contents.
 * TAR/GZ is sequential; ZIP and RAR can use their directory headers. */
internal object PandoraArchiveFormats {
    private const val MAX_ENTRIES=25000
    private const val MAX_ONE=2L*1024*1024*1024
    private const val MAX_TOTAL=6L*1024*1024*1024
    private const val MAX_VIEW=512L*1024*1024
    private const val MAX_CACHE=1024L*1024*1024
    private data class Entry(val path:String,val folder:Boolean,val size:Long,val encrypted:Boolean=false)
    private data class Index(val entries:List<Entry>,val folders:Map<String,List<Entry>>,val nodes:Int,val chars:Long)
    private data class Password(val chars:CharArray,val token:String)
    private val passwords=linkedMapOf<String,Password>()
    private val types=linkedMapOf<String,Boolean>()
    private val cached=LinkedHashMap<String,Index>(4,.75f,true)
    private val session=UUID.randomUUID().toString()
    private var cleanedOldProtectedCache=false
    private fun key(file:File)=file.canonicalPath+":"+PandoraArchiveEncoding.revision(file)
    @Synchronized fun encrypted(file:File):Boolean{
        if(!file.extension.equals("zip",true))return false
        val key=key(file)
        return types[key]?:ProtectedZip(file).use{zip->
            zip.setCharset(PandoraArchiveEncoding.charset(file))
            zip.isEncrypted.also{types[key]=it;while(types.size>32)types.remove(types.keys.first())}
        }
    }
    fun special(file:File)=!file.extension.equals("zip",true)||encrypted(file)
    fun revision(file:File)=PandoraArchiveEncoding.revision(file)+if(encrypted(file))":"+unlocked(file) else ""
    private val extensions=setOf("cb7","cbt","cbr","cbz","zip","rar","tar","gz","tgz","7z","bz2","tbz2","xz","txz","lzma","tlz","jar","war","apk","xapk","apks","rpa","iso","cso","pbp")
    fun supportsName(name:String):Boolean=name.substringAfterLast('.',"").lowercase(java.util.Locale.ROOT) in extensions
    fun outputName(file:File):String{
        val lower=file.name.lowercase(java.util.Locale.ROOT)
        val compound=listOf(".tar.gz",".tar.bz2",".tar.xz",".tar.lzma").firstOrNull{lower.endsWith(it)}
        return PandoraPathPolicy.validateSegment(if(compound!=null)file.name.dropLast(compound.length)else file.nameWithoutExtension)
    }
    private fun supported(file:File){
        require(file.isFile&&file.canRead()&&supportsName(file.name)){"Formato não suportado pelo leitor interno ou arquivo inacessível."}
    }
    @Synchronized private fun password(file:File)=passwords[key(file)]?.chars?.copyOf()
    @Synchronized fun unlocked(file:File)=passwords.containsKey(key(file))
    @Synchronized fun clear(cache:File){
        passwords.values.forEach{it.chars.fill('\u0000')};passwords.clear()
        File(cache,"archive-view/protected-"+session).deleteRecursively()
    }
    @Synchronized fun unlock(file:File,value:CharArray){
        try{
            require(encrypted(file)&&value.isNotEmpty()&&value.size<=1024){"Informe a senha do ZIP."}
            // Authenticate by reading the smallest encrypted file completely.
            ProtectedZip(file,value).use{zip->
                zip.setCharset(PandoraArchiveEncoding.charset(file))
                val header=zip.fileHeaders.filter{it.isEncrypted&&!it.isDirectory}.minByOrNull{it.uncompressedSize}
                    ?:error("Nenhum arquivo criptografado encontrado.")
                require(header.uncompressedSize in 0..MAX_ONE){"Arquivo grande demais para validar a senha."}
                try{zip.getInputStream(header).use{copyStream(it,discard,header.uncompressedSize,MAX_ONE,false)}}
                catch(e:Exception){throw IllegalArgumentException("Senha incorreta ou ZIP criptografado corrompido.",e)}
            }
            require(passwords.size<16||passwords.containsKey(key(file))){"Limite de ZIPs protegidos por sessão."}
            passwords.remove(key(file))?.chars?.fill('\u0000')
            passwords[key(file)]=Password(value.copyOf(),UUID.randomUUID().toString())
        }finally{value.fill('\u0000')}
    }
    private val discard=object:OutputStream(){override fun write(b:Int){};override fun write(b:ByteArray,off:Int,len:Int){}}
    private fun check(){if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.");PandoraOperation.check()}
    private fun normalized(raw:String,rar:Boolean=false):String?{
        var name=if(rar)raw.replace('\\','/')else raw
        while(name.startsWith("./"))name=name.removePrefix("./")
        if(name.isEmpty()||name==".")return null
        require(name.length<=4096){"Caminho interno longo demais."}
        return PandoraZipOperations.safeEntryParts(name).joinToString("/")
    }
    private fun copyStream(input:InputStream,out:OutputStream,expected:Long,limit:Long,progress:Boolean,buffer:ByteArray=ByteArray(128*1024)):Long{
        var total=0L
        while(true){
            check();val count=input.read(buffer);if(count<0)break
            total+=count;require(total<=limit&&(expected<0||total<=expected)){"Tamanho interno excedido."}
            out.write(buffer,0,count);if(progress)PandoraOperation.advance(count)
        }
        require(expected<0||total==expected){"Tamanho interno incorreto."}
        return total
    }
    private fun bounded(out:OutputStream,expected:Long,limit:Long,progress:Boolean,write:(OutputStream)->Unit):Long{
        var count=0L
        val sink=object:OutputStream(){
            override fun write(value:Int){check();require(++count<=limit&&(expected<0||count<=expected)){"Tamanho interno excedido."};out.write(value);if(progress)PandoraOperation.advance(1)}
            override fun write(bytes:ByteArray,offset:Int,length:Int){
                check();count+=length;require(count<=limit&&(expected<0||count<=expected)){"Tamanho interno excedido."}
                out.write(bytes,offset,length);if(progress)PandoraOperation.advance(length)
            }
        }
        write(sink);require(expected<0||count==expected){"Tamanho interno incorreto."};return count
    }
    internal fun isRar5(file:File):Boolean{
        val signature=byteArrayOf(0x52,0x61,0x72,0x21,0x1a,0x07,0x01,0x00)
        return file.inputStream().use{input->signature.all{input.read()==(it.toInt() and 255)}}
    }
    /** Junrar handles RAR4; the Android libarchive reader handles RAR5.
     * Native code only reads entries; all paths and writes remain under the existing bounds. */
    private fun visitNative(file:File,iso:Boolean,stop:()->Boolean,emit:(Entry,(OutputStream)->Unit)->Unit){
        try{
            val reader=Archive.readNew()
            try{
                Archive.setCharset(reader,"UTF-8".toByteArray())
                Archive.readSupportFilterNone(reader)
                if(iso)Archive.readSupportFormatIso9660(reader)else Archive.readSupportFormatRar5(reader)
                Archive.readOpenFileName(reader,file.absolutePath.toByteArray(),65536L)
                val bytes=ByteArray(128*1024)
                val buffer=ByteBuffer.wrap(bytes)
                while(!stop()){
                    check()
                    val header=Archive.readNextHeader(reader)
                    if(header==0L)break
                    require((Archive.format(reader) and Archive.FORMAT_BASE_MASK)==(if(iso)Archive.FORMAT_ISO9660 else Archive.FORMAT_RAR_V5)){"Formato inválido."}
                    require(!ArchiveEntry.hardlinkIsSet(header)&&ArchiveEntry.symlink(header)==null){"Contêiner contém link interno não permitido."}
                    val type=ArchiveEntry.filetype(header)
                    require(type==ArchiveEntry.AE_IFREG||type==ArchiveEntry.AE_IFDIR){"Contêiner contém entrada especial não suportada."}
                    require(!ArchiveEntry.isEncrypted(header)){"RAR com senha não suportado."}
                    val raw=ArchiveEntry.pathnameUtf8(header)?:ArchiveEntry.pathname(header)?.let{Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(it)).toString()}?:error("Nome interno inválido.")
                    val path=normalized(raw,!iso)?:continue
                    val size=if(ArchiveEntry.sizeIsSet(header))ArchiveEntry.size(header)else -1L
                    require(size>=0){"Tamanho de entrada desconhecido."}
                    emit(Entry(path,type==ArchiveEntry.AE_IFDIR,size)){out->
                        var written=0L
                        while(true){
                            check();buffer.clear();Archive.readData(reader,buffer)
                            val n=buffer.position();if(n==0)break
                            written+=n;require(written<=size&&written<=MAX_ONE){"Tamanho interno excedido."}
                            out.write(bytes,0,n)
                        }
                        require(written==size){"Entrada incompleta."}
                    }
                }
                Archive.readClose(reader)
            }finally{runCatching{Archive.free(reader)}}
        }catch(e:LinkageError){throw java.io.IOException("Leitor nativo de arquivo indisponível neste dispositivo.",e)}
        catch(e:ArchiveException){throw java.io.IOException("Não foi possível ler o contêiner: arquivo corrompido, criptografado ou método não suportado. "+e.message.orEmpty().take(160),e)}
    }
    private val containerCache=LinkedHashMap<String,List<PandoraContainers.Entry>>(2,.75f,true)
    private fun containerEntries(file:File):List<PandoraContainers.Entry>{
        val stamp=key(file)
        synchronized(containerCache){containerCache[stamp]?.let{return it}}
        val value=PandoraContainers.read(file)
        require(stamp==key(file)){"O contêiner mudou durante a leitura."}
        synchronized(containerCache){containerCache[stamp]=value;while(containerCache.size>2)containerCache.remove(containerCache.keys.first())}
        return value
    }
    /** Visitor invokes the writer only for entries whose data is requested.
     * Writer is valid only during the current callback. */
    private fun visit(file:File,sequential:Boolean=false,stop:()->Boolean={false},visitor:(Entry,(OutputStream)->Unit)->Unit){
        supported(file);var count=0;var declared=0L
        val transferBuffer by lazy { ByteArray(128*1024) }
        fun emit(entry:Entry,writer:(OutputStream)->Unit){
            check();require(++count<=MAX_ENTRIES){"Compactado contém itens demais."}
            require(entry.size in -1L..MAX_ONE){"Entrada grande demais."}
            declared=Math.addExact(declared,entry.size.coerceAtLeast(0))
            require(declared<=MAX_TOTAL){"Compactado ultrapassa limite de expansão."}
            visitor(entry,writer)
        }
        val lower=when(file.extension.lowercase()){ "cbr" -> "comic.rar"; "cb7" -> "comic.7z"; "cbt" -> "comic.tar"; "cbz" -> "comic.zip"; else -> file.name.lowercase() }
        when{
            file.extension.equals("iso",true)&&PandoraContainers.hasRockRidge(file)->visitNative(file,true,stop,::emit)
            file.extension.equals("cso",true)&&PandoraContainers.hasRockRidge(file)->error("CSO com extensões Rock Ridge não suportado; use uma ISO 9660/Joliet.")
            PandoraContainers.supports(file)->{
                val stamp=key(file)
                for(item in containerEntries(file)){
                    if(stop())break
                    emit(Entry(item.name,item.folder,item.size)){out->
                        require(stamp==key(file)){"O contêiner mudou durante a leitura."}
                        PandoraContainers.copy(file,item,out,item.size)
                        require(stamp==key(file)){"O contêiner mudou durante a leitura."}
                    }
                }
            }
            file.extension.lowercase() in setOf("apk","xapk","apks","jar","war")->{
                // Application/Java packages are read-only ZIP containers. CRC is
                // checked without installing or interpreting executable data.
                java.util.zip.ZipFile(file).use{zip->
                    require(zip.size()<=MAX_ENTRIES){"Pacote contém itens demais."}
                    for(h in zip.entries().asSequence()){
                        if(stop())break
                        check()
                        val raw=if(h.isDirectory)h.name.removeSuffix("/")else h.name
                        require(PandoraXapkPreview.safeName(raw)){"Caminho interno inválido no pacote."}
                        val path=PandoraZipOperations.safeEntryParts(raw).joinToString("/")
                        require(h.size in 0..MAX_ONE&&h.crc>=0&&h.compressedSize>=0){"Entrada de pacote inválida."}
                        if(h.size>100_000_000L&&h.compressedSize>0)
                            require(h.size/h.compressedSize<=1000){"Possível expansão excessiva do pacote."}
                        emit(Entry(path,h.isDirectory,h.size)){out->
                            val crc=java.util.zip.CRC32()
                            java.util.zip.CheckedInputStream(zip.getInputStream(h),crc).use{
                                copyStream(it,out,h.size,MAX_ONE,false,transferBuffer)
                            }
                            require(crc.value==h.crc){"Falha na integridade da entrada do pacote."}
                        }
                    }
                }
            }
            lower.endsWith(".zip")->{
                val secret=password(file)
                try{
                    val reader=if(secret==null)ProtectedZip(file)else ProtectedZip(file,secret)
                    reader.use{zip->
                        zip.setCharset(PandoraArchiveEncoding.charset(file))
                        for(h in zip.fileHeaders){
                            if(stop())break
                            val path=normalized(h.fileName)?:continue
                            emit(Entry(path,h.isDirectory,h.uncompressedSize,h.isEncrypted)){out->
                                require(!h.isEncrypted||secret!=null){"Informe a senha do ZIP em Opções."}
                                zip.getInputStream(h).use{copyStream(it,out,h.uncompressedSize,MAX_ONE,false,transferBuffer)}
                            }
                        }
                    }
                }finally{secret?.fill('\u0000')}
            }
            lower.endsWith(".7z")->{
                val options=org.apache.commons.compress.archivers.sevenz.SevenZFileOptions.builder()
                    .withMaxMemoryLimitInKb(64*1024).build()
                org.apache.commons.compress.archivers.sevenz.SevenZFile(file,options).use{seven->
                    if(sequential){
                        val input=object:InputStream(){
                            override fun read():Int=seven.read()
                            override fun read(b:ByteArray,off:Int,len:Int):Int=seven.read(b,off,len)
                        }
                        while(!stop()){
                            check()
                            val h=seven.nextEntry?:break
                            require(!h.isAntiItem){"7Z contém entrada especial não suportada."}
                            val path=normalized(h.name)?:continue
                            emit(Entry(path,h.isDirectory,h.size)){out->copyStream(input,out,h.size,MAX_ONE,false,transferBuffer)}
                        }
                    }else for(h in seven.entries){
                        if(stop())break
                        require(!h.isAntiItem){"7Z contém entrada especial não suportada."}
                        val path=normalized(h.name)?:continue
                        emit(Entry(path,h.isDirectory,h.size)){out->
                            seven.getInputStream(h).use{copyStream(it,out,h.size,MAX_ONE,false,transferBuffer)}
                        }
                    }
                }
            }
            lower.endsWith(".rar")&&isRar5(file)->visitNative(file,false,stop,::emit)
            lower.endsWith(".rar")->{
                val options=com.github.junrar.ArchiveOptions.builder().maxDictionarySize(16L*1024*1024).build()
                com.github.junrar.Archive(file,options).use{rar->
                    require(!rar.isEncrypted){"RAR com senha não suportado."}
                    for(h in rar.fileHeaders){
                        if(stop())break
                        require(!h.isEncrypted&&!h.isSplitBefore&&!h.isSplitAfter){"RAR criptografado ou dividido em volumes não suportado."}
                        val path=normalized(h.fileName,true)?:continue
                        emit(Entry(path,h.isDirectory,h.fullUnpackSize)){out->rar.extractFile(h,out)}
                    }
                }
            }
            lower.endsWith(".tar")||lower.endsWith(".tar.gz")||lower.endsWith(".tgz")||lower.endsWith(".tar.bz2")||lower.endsWith(".tbz2")||lower.endsWith(".tar.xz")||lower.endsWith(".txz")||lower.endsWith(".tar.lzma")||lower.endsWith(".tlz")->{
                file.inputStream().buffered().use{raw->
                    val decoded=when{
                        lower.endsWith(".tar")->raw
                        lower.endsWith(".bz2")||lower.endsWith(".tbz2")->org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(raw,true)
                        lower.endsWith(".xz")||lower.endsWith(".txz")->org.tukaani.xz.XZInputStream(raw,65536)
                        lower.endsWith(".lzma")||lower.endsWith(".tlz")->org.tukaani.xz.LZMAInputStream(raw,65536)
                        else->GZIPInputStream(raw,65536)
                    }
                    val limited=object:FilterInputStream(decoded){
                        var used=0L
                        fun account(n:Long){check();if(n>0){used+=n;require(used<=MAX_TOTAL+128L*1024*1024){"TAR ultrapassa limite de expansão."}}}
                        override fun read():Int=super.read().also{if(it>=0)account(1)}
                        override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{account(it.toLong())}
                        override fun skip(n:Long):Long=super.skip(n).also{account(it)}
                    }
                    TarArchiveInputStream(limited).use{tar->
                        while(!stop()){
                            check();val h=tar.nextTarEntry?:break
                            require((h.isDirectory||h.isFile)&&!h.isSymbolicLink&&!h.isLink&&!h.isSparse){"TAR contém link ou entrada especial não suportada."}
                            val path=normalized(h.name)?:continue
                            emit(Entry(path,h.isDirectory,h.size)){out->copyStream(tar,out,h.size,MAX_ONE,false,transferBuffer)}
                        }
                    }
                }
            }
            lower.endsWith(".gz")->{
                val path=normalized(file.name.dropLast(3))?:error("Nome GZ inválido.")
                emit(Entry(path,false,-1)){out->GZIPInputStream(file.inputStream().buffered(),65536).use{copyStream(it,out,-1,MAX_ONE,false,transferBuffer)}}
            }
            lower.endsWith(".bz2")||lower.endsWith(".xz")||lower.endsWith(".lzma")->{
                val path=normalized(file.name.substringBeforeLast('.'))?:error("Nome inválido.")
                emit(Entry(path,false,-1)){out->
                    file.inputStream().buffered().use{raw->
                        val input=when{
                            lower.endsWith(".bz2")->org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream(raw,true)
                            lower.endsWith(".lzma")->org.tukaani.xz.LZMAInputStream(raw,65536)
                            else->org.tukaani.xz.XZInputStream(raw,65536)
                        }
                        input.use{copyStream(it,out,-1,MAX_ONE,false,transferBuffer)}
                    }
                }
            }
            else->error("Formato não suportado.")
        }
    }
    private fun index(file:File):Index{
        val key=key(file);synchronized(cached){cached[key]?.let{return it}}
        val entries=mutableListOf<Entry>()
        val explicit=hashSetOf<String>()
        val folders=linkedMapOf<String,MutableMap<String,Entry>>("" to linkedMapOf())
        var nodes=0;var chars=0L
        visit(file){entry,_->
            require(explicit.add(entry.path)){"Nome repetido no compactado."}
            entries.add(entry)
            var parent=""
            val parts=entry.path.split('/')
            parts.forEachIndexed{i,name->
                val path=if(parent.isEmpty())name else "$parent/$name"
                val dir=i<parts.lastIndex||entry.folder
                val map=folders.getOrPut(parent){linkedMapOf()}
                val item=if(i<parts.lastIndex)Entry(path,true,0)else entry
                val old=map[name]
                require(old==null||(old.folder&&dir)){"Conflito de nomes no compactado."}
                if(old==null){chars+=path.length;require(++nodes<=MAX_ENTRIES*2&&chars<=8_000_000){"Índice muito grande."};map[name]=item}
                if(dir)folders.getOrPut(path){linkedMapOf()}
                parent=path
            }
        }
        return Index(entries,folders.mapValues{(_,v)->v.values.sortedWith(compareBy<Entry>{!it.folder}.thenComparator { a,b -> PandoraDocumentFormats.comparePages(a.path,b.path) })},nodes,chars).also{value->
            synchronized(cached){
                cached[key]=value
                while(cached.size>3||cached.values.sumOf{it.nodes}>50000||cached.values.sumOf{it.chars}>8_000_000L)cached.remove(cached.keys.first())
            }
        }
    }
    fun hasFile(file:File,path:String):Boolean=index(file).entries.any{it.path==path&&!it.folder}
    fun allItems(file:File):List<PandoraArchiveBrowser.Item> = index(file).folders.values.flatten().map{PandoraArchiveBrowser.Item(it.path.substringAfterLast('/'),it.path,it.folder,it.size,0)}
    fun directory(file:File,folder:String,offset:Int):JSONObject{
        require(offset in 0..MAX_ENTRIES*2){"Página inválida."}
        val indexed=index(file).folders
        val list=indexed[folder]?:error("Pasta não encontrada.")
        val rows=JSONArray()
        list.subList(offset.coerceAtMost(list.size),minOf(offset+500,list.size)).forEach{item->
            val row=JSONArray().put(item.path.substringAfterLast('/')).put(item.folder).put(item.size).put(0)
            if(item.folder){val children=indexed[item.path].orEmpty();val dirs=children.count{it.folder};row.put(dirs).put(children.size-dirs)}
            rows.put(row)
        }
        val protected=encrypted(file)
        val locked=protected&&!unlocked(file)
        return JSONObject().put("ok",true).put("items",rows).put("count",list.size).put("offset",offset)
            .put("encoding",PandoraArchiveEncoding.name(file)).put("revision",revision(file))
            .put("readOnly",true).put("encrypted",protected).put("locked",locked)
    }
    fun read(file:File,path:String,out:OutputStream,limit:Long):Long{
        val entry=index(file).entries.firstOrNull{it.path==path&&!it.folder}?:error("Arquivo interno não encontrado.")
        require(entry.size<=limit){"Arquivo grande demais para abrir."}
        var total=-1L
        visit(file,stop={total>=0}){item,writer->if(item.path==entry.path)total=bounded(out,item.size,limit,false,writer)}
        require(total>=0){"Arquivo interno não encontrado."};return total
    }
    fun bytes(file:File,path:String,limit:Int):ByteArray{
        val out=ByteArrayOutputStream();read(file,path,out,limit.toLong());return out.toByteArray()
    }
    /** One traversal for a batch, only one decompressed image retained at a time. */
    fun thumbnailBatch(file:File,paths:List<String>,limit:Int,consume:(String,ByteArray)->Unit){
        val wanted=paths.toHashSet()
        val remaining=index(file).entries.filter{!it.folder&&it.path in wanted&&it.size in 1..limit.toLong()}.map{it.path}.toHashSet()
        if(remaining.isEmpty())return
        try{
            visit(file,sequential=true,stop={remaining.isEmpty()}){item,writer->
                if(remaining.remove(item.path)){
                    val out=ByteArrayOutputStream()
                    bounded(out,item.size,limit.toLong(),false,writer)
                    consume(item.path,out.toByteArray())
                }
            }
        }catch(_:Exception){}catch(_:OutOfMemoryError){}
    }
    @Synchronized fun materialize(cache:File,file:File,path:String):File{
        val entry=index(file).entries.firstOrNull{it.path==path&&!it.folder}?:error("Arquivo interno não encontrado.")
        val protected=encrypted(file)
        val secret=if(protected)passwords[key(file)]?:error("Informe a senha do ZIP em Opções.")else null
        val root=File(cache,"archive-view")
        require(root.isDirectory||root.mkdirs()){"Cache indisponível."}
        if(!cleanedOldProtectedCache){
            root.listFiles()?.filter{it.name.startsWith("protected-")&&it.name!="protected-"+session}?.forEach{it.deleteRecursively()}
            cleanedOldProtectedCache=true
        }
        val base=if(protected)File(root,"protected-"+session)else root
        val name=UUID.nameUUIDFromBytes((key(file)+":"+path+":"+(secret?.token?:"")).toByteArray()).toString()
        val folder=File(base,name);val target=File(folder,path.substringAfterLast('/'))
        if(target.isFile&&(entry.size<0||target.length()==entry.size)){PandoraArchiveCache.retain(folder);target.setLastModified(System.currentTimeMillis());return target}
        val available=PandoraArchiveCache.room(root,folder,entry.size.coerceAtLeast(0),MAX_VIEW)
        require(folder.isDirectory||folder.mkdirs()){"Cache indisponível."}
        if(entry.size>=0)PandoraStorageErrors.requireSpace(folder,entry.size)
        val tmp=File(folder,".part-"+UUID.randomUUID())
        try{
            tmp.outputStream().buffered().use{read(file,path,it,available)}
            java.nio.file.Files.move(tmp.toPath(),target.toPath())
            return target
        }finally{tmp.delete()}
    }
    fun stage(file:File,folder:String,names:List<String>,stage:File,limit:Long=MAX_TOTAL):List<File>{
        require(limit in 0..MAX_TOTAL){"Limite de expansão inválido."}
        require(names.isNotEmpty()&&names.size<=MAX_ENTRIES&&names.distinct().size==names.size){"Seleção inválida."}
        names.forEach{PandoraPathPolicy.validateSegment(it)}
        val wanted=names.toSet()
        val prefix=if(folder.isEmpty())"" else "$folder/"
        val idx=index(file)
        require(idx.folders[folder]?.map{it.path.substringAfterLast('/')}?.containsAll(wanted)==true){"Seleção não encontrada."}
        fun chosen(e:Entry)=e.path.startsWith(prefix)&&e.path.removePrefix(prefix).substringBefore('/') in wanted
        val entries=idx.entries.filter{chosen(it)}
        val declared=entries.sumOf{it.size.coerceAtLeast(0)}
        require(declared<=limit){"Seleção ultrapassa limite de extração."}
        PandoraStorageErrors.requireSpace(stage,declared)
        var total=0L
        PandoraOperation.total(entries.size)
        visit(file,sequential=true){entry,writer->
            if(chosen(entry)){
                val target=File(stage,entry.path.removePrefix(prefix))
                require(PandoraPathPolicy.isChild(stage.canonicalPath,target.canonicalPath)){"Destino inválido."}
                PandoraOperation.item(entry.path,entry.size.coerceAtLeast(0))
                if(entry.folder){require(target.isDirectory||target.mkdirs()){"Não foi possível criar pasta."}}
                else{
                    require(!target.exists()&&(target.parentFile!!.isDirectory||target.parentFile!!.mkdirs())){"Destino duplicado ou inválido."}
                    target.outputStream().buffered().use{total+=bounded(it,entry.size,minOf(MAX_ONE,limit-total),true,writer)}
                }
                PandoraOperation.next()
            }
        }
        return names.map{File(stage,it)}
    }
    fun verify(file:File):PandoraArchiveEditor.Verification{
        val idx=index(file);var total=0L;var files=0
        PandoraOperation.total(idx.entries.size)
        visit(file,sequential=true){entry,writer->
            PandoraOperation.item(entry.path,entry.size.coerceAtLeast(0))
            if(!entry.folder){total+=bounded(discard,entry.size,minOf(MAX_ONE,MAX_TOTAL-total),true,writer);files++}
            PandoraOperation.next()
        }
        return PandoraArchiveEditor.Verification(idx.entries.size,files,total)
    }
}
