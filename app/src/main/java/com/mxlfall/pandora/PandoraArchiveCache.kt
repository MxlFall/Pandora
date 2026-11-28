package com.mxlfall.pandora

import java.io.File

/** Only disposable, private materializations from earlier sessions may be evicted.
 * A path returned to a viewer, nested archive or external app remains protected
 * for this process, because its consumer may still hold it. */
internal object PandoraArchiveCache {
    private val leased=hashSetOf<String>()
    private const val LIMIT=1024L*1024*1024
    @Synchronized fun retain(folder:File){leased.add(folder.canonicalPath)}
    @Synchronized fun room(root:File,folder:File,needed:Long,maximum:Long,now:Long=System.currentTimeMillis()):Long{
        require(needed>=0&&needed<=maximum){"Arquivo grande demais para abrir."}
        require(root.isDirectory||root.mkdirs()){"Cache indisponível."}
        val candidates=mutableListOf<Pair<File,Long>>()
        var used=0L
        // Layout: root/<uuid>/<file> or root/protected-<uuid>/<uuid>/<file>.
        fun inspect(dir:File){
            if(java.nio.file.Files.isSymbolicLink(dir.toPath()))return
            val files=dir.listFiles()?:return
            val bytes=files.filter{it.isFile}.sumOf{it.length()}
            used+=bytes
            val last=files.maxOfOrNull{it.lastModified()}?:dir.lastModified()
            if(dir.canonicalPath!=folder.canonicalPath&&dir.canonicalPath !in leased&&last<now-60L*60*1000&&files.all{it.isFile&&!java.nio.file.Files.isSymbolicLink(it.toPath())})
                candidates.add(dir to last)
        }
        root.listFiles()?.forEach{dir->
            if(java.nio.file.Files.isSymbolicLink(dir.toPath()))return@forEach
            if(dir.isDirectory){
                if(dir.name.startsWith("protected-"))dir.listFiles()?.filter{it.isDirectory}?.forEach{inspect(it)}
                else inspect(dir)
            }else if(dir.isFile)used+=dir.length()
        }
        for((dir,_) in candidates.sortedBy{it.second}){
            if(used+needed<=LIMIT)break
            val bytes=dir.listFiles()?.sumOf{it.length()}?:0L
            if(dir.deleteRecursively())used-=bytes
        }
        val available=minOf(maximum,LIMIT-used)
        require(available>=needed&&available>0){"Cache de compactados cheio. Feche e reabra o aplicativo ou extraia o arquivo."}
        retain(folder)
        return available
    }
}
