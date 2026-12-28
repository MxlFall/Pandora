package com.mxlfall.pandora

import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import android.os.SystemClock
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal object PandoraPspMedia {
    private const val LIMIT=256L*1024*1024
    private const val RESERVE=64L*1024*1024
    private val active=java.util.concurrent.atomic.AtomicReference<Any?>(null)
    private val leases=java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun prepare(cache:File,input:File):File{
        require(input.isFile&&input.canRead()&&input.length() in 1..LIMIT&&PandoraGameMetadata.playable(input)){
            "PSMF/ATRAC não reconhecido ou arquivo acima de 256 MiB. Use Informações para inspecionar."
        }
        val ticket=Any()
        require(active.compareAndSet(null,ticket)){"Outro vídeo PSP está sendo preparado."}
        var folder:File?=null
        var started=false
        val done=CountDownLatch(1);val abandoned=AtomicBoolean(false);val success=AtomicBoolean(false)
        try{
            val root=File(cache,"psp-play")
            require(root.isDirectory||root.mkdirs()){"Cache indisponível."}
            require((root.listFiles()?.sumOf{dir->dir.listFiles()?.sumOf{it.length()}?:0L}?:0L)<=3*LIMIT){"Feche uma prévia PSP antes de abrir outra."}
            require(root.usableSpace>=LIMIT+RESERVE){"Espaço insuficiente para a prévia PSP."}
            // Never evict an active viewer. Remove only stale artifacts after a day.
            root.listFiles()?.filter{it.isDirectory&&it.absolutePath !in leases&&System.currentTimeMillis()-it.lastModified()>86400000L}?.forEach{it.deleteRecursively()}
            val dir=File(root,UUID.randomUUID().toString());require(dir.mkdir());folder=dir
            val video=input.extension.equals("pmf",true)
            val output=File(dir,input.nameWithoutExtension.take(100)+(if(video)".mp4"else ".m4a"))
            val args=mutableListOf("-nostdin","-hide_banner","-loglevel","error","-y","-max_alloc","67108864",
                "-protocol_whitelist","file","-format_whitelist",if(video)"mpeg"else "wav,oma",
                "-threads","2","-fflags","+genpts","-i",input.absolutePath)
            if(video)args.addAll(listOf("-map","0:v:0","-map","0:a:0?","-c:v","copy"))
            else args.addAll(listOf("-map","0:a:0","-vn"))
            args.addAll(listOf("-c:a","aac","-ac","2","-b:a","128k","-threads","2","-fs",LIMIT.toString(),
                "-avoid_negative_ts","make_zero","-map_metadata","-1","-map_chapters","-1",output.absolutePath))
            val session=try{FFmpegKit.executeWithArgumentsAsync(args.toTypedArray()){result->
                success.set(ReturnCode.isSuccess(result.returnCode));done.countDown()
                if(abandoned.get()){dir.deleteRecursively();active.compareAndSet(ticket,null)}
            }}catch(e:LinkageError){throw IllegalStateException("Decodificador PSP indisponível neste aparelho.",e)}
            started=true
            val deadline=SystemClock.elapsedRealtime()+180000
            try{
                while(!done.await(500,TimeUnit.MILLISECONDS)){
                    if(Thread.currentThread().isInterrupted||SystemClock.elapsedRealtime()>=deadline||output.length()>=LIMIT){
                        throw IllegalStateException("Prévia PSP excedeu o limite de tempo ou espaço.")
                    }
                }
            }catch(e:Exception){
                abandoned.set(true);FFmpegKit.cancel(session.sessionId)
                if(done.count==0L){dir.deleteRecursively();active.compareAndSet(ticket,null)}
                throw e
            }
            require(success.get()&&output.isFile&&output.length() in 1L until (LIMIT-1024*1024)){
                "Não foi possível decodificar este PSP. Consulte Informações ou extraia o original."
            }
            leases.add(dir.absolutePath);folder=null
            return output
        }finally{
            if(!started||done.count==0L){folder?.deleteRecursively();active.compareAndSet(ticket,null)}
        }
    }
    fun release(file:File){file.parentFile?.takeIf{it.parentFile?.name=="psp-play"&&leases.remove(it.absolutePath)}?.deleteRecursively()}
}
