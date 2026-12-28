package com.mxlfall.pandora

import android.os.SystemClock
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Native FFmpeg only: no URLs, shell interpolation, downloads or external codecs. */
internal object PandoraOfflineAudio {
    val audio=setOf("mp3","wav","flac","m4a","aac","ogg","opus")
    val video=setOf("mp4","mkv","mov","webm","avi","3gp","m4v")
    private val all=audio+video
    val conversions=mapOf("media-wav" to (all-"wav"),"media-flac" to (all-"flac"),"media-m4a" to (all-"m4a"))
    private const val LIMIT=512L*1024*1024
    private const val RESERVE=32L*1024*1024
    private val active=AtomicReference<Any?>(null)
    // Limit demuxers to the declared, non-playlist formats; the only protocol is local file.
    private val demuxers="mp3,wav,flac,mov,mp4,m4a,3gp,3g2,mj2,aac,ogg,matroska,webm,avi"

    internal fun outputArgs(kind:String):List<String> = when(kind){
        "media-wav"->listOf("-c:a","pcm_s16le","-f","wav")
        "media-flac"->listOf("-c:a","flac","-compression_level","5","-f","flac")
        "media-m4a"->listOf("-c:a","aac","-b:a","192k","-ac","2","-f","ipod")
        else->error("Conversão de áudio indisponível.")
    }

    fun convert(source:File,folder:File,target:File,kind:String,modified:Long,length:Long):File{
        require(source.extension.lowercase() in conversions.getValue(kind)&&source.isFile&&source.canRead()&&length>0){"Arquivo de mídia incompatível."}
        require(length<=4L*1024*1024*1024){"Arquivo acima do limite de 4 GB desta conversão."}
        val cap=minOf(LIMIT,folder.usableSpace-RESERVE)
        require(cap>=16L*1024*1024){"Espaço insuficiente para converter mídia."}
        val ticket=Any()
        require(active.compareAndSet(null,ticket)){"Já existe uma conversão de áudio em andamento."}
        val stage=File(folder,".pandora-audio-"+UUID.randomUUID()+".part")
        val done=CountDownLatch(1)
        val abandoned=AtomicBoolean(false)
        val success=AtomicBoolean(false)
        var started=false
        try{
            PandoraOperation.item(source.name)
            PandoraOperation.current.get()?.phase="Convertendo áudio no aparelho"
            val arguments=listOf("-nostdin","-hide_banner","-loglevel","error","-n","-max_alloc","67108864",
                "-protocol_whitelist","file","-format_whitelist",demuxers,
                "-threads","2","-i",source.absolutePath,"-map","0:a:0","-vn","-sn","-dn",
                "-map_metadata","-1","-map_chapters","-1","-threads","2","-fs",cap.toString())+
                outputArgs(kind)+stage.absolutePath
            val session=try{FFmpegKit.executeWithArgumentsAsync(arguments.toTypedArray()){result->
                success.set(ReturnCode.isSuccess(result.returnCode))
                done.countDown()
                if(abandoned.get()){stage.delete();active.compareAndSet(ticket,null)}
            }}catch(e:LinkageError){throw IllegalStateException("Motor de conversão de áudio indisponível neste aparelho.",e)}
            started=true
            val deadline=SystemClock.elapsedRealtime()+600_000
            try{
                while(!done.await(350,TimeUnit.MILLISECONDS)){
                    PandoraOperation.check()
                    if(Thread.currentThread().isInterrupted||SystemClock.elapsedRealtime()>=deadline||stage.length()>=cap){
                        error("Conversão excedeu o limite de tempo ou espaço.")
                    }
                }
            }catch(e:Exception){
                abandoned.set(true);FFmpegKit.cancel(session.sessionId)
                if(done.count==0L){stage.delete();active.compareAndSet(ticket,null)}
                throw e
            }
            PandoraOperation.check()
            require(success.get()&&stage.isFile&&stage.length() in 1L until (cap-1024*1024)){
                "Não foi possível converter o áudio completo (codec, faixa ausente ou limite de saída)."
            }
            require(source.length()==length&&source.lastModified()==modified&&!target.exists()){"A origem ou destino mudou durante a conversão."}
            // Verify the container produced by the local encoder before publishing.
            val header=ByteArray(12)
            val read=stage.inputStream().use{it.read(header)}
            require(read>=12&&when(kind){
                "media-wav"->String(header,0,4,Charsets.US_ASCII)=="RIFF"&&String(header,8,4,Charsets.US_ASCII)=="WAVE"
                "media-flac"->String(header,0,4,Charsets.US_ASCII)=="fLaC"
                "media-m4a"->String(header,4,4,Charsets.US_ASCII)=="ftyp"
                else->false
            }){"Contêiner de áudio de saída inválido."}
            PandoraOperation.check()
            Files.move(stage.toPath(),target.toPath())
            return target
        }finally{
            if(!started||done.count==0L){stage.delete();active.compareAndSet(ticket,null)}
        }
    }
}
