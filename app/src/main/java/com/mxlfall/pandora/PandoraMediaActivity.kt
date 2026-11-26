package com.mxlfall.pandora

import android.app.AlertDialog
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.*
import android.net.Uri
import android.os.Bundle
import android.util.Rational
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.caverock.androidsvg.SVG
import org.json.JSONArray
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.*

internal data class PandoraMediaSession(val bridge: PandoraNativeBridge, val paths: List<String>, val index: Int)
internal object PandoraMediaSessions {
    private val sessions = ConcurrentHashMap<String,PandoraMediaSession>()
    fun put(value:PandoraMediaSession):String {
        sessions.clear()
        return UUID.randomUUID().toString().also { sessions[it]=value }
    }
    fun take(token:String):PandoraMediaSession? = sessions.remove(token)
}

/** A single native viewer for locally authorized images and videos. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PandoraMediaActivity:ComponentActivity(){
    private lateinit var session:PandoraMediaSession
    private lateinit var stage:FrameLayout
    private lateinit var header:LinearLayout
    private lateinit var footer:LinearLayout
    private lateinit var titleText:TextView
    private lateinit var count:TextView
    private lateinit var prev:Button
    private lateinit var next:Button
    private lateinit var queue:Button
    private lateinit var trash:Button
    private lateinit var info:Button
    private lateinit var menu:Button
    private lateinit var image:MediaZoomView
    private lateinit var video:PlayerView
    private lateinit var status:LinearLayout
    private lateinit var message:TextView
    private lateinit var retry:Button
    private val executor=Executors.newSingleThreadExecutor()
    private val paths=mutableListOf<String>()
    private var index=0
    private var generation=0
    private var player:ExoPlayer?=null
    private var file:File?=null
    private var isVideo=false
    private var chrome=true
    private var busy=false
    private var dead=false
    private var needsKey=false
    private var pip=false
    private var resumeVideo=false
    private var startX=0f
    private var startY=0f
    private var swipe=false
    private val panelColor=0xff19191d.toInt()
    private val ink=0xfff1f1f4.toInt()
    private fun dp(n:Int)=(n*resources.displayMetrics.density+.5f).toInt()
    private fun label(s:String,size:Float)=TextView(this).apply{
        text=s;textSize=size;setTextColor(ink);gravity=Gravity.CENTER_VERTICAL
    }
    private fun row(horizontal:Boolean)=LinearLayout(this).apply{
        orientation=if(horizontal)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun button(s:String,description:String=s,click:()->Unit)=Button(this).apply{
        text=s;contentDescription=description;textSize=12f;isAllCaps=false
        setTextColor(ink);setPadding(dp(8),0,dp(8),0)
        background=GradientDrawable().apply{setColor(panelColor);cornerRadius=dp(8).toFloat()}
        minWidth=dp(44);minimumWidth=dp(44);minHeight=dp(44);minimumHeight=dp(44)
        setOnClickListener{click()}
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val value=PandoraMediaSessions.take(intent.getStringExtra("session").orEmpty())
        if(value==null){Toast.makeText(this,"Abra a mídia novamente.",Toast.LENGTH_SHORT).show();finish();return}
        session=value;paths.addAll(value.paths);index=value.index
        window.statusBarColor=Color.BLACK;window.navigationBarColor=Color.BLACK
        window.decorView.systemUiVisibility=0
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val root=row(false).apply{setBackgroundColor(Color.BLACK)}
        header=row(true).apply{setBackgroundColor(panelColor);setPadding(dp(4),0,dp(4),0)}
        header.addView(button("‹","Voltar"){if(!busy)finish()})
        val titles=row(false)
        titleText=label("",14f).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END}
        count=label("",11f).apply{setTextColor(0xffa8a8af.toInt())}
        titles.addView(titleText);titles.addView(count)
        header.addView(titles,LinearLayout.LayoutParams(0,dp(54),1f))
        info=button("Info","Propriedades"){showInfo()};header.addView(info)
        menu=button("⋮","Mais opções"){showMenu()};header.addView(menu)
        root.addView(header,LinearLayout.LayoutParams(-1,dp(56)))
        stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        image=MediaZoomView(this).apply{visibility=View.GONE;onTap={setChrome(!chrome)}}
        stage.addView(image,FrameLayout.LayoutParams(-1,-1))
        video=PlayerView(this).apply{
            visibility=View.GONE;useController=true;controllerShowTimeoutMs=3500
            setShowNextButton(false);setShowPreviousButton(false)
            setShowRewindButton(true);setShowFastForwardButton(true)
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShutterBackgroundColor(Color.BLACK)
        }
        stage.addView(video,FrameLayout.LayoutParams(-1,-1))
        status=row(false).apply{gravity=Gravity.CENTER;setPadding(dp(24),dp(16),dp(24),dp(16))}
        message=label("",14f).apply{gravity=Gravity.CENTER}
        retry=button("Tentar novamente"){if(needsKey)askKey() else load()}
        status.addView(message);status.addView(retry)
        stage.addView(status,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        footer=row(true).apply{setBackgroundColor(panelColor);setPadding(dp(5),0,dp(5),0)}
        prev=button("‹","Mídia anterior"){move(-1)}
        next=button("›","Próxima mídia"){move(1)}
        queue=button("Lista","Lista de imagens e vídeos"){showQueue()}
        trash=button("Lixeira","Mover para a lixeira"){confirmTrash()}
        footer.addView(prev,LinearLayout.LayoutParams(dp(48),-1))
        footer.addView(queue,LinearLayout.LayoutParams(0,-1,1f))
        footer.addView(trash,LinearLayout.LayoutParams(0,-1,1f))
        footer.addView(next,LinearLayout.LayoutParams(dp(48),-1))
        root.addView(footer,LinearLayout.LayoutParams(-1,dp(54)))
        setContentView(root)
        root.setOnApplyWindowInsetsListener{v,insets->
            if(android.os.Build.VERSION.SDK_INT>=30){
                val i=insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left,i.top,i.right,i.bottom)
            }else v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom)
            insets
        }
        root.requestApplyInsets()
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){if(!busy)finish()}
        })
        load()
    }
    private fun setStatus(s:String,canRetry:Boolean=false){
        status.visibility=if(s.isEmpty())View.GONE else View.VISIBLE
        message.text=s;retry.visibility=if(canRetry)View.VISIBLE else View.GONE
        retry.text=if(needsKey)"Informar chave" else "Tentar novamente"
    }
    private fun updateNav(){
        titleText.text=runCatching{val a=JSONArray(paths[index]);a.getString(a.length()-1)}.getOrDefault("")
        count.text=(index+1).toString()+" de "+paths.size
        prev.isEnabled=!busy&&index>0;next.isEnabled=!busy&&index<paths.lastIndex
        queue.isEnabled=!busy;trash.isEnabled=!busy&&file!=null
        info.isEnabled=!busy&&file!=null;menu.isEnabled=!busy
        listOf(prev,next,queue,trash,info,menu).forEach{it.alpha=if(it.isEnabled)1f else .4f}
    }
    private fun releasePlayer(){
        video.player=null;player?.release();player=null
    }
    private fun clearImage(){
        (image.drawable as? Animatable)?.stop();image.setImageDrawable(null);image.reset()
    }
    private fun load(key:String?=null){
        if(dead||paths.isEmpty()){finish();return}
        val token=++generation
        releasePlayer();clearImage();image.visibility=View.GONE;video.visibility=View.GONE
        file=null;isVideo=false;needsKey=false;busy=false
        setChrome(true);updateNav();setStatus("Carregando…")
        val path=paths[index]
        executor.execute{
            var f:File?=null
            var drawable:Drawable?=null
            var movie=false
            var failure:Exception?=null
            try{
                val resolved=session.bridge.viewerFile(path)
                f=resolved
                movie=session.bridge.viewerType(resolved)=="video"
                if(!movie)drawable=decode(resolved,key)
            }catch(e:Exception){failure=e}
            catch(e:OutOfMemoryError){failure=IllegalStateException("Imagem grande demais para a memória disponível.")}
            runOnUiThread{
                if(dead||token!=generation)return@runOnUiThread
                file=f;isVideo=movie;updateNav()
                if(failure!=null){
                    needsKey=f?.let{it.extension.lowercase() in setOf("rpgmvp","png_")&&!PandoraRpgImage.isPlainPng(it)}==true
                    setStatus(if(needsKey)"Recurso RPG Maker protegido. Informe a chave legítima do projeto." else failure?.message?:"Formato indisponível.",true)
                }else if(movie&&f!=null)openVideo(f!!)
                else if(drawable!=null){
                    image.setImageDrawable(drawable);image.visibility=View.VISIBLE;image.reset()
                    (drawable as? Animatable)?.start();setStatus("")
                }else setStatus("Não foi possível decodificar a imagem.",true)
            }
        }
    }
    private fun decode(f:File,key:String?):Drawable{
        val ext=f.extension.lowercase()
        if(ext in setOf("svg","svgz")){
            val svg=SVG.getFromInputStream(PandoraSvgPreview.sanitized(f).inputStream())
            var w=svg.documentWidth;var h=svg.documentHeight
            if(!w.isFinite()||w<=0||!h.isFinite()||h<=0){
                val box=svg.documentViewBox;w=box?.width()?:1024f;h=box?.height()?:1024f
            }
            val factor=min(1f,3072f/max(1f,max(w,h)))
            val width=max(1,(w*factor).toInt());val height=max(1,(h*factor).toInt())
            val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawPicture(svg.renderToPicture(width,height))
            return BitmapDrawable(resources,bitmap)
        }
        val src=when(ext){
            "psd","psb"->ImageDecoder.createSource(java.nio.ByteBuffer.wrap(PandoraPsdPreview.png(f,3000)))
            "rpgmvp","png_"->ImageDecoder.createSource(java.nio.ByteBuffer.wrap(session.bridge.viewerRpg(f,key)))
            else->ImageDecoder.createSource(f)
        }
        return ImageDecoder.decodeDrawable(src){decoder,metadata,_->
            val w=metadata.size.width;val h=metadata.size.height
            val limit=if(metadata.isAnimated)1920 else 4096
            val factor=min(1.0,min(limit.toDouble()/max(w,h),sqrt(12_000_000.0/(w.toDouble()*h))))
            if(factor<1.0)decoder.setTargetSize(max(1,(w*factor).toInt()),max(1,(h*factor).toInt()))
        }
    }
    private fun openVideo(f:File){
        video.visibility=View.VISIBLE;setStatus("")
        try{
            val p=ExoPlayer.Builder(this).setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build()
            player=p;video.player=p
            p.addListener(object:Player.Listener{
                override fun onPlayerError(error:PlaybackException){
                    if(player!==p)return
                    setStatus("Não foi possível reproduzir este formato ou codec. Use Abrir com ou tente novamente.",true)
                    video.hideController();setChrome(true)
                }
                override fun onPlaybackStateChanged(state:Int){
                    if(player!==p)return
                    if(state==Player.STATE_ENDED){video.showController();setChrome(true)}
                    if(state==Player.STATE_READY)setStatus("")
                }
            })
            p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
            p.prepare();p.playWhenReady=true
        }catch(e:Exception){releasePlayer();setStatus(e.message?:"Reprodução indisponível.",true)}
    }
    private fun askKey(){
        val input=EditText(this).apply{hint="32 dígitos hexadecimais";isSingleLine=true;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD}
        AlertDialog.Builder(this).setTitle("Chave RPG Maker").setView(input)
            .setNegativeButton("Cancelar",null).setPositiveButton("Abrir"){_,_->load(input.text.toString().trim())}.show()
    }
    private fun move(delta:Int){if(!busy&&(index+delta) in paths.indices){index+=delta;load()}}
    private fun setChrome(show:Boolean){
        chrome=show
        header.visibility=if(show)View.VISIBLE else View.INVISIBLE
        footer.visibility=if(show)View.VISIBLE else View.INVISIBLE
    }
    private fun showQueue(){
        if(busy)return
        val labels=paths.mapIndexed{i,path->
            val a=JSONArray(path);val n=a.getString(a.length()-1)
            val folder=(1 until a.length()-1).joinToString("/"){a.getString(it)}
            (i+1).toString()+". "+n+if(folder.isNotBlank())"  •  "+folder else ""
        }.toTypedArray()
        val dialog=AlertDialog.Builder(this).setTitle("Imagens e vídeos · "+paths.size)
            .setSingleChoiceItems(labels,index){d,which->d.dismiss();if(which!=index){index=which;load()}}
            .setNegativeButton("Voltar",null).create()
        dialog.show();dialog.listView.setSelection(index)
    }
    private fun confirmTrash(){
        val f=file?:return
        if(busy)return
        AlertDialog.Builder(this).setTitle("Mover para a lixeira?")
            .setMessage(f.name+"\n\nO arquivo poderá ser restaurado na lixeira do Pandora.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Mover"){_,_->
                val path=paths[index];val oldIndex=index;busy=true;++generation
                releasePlayer();clearImage();updateNav();setStatus("Movendo para a lixeira…")
                executor.execute{
                    val result=runCatching{session.bridge.viewerTrash(path)}
                    runOnUiThread{
                        if(dead)return@runOnUiThread
                        busy=false
                        if(result.getOrNull()?.succeeded==1){
                            paths.removeAt(oldIndex)
                            if(paths.isEmpty()){finish();return@runOnUiThread}
                            index=min(oldIndex,paths.lastIndex);load()
                        }else{
                            Toast.makeText(this,result.getOrNull()?.summary("movido(s)")?:result.exceptionOrNull()?.message?:"Falha na lixeira.",Toast.LENGTH_LONG).show()
                            load()
                        }
                    }
                }
            }.show()
    }
    private fun showInfo(){
        val f=file?:return
        val size=if(isVideo)player?.videoSize?.let{it.width.toString()+" × "+it.height}else image.drawable?.let{it.intrinsicWidth.toString()+" × "+it.intrinsicHeight+" (prévia)"}
        val duration=player?.duration?.takeIf{it>=0}?.let{(it/60000).toString()+" min "+(it/1000%60)+" s"}
        val text=listOfNotNull(f.name,"Formato: "+f.extension.uppercase(),"Tamanho: "+android.text.format.Formatter.formatFileSize(this,f.length()),size?.let{"Resolução: "+it},duration?.let{"Duração: "+it},"Modificado: "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(f.lastModified())),f.absolutePath)
        AlertDialog.Builder(this).setTitle("Propriedades").setMessage(text.joinToString("\n\n")).setPositiveButton("OK",null).show()
    }
    private fun external(share:Boolean){
        val f=file?:return
        runCatching{
            val uri=FileProvider.getUriForFile(this,packageName+".files",f)
            val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase())?:if(isVideo)"video/*" else "image/*"
            val i=if(share)Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri) else Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime)
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(i,if(share)"Compartilhar" else "Abrir com"))
        }.onFailure{Toast.makeText(this,"Não foi possível abrir o arquivo.",Toast.LENGTH_SHORT).show()}
    }
    private fun showMenu(){
        if(busy)return
        val popup=PopupMenu(this,menu)
        val actions=linkedMapOf<String,()->Unit>("Girar tela" to {rotateScreen()},"Compartilhar" to {external(true)},"Abrir com" to {external(false)})
        if(isVideo){
            actions["Velocidade"]={showSpeed()}
            actions["Repetir vídeo"]={player?.let{p->p.repeatMode=if(p.repeatMode==Player.REPEAT_MODE_ONE)Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE;Toast.makeText(this,if(p.repeatMode==Player.REPEAT_MODE_ONE)"Repetição ativada" else "Repetição desativada",Toast.LENGTH_SHORT).show()}}
            actions["Janela pequena"]={enterPip()}
        }else{
            actions["Girar imagem"]={image.rotateImage()}
            actions["Restaurar zoom"]={image.resetZoom()}
        }
        actions.keys.forEach{popup.menu.add(it)}
        popup.setOnMenuItemClickListener{actions[it.title.toString()]?.invoke();true};popup.show()
    }
    private fun showSpeed(){
        val p=player?:return
        val rates=floatArrayOf(.5f,.75f,1f,1.25f,1.5f,1.75f,2f)
        AlertDialog.Builder(this).setTitle("Velocidade de reprodução")
            .setSingleChoiceItems(rates.map{it.toString()+"×"}.toTypedArray(),rates.indexOfFirst { it == p.playbackParameters.speed }){d,i->
                runCatching{p.setPlaybackSpeed(rates[i])}.onFailure{Toast.makeText(this,"Velocidade indisponível.",Toast.LENGTH_SHORT).show()};d.dismiss()
            }.setNegativeButton("Voltar",null).show()
    }
    private fun rotateScreen(){
        requestedOrientation=if(resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE)ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    private fun enterPip(){
        val p=player?:return
        if(!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)){
            Toast.makeText(this,"Janela pequena indisponível.",Toast.LENGTH_SHORT).show();return
        }
        val s=p.videoSize;val ratio=if(s.width>0&&s.height>0)(s.width.toDouble()/s.height).coerceIn(1.0/2.39,2.39)else 16.0/9.0
        val ok=runCatching{enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational((ratio*10000).toInt(),10000)).build())}.getOrDefault(false)
        if(!ok)Toast.makeText(this,"Janela pequena indisponível.",Toast.LENGTH_SHORT).show()
    }
    override fun onPictureInPictureModeChanged(active:Boolean,config:Configuration){
        super.onPictureInPictureModeChanged(active,config);pip=active
        if(!::header.isInitialized)return
        header.visibility=if(pip)View.GONE else View.VISIBLE
        footer.visibility=if(pip)View.GONE else View.VISIBLE
        video.useController=!pip
        if(pip)video.hideController()else{chrome=true;video.showController()}
    }
    override fun dispatchTouchEvent(e:MotionEvent):Boolean{
        if(::stage.isInitialized&&!busy&&!pip){
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    val location=IntArray(2);stage.getLocationOnScreen(location)
                    startX=e.rawX;startY=e.rawY
                    swipe=startY>=location[1]+dp(12)&&startY<location[1]+stage.height-dp(if(isVideo)130 else 12)&&
                        ((!isVideo&&image.visibility==View.VISIBLE&&!image.zoomed)||(isVideo&&video.visibility==View.VISIBLE))
                }
                MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_CANCEL->swipe=false
                MotionEvent.ACTION_UP->{
                    val x=e.rawX-startX;val y=e.rawY-startY
                    if(swipe&&abs(x)>dp(72)&&abs(x)>abs(y)*1.5f){
                        val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL;super.dispatchTouchEvent(cancel);cancel.recycle()
                        move(if(x<0)1 else -1);swipe=false;return true
                    }
                    swipe=false
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }
    override fun onStop(){
        if(!isInPictureInPictureMode){resumeVideo=player?.playWhenReady==true;player?.pause();if(::image.isInitialized)(image.drawable as? Animatable)?.stop()}
        super.onStop()
    }
    override fun onStart(){
        super.onStart()
        if(resumeVideo){player?.play();resumeVideo=false}
        if(::image.isInitialized)(image.drawable as? Animatable)?.start()
    }
    override fun onDestroy(){
        dead=true;++generation;executor.shutdownNow()
        if(::video.isInitialized)releasePlayer()
        if(::image.isInitialized)clearImage()
        super.onDestroy()
    }
}

private class MediaZoomView(context:android.content.Context):ImageView(context){
    private var zoom=1f;private var angle=0f;private var dx=0f;private var dy=0f
    val zoomed:Boolean get()=zoom>1.01f
    var onTap:(()->Unit)?=null
    private val scaling=ScaleGestureDetector(context,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
        override fun onScale(d:ScaleGestureDetector):Boolean{
            val old=zoom;zoom=(zoom*d.scaleFactor).coerceIn(1f,6f)
            val ratio=zoom/old
            dx=(dx-(d.focusX-width/2f))*ratio+(d.focusX-width/2f)
            dy=(dy-(d.focusY-height/2f))*ratio+(d.focusY-height/2f)
            applyMatrix();return true
        }
    })
    private val gestures=GestureDetector(context,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onSingleTapConfirmed(e:MotionEvent):Boolean{performClick();return true}
        override fun onDoubleTap(e:MotionEvent):Boolean{if(zoomed)resetZoom()else{zoom=2.5f;applyMatrix()};return true}
        override fun onScroll(e1:MotionEvent?,e2:MotionEvent,distanceX:Float,distanceY:Float):Boolean{
            if(zoomed&&!scaling.isInProgress){dx-=distanceX;dy-=distanceY;applyMatrix()};return true
        }
    })
    init{scaleType=ScaleType.MATRIX;isClickable=true;contentDescription="Imagem; toque duplo ou pinça para ampliar"}
    override fun performClick():Boolean{super.performClick();onTap?.invoke();return true}
    fun resetZoom(){zoom=1f;dx=0f;dy=0f;applyMatrix()}
    fun reset(){angle=0f;resetZoom()}
    fun rotateImage(){angle=(angle+90f)%360f;resetZoom()}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){super.onSizeChanged(w,h,oldw,oldh);applyMatrix()}
    override fun onTouchEvent(e:MotionEvent):Boolean{scaling.onTouchEvent(e);gestures.onTouchEvent(e);return true}
    private fun applyMatrix(){
        val d=drawable?:return
        val w=d.intrinsicWidth.toFloat();val h=d.intrinsicHeight.toFloat()
        if(w<=0||h<=0||width<=0||height<=0)return
        val rotated=angle%180f!=0f;val rw=if(rotated)h else w;val rh=if(rotated)w else h
        val scale=min(width/rw,height/rh)*zoom
        val mx=max(0f,(rw*scale-width)/2);val my=max(0f,(rh*scale-height)/2)
        dx=dx.coerceIn(-mx,mx);dy=dy.coerceIn(-my,my)
        imageMatrix=Matrix().apply{postTranslate(-w/2,-h/2);postRotate(angle);postScale(scale,scale);postTranslate(width/2f+dx,height/2f+dy)}
    }
}
