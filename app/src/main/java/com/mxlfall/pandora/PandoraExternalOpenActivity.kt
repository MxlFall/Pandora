package com.mxlfall.pandora

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Process
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Only exported receiver of ACTION_VIEW. It accepts a granted content URI,
 * streams it to bounded private storage and opens a shared internal viewer.
 * Never resolves the provider's _data column or requests all-files access. */
class PandoraExternalOpenActivity:ComponentActivity(){
    private val worker=Executors.newSingleThreadExecutor()
    private val cancelled=AtomicBoolean(false)
    private val signal=CancellationSignal()
    private lateinit var progress:ProgressBar
    private lateinit var status:TextView
    private var transferred=false
    @Volatile private var dead=false

    override fun onCreate(state:Bundle?){
        setTheme(PandoraPalettes.get(this).style)
        super.onCreate(state)
        val uri=intent?.data
        if(intent?.action!=Intent.ACTION_VIEW||uri==null||uri.scheme!="content"||
            uri.authority.isNullOrBlank()||uri.authority==packageName+".files"||
            checkUriPermission(uri,Process.myPid(),Process.myUid(),Intent.FLAG_GRANT_READ_URI_PERMISSION)!=PackageManager.PERMISSION_GRANTED){
            errorAndFinish("O aplicativo de origem não concedeu acesso de leitura a um arquivo compatível.")
            return
        }
        val colors=PandoraPalettes.get(this)
        val padding=(20*resources.displayMetrics.density).toInt()
        progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100;isIndeterminate=true}
        status=TextView(this).apply{text="Preparando arquivo…";setTextColor(colors.ink);textSize=14f}
        setContentView(LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;gravity=Gravity.CENTER_VERTICAL
            setPadding(padding,padding,padding,padding);setBackgroundColor(colors.background)
            addView(status,LinearLayout.LayoutParams(-1,-2))
            addView(progress,LinearLayout.LayoutParams(-1,-2))
            addView(Button(this@PandoraExternalOpenActivity).apply{text="Cancelar";isAllCaps=false;setOnClickListener{finish()}},LinearLayout.LayoutParams(-1,-2))
        })
        val callerMime=intent.type
        worker.execute{
            var staged:File?=null
            try{
                val (name,size)=metadata(uri)
                val mime=runCatching{contentResolver.getType(uri)}.getOrNull()
                    ?.takeUnless{it=="application/octet-stream"||it=="*/*"}?:callerMime
                val target=PandoraExternalFormats.target(name,mime)?:error("Formato sem visualizador interno compatível.")
                var last=0L
                val file=PandoraExternalCache.copy(cacheDir,target,size,{cancelled.get()},{done,length->
                    val now=android.os.SystemClock.elapsedRealtime()
                    if(now-last>=180||done==length){
                        last=now;runOnUiThread{
                            if(!dead&&!isFinishing){
                                progress.isIndeterminate=length==null||length<=0
                                if(length!=null&&length>0)progress.progress=(done*100/length).toInt().coerceIn(0,100)
                                status.text="Abrindo "+target.name+"\n"+Formatter.formatFileSize(this,done)+(length?.let{" / "+Formatter.formatFileSize(this,it)}?:"")
                            }
                        }
                    }
                }){
                    val afd=contentResolver.openAssetFileDescriptor(uri,"r",signal)?:error("Não foi possível ler o arquivo.")
                    try{afd.createInputStream()}catch(e:Exception){afd.close();throw e}
                }
                staged=file
                runOnUiThread{
                    if(dead||isFinishing||cancelled.get()){PandoraExternalCache.release(file);return@runOnUiThread}
                    try{launch(file,target.route);transferred=true;finish()}
                    catch(e:Exception){PandoraExternalCache.release(file);errorAndFinish(e.message?:"Não foi possível abrir o arquivo.")}
                }
            }catch(e:Exception){
                staged?.let(PandoraExternalCache::release)
                if(!cancelled.get())runOnUiThread{if(!dead&&!isFinishing)errorAndFinish(
                    if(e is SecurityException)"A autorização de leitura foi revogada. Abra o arquivo novamente no aplicativo de origem."
                    else e.message?:"Não foi possível receber o arquivo."
                )}
            }
        }
    }

    private fun metadata(uri:Uri):Pair<String?,Long?>{
        var name:String?=null;var size:Long?=null
        try{
            contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null,signal)?.use{cursor->
                if(cursor.moveToFirst()){
                    val n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s=cursor.getColumnIndex(OpenableColumns.SIZE)
                    if(n>=0&&!cursor.isNull(n))name=cursor.getString(n)
                    if(s>=0&&!cursor.isNull(s))size=cursor.getLong(s).takeIf{it>=0}
                }
            }
        }catch(e:SecurityException){throw e}catch(e:android.os.OperationCanceledException){throw e}catch(_:Exception){}
        return name to size
    }

    private fun launch(file:File,route:PandoraExternalFormats.Route){
        when(route){
            PandoraExternalFormats.Route.MEDIA->{
                val bridge=PandoraNativeBridge(this)
                val token=try{
                    val path=bridge.mountExternalMedia(file)
                    PandoraMediaSessions.put(PandoraMediaSession(bridge,listOf(path),0,onClose={
                        bridge.close();PandoraExternalCache.release(file)
                    }))
                }catch(e:Exception){bridge.close();throw e}
                try{startActivity(Intent(this,PandoraMediaActivity::class.java).putExtra("session",token))}
                catch(e:Exception){PandoraMediaSessions.take(token);bridge.close();throw e}
            }
            PandoraExternalFormats.Route.DOCUMENT->{
                val kind=PandoraDocumentFormats.kind(file.name)?:error("Formato sem visualizador.")
                val token=PandoraDocumentSessions.put(PandoraDocumentSession(listOf(file),0,kind,
                    onClose={PandoraExternalCache.release(file)}))
                try{startActivity(Intent(this,PandoraDocumentActivity::class.java).putExtra("session",token))}
                catch(e:Exception){PandoraDocumentSessions.take(token);throw e}
            }
            PandoraExternalFormats.Route.ARCHIVE->{
                val token=PandoraExternalArchiveLaunch.put(file)
                try{startActivity(Intent(this,PandoraWebActivity::class.java).putExtra(PandoraExternalArchiveLaunch.EXTRA,token))}
                catch(e:Exception){PandoraExternalArchiveLaunch.take(token);throw e}
            }
        }
    }

    private fun errorAndFinish(message:String){
        if(isFinishing||isDestroyed)return
        AlertDialog.Builder(this).setTitle("Não foi possível abrir").setMessage(message)
            .setPositiveButton("OK"){_,_->finish()}.setOnCancelListener{finish()}.show()
    }

    override fun onDestroy(){
        dead=true
        if(!transferred){cancelled.set(true);signal.cancel()}
        worker.shutdownNow()
        super.onDestroy()
    }
}
