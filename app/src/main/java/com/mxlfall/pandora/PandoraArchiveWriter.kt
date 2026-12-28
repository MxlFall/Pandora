package com.mxlfall.pandora

import java.io.File
import java.io.OutputStream
import java.io.InputStream
import java.nio.file.Files
import java.util.Date
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.GZIPOutputStream
import java.security.MessageDigest
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.CompressionLevel
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZMethodConfiguration
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.tukaani.xz.LZMA2Options

/** Bounded streaming archive creation, with no overwrite and validation before publish. */
internal object PandoraArchiveWriter {
    private const val MAX_ENTRIES=25000
    private const val MAX_FILE=2L*1024*1024*1024
    private const val MAX_TOTAL=6L*1024*1024*1024
    fun extension(format:String):String=when(format){
        "ZIP"->".zip";"7Z"->".7z";"TAR"->".tar";"TAR.GZ"->".tar.gz"
        else->error("Formato de compactação não disponível.")
    }
    private data class Item(val file:File,val path:String,val directory:Boolean,val size:Long,val time:Long)
    private fun plan(inputs:List<File>,rootContents:Boolean):List<Item>{
        require(inputs.isNotEmpty()){"Selecione arquivos."}
        val result=mutableListOf<Item>()
        val paths=hashSetOf<String>()
        var total=0L;var chars=0L
        fun add(file:File,path:String){
            PandoraOperation.check()
            require(!Files.isSymbolicLink(file.toPath())&&file.canRead()&&(file.isDirectory||file.isFile)){"Origem inacessível ou link simbólico: "+file.name}
            PandoraZipOperations.safeEntryParts(path)
            require(path.length<=4096&&paths.add(path)){"Nome duplicado ou caminho longo demais."}
            chars+=path.length
            require(result.size<MAX_ENTRIES&&chars<=8_000_000L){"Muitos itens para compactar."}
            val directory=file.isDirectory
            val size=if(directory)0L else file.length()
            require(size in 0..MAX_FILE){"Arquivo grande demais."}
            total=Math.addExact(total,size);require(total<=MAX_TOTAL){"Seleção ultrapassa limite de compactação."}
            result.add(Item(file,path,directory,size,file.lastModified()))
            if(directory)(file.listFiles()?:error("Pasta inacessível: "+file.name)).forEach{add(it,"$path/"+it.name)}
        }
        if(rootContents){
            val root=inputs.singleOrNull()?:error("Selecione uma pasta.")
            require(root.isDirectory&&!Files.isSymbolicLink(root.toPath())){"Selecione uma pasta acessível."}
            (root.listFiles()?:error("Pasta inacessível.")).forEach{add(it,it.name)}
        }else inputs.forEach{add(it,it.name)}
        return result
    }
    fun create(inputs:List<File>,folder:File,name:String,format:String,level:Int,password:CharArray=charArrayOf(),
               comment:String="",rootContents:Boolean=false,trackRoots:Boolean=true):File{
        val ext=extension(format)
        PandoraPathPolicy.validateSegment(name)
        require(name.endsWith(ext,true)){"Extensão incorreta."}
        require(folder.isDirectory&&folder.canWrite()){"Destino indisponível."}
        require(level in setOf(0,1,6,9)){"Nível inválido."}
        require(password.size<=1024&&(password.isEmpty()||format=="ZIP")){"Senha somente para ZIP."}
        require(comment.toByteArray(Charsets.UTF_8).size<=4096&&(comment.isEmpty()||format=="ZIP")){"Comentário inválido ou formato sem comentários."}
        val target=File(folder,name)
        require(!target.exists()){"Já existe um arquivo com esse nome."}
        require(inputs.none{it.canonicalPath==target.canonicalPath||it.isDirectory&&PandoraPathPolicy.isInside(it.canonicalPath,target.canonicalPath)}){"Não compacte dentro da própria seleção."}
        val entries=plan(inputs,rootContents)
        require(password.isEmpty()||entries.any{!it.directory}){"ZIP protegido precisa de pelo menos um arquivo."}
        if(trackRoots){PandoraOperation.total(entries.size);PandoraOperation.current.get()?.done=0}
        val temp=File(folder,".pandora-create-"+UUID.randomUUID()+ext)
        val hashes=linkedMapOf<String,ByteArray>()
        val buffer=ByteArray(128*1024)
        fun write(item:Item,out:(ByteArray,Int)->Unit){
            require(item.file.isFile&&!Files.isSymbolicLink(item.file.toPath())&&item.file.length()==item.size&&item.file.lastModified()==item.time){"Arquivo de origem mudou: "+item.path}
            val digest=MessageDigest.getInstance("SHA-256")
            var count=0L
            item.file.inputStream().buffered().use{input->
                while(true){
                    PandoraOperation.check()
                    val n=input.read(buffer);if(n<0)break
                    count+=n;require(count<=item.size){"Arquivo de origem cresceu."}
                    out(buffer,n);digest.update(buffer,0,n);PandoraOperation.advance(n)
                }
            }
            require(count==item.size&&item.file.length()==item.size&&item.file.lastModified()==item.time){"Arquivo de origem mudou."}
            hashes[item.path]=digest.digest()
        }
        fun forEntries(block:(Item)->Unit){
            for(item in entries){
                PandoraOperation.check()
                require(!Files.isSymbolicLink(item.file.toPath())&&item.file.isDirectory==item.directory){"Origem mudou."}
                PandoraOperation.item(item.path,item.size)
                block(item)
                if(trackRoots)PandoraOperation.next()
            }
        }
        try{
            when(format){
                "ZIP"->if(password.isEmpty()){
                    ZipOutputStream(temp.outputStream().buffered(128*1024),Charsets.UTF_8).use{out->
                        out.setLevel(level)
                        if(comment.isNotEmpty())out.setComment(comment)
                        forEntries{item->
                            out.setLevel(PandoraArchiveCompression.zipLevel(item.path,level))
                            val entry=ZipEntry(item.path+if(item.directory)"/" else "").apply{time=item.time}
                            out.putNextEntry(entry)
                            if(!item.directory)write(item){bytes,count->out.write(bytes,0,count)}
                            out.closeEntry()
                        }
                    }
                }else{
                    net.lingala.zip4j.io.outputstream.ZipOutputStream(temp.outputStream().buffered(128*1024),password).use{out->
                        forEntries{item->
                            val params=ZipParameters().apply{
                                fileNameInZip=item.path+if(item.directory)"/" else ""
                                entrySize=item.size
                                compressionMethod=if(item.directory||level==0)CompressionMethod.STORE else CompressionMethod.DEFLATE
                                compressionLevel=when(level){1->CompressionLevel.FAST;9->CompressionLevel.MAXIMUM;else->CompressionLevel.NORMAL}
                                isEncryptFiles=!item.directory
                                if(!item.directory){encryptionMethod=EncryptionMethod.AES;aesKeyStrength=AesKeyStrength.KEY_STRENGTH_256}
                                lastModifiedFileTime=item.time
                            }
                            out.putNextEntry(params)
                            if(!item.directory)write(item){bytes,count->out.write(bytes,0,count)}
                            out.closeEntry()
                        }
                    }
                    if(comment.isNotEmpty())net.lingala.zip4j.ZipFile(temp,password).use{it.setComment(comment)}
                }
                "7Z"->SevenZOutputFile(temp).use{out->
                    if(level==0)out.setContentCompression(SevenZMethod.COPY)
                    else{
                        val options=LZMA2Options(when(level){1->1;9->5;else->3}).apply{dictSize=minOf(dictSize,8*1024*1024)}
                        out.setContentMethods(listOf(SevenZMethodConfiguration(SevenZMethod.LZMA2,options)))
                    }
                    forEntries{item->
                        val entry=out.createArchiveEntry(item.file,item.path)
                        out.putArchiveEntry(entry)
                        if(!item.directory)write(item){bytes,count->out.write(bytes,0,count)}
                        out.closeArchiveEntry()
                    }
                }
                "TAR","TAR.GZ"->{
                    temp.outputStream().buffered(128*1024).use{raw->
                        val stream:OutputStream=if(format=="TAR.GZ")object:GZIPOutputStream(raw,65536){init{def.setLevel(level)}}else raw
                        TarArchiveOutputStream(stream).use{out->
                            out.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                            out.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                            out.setAddPaxHeadersForNonAsciiNames(true)
                            forEntries{item->
                                val entry=TarArchiveEntry(item.path+if(item.directory)"/" else "").apply{
                                    size=item.size;modTime=Date(item.time)
                                }
                                out.putArchiveEntry(entry)
                                if(!item.directory)write(item){bytes,count->out.write(bytes,0,count)}
                                out.closeArchiveEntry()
                            }
                        }
                    }
                }
            }
            PandoraOperation.check()
            PandoraOperation.current.get()?.phase="Verificando compactado"
            // Validate resulting archive before rename. ZIP additionally checks
            // each file against the digest calculated from its source stream.
            if(format=="ZIP"){
                val reader=if(password.isEmpty())net.lingala.zip4j.ZipFile(temp)else net.lingala.zip4j.ZipFile(temp,password)
                reader.use{zip->
                    require(zip.fileHeaders.size==entries.size){"Contagem de entradas incorreta."}
                    val remaining=hashes.toMutableMap()
                    for(header in zip.fileHeaders){
                        PandoraOperation.check()
                        if(header.isDirectory)continue
                        require(password.isEmpty()||header.isEncrypted){"Entrada não criptografada."}
                        val expected=remaining.remove(header.fileName)?:error("Entrada inesperada.")
                        val digest=MessageDigest.getInstance("SHA-256")
                        var count=0L
                        zip.getInputStream(header).use{input->
                            while(true){PandoraOperation.check();val n=input.read(buffer);if(n<0)break;count+=n;require(count<=header.uncompressedSize){"Tamanho incorreto."};digest.update(buffer,0,n)}
                        }
                        require(count==header.uncompressedSize&&digest.digest().contentEquals(expected)){"Falha na integridade: "+header.fileName}
                    }
                    require(remaining.isEmpty()){"Entradas ausentes."}
                }
            }else{
                val report=PandoraArchiveFormats.verify(temp)
                require(report.files==hashes.size&&report.bytes==entries.sumOf{it.size}){"Contagem ou tamanho do compactado incorreto."}
            }
            PandoraOperation.check()
            require(!target.exists()){"Já existe um arquivo com esse nome."}
            Files.move(temp.toPath(),target.toPath())
            return target
        }finally{temp.delete()}
    }
}
