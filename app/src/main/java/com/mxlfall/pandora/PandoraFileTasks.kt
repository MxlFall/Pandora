package com.mxlfall.pandora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/** Process-owned tasks survive Activity/WebView destruction. Android may still
 * terminate the process or force-stop the app; never silently retry a mutation. */
internal object PandoraFileTasks {
    val workers=Executors.newFixedThreadPool(3)
    val locks=PandoraPathLocks()
    data class Task(val operation:PandoraOperation,val command:String,val request:JSONObject)
    private val active=linkedMapOf<String,Task>()
    private val completed=linkedMapOf<String,JSONObject>()
    private val idleCleanup=mutableListOf<()->Unit>()
    /** An external archive can still be serving a process-owned extraction after its window closes. */
    @Synchronized fun cleanupWhenIdle(cleanup:()->Unit){if(active.isEmpty())cleanup()else idleCleanup.add(cleanup)}
    @Synchronized fun register(id:String,command:String,request:JSONObject):Task?{
        if(active.size>=3||active.containsKey(id)||completed.containsKey(id))return null
        return Task(PandoraOperation(id),command,request).also{active[id]=it}
    }
    @Synchronized fun get(id:String)=active[id]?.operation
    @Synchronized fun finish(id:String,response:String){
        val task=active.remove(id)?:return
        completed[id]=JSONObject().put("id",id).put("command",task.command).put("response",JSONObject(response))
        while(completed.size>40)completed.remove(completed.keys.first())
        if(active.isEmpty()){val pending=idleCleanup.toList();idleCleanup.clear();pending.forEach{runCatching{it()}}}
    }
    @Synchronized fun acknowledge(id:String){completed.remove(id)}
    @Synchronized fun count()=active.size
    @Synchronized fun cancelAll(){active.values.forEach{it.operation.cancel()}}
    @Synchronized fun snapshot():String{
        val jobs=JSONArray()
        active.forEach{(id,t)->jobs.put(JSONObject().put("id",id).put("command",t.command).put("request",t.request))}
        return JSONObject().put("jobs",jobs).put("completed",JSONArray(completed.values.toList())).toString()
    }
    @Synchronized fun summary():String{
        val first=active.values.firstOrNull()?.operation?:return "Operações concluídas"
        return active.size.toString()+" tarefa(s) · "+first.done+"/"+first.total+" itens · "+first.phase
    }
}

class PandoraFileTaskService:Service(){
    private val handler=Handler(Looper.getMainLooper())
    private val channel="pandora_file_tasks"
    private val notificationId=1642
    private val tick=object:Runnable{
        override fun run(){
            if(PandoraFileTasks.count()==0){stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return}
            getSystemService(NotificationManager::class.java).notify(notificationId,notification())
            handler.postDelayed(this,1000)
        }
    }
    private fun notification():Notification{
        val intent=Intent(this,PandoraWebActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val open=PendingIntent.getActivity(this,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,channel)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Pandora · operações de arquivos")
            .setContentText(PandoraFileTasks.summary())
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
    }
    override fun onCreate(){
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(channel,"Operações de arquivos",NotificationManager.IMPORTANCE_LOW))
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        startForeground(notificationId,notification())
        handler.removeCallbacks(tick);handler.post(tick)
        return START_NOT_STICKY
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy()}
    override fun onTimeout(startId:Int,fgsType:Int){PandoraFileTasks.cancelAll();stopSelf()}
}
