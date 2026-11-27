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
    @Volatile private var gate:CountDownLatch?=null
    fun check(){if(cancelled)throw OperationCancelled()}
    fun item(n:String,length:Long=0){check();name=n;bytes=0;size=length;phase="Processando"}
    fun advance(n:Int){check();bytes+=n.toLong()}
    fun duplicate(n:String):Boolean{
        check()
        val wait=CountDownLatch(1)
        decision="skip";gate=wait;deadline=System.currentTimeMillis()+40000
        conflictName=n
        try{wait.await(40,TimeUnit.SECONDS)}finally{conflictName=null;gate=null;deadline=0}
        check()
        return decision=="keep"
    }
    @Synchronized fun reply(value:String){if(conflictName!=null&&gate?.count==1L&&System.currentTimeMillis()<deadline){decision=if(value=="keep")"keep"else "skip";gate?.countDown()}}
    fun cancel(){cancelled=true;gate?.countDown()}
    fun json():String=JSONObject().put("name",name).put("done",done).put("total",total)
        .put("bytes",bytes).put("size",size).put("phase",phase).put("cancelled",cancelled)
        .put("conflict",conflictName?:JSONObject.NULL).put("deadline",deadline).toString()
    companion object {
        val current=ThreadLocal<PandoraOperation>()
        fun check(){current.get()?.check()}
        fun item(name:String,size:Long=0){current.get()?.item(name,size)}
        fun advance(n:Int){current.get()?.advance(n)}
        fun next(){current.get()?.let{it.done++}}
        fun total(n:Int){current.get()?.total=n}
        fun target(source:File,dest:File):File? {
            val original=File(dest,source.name)
            if(!original.exists())return original
            val operation=current.get()?:return null
            if(!operation.duplicate(source.name))return null
            val ext=if(source.isDirectory)"" else source.extension
            val stem=if(ext.isEmpty())source.name else source.nameWithoutExtension
            for(i in 1..10000){
                val candidate=File(dest,stem+" ("+i+")"+if(ext.isEmpty())"" else "."+ext)
                if(!candidate.exists())return candidate
            }
            return null
        }
    }
}
internal class OperationCancelled:Exception("Operação cancelada.")
