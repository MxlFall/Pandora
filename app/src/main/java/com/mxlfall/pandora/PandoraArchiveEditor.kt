package com.mxlfall.pandora

import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Transactional rewrite: validate the entire tree before touching the archive.
 * No extraction of unchanged entries; stream them into a sibling temporary ZIP.
 * Only an atomic replacement may commit the result. */
internal object PandoraArchiveEditor {
    private const val MAX_ENTRIES=25000
    private const val MAX_ONE=2L*1024*1024*1024
    private const val MAX_TOTAL=6L*1024*1024*1024
    private data class Item(val path:String,val folder:Boolean,val entry:ZipEntry?=null,val source:File?=null)

    fun edit(archive:File,folder:String,operation:String,names:List<String>,
             newName:String="",inputs:List<File> = emptyList(), beforeCommit:()->Unit = {}):Int {
        require(archive.isFile&&archive.canRead()&&archive.extension.equals("zip",true)){"ZIP indisponível."}
        val parent=archive.parentFile?:error("Pasta indisponível.")
        require(parent.canWrite()&&!Files.isSymbolicLink(archive.toPath())){"ZIP somente leitura."}
        require(operation in setOf("delete","rename","mkdir","add")){"Operação inválida."}
        if(folder.isNotEmpty())PandoraZipOperations.safeEntryParts(folder)
        require(names.size<=MAX_ENTRIES&&names.distinct().size==names.size){"Seleção inválida."}
        names.forEach{PandoraPathPolicy.validateSegment(it)}
        if(operation=="rename"||operation=="mkdir")PandoraPathPolicy.validateSegment(newName)
        if(operation=="rename")require(names.size==1){"Selecione um item."}
        if(operation=="delete")require(names.isNotEmpty()){"Seleção vazia."}
        if(operation=="add")require(inputs.isNotEmpty()){"Selecione arquivos."}
        val prefix=if(folder.isEmpty())"" else "$folder/"
        val oldLength=archive.length()
        val oldTime=archive.lastModified()
        val temp=File(parent,".pandora-edit-"+UUID.randomUUID()+".part")
        var affected=0
        try {
            ZipFile(archive,Charsets.UTF_8).use{zip->
                require(zip.size()<=MAX_ENTRIES){"ZIP contém itens demais."}
                val original=mutableListOf<Item>()
                val entries=zip.entries()
                while(entries.hasMoreElements()){
                    PandoraOperation.check()
                    val entry=entries.nextElement()
                    val path=PandoraZipOperations.safeEntryParts(entry.name).joinToString("/")
                    original.add(Item(path,entry.isDirectory,entry))
                }
                val tree=validate(original)
                require(folder.isEmpty()||tree[folder]==true){"Pasta interna não encontrada."}
                val selected=names.map{prefix+it}.toSet()
                if(operation=="delete"||operation=="rename")require(selected.all{tree.containsKey(it)}){"Item não encontrado."}
                fun matches(path:String,root:String)=path==root||path.startsWith("$root/")
                val plan=mutableListOf<Item>()
                when(operation){
                    "delete"->{
                        plan.addAll(original.filterNot{item->selected.any{matches(item.path,it)}})
                        affected=names.size
                    }
                    "rename"->{
                        val old=selected.single()
                        val target=prefix+newName
                        if(old==target)return 0
                        require(!tree.containsKey(target)){"Já existe um item com esse nome."}
                        original.forEach{item->plan.add(if(matches(item.path,old))item.copy(path=target+item.path.removePrefix(old))else item)}
                        affected=1
                    }
                    "mkdir"->{
                        val target=prefix+newName
                        require(!tree.containsKey(target)){"Já existe um item com esse nome."}
                        plan.addAll(original);plan.add(Item(target,true));affected=1
                    }
                    "add"->{
                        plan.addAll(original)
                        fun add(file:File,path:String){
                            PandoraOperation.check()
                            require(!Files.isSymbolicLink(file.toPath())&&file.canRead()){"Arquivo inacessível ou link simbólico: "+file.name}
                            require(file.canonicalPath!=archive.canonicalPath&&file.canonicalPath!=temp.canonicalPath){"Não é possível adicionar o ZIP a ele mesmo."}
                            PandoraZipOperations.safeEntryParts(path)
                            require(plan.size<MAX_ENTRIES){"Muitos itens no ZIP."}
                            require(file.isDirectory||file.isFile){"Tipo de arquivo inválido."}
                            plan.add(Item(path,file.isDirectory,source=file))
                            if(file.isDirectory)(file.listFiles()?:error("Pasta inacessível.")).forEach{add(it,path+"/"+it.name)}
                        }
                        inputs.forEach{
                            require(!PandoraPathPolicy.isInside(it.canonicalPath,archive.canonicalPath)){"Não adicione uma pasta que contém o próprio ZIP."}
                            require(!tree.containsKey(prefix+it.name)){"Já existe "+it.name+" no ZIP."}
                            add(it,prefix+it.name)
                        }
                        affected=inputs.size
                    }
                }
                validate(plan)
                var total=0L
                plan.filterNot{it.folder}.forEach{
                    val size=it.entry?.size?:it.source?.length()?:0L
                    require(size in 0..MAX_ONE){"Arquivo interno grande demais."}
                    total=Math.addExact(total,size)
                    require(total<=MAX_TOTAL){"ZIP ultrapassa o limite de segurança."}
                }
                PandoraStorageErrors.requireSpace(parent,archive.length())
                PandoraOperation.total(plan.size)
                ZipOutputStream(temp.outputStream().buffered(),Charsets.UTF_8).use{out->
                    out.setLevel(6)
                    zip.comment?.let{out.setComment(it)}
                    val buffer=ByteArray(65536)
                    for(item in plan){
                        PandoraOperation.check()
                        val old=item.entry
                        val entry=ZipEntry(item.path+if(item.folder)"/" else "")
                        val time=old?.time?:item.source?.lastModified()?:0L
                        if(time>0)entry.time=time
                        old?.comment?.let{entry.comment=it}
                        if(!item.folder&&old?.method==ZipEntry.STORED){
                            entry.method=ZipEntry.STORED;entry.size=old.size;entry.compressedSize=old.size;entry.crc=old.crc
                        }
                        val size=if(item.folder)0L else old?.size?:item.source!!.length()
                        PandoraOperation.item(item.path,size)
                        out.putNextEntry(entry)
                        if(!item.folder){
                            val crc=CRC32()
                            var written=0L
                            val input:InputStream=if(old!=null)zip.getInputStream(old)else item.source!!.inputStream()
                            input.use{
                                while(true){
                                    PandoraOperation.check()
                                    val count=it.read(buffer)
                                    if(count<0)break
                                    written+=count
                                    require(written<=size){"Arquivo mudou ou ZIP inválido."}
                                    out.write(buffer,0,count);crc.update(buffer,0,count);PandoraOperation.advance(count)
                                }
                            }
                            require(written==size&&(old==null||crc.value==old.crc)){"Falha de integridade: "+item.path}
                        }
                        out.closeEntry();PandoraOperation.next()
                    }
                }
            }
            ZipFile(temp,Charsets.UTF_8).use{check->require(check.size()<=MAX_ENTRIES){"ZIP inválido."}}
            PandoraOperation.check()
            beforeCommit()
            require(archive.length()==oldLength&&archive.lastModified()==oldTime){"ZIP original foi alterado durante a operação."}
            Files.move(temp.toPath(),archive.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            PandoraArchiveBrowser.invalidate()
            return affected
        }finally{temp.delete()}
    }

    private fun validate(items:List<Item>):Map<String,Boolean>{
        require(items.size<=MAX_ENTRIES){"Muitos itens no ZIP."}
        val tree=hashMapOf<String,Boolean>()
        val explicit=hashSetOf<String>()
        var chars=0L
        for(item in items){
            val parts=PandoraZipOperations.safeEntryParts(item.path)
            require(explicit.add(item.path)){"Nome duplicado: "+item.path}
            var path=""
            parts.forEachIndexed{i,name->
                path=if(path.isEmpty())name else "$path/$name"
                val folder=i<parts.lastIndex||item.folder
                val previous=tree[path]
                require(previous==null||(previous&&folder)){"Conflito de nomes: "+path}
                if(previous==null){
                    chars+=path.length
                    require(tree.size<MAX_ENTRIES*2&&chars<=8_000_000L){"Índice muito grande."}
                    tree[path]=folder
                }
            }
        }
        return tree
    }
}
