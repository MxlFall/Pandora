package com.mxlfall.pandora

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Write adapter for a persisted tree on the removable external-storage provider.
 * Existing File readers remain unchanged. Grants are checked on every operation. */
internal class PandoraSafStorage(private val context:Context,private val removableRoots:()->List<File>){
    private val resolver get()=context.contentResolver
    private data class Grant(val tree:Uri,val scope:File)
    private data class Node(val tree:Uri,val id:String,val name:String,val mime:String){
        val directory get()=mime==Document.MIME_TYPE_DIR
        val uri get()=DocumentsContract.buildDocumentUriUsingTree(tree,id)
    }
    fun rootFor(file:File):File?=removableRoots().firstOrNull{PandoraSafPaths.covers(it,file)}
    private fun grant(folder:File):Grant?{
        val root=rootFor(folder)?:return null
        return resolver.persistedUriPermissions.asSequence()
            .filter{it.isReadPermission&&it.isWritePermission&&it.uri.authority==PandoraSafPaths.AUTHORITY}
            .mapNotNull{permission->runCatching{
                val scope=PandoraSafPaths.scope(root,DocumentsContract.getTreeDocumentId(permission.uri))?:return@runCatching null
                if(PandoraSafPaths.covers(scope,folder))Grant(permission.uri,scope)else null
            }.getOrNull()}
            .maxByOrNull{it.scope.path.length}
    }
    fun authorized(folder:File)=grant(folder)!=null
    /** On Android 10, portable SD writes consistently use SAF. On newer Android
     * versions retain direct writes when available, otherwise require the tree. */
    fun useSaf(folder:File):Boolean {
        if(rootFor(folder)==null)return false
        if(grant(folder)!=null)return true
        if(Build.VERSION.SDK_INT==29||!folder.canWrite())throw PandoraSafRequired(folder)
        return false
    }
    private fun readChildren(parent:Node):List<Node>{
        require(parent.directory){"Destino não é uma pasta."}
        val uri=DocumentsContract.buildChildDocumentsUriUsingTree(parent.tree,parent.id)
        val projection=arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE)
        return resolver.query(uri,projection,null,null,null)?.use{cursor->
            val result=mutableListOf<Node>()
            while(cursor.moveToNext()){
                require(result.size<100000){"Pasta com itens demais."}
                result.add(Node(parent.tree,cursor.getString(0),cursor.getString(1),cursor.getString(2)))
            }
            result
        }?:error("Não foi possível consultar a pasta autorizada.")
    }
    private fun child(parent:Node,name:String):Node?{
        val matches=readChildren(parent).filter{it.name==name}
        require(matches.size<=1){"Há nomes duplicados na pasta autorizada."}
        return matches.firstOrNull()
    }
    private fun directory(folder:File):Node{
        val access=grant(folder)?:throw PandoraSafRequired(folder)
        var node=Node(access.tree,DocumentsContract.getTreeDocumentId(access.tree),access.scope.name,Document.MIME_TYPE_DIR)
        val relative=folder.canonicalFile.relativeTo(access.scope).path
        if(relative.isNotEmpty())for(part in relative.split(File.separator)){
            node=child(node,part)?:error("Pasta autorizada não encontrada: "+part)
            require(node.directory){"Destino não é uma pasta."}
        }
        return node
    }
    private fun readNode(tree:Uri,uri:Uri):Node{
        val cols=arrayOf(Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE)
        return resolver.query(uri,cols,null,null,null)?.use{c->
            require(c.moveToFirst()){"Documento não localizado."}
            Node(tree,c.getString(0),c.getString(1),c.getString(2))
        }?:error("Documento não localizado.")
    }
    private fun remove(node:Node):Boolean=DocumentsContract.deleteDocument(resolver,node.uri)
    private fun newNode(parent:Node,name:String,folder:Boolean):Node{
        PandoraPathPolicy.validateSegment(name)
        require(child(parent,name)==null){"Já existe um item com esse nome."}
        val uri=DocumentsContract.createDocument(resolver,parent.uri,if(folder)Document.MIME_TYPE_DIR else "application/octet-stream",name)
            ?:error("Android não criou o item.")
        try{
            val node=readNode(parent.tree,uri)
            require(node.name==name&&node.directory==folder){"O provedor alterou o nome ou tipo do item."}
            return node
        }catch(e:Exception){runCatching{DocumentsContract.deleteDocument(resolver,uri)};throw e}
    }
    private fun renameNode(parent:Node,node:Node,name:String):Node{
        PandoraPathPolicy.validateSegment(name)
        require(child(parent,name)==null){"O nome já existe: "+name}
        val uri=DocumentsContract.renameDocument(resolver,node.uri,name)?:error("Android não renomeou o item.")
        return readNode(parent.tree,uri)
    }
    fun create(folder:File,name:String,kind:String,content:String){
        require(kind in setOf("folder","file","text")){"Tipo de criação inválido."}
        require(content.length<=1024*1024){"Texto muito grande."}
        val parent=directory(folder)
        val node=newNode(parent,name,kind=="folder")
        try{
            if(kind=="text"){
                resolver.openOutputStream(node.uri,"w")?.use{it.write(content.toByteArray(Charsets.UTF_8))}
                    ?:error("Não foi possível gravar o texto.")
            }
        }catch(e:Exception){runCatching{remove(node)};throw e}
    }
    fun rename(folder:File,plan:List<RenamePlan>):String{
        val parent=directory(folder)
        val originals=plan.map{it.source.name}.toSet()
        val targets=plan.map{it.target.name}.toSet()
        require(originals.size==plan.size&&targets.size==plan.size){"Nomes repetidos."}
        val existing=readChildren(parent).associateBy{it.name}
        require(originals.all{it in existing}){"Origem não encontrada."}
        require(targets.none{it in existing&&it !in originals}){"Já existe um item com o nome de destino."}
        data class Stage(val old:String,val target:String,var node:Node)
        val staged=mutableListOf<Stage>()
        try{
            for(item in plan.filter{it.source.name!=it.target.name}){
                val old=item.source.name
                val temp="Pandora_rename_"+UUID.randomUUID()
                val node=renameNode(parent,existing.getValue(old),temp)
                staged.add(Stage(old,item.target.name,node))
                require(node.name==temp){"O provedor alterou o nome temporário."}
            }
            for(stage in staged){
                stage.node=renameNode(parent,stage.node,stage.target)
                require(stage.node.name==stage.target){"O provedor alterou o nome de destino."}
            }
        }catch(e:Exception){
            // First move back to unique temporary names, then restore originals.
            // Never delete a user's file when rollback fails.
            for(stage in staged)runCatching{
                stage.node=renameNode(parent,stage.node,"Pandora_rollback_"+UUID.randomUUID())
            }
            for(stage in staged)runCatching{stage.node=renameNode(parent,stage.node,stage.old)}
            throw IllegalStateException("Renomeação interrompida. Confira os nomes na pasta. "+(e.message?:""),e)
        }
        return plan.size.toString()+" item(ns) renomeado(s)."
    }
    fun delete(file:File):Boolean{
        val parent=directory(file.parentFile?:error("Não é possível apagar a raiz."))
        val node=child(parent,file.name)?:error("Item não localizado.")
        return remove(node)
    }
    private fun copyFile(source:File,node:Node){
        val length=source.length();val modified=source.lastModified()
        PandoraOperation.item(source.name,length)
        val sourceHash=MessageDigest.getInstance("SHA-256")
        var copied=0L
        val buffer=ByteArray(65536)
        source.inputStream().buffered().use{input->
            val output=resolver.openOutputStream(node.uri,"w")?:error("Não foi possível gravar no cartão SD.")
            output.buffered().use{out->
                while(true){
                    PandoraOperation.check()
                    val n=input.read(buffer);if(n<0)break
                    out.write(buffer,0,n);sourceHash.update(buffer,0,n);copied+=n;PandoraOperation.advance(n)
                }
            }
        }
        PandoraOperation.current.get()?.phase="Verificando integridade"
        val targetHash=MessageDigest.getInstance("SHA-256")
        var verified=0L
        val input=resolver.openInputStream(node.uri)?:error("Não foi possível verificar a cópia.")
        input.buffered().use{stream->
            while(true){
                PandoraOperation.check()
                val n=stream.read(buffer);if(n<0)break
                targetHash.update(buffer,0,n);verified+=n
            }
        }
        require(copied==length&&verified==copied&&sourceHash.digest().contentEquals(targetHash.digest())&&
            source.length()==length&&source.lastModified()==modified){"A cópia não passou na verificação de integridade."}
    }
    private fun copyContents(source:File,node:Node,depth:Int){
        PandoraOperation.check()
        require(depth<48&&!java.nio.file.Files.isSymbolicLink(source.toPath())){"Caminho não suportado."}
        require(source.exists()&&source.canRead()){"Origem inacessível."}
        if(source.isDirectory){
            val children=source.listFiles()?:error("Não foi possível ler uma subpasta.")
            for(file in children){
                val dest=newNode(node,file.name,file.isDirectory)
                copyContents(file,dest,depth+1)
            }
        }else copyFile(source,node)
    }
    private fun copyUnique(source:File,parent:Node,name:String):Node{
        require(child(parent,name)==null){"Já existe "+name+" no destino."}
        val temporary="Pandora_copy_"+UUID.randomUUID()
        var node=newNode(parent,temporary,source.isDirectory)
        try{
            copyContents(source,node,0)
            PandoraOperation.check()
            node=renameNode(parent,node,name)
            require(node.name==name){"O provedor alterou o nome de destino."}
            return node
        }catch(e:Exception){
            // Only the document created by this operation may be cleaned up.
            runCatching{remove(node)}
            throw e
        }
    }
    fun copyOne(source:File,folder:File){
        copyUnique(source,directory(folder),source.name)
    }
    private fun targetName(source:File,parent:Node):String?{
        if(child(parent,source.name)==null)return source.name
        if(PandoraOperation.current.get()?.duplicate(source.name)!=true)return null
        val used=readChildren(parent).map{it.name}.toHashSet()
        for(i in 1..10000){
            val name=PandoraConflictNames.candidate(source.name,source.isDirectory,i)
            if(name !in used)return name
        }
        return null
    }
    /** Preflight write permissions before committing any source. */
    fun transfer(sources:List<File>,destination:File,move:Boolean):LocalFileOperations.Report{
        val destinationSaf=useSaf(destination)
        val sourceSaf=if(move)sources.associateWith{useSaf(it.parentFile?:error("Origem inválida."))}else emptyMap()
        if(!destinationSaf&&sourceSaf.values.none{it})return LocalFileOperations.transfer(sources,destination,move,sharedMount=PandoraSharedVolume::sameEmulatedMount)
        val parent=if(destinationSaf)directory(destination)else null
        var complete=0;val errors=mutableListOf<String>()
        val destinations=mutableMapOf<String,String>()
        val retry=sources.map{it.name}.toMutableSet()
        PandoraOperation.total(sources.size)
        for(source in sources){
            if(PandoraOperation.current.get()?.cancelled==true)break
            try{
                require(source.exists()&&source.canRead()&&!java.nio.file.Files.isSymbolicLink(source.toPath())){"Origem inacessível."}
                require(source.parentFile?.canonicalPath!=destination.canonicalPath){"Origem e destino coincidem."}
                require(!source.isDirectory||!PandoraSafPaths.covers(source,destination)){"Não é permitido copiar uma pasta para dentro dela mesma."}
                var finalName=source.name
                val original=if(move)PandoraSourceStamp.capture(source)else null
                if(parent!=null){
                    if(source.isFile)PandoraStorageErrors.requireSpace(destination,source.length())
                    val name=targetName(source,parent)?:error("Nome existente; item ignorado.")
                    PandoraFileTasks.locks.withPaths(listOf(File(destination,name).canonicalPath)){
                        finalName=copyUnique(source,parent,name).name
                    }
                }else{
                    val operation=PandoraOperation.current.get()
                    val oldDone=operation?.done?:0;val oldTotal=operation?.total?:0
                    val report=try{LocalFileOperations.transfer(listOf(source),destination,false)}
                    finally{if(operation!=null){operation.done=oldDone;operation.total=oldTotal}}
                    require(report.completed==1){report.errors.firstOrNull()?:"Falha ao copiar."}
                    finalName=report.destinations[source.name]?:source.name
                }
                retry.remove(source.name)
                if(move){
                    PandoraSourceStamp.requireUnchanged(source,original!!)
                    val deleted=if(sourceSaf[source]==true)delete(source)else {PandoraTrashPaths.remove(source);true}
                    require(deleted){"Cópia verificada; origem não removida. Nenhuma cópia foi descartada."}
                }
                destinations[source.name]=finalName
                complete++
            }catch(e:Exception){errors.add(source.name+": "+PandoraStorageErrors.describe(e))}
            finally{PandoraOperation.next()}
        }
        if(PandoraOperation.current.get()?.cancelled==true)errors.add("Cancelado; itens concluídos foram mantidos.")
        return LocalFileOperations.Report(complete,errors,retry.toList(),destinations)
    }
    /** Reuse the audited ZIP parser on private staging. No direct writes on SD.
     * Only items created by this invocation may be rolled back. */
    fun zipCreate(inputs:List<File>,folder:File,name:String,level:Int,rootContents:Boolean=false,trackRoots:Boolean=true):JSONObject{
        val parent=directory(folder)
        require(child(parent,name)==null){"Já existe um arquivo com esse nome."}
        val stage=staging()
        try{
            val result=PandoraZipOperations.create(inputs,stage,name,level,rootContents,trackRoots)
            if(trackRoots){PandoraOperation.total(1);PandoraOperation.current.get()?.done=0}
            copyUnique(File(stage,name),parent,name);if(trackRoots)PandoraOperation.next()
            return result
        }finally{stage.deleteRecursively()}
    }
    fun archiveCreate(inputs:List<File>,folder:File,name:String,format:String,level:Int,password:CharArray,
                      comment:String,rootContents:Boolean=false,trackRoots:Boolean=true):Long{
        val parent=directory(folder)
        require(child(parent,name)==null){"Já existe um arquivo com esse nome."}
        val stage=staging()
        try{
            val created=PandoraArchiveWriter.create(inputs,stage,name,format,level,password,comment,rootContents,trackRoots)
            val bytes=created.length()
            if(trackRoots){PandoraOperation.total(1);PandoraOperation.current.get()?.done=0}
            copyUnique(created,parent,name)
            if(trackRoots)PandoraOperation.next()
            return bytes
        }finally{stage.deleteRecursively()}
    }
    fun zipExtract(inputs:List<File>,folder:File,separate:Boolean):JSONObject{
        val parent=directory(folder);val stage=staging()
        val committed=mutableListOf<Node>()
        try{
            val result=PandoraZipOperations.extract(inputs,stage,separate)
            val output=stage.listFiles()?:error("Resultado indisponível.")
            require(output.isNotEmpty()){"ZIP vazio."}
            val existing=readChildren(parent).map{it.name}.toSet()
            require(output.none{it.name in existing}){"Já existe um item com o mesmo nome no destino."}
            PandoraOperation.total(output.size);PandoraOperation.current.get()?.done=0
            for(file in output){committed.add(copyUnique(file,parent,file.name));PandoraOperation.next()}
            return result
        }catch(e:Exception){
            committed.asReversed().forEach{runCatching{remove(it)}}
            throw e
        }finally{stage.deleteRecursively()}
    }
    data class ZipEditResult(val changed:Int,val backup:String?)
    fun editZip(archive:File,edit:(File)->Int):ZipEditResult{
        val parent=directory(archive.parentFile?:error("Pasta indisponível."))
        val original=child(parent,archive.name)?:error("ZIP não encontrado no cartão SD.")
        require(!original.directory&&archive.extension.equals("zip",true)){"Selecione um ZIP."}
        val stage=staging()
        val local=File(stage,archive.name)
        val id=UUID.randomUUID().toString()
        val backupName="Pandora_backup_"+id+".zip"
        val pendingName="Pandora_pending_"+id+".zip"
        var pending:Node?=null
        var commitStarted=false
        fun fingerprint(node:Node,output:File?=null):Pair<Long,ByteArray>{
            val digest=MessageDigest.getInstance("SHA-256")
            var total=0L
            val buffer=ByteArray(65536)
            val input=resolver.openInputStream(node.uri)?:error("Não foi possível ler o ZIP no cartão SD.")
            val out=output?.outputStream()?.buffered()
            try{
                input.buffered().use{stream->
                    while(true){
                        PandoraOperation.check()
                        val count=stream.read(buffer);if(count<0)break
                        total+=count
                        require(total<=6L*1024*1024*1024&&total<=archive.length()){"ZIP grande demais ou alterado durante a leitura via cartão SD."}
                        digest.update(buffer,0,count);out?.write(buffer,0,count)
                    }
                }
            }finally{out?.close()}
            return total to digest.digest()
        }
        try{
            val expectedLength=archive.length()
            val expectedTime=archive.lastModified()
            PandoraStorageErrors.requireSpace(stage,expectedLength)
            val before=fingerprint(original,local)
            require(before.first==expectedLength&&archive.length()==expectedLength&&archive.lastModified()==expectedTime){"ZIP mudou durante a leitura."}
            val changed=edit(local)
            if(changed==0)return ZipEditResult(0,null)
            PandoraOperation.check()
            // Validate the new archive before publishing any changes to the SD.
            PandoraArchiveEditor.verify(local)
            val candidate=newNode(parent,pendingName,false)
            pending=candidate
            copyFile(local,candidate)
            val live=child(parent,archive.name)?:error("ZIP original não encontrado.")
            val current=fingerprint(live)
            require(live.id==original.id&&current.first==before.first&&current.second.contentEquals(before.second)){"ZIP original foi alterado durante a edição."}
            PandoraOperation.check()
            // SAF has no atomic replace. After this point never remove either copy.
            // A crash leaves recognizable backup/pending names rather than losing data.
            commitStarted=true
            val backup=renameNode(parent,live,backupName)
            require(backup.name==backupName){"Provedor alterou o nome da cópia de recuperação."}
            val published=try{
                renameNode(parent,candidate,archive.name)
            }catch(e:Exception){
                if(child(parent,archive.name)==null)runCatching{renameNode(parent,backup,archive.name)}
                throw e
            }
            require(published.name==archive.name){"Provedor alterou o nome do ZIP final."}
            PandoraArchiveBrowser.invalidate()
            return ZipEditResult(changed,backupName)
        }catch(e:Exception){
            if(!commitStarted){pending?.let{runCatching{remove(it)}};throw e}
            PandoraArchiveBrowser.invalidate()
            throw IllegalStateException("Edição interrompida durante a troca no cartão SD. Confira o ZIP original e os arquivos de recuperação "+backupName+" / "+pendingName+". Não apague a cópia de recuperação antes de conferir os dados.",e)
        }finally{stage.deleteRecursively()}
    }
    private fun staging():File=File(context.cacheDir,"pandora-saf-"+UUID.randomUUID()).also{
        require(it.mkdir()){"Não foi possível preparar o cache interno."}
    }
}
