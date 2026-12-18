package com.mxlfall.pandora

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** Cooperative cancellation. Completed items are not rolled back. */
internal class PandoraOperation(val id:String) {
    @Volatile var cancelled=false
    @Volatile var name=""
    @Volatile var done=0
    @Volatile var total=0
    @Volatile var bytes=0L
    @Volatile var size=0L
    @Volatile var phase="Preparando"
    @Volatile var conflictName:String?=null
    @Volatile var deadline=0L
    @Volatile private var decision="skip"
    @Volatile private var allDecision:String?=null
    private var conflictSequence=0L
    @Volatile private var conflictToken=0L
    @Volatile private var gate:CountDownLatch?=null
    fun check(){if(cancelled)throw OperationCancelled()}
    fun item(n:String,length:Long=0){check();name=n;bytes=0;size=length;phase="Processando"}
    fun advance(n:Int){check();bytes+=n.toLong()}
    fun duplicate(n:String):Boolean{
        check()
        allDecision?.let{return it=="keep"}
        val wait=CountDownLatch(1)
        synchronized(this){
            check()
            decision="skip";gate=wait;deadline=System.currentTimeMillis()+40000
            conflictToken=++conflictSequence;conflictName=n
        }
        try{wait.await(40,TimeUnit.SECONDS)}finally{synchronized(this){conflictName=null;gate=null;deadline=0}}
        check()
        return decision=="keep"
    }
    @Synchronized fun reply(value:String,token:Long=conflictToken){
        if(token!=conflictToken||conflictName==null||gate?.count!=1L||System.currentTimeMillis()>=deadline)return
        if(value !in setOf("keep","skip","keepAll","skipAll"))return
        decision=if(value.startsWith("keep"))"keep"else "skip"
        if(value.endsWith("All"))allDecision=decision
        gate?.countDown()
    }
    @Synchronized fun cancel(){cancelled=true;gate?.countDown()}
    fun json():String=JSONObject().put("name",name).put("done",done).put("total",total)
        .put("bytes",bytes).put("size",size).put("phase",phase).put("cancelled",cancelled)
        .put("conflict",conflictName?:JSONObject.NULL).put("deadline",deadline).put("conflictToken",conflictToken).toString()
    companion object {
        val current=ThreadLocal<PandoraOperation>()
        fun check(){current.get()?.check()}
        fun item(name:String,size:Long=0){current.get()?.item(name,size)}
        fun advance(n:Int){current.get()?.advance(n)}
        fun next(){current.get()?.let{it.done++}}
        fun total(n:Int){current.get()?.total=n}
        fun target(source:File,dest:File):File? {
            val original=File(dest,source.name)
            if(!java.nio.file.Files.exists(original.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))return original
            val operation=current.get()?:return null
            if(!operation.duplicate(source.name))return null
            for(i in 1..10000){
                val candidate=File(dest,PandoraConflictNames.candidate(source.name,source.isDirectory,i))
                if(!java.nio.file.Files.exists(candidate.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))return candidate
            }
            return null
        }
    }
}
internal class OperationCancelled:Exception("Operação cancelada.")
