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
import android.os.Handler
import android.os.Looper
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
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
    private lateinit var controls:LinearLayout
    private lateinit var transport:LinearLayout
    private lateinit var seek:SeekBar
    private lateinit var play:Button
    private lateinit var rewind:Button
    private lateinit var forward:Button
    private lateinit var elapsed:TextView
    private lateinit var duration:TextView
    private lateinit var fullscreen:Button
    private lateinit var feedback:TextView
    private lateinit var orientationButton:Button
    private lateinit var animationButton:Button
    private lateinit var thumbnails:LinearLayout
    private lateinit var thumbScroll:HorizontalScrollView
    private lateinit var neighbor:ImageView
    private lateinit var loadingPreview:ImageView
    private lateinit var unlock:Button
    private var locked=false
    private var verticalGesture=false
    private var verticalBrightness=false
    private var brightnessStart=.5f
    private var volumeStart=0
    private var autoNext=false
    private var rememberPosition=true
    private var lightTheme=false
    private var lastSavedAt=0L
    private val playbackPrefs by lazy{getSharedPreferences("pandora.playback.v2",MODE_PRIVATE)}
    private val audioManager by lazy{getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager}
    private val loadingNotice=Runnable{if(!dead&&file==null&&loadingPreview.visibility!=View.VISIBLE)setStatus("Carregando…")}
    private val previewWorker=Executors.newSingleThreadExecutor()
    private val previewCache=object:android.util.LruCache<String,Bitmap>(8*1024*1024){
        override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
    }
    private val previewPending=mutableSetOf<String>()
    private val thumbnailViews=mutableMapOf<String,ImageView>()
    private var thumbGeneration=0
    private var pageDragging=false
    private var pageSettling=false
    private var pageDelta=0
    private var lastListPath:String?=null
    private var listKey=""
    private var pendingSeekDirection=0
    private var pendingSeekMessageAt=0L
    private var videoZoom=1f
    private var videoX=0f
    private var videoY=0f
    private var videoPinching=false
    private var animationPaused=false
    private var videoFit=androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
    private val ui=Handler(Looper.getMainLooper())
    private var draggingSeek=false
    private var startSeek=0L
    private var pendingSeek:Long?=null
    private var pendingSeekTime=0L
    private var gestureAllowed=false
    private val autoHide=Runnable { if(!busy&&!draggingSeek&&player?.isPlaying==true)setChrome(false) }
    private val clearFeedback=Runnable { if(::feedback.isInitialized)feedback.visibility=View.GONE }
    private val tick=object:Runnable{
        override fun run(){if(dead)return;updateTransport();if(android.os.SystemClock.elapsedRealtime()-lastSavedAt>5000){lastSavedAt=android.os.SystemClock.elapsedRealtime();savePosition()};ui.postDelayed(this,200)}
    }
    private lateinit var status:LinearLayout
    private lateinit var message:TextView
    private lateinit var retry:Button
    private val executor=Executors.newSingleThreadExecutor()
    private val paths=mutableListOf<String>()
    private var index=0
    @Volatile private var generation=0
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
    private val panelColor=0xe6302a25.toInt()
    private val ink=0xffdcc8a8.toInt()
    private val accent=0xffb59a76.toInt()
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
        setShadowLayer(dp(2).toFloat(),0f,1f,Color.BLACK)
        setTextColor(ink);setPadding(dp(8),0,dp(8),0)
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33e4d0b0), GradientDrawable().apply{setColor(0x00504b42);cornerRadius=dp(8).toFloat()}, GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(8).toFloat()})
        minWidth=dp(44);minimumWidth=dp(44);minHeight=dp(44);minimumHeight=dp(44)
        setOnClickListener{click()}
    }
    private fun iconButton(resource:Int,description:String,click:()->Unit):Button{
        return MediaIconButton(this,resource,ink).apply{
            contentDescription=description;setOnClickListener{click()}
            minWidth=dp(44);minimumWidth=dp(44);minHeight=dp(44);minimumHeight=dp(44)
            background=RippleDrawable(android.content.res.ColorStateList.valueOf(0x44dcc8a8),
                ColorDrawable(Color.TRANSPARENT),GradientDrawable().apply{setColor(Color.WHITE);cornerRadius=dp(10).toFloat()})
        }
    }
    override fun onCreate(state:Bundle?){
        lightTheme=getSharedPreferences("pandora.appearance",MODE_PRIVATE).getString("theme","dark")=="light"
        if(lightTheme)setTheme(R.style.PandoraViewerLightTheme)
        super.onCreate(state)
        autoNext=playbackPrefs.getBoolean("autoNext",false)
        rememberPosition=playbackPrefs.getBoolean("remember",true)
        volumeControlStream=android.media.AudioManager.STREAM_MUSIC
        val value=PandoraMediaSessions.take(intent.getStringExtra("session").orEmpty())
        if(value==null){Toast.makeText(this,"Abra a mídia novamente.",Toast.LENGTH_SHORT).show();finish();return}
        session=value;paths.addAll(value.paths);index=value.index
        listKey=UUID.nameUUIDFromBytes(paths.joinToString("\u0000").toByteArray(Charsets.UTF_8)).toString()
        lastListPath=getSharedPreferences("pandora.media.queue",MODE_PRIVATE).getString(listKey,null)
        window.statusBarColor=Color.BLACK;window.navigationBarColor=Color.BLACK
        WindowCompat.setDecorFitsSystemWindows(window,false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        image=MediaZoomView(this).apply{visibility=View.GONE;onTap={setChrome(!chrome)}}
        neighbor=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(Color.BLACK);visibility=View.GONE}
        stage.addView(neighbor,FrameLayout.LayoutParams(-1,-1))
        stage.addView(image,FrameLayout.LayoutParams(-1,-1))
        video=layoutInflater.inflate(R.layout.pandora_video_surface,stage,false) as PlayerView
        video.apply{
            visibility=View.GONE;useController=false
            setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
            setShutterBackgroundColor(Color.BLACK)
        }
        stage.addView(video,FrameLayout.LayoutParams(-1,-1))
        loadingPreview=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(Color.BLACK);visibility=View.GONE}
        stage.addView(loadingPreview,FrameLayout.LayoutParams(-1,-1))
        val videoTouch=View(this).apply{
            contentDescription="Vídeo; pinça para ampliar, toque para controles, toque duplo lateral para buscar"
            isClickable=true
        }
        val videoScale=ScaleGestureDetector(this,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
            override fun onScaleBegin(d:ScaleGestureDetector):Boolean{
                videoPinching=true;swipe=false;return true
            }
            override fun onScale(d:ScaleGestureDetector):Boolean{
                val old=videoZoom
                videoZoom=(old*d.scaleFactor).coerceIn(1f,5f)
                val ratio=videoZoom/old
                val fx=d.focusX-stage.width/2f;val fy=d.focusY-stage.height/2f
                videoX=(videoX-fx)*ratio+fx;videoY=(videoY-fy)*ratio+fy
                applyVideoZoom();return true
            }
        })
        videoScale.isQuickScaleEnabled=false
        val videoGestures=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:MotionEvent)=true
            override fun onSingleTapConfirmed(e:MotionEvent):Boolean{if(!videoPinching)setChrome(!chrome);return true}
            override fun onScroll(e1:MotionEvent?,e2:MotionEvent,distanceX:Float,distanceY:Float):Boolean{
                if(videoZoom>1.01f&&!videoPinching&&!videoScale.isInProgress){
                    swipe=false;videoX-=distanceX;videoY-=distanceY;applyVideoZoom();return true
                }
                return false
            }
            override fun onDoubleTap(e:MotionEvent):Boolean{
                if(videoPinching)return true
                if(videoZoom>1.01f){resetVideoZoom();return true}
                when{
                    e.x<videoTouch.width*.33f->seekBy(-10000)
                    e.x>videoTouch.width*.67f->seekBy(10000)
                    else->togglePlayback()
                }
                return true
            }
        })
        videoTouch.setOnTouchListener{_,event->
            if(!isVideo)false else{
                if(event.actionMasked==MotionEvent.ACTION_DOWN)videoPinching=false
                if(event.pointerCount>1&&!videoPinching){
                    videoPinching=true;swipe=false
                    val cancel=MotionEvent.obtain(event);cancel.action=MotionEvent.ACTION_CANCEL
                    videoGestures.onTouchEvent(cancel);cancel.recycle()
                }
                videoScale.onTouchEvent(event)
                if(!videoPinching)videoGestures.onTouchEvent(event)
                true
            }
        }
        stage.addView(videoTouch,FrameLayout.LayoutParams(-1,-1))
        // Transparent layer is not allowed to consume image gestures.
        videoTouch.visibility=View.GONE
        video.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->
            videoTouch.visibility=if(video.visibility==View.VISIBLE)View.VISIBLE else View.GONE
            applyVideoZoom()
        }
        videoTouch.tag="videoTouch"
        status=row(false).apply{gravity=Gravity.CENTER;setPadding(dp(24),dp(16),dp(24),dp(16))}
        message=label("",14f).apply{gravity=Gravity.CENTER}
        retry=button("Tentar novamente"){if(needsKey)askKey() else load()}
        status.addView(message);status.addView(retry)
        stage.addView(status,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        feedback=label("",15f).apply{gravity=Gravity.CENTER;setPadding(dp(16),dp(10),dp(16),dp(10));visibility=View.GONE
            background=GradientDrawable().apply{setColor(panelColor);cornerRadius=dp(12).toFloat()}}
        stage.addView(feedback,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        header=row(true).apply{setBackgroundColor(Color.TRANSPARENT);setPadding(dp(4),0,dp(4),0)}
        header.addView(iconButton(R.drawable.mv_back,"Voltar"){if(!busy)finish()},LinearLayout.LayoutParams(dp(44),dp(48)))
        val titles=row(false)
        titleText=label("",14f).apply{maxLines=1;isSingleLine=true;ellipsize=android.text.TextUtils.TruncateAt.END;setShadowLayer(3f,0f,1f,Color.BLACK)}
        count=label("",11f).apply{setTextColor(0xffb6a996.toInt());setShadowLayer(3f,0f,1f,Color.BLACK)}
        titles.addView(titleText);titles.addView(count)
        header.addView(titles,LinearLayout.LayoutParams(0,dp(48),1f))
        fullscreen=iconButton(R.drawable.mv_fullscreen,"Tela inteira"){setChrome(false)};header.addView(fullscreen,LinearLayout.LayoutParams(dp(44),dp(48)))
        orientationButton=iconButton(R.drawable.mv_rotate,"Alternar retrato e paisagem"){rotateScreen()}
        header.addView(orientationButton,LinearLayout.LayoutParams(dp(44),dp(48)))
        info=iconButton(R.drawable.mv_info,"Propriedades"){showInfo()};header.addView(info,LinearLayout.LayoutParams(dp(44),dp(48)))
        menu=iconButton(R.drawable.mv_more,"Mais opções"){showMenu()};header.addView(menu,LinearLayout.LayoutParams(dp(44),dp(48)))
        stage.addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
        controls=row(false).apply{setBackgroundColor(Color.TRANSPARENT)}
        transport=row(false).apply{visibility=View.GONE;setPadding(dp(8),dp(2),dp(8),0)}
        val progress=row(true)
        elapsed=label("0:00",11f);duration=label("0:00",11f)
        seek=SeekBar(this).apply{
            max=1000;progressTintList=android.content.res.ColorStateList.valueOf(accent)
            thumbTintList=android.content.res.ColorStateList.valueOf(ink)
            contentDescription="Posição da reprodução"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(bar:SeekBar){
                    draggingSeek=true;startSeek=player?.currentPosition?:0L;ui.removeCallbacks(autoHide)
                }
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){
                    val d=player?.duration?:C.TIME_UNSET
                    if(fromUser&&d>0)elapsed.text=time(d*value/1000)
                }
                override fun onStopTrackingTouch(bar:SeekBar){
                    val p=player
                    if(p!=null&&p.duration>0)seekTo(p.duration*bar.progress/1000)
                    draggingSeek=false;scheduleHide();updateTransport()
                }
            })
        }
        progress.addView(elapsed);progress.addView(seek,LinearLayout.LayoutParams(0,dp(36),1f));progress.addView(duration)
        transport.addView(progress)
        val playback=row(true).apply{gravity=Gravity.CENTER}
        rewind=iconButton(R.drawable.mv_rewind,"Retroceder 10 segundos"){seekBy(-10000)}
        play=iconButton(R.drawable.mv_play,"Reproduzir ou pausar"){togglePlayback()}
        forward=iconButton(R.drawable.mv_forward,"Avançar 10 segundos"){seekBy(10000)}
        playback.addView(rewind,LinearLayout.LayoutParams(0,dp(44),1f))
        playback.addView(play,LinearLayout.LayoutParams(0,dp(44),1f))
        playback.addView(forward,LinearLayout.LayoutParams(0,dp(44),1f))
        transport.addView(playback);controls.addView(transport)
        footer=row(true).apply{setPadding(dp(5),0,dp(5),0)}
        prev=iconButton(R.drawable.mv_previous,"Mídia anterior"){move(-1)}
        next=iconButton(R.drawable.mv_next,"Próxima mídia"){move(1)}
        queue=iconButton(R.drawable.mv_list,"Lista de imagens e vídeos"){showQueue()}
        trash=iconButton(R.drawable.mv_trash,"Mover para a lixeira"){confirmTrash()}
        footer.addView(prev,LinearLayout.LayoutParams(dp(48),dp(46)))
        footer.addView(queue,LinearLayout.LayoutParams(0,dp(46),1f))
        footer.addView(trash,LinearLayout.LayoutParams(0,dp(46),1f))
        footer.addView(next,LinearLayout.LayoutParams(dp(48),dp(46)))
        animationButton=button("Pausar animação","Pausar ou reproduzir imagem animada"){toggleAnimation()}
        animationButton.visibility=View.GONE
        controls.addView(animationButton,LinearLayout.LayoutParams(-1,dp(44)))
        thumbScroll=HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false;setFillViewport(true);clipToPadding=false
        }
        thumbnails=row(true).apply{gravity=Gravity.CENTER;setPadding(dp(4),dp(2),dp(4),dp(2))}
        thumbScroll.addView(thumbnails,android.widget.FrameLayout.LayoutParams(-2,-1))
        controls.addView(thumbScroll,LinearLayout.LayoutParams(-1,dp(49)))
        controls.addView(footer)
        stage.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        unlock=iconButton(R.drawable.mv_lock,"Desbloquear controles"){setLocked(false)}
        unlock.visibility=View.GONE
        stage.addView(unlock,FrameLayout.LayoutParams(dp(52),dp(52),Gravity.CENTER))
        setContentView(stage)
        stage.setOnApplyWindowInsetsListener{_,insets->
            val i=WindowInsetsCompat.toWindowInsetsCompat(insets,stage)
                .getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(dp(4)+i.left,i.top,dp(4)+i.right,0)
            controls.setPadding(i.left,0,i.right,i.bottom)
            insets
        }
        stage.requestApplyInsets()
        ui.post(tick)
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){if(!busy){if(locked)setLocked(false)else if(!chrome)setChrome(true)else finish()}}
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
        ui.removeCallbacks(autoHide);pendingSeek=null;draggingSeek=false
        savePosition()
        video.player=null;player?.release();player=null;resetVideoZoom()
    }
    private fun clearImage(){
        (image.drawable as? Animatable)?.stop();image.setImageDrawable(null);image.reset()
    }
    private fun load(key:String?=null){
        if(dead||paths.isEmpty()){finish();return}
        val token=++generation
        ui.removeCallbacks(loadingNotice)
        val target=paths[index]
        val bitmap=previewCache.get(target)
        loadingPreview.setImageBitmap(bitmap);loadingPreview.visibility=if(bitmap!=null)View.VISIBLE else View.GONE
        releasePlayer();clearImage();image.visibility=View.GONE;video.visibility=View.GONE
        stage.findViewWithTag<View>("videoTouch")?.visibility=View.GONE;transport.visibility=View.GONE
        feedback.visibility=View.GONE
        animationButton.visibility=View.GONE;animationPaused=false
        file=null;isVideo=false;needsKey=false;busy=false
        resetPageDrag();setChrome(chrome);updateNav();renderThumbnails();setStatus("")
        ui.postDelayed(loadingNotice,350)
        val path=paths[index]
        getSharedPreferences("pandora.media.queue",MODE_PRIVATE).edit().putString(listKey,path).apply()
        executor.execute{
            if(token!=generation)return@execute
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
                ui.removeCallbacks(loadingNotice)
                if(failure!=null){
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    needsKey=f?.let{it.extension.lowercase() in setOf("rpgmvp","png_")&&!PandoraRpgImage.isPlainPng(it)}==true
                    setStatus(if(needsKey)"Recurso RPG Maker protegido. Informe a chave legítima do projeto." else failure?.message?:"Formato indisponível.",true)
                }else if(movie&&f!=null)openVideo(f!!)
                else if(drawable!=null){
                    image.setImageDrawable(drawable);image.visibility=View.VISIBLE;image.reset()
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    (drawable as? Animatable)?.start()
                    animationButton.visibility=if(drawable is AnimatedImageDrawable)View.VISIBLE else View.GONE
                    animationButton.text="Pausar animação"
                    image.alpha=1f;setStatus("")
                }else{loadingPreview.visibility=View.GONE;setStatus("Não foi possível decodificar a imagem.",true)}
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
        video.visibility=View.VISIBLE;video.resizeMode=videoFit
        stage.findViewWithTag<View>("videoTouch")?.visibility=View.VISIBLE;transport.visibility=View.VISIBLE;setStatus("")
        try{
            val p=ExoPlayer.Builder(this).setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build()
            p.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
            player=p;video.player=p
            p.addListener(object:Player.Listener{
                override fun onPlayerError(error:PlaybackException){
                    if(player!==p)return
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    setStatus("Não foi possível reproduzir este formato ou codec. Use Abrir com ou tente novamente.",true)
                    setChrome(true)
                }
                override fun onPlaybackStateChanged(state:Int){
                    if(player!==p)return
                    if(state==Player.STATE_ENDED){
                        savePosition()
                        if(autoNext&&!locked&&!pip&&p.repeatMode!=Player.REPEAT_MODE_ONE){
                            val target=(index+1..paths.lastIndex).firstOrNull{isVideoPath(paths[it])}
                            if(target!=null){selectIndex(target);return}
                        }
                        setChrome(true)
                    }
                    if(state==Player.STATE_READY){setStatus("");scheduleHide()}
                    updateTransport()
                }
                override fun onRenderedFirstFrame(){if(player===p){loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)}}
                override fun onIsPlayingChanged(isPlaying:Boolean){if(player===p){updateTransport();scheduleHide()}}
                override fun onVideoSizeChanged(videoSize:androidx.media3.common.VideoSize){if(player===p)applyVideoZoom()}
                override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
                    if(player===p){if(reason!=Player.DISCONTINUITY_REASON_SEEK)pendingSeek=null;updateTransport()}
                }
            })
            val resume=if(rememberPosition)playbackPrefs.getLong(positionKey(f),0L)else 0L
            p.setMediaItem(MediaItem.fromUri(Uri.fromFile(f)),resume.coerceAtLeast(0L))
            p.prepare();p.playWhenReady=true;updateTransport()
        }catch(e:Exception){loadingPreview.visibility=View.GONE;releasePlayer();setStatus(e.message?:"Reprodução indisponível.",true)}
    }
    private fun askKey(){
        val input=EditText(this).apply{hint="32 dígitos hexadecimais";isSingleLine=true;inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD}
        AlertDialog.Builder(this).setTitle("Chave RPG Maker").setView(input)
            .setNegativeButton("Cancelar",null).setPositiveButton("Abrir"){_,_->load(input.text.toString().trim())}.show()
    }
    private fun move(delta:Int){if(!busy&&!pageSettling&&(index+delta) in paths.indices){index+=delta;load()}}
    private fun selectIndex(target:Int){
        if(!busy&&!pageSettling&&target in paths.indices&&target!=index){index=target;load()}
    }
    private fun isVideoPath(path:String):Boolean{
        val a=JSONArray(path)
        return a.getString(a.length()-1).substringAfterLast('.').lowercase() in
            setOf("mp4","m4v","mkv","mov","avi","webm","wmv","flv","f4v","mpeg","mpg","3gp","3g2","ts","mts","m2ts","vob","ogv","asf","rm","rmvb")
    }
    private fun requestPreview(path:String){
        if(previewCache.get(path)!=null||!previewPending.add(path))return
        previewWorker.execute{
            val bitmap=try{session.bridge.viewerThumbnail(path)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
            ui.post{
                if(dead)return@post
                previewPending.remove(path)
                if(bitmap!=null){
                    previewCache.put(path,bitmap)
                    thumbnailViews[path]?.apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.CENTER_CROP}
                    if(file==null&&paths.getOrNull(index)==path){loadingPreview.setImageBitmap(bitmap);loadingPreview.visibility=View.VISIBLE;setStatus("")}
                    if(pageDragging&&paths.getOrNull(index+pageDelta)==path)neighbor.setImageBitmap(bitmap)
                }
            }
        }
    }
    private fun renderThumbnails(){
        if(!::thumbnails.isInitialized)return
        val stamp=++thumbGeneration
        thumbnails.removeAllViews();thumbnailViews.clear()
        // Keep the nearest previews warm first; the worker is separate from the full decoder.
        listOf(index-1,index+1,index).filter{it in paths.indices}.forEach{requestPreview(paths[it])}
        for(i in max(0,index-5)..min(paths.lastIndex,index+5)){
            val path=paths[i];val current=i==index
            val tile=FrameLayout(this).apply{
                contentDescription=(i+1).toString()+" de "+paths.size+" · "+JSONArray(path).let{it.getString(it.length()-1)}
                isClickable=true;isFocusable=true;setOnClickListener{selectIndex(i)}
                background=GradientDrawable().apply{setColor(0x80494137.toInt());cornerRadius=dp(5).toFloat();setStroke(dp(if(current)2 else 1),if(current)0xfff0dfbf.toInt()else 0xff67594a.toInt())}
                setPadding(dp(2),dp(2),dp(2),dp(2))
            }
            val thumb=ImageView(this).apply{
                scaleType=ImageView.ScaleType.CENTER_CROP
                val cached=previewCache.get(path)
                if(cached!=null)setImageBitmap(cached)
                else{setImageResource(if(isVideoPath(path))R.drawable.mv_video else R.drawable.mv_image);scaleType=ImageView.ScaleType.FIT_CENTER}
            }
            tile.addView(thumb,FrameLayout.LayoutParams(-1,-1));thumbnailViews[path]=thumb
            if(isVideoPath(path)){
                val badge=ImageView(this).apply{setImageResource(R.drawable.mv_play);setBackgroundColor(0x99000000.toInt());setPadding(dp(2),dp(2),dp(2),dp(2))}
                tile.addView(badge,FrameLayout.LayoutParams(dp(17),dp(17),Gravity.BOTTOM or Gravity.RIGHT))
            }
            thumbnails.addView(tile,LinearLayout.LayoutParams(dp(if(current)52 else 40),dp(42)).apply{setMargins(dp(2),0,dp(2),0)})
            requestPreview(path)
            if(current)thumbScroll.post{if(!dead&&stamp==thumbGeneration)thumbScroll.scrollTo(tile.left-(thumbScroll.width-tile.width)/2,0)}
        }
    }
    private fun resetPageDrag(){
        pageDragging=false;pageSettling=false;pageDelta=0
        if(::neighbor.isInitialized){neighbor.animate().cancel();neighbor.visibility=View.GONE;neighbor.translationX=0f;neighbor.setImageDrawable(null)}
        if(::image.isInitialized){image.animate().cancel();image.translationX=0f;image.alpha=1f}
        if(::video.isInitialized){video.animate().cancel();applyVideoZoom()}
    }
    private fun dragPage(dx:Float){
        val width=stage.width.toFloat().coerceAtLeast(1f)
        val delta=if(dx<0)1 else -1
        val target=paths.getOrNull(index+delta)
        val offset=if(target==null)dx*.18f else dx.coerceIn(-width,width)
        pageDragging=true;pageDelta=delta
        val current=if(isVideo)video else image
        current.translationX=offset
        if(target!=null){
            val bitmap=previewCache.get(target)
            neighbor.setImageBitmap(bitmap)
            neighbor.visibility=View.VISIBLE;neighbor.translationX=offset+delta*width
            requestPreview(target)
        }else neighbor.visibility=View.GONE
    }
    private fun finishPageDrag(commit:Boolean){
        val current=if(isVideo)video else image
        val delta=pageDelta
        pageDragging=false;pageSettling=true
        val width=stage.width.toFloat()
        val destination=if(commit)-delta*width else 0f
        neighbor.animate().translationX(if(commit)0f else delta*width).setDuration(125).start()
        current.animate().translationX(destination).setDuration(125).withEndAction{
            if(dead)return@withEndAction
            pageSettling=false
            if(commit&&index+delta in paths.indices){index+=delta;load()}else resetPageDrag()
        }.start()
    }
    private fun toggleAnimation(){
        val anim=image.drawable as? AnimatedImageDrawable?:return
        animationPaused=!animationPaused
        if(animationPaused)anim.stop()else anim.start()
        animationButton.text=if(animationPaused)"Reproduzir animação" else "Pausar animação"
    }
    private fun resetVideoZoom(){
        videoZoom=1f;videoX=0f;videoY=0f;videoPinching=false;applyVideoZoom()
    }
    private fun applyVideoZoom(){
        if(!::video.isInitialized||!::stage.isInitialized)return
        val w=stage.width.toFloat();val h=stage.height.toFloat()
        if(w<=0||h<=0)return
        val size=player?.videoSize
        var rw=w;var rh=h
        if(size!=null&&size.width>0&&size.height>0&&videoFit==androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT){
            val aspect=size.width*size.pixelWidthHeightRatio/size.height
            if(aspect.isFinite()&&aspect>0){
                if(w/h>aspect)rw=h*aspect else rh=w/aspect
            }
        }
        val mx=max(0f,(rw*videoZoom-w)/2f);val my=max(0f,(rh*videoZoom-h)/2f)
        videoX=videoX.coerceIn(-mx,mx);videoY=videoY.coerceIn(-my,my)
        video.scaleX=videoZoom;video.scaleY=videoZoom
        video.translationX=videoX;video.translationY=videoY
    }
    private fun showVideoFit(){
        val names=arrayOf("Ajustar à tela","Preencher (cortar bordas)","Esticar")
        val modes=intArrayOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL)
        AlertDialog.Builder(this).setTitle("Enquadramento do vídeo")
            .setSingleChoiceItems(names,modes.indexOfFirst{it==videoFit}){d,i->
                videoFit=modes[i];video.resizeMode=videoFit;resetVideoZoom();d.dismiss()
            }.setNegativeButton("Cancelar",null).show()
    }
    private fun time(ms:Long):String{
        val total=(ms.coerceAtLeast(0)/1000)
        return if(total>=3600)String.format(java.util.Locale.ROOT,"%d:%02d:%02d",total/3600,total/60%60,total%60)
        else String.format(java.util.Locale.ROOT,"%d:%02d",total/60,total%60)
    }
    private fun updateTransport(){
        if(!::seek.isInitialized)return
        val p=player
        val d=p?.duration?:C.TIME_UNSET
        val canSeek=p!=null&&d>0&&p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)
        seek.isEnabled=canSeek;rewind.isEnabled=canSeek;forward.isEnabled=canSeek
        play.isEnabled=p!=null
        (play as? MediaIconButton)?.setIcon(if(p?.isPlaying==true)R.drawable.mv_pause else R.drawable.mv_play)
        play.contentDescription=if(p?.isPlaying==true)"Pausar" else "Reproduzir"
        if(!draggingSeek){
            val actual=p?.currentPosition?:0L
            val now=android.os.SystemClock.elapsedRealtime()
            val requested=pendingSeek
            if(requested!=null&&(abs(actual-requested)<750||now-pendingSeekTime>1800))pendingSeek=null
            val pos=pendingSeek?:actual
            elapsed.text=time(pos);duration.text=if(d>0)time(d)else "–:–"
            seek.progress=if(d>0)((pos.coerceIn(0,d)*1000)/d).toInt() else 0
        }
    }
    private fun seekTo(target:Long){
        val p=player?:return
        if(!p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)||p.duration<=0){showSeekUnavailable();return}
        val clamped=target.coerceIn(0,p.duration)
        pendingSeek=clamped;pendingSeekTime=android.os.SystemClock.elapsedRealtime()
        p.seekTo(clamped);updateTransport()
    }
    private fun seekBy(delta:Long){
        val p=player?:return
        if(!p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)||p.duration<=0){showSeekUnavailable();return}
        val now=android.os.SystemClock.elapsedRealtime()
        val from=pendingSeek?.takeIf{now-pendingSeekTime<1800}?:p.currentPosition
        seekTo(from+delta)
        feedback.text=if(delta<0)"−10 s" else "+10 s"
        feedback.visibility=View.VISIBLE;ui.removeCallbacks(clearFeedback);ui.postDelayed(clearFeedback,650)
        scheduleHide()
    }
    private fun showSeekUnavailable(){
        feedback.text="Este vídeo não permite buscar a posição."
        feedback.visibility=View.VISIBLE;ui.removeCallbacks(clearFeedback);ui.postDelayed(clearFeedback,1800)
    }
    private fun togglePlayback(){
        val p=player?:return
        if(p.playbackState==Player.STATE_ENDED){p.seekTo(0);p.play()}
        else if(p.playWhenReady)p.pause()else p.play()
        updateTransport();scheduleHide()
    }
    private fun positionKey(f:File)="pos."+UUID.nameUUIDFromBytes((f.absolutePath+":"+f.lastModified()+":"+f.length()).toByteArray()).toString()
    private fun savePosition(){
        val p=player?:return
        val f=file?:return
        if(!rememberPosition||p.duration<=0)return
        val key=positionKey(f)
        val position=p.currentPosition
        val edit=playbackPrefs.edit()
        if(p.playbackState==Player.STATE_ENDED||position<3000||p.duration-position<2000)edit.remove(key)
        else edit.putLong(key,position)
        val keys=playbackPrefs.all.keys.filter{it.startsWith("pos.")&&it!=key}
        if(keys.size>199)keys.take(keys.size-199).forEach{edit.remove(it)}
        edit.apply()
    }
    private fun setLocked(value:Boolean){
        locked=value
        unlock.visibility=if(value&&!pip)View.VISIBLE else View.GONE
        if(value)setChrome(false)else setChrome(true)
    }
    private fun beginVertical(x:Float){
        verticalGesture=true;verticalBrightness=x<stage.width/2f
        val attrs=window.attributes
        brightnessStart=if(attrs.screenBrightness>=0)attrs.screenBrightness else runCatching{
            android.provider.Settings.System.getInt(contentResolver,android.provider.Settings.System.SCREEN_BRIGHTNESS)/255f
        }.getOrDefault(.5f)
        volumeStart=audioManager.getStreamVolume(android.media.AudioManager.STREAM_MUSIC)
        ui.removeCallbacks(autoHide)
    }
    private fun adjustVertical(dy:Float){
        val fraction=-dy/stage.height.coerceAtLeast(1).toFloat()
        if(verticalBrightness){
            val level=(brightnessStart+fraction*1.4f).coerceIn(.05f,1f)
            window.attributes=window.attributes.apply{screenBrightness=level}
            feedback.text="Brilho "+(level*100).toInt()+"%"
        }else{
            val stream=android.media.AudioManager.STREAM_MUSIC
            val maxVolume=audioManager.getStreamMaxVolume(stream).coerceAtLeast(1)
            val value=(volumeStart+fraction*maxVolume*1.4f).roundToInt().coerceIn(0,maxVolume)
            runCatching{audioManager.setStreamVolume(stream,value,0)}
            feedback.text="Volume "+(audioManager.getStreamVolume(stream)*100/maxVolume)+"%"
        }
        feedback.visibility=View.VISIBLE
        ui.removeCallbacks(clearFeedback);ui.postDelayed(clearFeedback,1000)
    }
    private fun scheduleHide(){
        ui.removeCallbacks(autoHide)
        if(chrome&&!locked&&!busy&&!draggingSeek&&player?.isPlaying==true)ui.postDelayed(autoHide,3500)
    }
    private fun setChrome(show:Boolean){
        chrome=show&&!locked
        val visible=if(chrome&&!pip)View.VISIBLE else View.GONE
        header.visibility=visible;controls.visibility=visible
        val system=WindowCompat.getInsetsController(window,stage)
        system.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(chrome&&!pip)system.show(WindowInsetsCompat.Type.systemBars())else system.hide(WindowInsetsCompat.Type.systemBars())
        scheduleHide()
    }
    private fun returnToExplorer(action:String){
        if(busy||file==null)return
        runCatching{session.bridge.viewerReturn(action,paths[index])}
            .onSuccess{finish()}
            .onFailure{Toast.makeText(this,it.message?:"Arquivo indisponível.",Toast.LENGTH_SHORT).show()}
    }
    private fun renameCurrent(){
        val f=file?:return
        if(busy)return
        val input=EditText(this).apply{
            setText(f.name);isSingleLine=true
            filters=arrayOf(android.text.InputFilter.LengthFilter(255))
            setSelection(0,f.name.lastIndexOf('.').takeIf{it>0}?:f.name.length)
        }
        val dialog=AlertDialog.Builder(this).setTitle("Renomear arquivo").setView(input)
            .setMessage("Mantenha a extensão original.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Renomear",null).create()
        dialog.setOnShowListener{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val newName=input.text.toString().trim()
                if(newName==f.name){dialog.dismiss();return@setOnClickListener}
                if(newName.isBlank()){input.error="Informe um nome.";return@setOnClickListener}
                val oldPath=paths[index];val oldIndex=index
                dialog.dismiss();busy=true;++generation;releasePlayer();clearImage();updateNav()
                setStatus("Renomeando…")
                executor.execute{
                    val result=runCatching{session.bridge.viewerRename(oldPath,newName)}
                    runOnUiThread{
                        if(dead)return@runOnUiThread
                        busy=false
                        result.onSuccess{paths[oldIndex]=it}.onFailure{
                            Toast.makeText(this,it.message?:"Não foi possível renomear.",Toast.LENGTH_LONG).show()
                        }
                        index=oldIndex;load()
                    }
                }
            }
        }
        dialog.show()
    }
    private fun selectMedia(){
        if(busy||paths.isEmpty())return
        val chosen=BooleanArray(paths.size)
        chosen[index]=true
        val names=paths.map{path->
            val a=JSONArray(path);a.getString(a.length()-1)+"  ·  "+(0 until a.length()-1).joinToString("/"){a.getString(it)}
        }.toTypedArray()
        val dialog=AlertDialog.Builder(this).setTitle("Selecionar mídias")
            .setMultiChoiceItems(names,chosen){_,which,checked->chosen[which]=checked}
            .setNegativeButton("Cancelar",null).setPositiveButton("Mover para lixeira",null).create()
        dialog.setOnShowListener{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val selected=paths.filterIndexed{i,_->chosen[i]}
                if(selected.isEmpty()){Toast.makeText(this,"Selecione pelo menos um arquivo.",Toast.LENGTH_SHORT).show();return@setOnClickListener}
                dialog.dismiss()
                AlertDialog.Builder(this).setTitle("Mover "+selected.size+" arquivo(s) para a lixeira?")
                    .setMessage("Os arquivos poderão ser restaurados na lixeira do Pandora.")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Mover"){_,_->trashSelected(selected)}.show()
            }
        }
        dialog.show()
    }
    private fun trashSelected(selected:List<String>){
        if(busy||selected.isEmpty())return
        val oldPath=paths[index];val oldIndex=index
        busy=true;++generation;releasePlayer();clearImage();updateNav();setStatus("Movendo para a lixeira…")
        executor.execute{
            val removed=mutableSetOf<String>()
            var failures=0
            for(path in selected.distinct()){
                val result=runCatching{session.bridge.viewerTrash(path)}
                if(result.getOrNull()?.succeeded==1)removed.add(path)else failures++
            }
            runOnUiThread{
                if(dead)return@runOnUiThread
                paths.removeAll(removed)
                busy=false
                Toast.makeText(this,removed.size.toString()+" movido(s)"+if(failures>0)" · "+failures+" falha(s)"else "",Toast.LENGTH_LONG).show()
                if(paths.isEmpty()){finish();return@runOnUiThread}
                index=paths.indexOf(oldPath).takeIf{it>=0}?:min(oldIndex,paths.lastIndex)
                load()
            }
        }
    }
    private fun showQueue(){
        if(busy)return
        val labels=paths.mapIndexed{i,path->
            val a=JSONArray(path);val n=a.getString(a.length()-1)
            val folder=(1 until a.length()-1).joinToString("/"){a.getString(it)}
            (i+1).toString()+". "+n+if(folder.isNotBlank())"  •  "+folder else ""
        }.toTypedArray()
        val remembered=lastListPath?.let{paths.indexOf(it)}?:-1
        val builder=AlertDialog.Builder(this).setTitle("Imagens e vídeos · "+paths.size)
            .setSingleChoiceItems(labels,index){d,which->d.dismiss();selectIndex(which)}
            .setNegativeButton("Voltar",null)
        if(remembered in paths.indices&&remembered!=index)builder.setNeutralButton("Retomar última mídia"){_,_->selectIndex(remembered)}
        val dialog=builder.create()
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
         val actions=linkedMapOf<String,()->Unit>("Tela inteira" to {setChrome(false)},"Girar tela" to {rotateScreen()},"Compartilhar" to {external(true)},"Abrir com" to {external(false)})
        if(file!=null){
            actions["Renomear"]={renameCurrent()}
            actions["Copiar"]={returnToExplorer("copy")}
            actions["Cortar"]={returnToExplorer("cut")}
            actions["Localizar na pasta"]={returnToExplorer("locate")}
        }
        actions["Selecionar mídias"]={selectMedia()}
        actions["Rotação automática"]={requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED}
        if(isVideo){
            actions["Bloquear controles"]={setLocked(true)}
            actions[if(rememberPosition)"Memorizar posição: sim" else "Memorizar posição: não"]={
                rememberPosition=!rememberPosition;playbackPrefs.edit().putBoolean("remember",rememberPosition).apply()
                Toast.makeText(this,if(rememberPosition)"Memória de reprodução ativada" else "Memória de reprodução desativada",Toast.LENGTH_SHORT).show()
            }
            actions[if(autoNext)"Próximo vídeo automático: sim" else "Próximo vídeo automático: não"]={
                autoNext=!autoNext;playbackPrefs.edit().putBoolean("autoNext",autoNext).apply()
                Toast.makeText(this,if(autoNext)"Reprodução automática ativada" else "Reprodução automática desativada",Toast.LENGTH_SHORT).show()
            }
            actions["Enquadramento"]={showVideoFit()}
            actions["Restaurar zoom"]={resetVideoZoom()}
            actions["Velocidade"]={showSpeed()}
            actions["Repetir vídeo"]={player?.let{p->p.repeatMode=if(p.repeatMode==Player.REPEAT_MODE_ONE)Player.REPEAT_MODE_OFF else Player.REPEAT_MODE_ONE;Toast.makeText(this,if(p.repeatMode==Player.REPEAT_MODE_ONE)"Repetição ativada" else "Repetição desativada",Toast.LENGTH_SHORT).show()}}
            actions["Janela pequena"]={enterPip()}
        }else{
            actions["Girar imagem"]={image.rotateImage()}
            actions["Restaurar zoom"]={image.resetZoom()}
        }
        val panel=row(false).apply{
            background=GradientDrawable().apply{setColor(if(lightTheme)0xfffff9f0.toInt()else 0xff494137.toInt());cornerRadius=dp(8).toFloat();setStroke(dp(1),if(lightTheme)0xffbda98f.toInt()else 0xff67594a.toInt())}
            setPadding(dp(4),dp(4),dp(4),dp(4))
        }
        val scroll=ScrollView(this).apply{addView(panel)}
        val popup=PopupWindow(scroll,dp(205),min(dp(actions.size*42+8),max(dp(120),stage.height-dp(100))),true)
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));popup.isOutsideTouchable=true;popup.elevation=dp(8).toFloat()
        ui.removeCallbacks(autoHide);popup.setOnDismissListener{scheduleHide()}
        val icons=mapOf("Tela inteira" to R.drawable.mv_fullscreen,"Girar tela" to R.drawable.mv_rotate,
            "Compartilhar" to R.drawable.mv_share,"Abrir com" to R.drawable.mv_open,"Renomear" to R.drawable.mv_edit,
            "Copiar" to R.drawable.mv_copy,"Cortar" to R.drawable.mv_cut,"Localizar na pasta" to R.drawable.mv_folder,
            "Selecionar mídias" to R.drawable.mv_check,"Rotação automática" to R.drawable.mv_rotate,
            "Enquadramento" to R.drawable.mv_fullscreen,"Restaurar zoom" to R.drawable.mv_restore,
            "Velocidade" to R.drawable.mv_play,"Repetir vídeo" to R.drawable.mv_restore,
            "Janela pequena" to R.drawable.mv_window,"Girar imagem" to R.drawable.mv_rotate)
        actions.forEach{(name,action)->
            val item=row(true).apply{setPadding(dp(8),0,dp(8),0);isClickable=true;isFocusable=true
                background=RippleDrawable(android.content.res.ColorStateList.valueOf(0x33dcc8a8),ColorDrawable(Color.TRANSPARENT),ColorDrawable(Color.WHITE))
                setOnClickListener{popup.dismiss();action()}}
            val img=ImageView(this).apply{setImageResource(if(name=="Bloquear controles")R.drawable.mv_lock else icons[name]?:R.drawable.mv_info);if(lightTheme)setColorFilter(0xff382e25.toInt())}
            item.addView(img,LinearLayout.LayoutParams(dp(22),dp(22)))
            item.addView(label(name,13f).apply{if(lightTheme)setTextColor(0xff382e25.toInt());setPadding(dp(10),0,0,0)},LinearLayout.LayoutParams(0,-1,1f))
            panel.addView(item,LinearLayout.LayoutParams(-1,dp(42)))
        }
        popup.showAsDropDown(menu,0,0,Gravity.END)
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
        resetVideoZoom()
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
        video.useController=false
        if(pip){resetVideoZoom();locked=false;unlock.visibility=View.GONE}
        setChrome(!pip)
    }
    private fun contains(v:View,x:Float,y:Float):Boolean{
        if(v.visibility!=View.VISIBLE)return false
        val r=Rect();return v.getGlobalVisibleRect(r)&&r.contains(x.toInt(),y.toInt())
    }
    override fun dispatchTouchEvent(e:MotionEvent):Boolean{
        if(pageSettling)return true
        if(locked&&::unlock.isInitialized){
            if(e.actionMasked==MotionEvent.ACTION_DOWN)gestureAllowed=contains(unlock,e.rawX,e.rawY)
            return if(gestureAllowed)super.dispatchTouchEvent(e)else true
        }
        if(::stage.isInitialized&&!busy&&!pip){
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{
                    startX=e.rawX;startY=e.rawY
                    pageDragging=false;verticalGesture=false
                    if(contains(header,startX,startY)||contains(controls,startX,startY))ui.removeCallbacks(autoHide)
                    // Only a touch that begins on the actual media can turn pages.
                    // Controls, sliders, error actions and pinch gestures never do.
                    swipe=!contains(header,startX,startY)&&!contains(controls,startX,startY)&&!contains(status,startX,startY)&&
                        ((!isVideo&&image.visibility==View.VISIBLE&&!image.zoomed)||(isVideo&&video.visibility==View.VISIBLE&&videoZoom<=1.01f))
                }
                MotionEvent.ACTION_MOVE->{
                    val x=e.rawX-startX;val y=e.rawY-startY
                    if(isVideo&&swipe&&!pageDragging&&!verticalGesture&&abs(y)>dp(18)&&abs(y)>abs(x)*1.4f){
                        val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel);cancel.recycle()
                        beginVertical(startX)
                    }
                    if(verticalGesture){adjustVertical(y);return true}
                    if(swipe&&(pageDragging||abs(x)>dp(12)&&abs(x)>abs(y)*1.4f)){
                        if(!pageDragging){
                            val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL
                            super.dispatchTouchEvent(cancel);cancel.recycle()
                        }
                        dragPage(x);return true
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_CANCEL->{
                    swipe=false
                    if(verticalGesture){verticalGesture=false;return true}
                    if(pageDragging){resetPageDrag();return true}
                }
                MotionEvent.ACTION_UP->{
                    if(verticalGesture){verticalGesture=false;swipe=false;scheduleHide();return true}
                    if(pageDragging){
                        val dx=e.rawX-startX
                        val commit=abs(dx)>max(dp(56).toFloat(),stage.width*.17f)&&index+pageDelta in paths.indices
                        swipe=false;finishPageDrag(commit);return true
                    }
                    swipe=false
                    if(contains(header,startX,startY)||contains(controls,startX,startY))scheduleHide()
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }
    override fun onConfigurationChanged(newConfig:Configuration){
        super.onConfigurationChanged(newConfig)
        if(::stage.isInitialized){
            stage.post { if(!dead){resetPageDrag();applyVideoZoom();stage.requestApplyInsets();renderThumbnails()} }
        }
    }
    override fun onStop(){
        savePosition()
        if(!isInPictureInPictureMode){resumeVideo=player?.playWhenReady==true;player?.pause();if(::image.isInitialized)(image.drawable as? Animatable)?.stop()}
        super.onStop()
    }
    override fun onStart(){
        super.onStart()
        if(resumeVideo){player?.play();resumeVideo=false}
        if(::image.isInitialized&&!animationPaused)(image.drawable as? Animatable)?.start()
    }
    override fun onDestroy(){
        dead=true;++generation;ui.removeCallbacksAndMessages(null);executor.shutdownNow();previewWorker.shutdownNow();previewCache.evictAll()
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

private class MediaIconButton(context:android.content.Context,resource:Int,private val tint:Int):Button(context){
    private var icon=context.getDrawable(resource)?.mutate()
    private var iconId=resource
    init{setPadding(0,0,0,0);text="";isAllCaps=false}
    fun setIcon(resource:Int){if(resource!=iconId){iconId=resource;icon=context.getDrawable(resource)?.mutate();invalidate()}}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas)
        val d=icon?:return
        val side=(24*resources.displayMetrics.density).toInt()
        val x=(width-side)/2;val y=(height-side)/2
        d.setTint(tint);d.setBounds(x,y,x+side,y+side);d.draw(canvas)
    }
}
