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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.MimeTypes
import androidx.core.content.FileProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.caverock.androidsvg.SVG
import pl.droidsonroids.gif.GifDrawable
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.*

internal data class PandoraMediaSession(val bridge: PandoraNativeBridge, val paths: List<String>, val index: Int, val playQueue:Boolean=false,val onClose:(()->Unit)?=null)
internal object PandoraMediaSessions {
    private val sessions = ConcurrentHashMap<String,PandoraMediaSession>()
    @Synchronized fun put(value:PandoraMediaSession):String {
        require(sessions.size<8){"Muitas aberturas de mídia pendentes."}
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
    private lateinit var feedback:TextView
    private lateinit var orientationButton:Button
    private lateinit var animationButton:Button
    private lateinit var gifPanel:LinearLayout
    private lateinit var gifSeek:SeekBar
    private lateinit var gifCount:TextView
    private var gifDragging=false
    private var gifSpeed=1f
    private fun gif():GifDrawable?=if(::image.isInitialized)image.drawable as? GifDrawable else null
    private lateinit var thumbnails:LinearLayout
    private lateinit var thumbScroll:HorizontalScrollView
    private lateinit var neighbor:ImageView
    private lateinit var loadingPreview:ImageView
    private lateinit var unlock:Button
    private var locked=false
    private var activeTrashOperation:PandoraOperation?=null
    private var trashProgressDialog:AlertDialog?=null
    private data class ExportRequest(val path:String,val mime:String,val ext:String,val privateCopy:Boolean=false)
    private var exportRequest:ExportRequest?=null
    private fun inTrash()=paths.getOrNull(index)?.let{session.bridge.isReadOnlyViewerPath(it)}==true
    private var imageBackground="auto"
    private var pixelZoom=false
    private var imageDeepZoom=false
    private var videoDeepZoom=false
    private var autoStart=false
    private var repeatVideo=false
    private var autoRotateVideo=true
    private var backgroundVideo=false
    private var videoThumbs=false
    private var horizontalSeek=false
    private var horizontalBase=0L
    private var horizontalTarget=0L
    private var pageZone=false
    private var imageDismissGesture=true
    private var imageDismissDrag=false
    private var imageRotationGesture=false
    private var imageOneFingerZoom=true
    private var gestureConsumed=false
    private var startRelativeX=0f
    private var seekStepSeconds=10
    private var swipeRangeSeconds=120
    private var videoGesturesEnabled=true
    private var sideGesturesEnabled=true
    private var pageGesturesEnabled=true
    private var videoListener:Player.Listener?=null
    private lateinit var lockButton:Button
    private lateinit var playbackMenuButton:Button
    private lateinit var fitButton:Button
    private lateinit var thumbsButton:Button
    private lateinit var backgroundButton:Button
    private var advancePlayback=false
    private var videoAngle=0f
    private var stopAt=0L
    private var subtitlePath:String?=null
    private var subtitleUri:Uri?=null
    private var playingPath:String?=null
    private var queuePlayback=false
    private var subtitleOriginal:Uri?=null
    private var subtitleOffset=0L
    private var videoSpeed=1f
    private var subtitleSize=0.0533f
    private var subtitleDarkBackground=true
    private var subtitleBottom=0.08f
    private val stopTimer=Runnable{
        stopAt=0L
        player?.pause()
        if(!locked&&!pip)setChrome(true)
        Toast.makeText(this,"Temporizador concluído.",Toast.LENGTH_SHORT).show()
    }
    private var subtitlePicking=false
    private var subtitlePickerPath:String?=null
    private val subtitlePicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val target=subtitlePickerPath;subtitlePickerPath=null;subtitlePicking=false
        if(uri!=null&&player!=null&&isVideo&&target==paths.getOrNull(index))attachSubtitle(uri)
    }
    private fun pickExternalSubtitle(){
        if(player==null)return
        subtitlePickerPath=paths.getOrNull(index);subtitlePicking=true
        try{subtitlePicker.launch(arrayOf("*/*"))}catch(_:Exception){
            subtitlePickerPath=null;subtitlePicking=false
            Toast.makeText(this,"Não foi possível abrir o seletor de arquivos.",Toast.LENGTH_SHORT).show()
        }
    }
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
    private val mediaMemory by lazy{getSystemService(android.app.ActivityManager::class.java)}
    private val previewWorker=Executors.newSingleThreadExecutor()
    private val previewCache by lazy{object:android.util.LruCache<String,Bitmap>(PandoraMediaBudget.previewBytes(mediaMemory.memoryClass,mediaMemory.isLowRamDevice)){
        override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
    }}
    private val previewPending=linkedSetOf<String>()
    private var previewRunning:String?=null
    private data class PreparedImage(val path:String,val filePath:String,val modified:Long,val size:Long,val drawable:BitmapDrawable)
    private val preparedLock=Any()
    private val preparedImages=linkedMapOf<String,PreparedImage>()
    private val prepareWorker=Executors.newSingleThreadExecutor()
    private var prepareFuture:java.util.concurrent.Future<*>?=null
    private var lastImageIndex=-1
    private var navigationDirection=1
    @Volatile private var prepareEpoch=0
    private fun clearPrepared(){
        prepareEpoch++;prepareFuture?.cancel(true);prepareFuture=null
        synchronized(preparedLock){preparedImages.values.forEach{it.drawable.bitmap.recycle()};preparedImages.clear()}
    }
    private fun takePrepared(path:String,f:File):BitmapDrawable?=synchronized(preparedLock){
        val item=preparedImages.remove(path)?:return@synchronized null
        if(item.filePath==f.absolutePath&&item.modified==f.lastModified()&&item.size==f.length())item.drawable
        else{item.drawable.bitmap.recycle();null}
    }
    private fun prepareNeighbor(token:Int){
        prepareFuture?.cancel(true)
        val epoch=++prepareEpoch
        val nearby=listOfNotNull(paths.getOrNull(index+navigationDirection),paths.getOrNull(index-navigationDirection))
            .distinct().filter{path->
                !session.bridge.isReadOnlyViewerPath(path)&&!isVideoPath(path)&&
                    JSONArray(path).let{it.getString(it.length()-1)}.substringAfterLast('.').lowercase() in setOf("jpg","jpeg","jpe","png","bmp")
            }
        synchronized(preparedLock){
            val old=preparedImages.keys.filter{it !in nearby}
            old.forEach{preparedImages.remove(it)?.drawable?.bitmap?.recycle()}
        }
        if(nearby.isEmpty())return
        val cap=PandoraMediaBudget.nextImageBytes(mediaMemory.memoryClass,mediaMemory.isLowRamDevice)
        prepareFuture=prepareWorker.submit{
            for(path in nearby){
                if(dead||token!=generation||epoch!=prepareEpoch||Thread.currentThread().isInterrupted)break
                var candidate:BitmapDrawable?=null
                try{
                    val f=session.bridge.viewerFile(path);val modified=f.lastModified();val length=f.length()
                    val remaining=synchronized(preparedLock){
                        if(preparedImages[path]?.let{it.filePath==f.absolutePath&&it.modified==modified&&it.size==length}==true)-1
                        else{preparedImages.remove(path)?.drawable?.bitmap?.recycle();cap-preparedImages.values.sumOf{it.drawable.bitmap.allocationByteCount}}
                    }
                    if(remaining<=0)continue
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(f.absolutePath,bounds)
                    if(bounds.outWidth<=0||bounds.outHeight<=0||bounds.outWidth.toLong()*bounds.outHeight>remaining.toLong()/4)continue
                    if(dead||token!=generation||epoch!=prepareEpoch)break
                    val d=decode(f,null)
                    val ready=d as? BitmapDrawable
                    if(ready==null){(d as? GifDrawable)?.recycle();continue}
                    candidate=ready
                    if(ready.bitmap.allocationByteCount>remaining||f.lastModified()!=modified||f.length()!=length)continue
                    synchronized(preparedLock){
                        if(!dead&&token==generation&&epoch==prepareEpoch&&preparedImages.values.sumOf{it.drawable.bitmap.allocationByteCount}+ready.bitmap.allocationByteCount<=cap){
                            preparedImages[path]=PreparedImage(path,f.absolutePath,modified,length,ready);candidate=null
                        }
                    }
                }catch(_:Exception){}catch(_:OutOfMemoryError){}finally{candidate?.bitmap?.recycle()}
            }
        }
    }
    // Image dimensions are read on the decoding worker, never during a gesture.
    private fun originalImageSize(f:File):android.util.Size?{
        val ext=f.extension.lowercase()
        return runCatching{
            when(ext){
                "psd","psb"->return@runCatching PandoraPsdPreview.size(f)
                "ipv"->return@runCatching PandoraIpvPreview.savedPreview(f)?.let{android.util.Size(it.width,it.height)}
                "svg","svgz"->return@runCatching null
            }
            val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            if(ext in setOf("rpgmvp","png_")){
                val bytes=session.bridge.viewerRpg(f)
                BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
            }else BitmapFactory.decodeFile(f.absolutePath,opts)
            if(opts.outWidth<=0||opts.outHeight<=0)return@runCatching null
            val orientation=runCatching{android.media.ExifInterface(f.absolutePath).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
            if(orientation in 5..8)android.util.Size(opts.outHeight,opts.outWidth)else android.util.Size(opts.outWidth,opts.outHeight)
        }.getOrNull()
    }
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
    private val autoHide=Runnable { if(!busy&&!draggingSeek&&!horizontalSeek&&!verticalGesture&&!pageDragging&&player?.isPlaying==true)setChrome(false) }
    private val clearFeedback=Runnable { if(::feedback.isInitialized)feedback.visibility=View.GONE }
    private val tick=object:Runnable{
        override fun run(){if(dead)return;updateTransport();updateGifControls();if(android.os.SystemClock.elapsedRealtime()-lastSavedAt>5000){lastSavedAt=android.os.SystemClock.elapsedRealtime();savePosition()};ui.postDelayed(this,200)}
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
    private var panoramaDialog:android.app.Dialog?=null
    @Volatile private var dead=false
    private var needsKey=false
    private var pip=false
    private var resumeVideo=false
    private var startX=0f
    private var startY=0f
    private var swipe=false
    private val palette by lazy{PandoraPalettes.get(this)}
    private val panelColor get()=if(lightTheme)0xe628211b.toInt() else (palette.background and 0x00ffffff) or 0xe6000000.toInt()
    // Overlay text must remain readable above arbitrary photos/video, even in light theme.
    private val ink get()=if(lightTheme)0xfff3ede3.toInt()else palette.bright
    private val accent get()=if(lightTheme)0xffd9c4a5.toInt()else palette.accent
    private fun dp(n:Int)=(n*resources.displayMetrics.density+.5f).toInt()
    private fun label(s:String,size:Float)=TextView(this).apply{
        text=s;textSize=size*PandoraPalettes.textScale(this@PandoraMediaActivity);setTextColor(ink);gravity=Gravity.CENTER_VERTICAL
    }
    private fun row(horizontal:Boolean)=LinearLayout(this).apply{
        orientation=if(horizontal)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        gravity=Gravity.CENTER_VERTICAL
    }
    private fun button(s:String,description:String=s,click:()->Unit)=Button(this).apply{
        text=s;contentDescription=description;textSize=12f*PandoraPalettes.textScale(this@PandoraMediaActivity);isAllCaps=false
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
        lightTheme=PandoraPalettes.key(this)=="light"
        setTheme(palette.style)
        super.onCreate(state)
        autoNext=playbackPrefs.getBoolean("autoNext",false)
        rememberPosition=playbackPrefs.getBoolean("remember",true)
        imageBackground=playbackPrefs.getString("imageBackground","theme")?:"theme"
        imageDeepZoom=playbackPrefs.getBoolean("imageDeepZoom",false)
        videoDeepZoom=playbackPrefs.getBoolean("videoDeepZoom",false)
        autoStart=playbackPrefs.getBoolean("autoStart",false)
        repeatVideo=playbackPrefs.getBoolean("repeatVideo",false)&&!autoNext
        autoRotateVideo=playbackPrefs.getBoolean("autoRotateVideo",true)
        seekStepSeconds=PandoraVideoGestures.step(playbackPrefs.getInt("seekStepSeconds",10))
        swipeRangeSeconds=PandoraVideoGestures.range(playbackPrefs.getInt("swipeRangeSeconds",120))
        videoGesturesEnabled=playbackPrefs.getBoolean("videoGesturesEnabled",true)
        sideGesturesEnabled=playbackPrefs.getBoolean("sideGesturesEnabled",true)
        pageGesturesEnabled=playbackPrefs.getBoolean("pageGesturesEnabled",true)
        videoSpeed=playbackPrefs.getFloat("videoSpeed",1f).takeIf{it.isFinite()}?.coerceIn(.25f,2f)?:1f
        subtitleSize=playbackPrefs.getFloat("subtitleSize",.0533f).coerceIn(.035f,.09f)
        subtitleDarkBackground=playbackPrefs.getBoolean("subtitleDarkBackground",true)
        subtitleBottom=playbackPrefs.getFloat("subtitleBottom",.08f).coerceIn(.04f,.25f)
        backgroundVideo=false // Explicit opt-in for this viewer session.
        videoThumbs=playbackPrefs.getBoolean("videoThumbs",false)
        videoFit=playbackPrefs.getInt("videoFit",androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT).takeIf{it in 0..4}?:0
        pixelZoom=playbackPrefs.getBoolean("pixelZoom",false)
        imageDismissGesture=playbackPrefs.getBoolean("imageDismissGesture",true)
        imageRotationGesture=playbackPrefs.getBoolean("imageRotationGesture",false)
        imageOneFingerZoom=playbackPrefs.getBoolean("imageOneFingerZoom",true)
        volumeControlStream=android.media.AudioManager.STREAM_MUSIC
        val value=PandoraMediaSessions.take(intent.getStringExtra("session").orEmpty())
        if(value==null){Toast.makeText(this,"Abra a mídia novamente.",Toast.LENGTH_SHORT).show();finish();return}
        session=value;paths.addAll(value.paths);index=value.index;queuePlayback=value.playQueue;advancePlayback=value.playQueue
        listKey=UUID.nameUUIDFromBytes(paths.joinToString("\u0000").toByteArray(Charsets.UTF_8)).toString()
        lastListPath=getSharedPreferences("pandora.media.queue",MODE_PRIVATE).getString(listKey,null)
        window.statusBarColor=Color.BLACK;window.navigationBarColor=Color.BLACK
        WindowCompat.setDecorFitsSystemWindows(window,false)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        stage=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        image=MediaZoomView(this).apply{visibility=View.GONE;forcePixels=pixelZoom;deepZoom=imageDeepZoom;oneFingerEnabled=imageOneFingerZoom;rotationEnabled=imageRotationGesture;onTap={setChrome(!chrome)}}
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
            contentDescription="Vídeo; toque duplo lateral: buscar posição; deslize centro: tempo; faixas superior/inferior: trocar mídia; laterais verticais: brilho e volume; pinça: zoom"
            isClickable=true
        }
        val videoScale=ScaleGestureDetector(this,object:ScaleGestureDetector.SimpleOnScaleGestureListener(){
            override fun onScaleBegin(d:ScaleGestureDetector):Boolean{
                videoPinching=true;swipe=false;return true
            }
            override fun onScale(d:ScaleGestureDetector):Boolean{
                val old=videoZoom
                videoZoom=(old*d.scaleFactor).coerceIn(1f,if(videoDeepZoom)32f else 5f)
                val ratio=videoZoom/old
                val fx=d.focusX-stage.width/2f;val fy=d.focusY-stage.height/2f
                videoX=(videoX-fx)*ratio+fx;videoY=(videoY-fy)*ratio+fy
                applyVideoZoom();return true
            }
        })
        videoScale.isQuickScaleEnabled=false
        val videoGestures=GestureDetector(this,object:GestureDetector.SimpleOnGestureListener(){
            override fun onDown(e:MotionEvent)=true
            override fun onSingleTapConfirmed(e:MotionEvent):Boolean{if(!videoPinching&&!locked&&!gestureConsumed)setChrome(!chrome);return true}
            override fun onScroll(e1:MotionEvent?,e2:MotionEvent,distanceX:Float,distanceY:Float):Boolean{
                if(videoZoom>1.01f&&!videoPinching&&!videoScale.isInProgress){
                    swipe=false;videoX-=distanceX;videoY-=distanceY;applyVideoZoom();return true
                }
                return false
            }
            override fun onDoubleTap(e:MotionEvent):Boolean{
                if(videoPinching||locked||gestureConsumed)return true
                if(videoZoom>1.01f){resetVideoZoom();return true}
                when{
                    e.x<videoTouch.width*.33f->if(videoGesturesEnabled)seekBy(-seekStepSeconds*1000L)else Unit
                    e.x>videoTouch.width*.67f->if(videoGesturesEnabled)seekBy(seekStepSeconds*1000L)else Unit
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
        retry=button("Tentar novamente"){
            if(activeTrashOperation!=null){trashProgressDialog?.show();retry.visibility=View.GONE}
            else if(!busy){if(needsKey)askKey() else load()}
        }
        status.addView(message);status.addView(retry)
        stage.addView(status,FrameLayout.LayoutParams(-1,-2,Gravity.CENTER))
        feedback=label("",15f).apply{gravity=Gravity.CENTER;setPadding(dp(16),dp(10),dp(16),dp(10));visibility=View.GONE
            background=GradientDrawable().apply{setColor(0xd9000000.toInt());cornerRadius=dp(12).toFloat()}}
        stage.addView(feedback,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        header=row(true).apply{background=GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,intArrayOf(0xb0000000.toInt(),0x65000000,0x00000000));setPadding(dp(4),0,dp(4),0)}
        header.addView(iconButton(R.drawable.mv_back,"Voltar"){handleBack()},LinearLayout.LayoutParams(dp(44),dp(48)))
        val titles=row(false)
        titleText=label("",14f).apply{maxLines=1;isSingleLine=true;ellipsize=android.text.TextUtils.TruncateAt.END;setShadowLayer(3f,0f,1f,Color.BLACK)}
        count=label("",11f).apply{setTextColor(ink);setShadowLayer(3f,0f,1f,Color.BLACK)}
        titles.addView(titleText);titles.addView(count)
        header.addView(titles,LinearLayout.LayoutParams(0,dp(48),1f))
        trash=iconButton(R.drawable.mv_trash,"Apagar"){confirmTrash()};header.addView(trash,LinearLayout.LayoutParams(dp(44),dp(48)))
        orientationButton=iconButton(R.drawable.mv_rotate,"Girar mídia"){showRotation()}
        header.addView(orientationButton,LinearLayout.LayoutParams(dp(44),dp(48)))
        info=iconButton(R.drawable.mv_info,"Propriedades"){showInfo()};header.addView(info,LinearLayout.LayoutParams(dp(44),dp(48)))
        lockButton=iconButton(R.drawable.mv_lock,"Bloquear controles"){setLocked(true)};lockButton.visibility=View.GONE;header.addView(lockButton,LinearLayout.LayoutParams(dp(40),dp(48)))
        menu=iconButton(R.drawable.mv_more,"Mais opções"){showMenu()};header.addView(menu,LinearLayout.LayoutParams(dp(44),dp(48)))
        stage.addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP))
        controls=row(false).apply{background=GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,intArrayOf(0xb0000000.toInt(),0x65000000,0x00000000))}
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
        rewind=iconButton(R.drawable.mv_rewind,"Retroceder"){seekBy(-seekStepSeconds*1000L)}
        play=iconButton(R.drawable.mv_play,"Reproduzir ou pausar"){togglePlayback()}
        forward=iconButton(R.drawable.mv_forward,"Avançar"){seekBy(seekStepSeconds*1000L)}
        fitButton=iconButton(R.drawable.mv_fullscreen,"Redimensionar vídeo"){showVideoFit()}
        playbackMenuButton=iconButton(R.drawable.mv_playback_settings,"Velocidade e qualidade"){showPlaybackOptions()}
        thumbsButton=iconButton(R.drawable.mv_thumbnails,"Mostrar ou ocultar miniaturas"){videoThumbs=!videoThumbs;playbackPrefs.edit().putBoolean("videoThumbs",videoThumbs).apply();updateVideoControls()}
        backgroundButton=iconButton(R.drawable.mv_audio_background,"Sair e continuar ouvindo"){continueAudio()}
        listOf(fitButton,playbackMenuButton,play,thumbsButton,backgroundButton).forEach{playback.addView(it,LinearLayout.LayoutParams(0,dp(44),1f))}
        transport.addView(playback);controls.addView(transport)
        footer=row(true).apply{setPadding(dp(5),0,dp(5),0)}
        prev=iconButton(R.drawable.mv_previous,"Mídia anterior"){move(-1)}
        next=iconButton(R.drawable.mv_next,"Próxima mídia"){move(1)}
        queue=iconButton(R.drawable.mv_list,"Lista de imagens e vídeos"){showQueue()}
        // Navigation is handled by swipes and the thumbnail strip.
        // The full queue remains available in More, not on the lower bar.
        animationButton=button("Pausar animação","Pausar ou reproduzir imagem animada"){toggleAnimation()}
        animationButton.visibility=View.GONE
        controls.addView(animationButton,LinearLayout.LayoutParams(-1,dp(44)))
        gifPanel=row(false).apply{visibility=View.GONE}
        gifCount=label("",12f).apply{gravity=Gravity.CENTER;setShadowLayer(3f,0f,1f,Color.BLACK)}
        gifSeek=SeekBar(this).apply{
            contentDescription="Quadro da animação"
            progressTintList=android.content.res.ColorStateList.valueOf(accent)
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(bar:SeekBar){gifDragging=true;pauseGif()}
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){if(fromUser)gifCount.text="Quadro "+(value+1)+" / "+(gif()?.numberOfFrames?:1)}
                override fun onStopTrackingTouch(bar:SeekBar){gifDragging=false;gif()?.seekToFrame(bar.progress);updateGifControls()}
            })
        }
        val gifButtons=row(true).apply{gravity=Gravity.CENTER}
        gifButtons.addView(iconButton(R.drawable.mv_previous,"Quadro anterior"){stepGif(-1)},LinearLayout.LayoutParams(0,dp(40),1f))
        gifButtons.addView(button("Velocidade"){showGifSpeed()},LinearLayout.LayoutParams(0,dp(40),1f))
        gifButtons.addView(iconButton(R.drawable.mv_next,"Próximo quadro"){stepGif(1)},LinearLayout.LayoutParams(0,dp(40),1f))
        gifPanel.addView(gifCount);gifPanel.addView(gifSeek,LinearLayout.LayoutParams(-1,dp(32)));gifPanel.addView(gifButtons)
        controls.addView(gifPanel)
        thumbScroll=HorizontalScrollView(this).apply{
            isHorizontalScrollBarEnabled=false;setFillViewport(true);clipToPadding=false
        }
        thumbnails=row(true).apply{gravity=Gravity.CENTER;setPadding(dp(4),dp(2),dp(4),dp(2))}
        thumbScroll.addView(thumbnails,android.widget.FrameLayout.LayoutParams(-2,-1))
        footer.addView(thumbScroll,LinearLayout.LayoutParams(0,dp(49),1f))
        controls.addView(footer)
        stage.addView(controls,FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM))
        unlock=iconButton(R.drawable.mv_lock,"Desbloquear controles"){setLocked(false)}
        unlock.visibility=View.GONE
        unlock.background=GradientDrawable().apply{setColor(0xb0000000.toInt());cornerRadius=dp(8).toFloat()}
        stage.addView(unlock,FrameLayout.LayoutParams(dp(44),dp(44),Gravity.TOP or Gravity.END))
        setContentView(stage)
        stage.setOnApplyWindowInsetsListener{_,insets->
            val i=WindowInsetsCompat.toWindowInsetsCompat(insets,stage)
                .getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            header.setPadding(dp(4)+i.left,i.top,dp(4)+i.right,0)
            controls.setPadding(i.left,0,i.right,i.bottom)
            (unlock.layoutParams as FrameLayout.LayoutParams).apply{topMargin=i.top;rightMargin=i.right+dp(4);unlock.layoutParams=this}
            insets
        }
        stage.requestApplyInsets()
        ui.post(tick)
        onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){
            override fun handleOnBackPressed(){handleBack()}
        })
        load()
    }
    private fun handleBack(){
        if(busy)return
        if(locked)setLocked(false)else if(!chrome)setChrome(true)else finish()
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
        queue.isEnabled=!busy;trash.isEnabled=!busy&&file!=null&&!inTrash()
        val targetVideo=paths.getOrNull(index)?.let{isVideoPath(it)}==true
        trash.visibility=if(inTrash()||targetVideo)View.GONE else View.VISIBLE
        orientationButton.visibility=if(targetVideo)View.GONE else View.VISIBLE
        lockButton.visibility=if(targetVideo)View.VISIBLE else View.GONE
        updateVideoControls()
        info.isEnabled=!busy&&file!=null;menu.isEnabled=!busy
        listOf(prev,next,queue,trash,info,menu).forEach{it.alpha=if(it.isEnabled)1f else .4f}
    }
    private fun releasePlayer(){
        ui.removeCallbacks(autoHide);pendingSeek=null;draggingSeek=false
        savePosition()
        video.player=null;player?.let{p->videoListener?.let{p.removeListener(it)};PandoraPlaybackService.disarm(this,p);p.release()};videoListener=null;player=null;playingPath=null;videoAngle=0f;resetVideoZoom()
    }
    private fun clearImage(){
        val old=image.drawable
        (old as? Animatable)?.stop();image.setRegionFile(null);image.setImageDrawable(null);(old as? GifDrawable)?.recycle();image.reset()
    }
    private fun load(key:String?=null){
        if(dead||paths.isEmpty()){finish();return}
        val token=++generation
        prepareEpoch++;prepareFuture?.cancel(true);prepareFuture=null
        ui.removeCallbacks(loadingNotice)
        val target=paths[index]
        if(lastImageIndex>=0&&index!=lastImageIndex)navigationDirection=if(index>lastImageIndex)1 else -1
        lastImageIndex=index
        if(subtitlePath!=target){subtitleUri=null;subtitleOriginal=null;subtitleOffset=0L;subtitlePath=null}
        val targetVideo=isVideoPath(target)
        val targetName=JSONArray(target).let{it.getString(it.length()-1)}
        val alphaHint=targetName.substringAfterLast('.').lowercase() in setOf("svg","svgz","png","png_","rpgmvp","webp","gif","apng","psd","psb","ipv")
        stage.background=if(targetVideo)ColorDrawable(Color.BLACK)else selectedImageBackground(alphaHint)
        val bitmap=previewCache.get(target)
        loadingPreview.background=ColorDrawable(Color.TRANSPARENT)
        loadingPreview.setImageBitmap(bitmap);loadingPreview.visibility=if(bitmap!=null)View.VISIBLE else View.GONE
        releasePlayer();clearImage();image.visibility=View.GONE;video.visibility=View.GONE
        stage.findViewWithTag<View>("videoTouch")?.visibility=View.GONE;transport.visibility=View.GONE
        feedback.visibility=View.GONE
        animationButton.visibility=View.GONE;animationPaused=false;gifPanel.visibility=View.GONE;gifDragging=false
        file=null;isVideo=false;needsKey=false;busy=false
        requestedOrientation=if(isVideoPath(target)){if(autoRotateVideo)ActivityInfo.SCREEN_ORIENTATION_SENSOR else ActivityInfo.SCREEN_ORIENTATION_LOCKED}else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        resetPageDrag();setChrome(chrome);updateNav();renderThumbnails();setStatus("")
        ui.postDelayed(loadingNotice,350)
        val path=paths[index]
        if(!session.bridge.isExternalPath(path))getSharedPreferences("pandora.media.queue",MODE_PRIVATE).edit().putString(listKey,path).apply()
        executor.execute{
            if(token!=generation)return@execute
            var f:File?=null
            var drawable:Drawable?=null
            var movie=false
            var sourceSize:android.util.Size?=null
            var failure:Exception?=null
            try{
                val resolved=session.bridge.viewerFile(path)
                f=resolved
                movie=session.bridge.viewerType(resolved)=="video"
                if(!movie){
                    drawable=(if(key==null)takePrepared(path,resolved)else null)?:decode(resolved,key)
                    if(token==generation)sourceSize=originalImageSize(resolved)
                }
            }catch(e:Exception){failure=e}
            catch(e:OutOfMemoryError){failure=IllegalStateException("Imagem grande demais para a memória disponível.")}
            runOnUiThread{
                if(dead||token!=generation){(drawable as? GifDrawable)?.recycle();(drawable as? BitmapDrawable)?.bitmap?.recycle();return@runOnUiThread}
                file=f;isVideo=movie;updateNav()
                ui.removeCallbacks(loadingNotice)
                if(failure!=null){
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    needsKey=f?.let{it.extension.lowercase() in setOf("rpgmvp","png_")&&!PandoraRpgImage.isPlainPng(it)}==true
                    setStatus(if(needsKey)"Recurso RPG Maker protegido. Informe a chave legítima do projeto." else failure?.message?:"Formato indisponível.",true)
                }else if(movie&&f!=null)openVideo(f!!)
                else if(drawable!=null){
                    image.setImageDrawable(drawable);image.visibility=View.VISIBLE;image.reset()
                    val resource=f
                    if(resource!=null&&resource.extension.lowercase() in setOf("rpgmvp","png_")&&sourceSize!=null){
                        image.setRegionSource(sourceSize){r,n->
                            PandoraImageRegions.png(session.bridge.viewerRpg(resource),r,n)
                        }
                    }else image.setRegionFile(resource,sourceSize)
                    applyImageBackground()
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    (drawable as? Animatable)?.start()
                    animationButton.visibility=if(drawable is Animatable)View.VISIBLE else View.GONE
                    gifPanel.visibility=if(drawable is GifDrawable&&drawable.numberOfFrames>1)View.VISIBLE else View.GONE
                    (drawable as? GifDrawable)?.setSpeed(gifSpeed)
                    updateGifControls()
                    animationButton.text="Pausar animação"
                    image.alpha=1f;setStatus("");prepareNeighbor(token)
                }else{loadingPreview.visibility=View.GONE;setStatus("Não foi possível decodificar a imagem.",true)}
            }
        }
    }
    private fun decode(f:File,key:String?):Drawable{
        val ext=f.extension.lowercase()
        if(ext=="gif"){
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(f.absolutePath,bounds)
            if(bounds.outWidth>0&&bounds.outHeight>0&&bounds.outWidth.toLong()*bounds.outHeight<=4_000_000L){
                return GifDrawable(f).apply{stop()}
            }
        }
        if(ext in setOf("svg","svgz")){
            val svg=SVG.getFromInputStream(PandoraSvgPreview.sanitized(f).inputStream())
            var w=svg.documentWidth;var h=svg.documentHeight
            if(!w.isFinite()||w<=0||!h.isFinite()||h<=0){
                val box=svg.documentViewBox;w=box?.width()?:1024f;h=box?.height()?:1024f
            }
            val pixels=PandoraMediaBudget.imagePixels(mediaMemory.memoryClass,mediaMemory.isLowRamDevice)
            val factor=min(1f,min(3072f/max(1f,max(w,h)),sqrt(pixels/(w.toDouble()*h)).toFloat()))
            val width=max(1,(w*factor).toInt());val height=max(1,(h*factor).toInt())
            val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawPicture(svg.renderToPicture(width,height))
            return BitmapDrawable(resources,bitmap)
        }
        val src=when(ext){
            "psd","psb"->ImageDecoder.createSource(java.nio.ByteBuffer.wrap(PandoraPsdPreview.png(f,3000)))
            "rpgmvp","png_"->ImageDecoder.createSource(java.nio.ByteBuffer.wrap(session.bridge.viewerRpg(f,key)))
            "ipv"->ImageDecoder.createSource(java.nio.ByteBuffer.wrap(PandoraIpvPreview.read(f)))
            else->ImageDecoder.createSource(f)
        }
        return ImageDecoder.decodeDrawable(src){decoder,metadata,_->
            if(!metadata.isAnimated)decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
            val w=metadata.size.width;val h=metadata.size.height
            val limit=if(metadata.isAnimated)1920 else 4096
            val pixels=PandoraMediaBudget.imagePixels(mediaMemory.memoryClass,mediaMemory.isLowRamDevice)
            val factor=min(1.0,min(limit.toDouble()/max(w,h),sqrt(pixels/(w.toDouble()*h))))
            if(factor<1.0)decoder.setTargetSize(max(1,(w*factor).toInt()),max(1,(h*factor).toInt()))
        }
    }
    private fun openVideo(f:File){
        stage.setBackgroundColor(Color.BLACK)
        video.visibility=View.VISIBLE;video.resizeMode=videoFit
        stage.findViewWithTag<View>("videoTouch")?.visibility=View.VISIBLE;transport.visibility=View.VISIBLE;setStatus("")
        try{
            val resumed=if(!inTrash())PandoraPlaybackService.claimVideo(f)else null
            if(resumed==null)PandoraPlaybackService.stopExisting(this)
            val p=resumed?:ExoPlayer.Builder(applicationContext,androidx.media3.exoplayer.DefaultRenderersFactory(applicationContext).setEnableDecoderFallback(true)).setSeekBackIncrementMs(seekStepSeconds*1000L).setSeekForwardIncrementMs(seekStepSeconds*1000L).build()
            p.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),true)
            p.setHandleAudioBecomingNoisy(true)
            p.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
            player=p;playingPath=paths[index];video.player=p;applySubtitleStyle()
            val listener=object:Player.Listener{
                override fun onPlayerError(error:PlaybackException){
                    if(player!==p)return
                    loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)
                    setStatus("Falha na reprodução ("+error.errorCodeName+"). Tente novamente ou use Abrir com.",true)
                    setChrome(true)
                }
                override fun onPlaybackStateChanged(state:Int){
                    if(player!==p)return
                    if(state==Player.STATE_ENDED){
                        savePosition()
                        if((autoNext||queuePlayback)&&!locked&&!pip&&p.repeatMode!=Player.REPEAT_MODE_ONE){
                            val target=(index+1..paths.lastIndex).firstOrNull{isVideoPath(paths[it])}
                            if(target!=null){advancePlayback=true;selectIndex(target);return}
                        }
                        setChrome(true)
                    }
                    if(state==Player.STATE_READY){
                        if(p.duration>0&&p.currentPosition>=p.duration&&p.isCurrentMediaItemSeekable)p.seekTo(0)
                        setStatus("");scheduleHide()
                    }
                    updateTransport()
                }
                override fun onRenderedFirstFrame(){if(player===p){loadingPreview.visibility=View.GONE;loadingPreview.setImageDrawable(null)}}
                override fun onIsPlayingChanged(isPlaying:Boolean){if(player===p){if(isPlaying&&backgroundVideo&&!inTrash())PandoraPlaybackService.arm(this@PandoraMediaActivity,p,"video",paths.toList(),index);updateTransport();scheduleHide()}}
                override fun onVideoSizeChanged(videoSize:androidx.media3.common.VideoSize){if(player===p)applyVideoZoom()}
                override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int){
                    if(player===p){if(reason!=Player.DISCONTINUITY_REASON_SEEK)pendingSeek=null;updateTransport()}
                }
            }
            videoListener=listener;p.addListener(listener)
            if(resumed==null){
                val resume=if(rememberPosition)PandoraVideoPosition.read(playbackPrefs,f)else 0L
                p.setMediaItem(videoItem(f),resume.coerceAtLeast(0L))
                p.setPlaybackSpeed(videoSpeed)
                p.prepare();p.playWhenReady=autoStart||advancePlayback
            }else{videoSpeed=p.playbackParameters.speed;subtitleUri=p.currentMediaItem?.localConfiguration?.subtitleConfigurations?.firstOrNull()?.uri;subtitleOriginal=subtitleUri;subtitlePath=paths[index];subtitleOffset=0L;if(p.playbackState==Player.STATE_IDLE)p.prepare();if(p.playbackState==Player.STATE_READY)setStatus("")}
            p.repeatMode=if(repeatVideo&&!autoNext)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            advancePlayback=false;updateTransport()
            if(backgroundVideo&&!inTrash())PandoraPlaybackService.arm(this,p,"video",paths.toList(),index)
        }catch(e:Exception){loadingPreview.visibility=View.GONE;releasePlayer();setStatus(e.message?:"Reprodução indisponível.",true)}
    }
    private fun themeImageColor()=palette.surface
    private var layerDialog:android.app.Dialog?=null
    private var layerJob:java.util.concurrent.Future<*>?=null
    private data class PanelLayer(val name:String,val visible:Boolean,val opacity:Int,val mode:String,val section:Int)
    private data class PanelNode(val index:Int,val parents:List<Int>,val depth:Int)
    private data class PanelThumbnail(val pixels:IntArray,val width:Int,val height:Int)
    private class PanelDocument(
        val file:File,val length:Long,val modified:Long,val width:Int,val height:Int,
        val layers:Map<Int,PanelLayer>,val nodes:List<PanelNode>,
        val dimensions:(Long,Int)->Pair<Int,Int>,
        val effectiveCount:(Set<Int>)->Int,
        val render:(Set<Int>,Int,Int)->IntArray,
        val region:(Set<Int>,Rect,Int)->IntArray,
        val thumbnail:(Int)->PanelThumbnail,
        val renderBands:(Set<Int>,Int,Int,(Int,Int,IntArray)->Unit)->Unit,
        val backgroundLabel:String="",
        val validationLabel:String="",
        val release:()->Unit={}
    )
    private fun psdPanel(doc:PandoraPsdLayers.Document,forward:Boolean):PanelDocument{
        val nodes=PandoraPsdLayers.hierarchy(doc,forward)
        return PanelDocument(doc.file,doc.length,doc.modified,doc.width,doc.height,
            nodes.associate{node->val l=doc.layers[node.index];node.index to PanelLayer(l.name,l.visible,l.opacity,l.mode,l.section)},
            nodes.map{PanelNode(it.index,it.parents.toList(),it.depth)},
            {pixels,side->PandoraPsdLayers.dimensions(doc,pixels,side)},
            {ids->PandoraPsdLayers.effective(doc,ids,forward).size},
            {ids,w,h->PandoraPsdLayers.render(doc,ids,forward,w,h)},
            {ids,r,n->PandoraPsdLayers.renderRegion(doc,ids,forward,r.left,r.top,r.right,r.bottom,n)},
            {i->val t=PandoraPsdLayers.thumbnail(doc,i);PanelThumbnail(t.pixels,t.width,t.height)},
            {ids,w,h,emit->PandoraPsdLayers.renderBands(doc,ids,forward,w,h,consume=emit)},
            validationLabel=" · Camadas reconstruídas e comparadas com a prévia incorporada")
    }
    private fun ipvPanel(doc:PandoraIpvLayers.Document):PanelDocument{
        val layers=doc.layers.map{l->l.meta.id to PanelLayer(l.meta.name?.takeIf{it.isNotBlank()}?:"ID "+l.meta.id,l.meta.visible,l.meta.opacity,"Não informado",0)}.toMap()
        return PanelDocument(doc.file,doc.length,doc.modified,doc.width,doc.height,
            layers,doc.layers.asReversed().map{PanelNode(it.meta.id,emptyList(),0)},
            {pixels,side->PandoraIpvLayers.dimensions(doc,pixels,side)},
            {ids->ids.size},
            {ids,w,h->PandoraIpvLayers.render(doc,ids,w,h)},
            {ids,r,n->PandoraIpvLayers.renderRegion(doc,ids,r.left,r.top,r.right,r.bottom,n)},
            {i->val t=PandoraIpvLayers.thumbnail(doc,i);PanelThumbnail(t.pixels,t.width,t.height)},
            {ids,w,h,emit->PandoraIpvLayers.renderBands(doc,ids,w,h,emit)},
            if(doc.whiteBackground)" · Fundo branco"else " · Fundo transparente",
            validationLabel=" · Camadas reconstruídas e validadas com a prévia incorporada",
            release={doc.close()})
    }
    private fun showIpvLayers(source:File){
        val token=generation
        busy=true;updateNav();setStatus("Reconstruindo camadas IPV…")
        executor.execute{
            val result=try{Result.success(PandoraIpvLayers.open(source,cacheDir))}
                catch(e:Exception){Result.failure<PandoraIpvLayers.Document>(e)}
                catch(_:OutOfMemoryError){Result.failure<PandoraIpvLayers.Document>(IllegalStateException("Memória insuficiente."))}
            runOnUiThread{
                if(dead||token!=generation){result.getOrNull()?.close();return@runOnUiThread}
                busy=false;updateNav();setStatus("")
                result.onSuccess{doc->
                    try{layerPanel(ipvPanel(doc))}
                    catch(e:Exception){doc.close();Toast.makeText(this,e.message?:"Camadas indisponíveis.",Toast.LENGTH_LONG).show()}
                }.onFailure{
                    AlertDialog.Builder(this).setTitle("Camadas indisponíveis")
                        .setMessage((it.message?:"Formato não reconhecido.")+"\nA prévia achatada permanece disponível.")
                        .setPositiveButton("Voltar",null).show()
                }
            }
        }
    }
    private fun showPsdLayers(){
        val source=file?:return
        if(busy)return
        if(source.extension.equals("ipv",true)){showIpvLayers(source);return}
        if(source.extension.lowercase() !in setOf("psd","psb"))return
        val token=generation
        busy=true;updateNav();setStatus("Lendo camadas…")
        executor.execute{
            val result=try{
                val doc=PandoraPsdLayers.read(source)
                // Decode the actual merged PNG once and compare both layer orders.
                val bytes=PandoraPsdPreview.png(source,64)
                val merged=BitmapFactory.decodeByteArray(bytes,0,bytes.size)?:error("Prévia indisponível.")
                val forward=try{
                    val pixels=IntArray(merged.width*merged.height)
                    merged.getPixels(pixels,0,merged.width,0,0,merged.width,merged.height)
                    PandoraPsdLayers.chooseOrder(doc,pixels,merged.width,merged.height)
                }finally{merged.recycle()}
                Result.success(doc to forward)
            }catch(e:Exception){Result.failure<Pair<PandoraPsdLayers.Document,Boolean>>(e)}
            catch(_:OutOfMemoryError){Result.failure<Pair<PandoraPsdLayers.Document,Boolean>>(IllegalStateException("Memória insuficiente."))}
            runOnUiThread{
                if(dead||token!=generation)return@runOnUiThread
                busy=false;updateNav();setStatus("")
                result.onSuccess{(doc,forward)->layerPanel(psdPanel(doc,forward))}
                    .onFailure{AlertDialog.Builder(this).setTitle("Camadas indisponíveis")
                        .setMessage((it.message?:"Formato não suportado.")+"\nA prévia achatada permanece disponível.")
                        .setPositiveButton("Voltar",null).show()}
            }
        }
    }
    private fun layerPanel(doc:PanelDocument){
        val nodes=doc.nodes
        val byIndex=nodes.associateBy{it.index}
        val original=nodes.filter{doc.layers.getValue(it.index).visible}.map{it.index}.toSet()
        val visible=original.toMutableSet()
        val all=nodes.map{it.index}.toSet()
        val rasterCount=nodes.count{doc.layers.getValue(it.index).section==0}
        val collapsed=mutableSetOf<Int>()
        var selected=nodes.firstOrNull()?.index
        fun effectiveCount(selection:Set<Int>)=doc.effectiveCount(selection)
        val (w,h)=doc.dimensions(minOf(3_000_000L,PandoraMediaBudget.imagePixels(mediaMemory.memoryClass,mediaMemory.isLowRamDevice).toLong()),2048)
        val panel=row(false).apply{setBackgroundColor(palette.background)}
        val head=row(true).apply{setBackgroundColor(palette.card)}
        val title=label(doc.file.name,13f).apply{
            setTextColor(palette.ink);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
        }
        val dialog=android.app.Dialog(this,palette.style).apply{
            requestWindowFeature(Window.FEATURE_NO_TITLE);setCanceledOnTouchOutside(false)
        }
        head.addView(iconButton(R.drawable.mv_back,"Voltar"){dialog.dismiss()},LinearLayout.LayoutParams(dp(48),dp(52)))
        head.addView(title,LinearLayout.LayoutParams(0,dp(52),1f))
        val export=button("PNG","Exportar camadas visíveis"){}.apply{isEnabled=false;setTextColor(palette.accent)}
        val toggleLayers=button("›","Recolher painel de camadas"){}.apply{setTextColor(palette.accent)}
        head.addView(toggleLayers,LinearLayout.LayoutParams(dp(48),dp(52)))
        head.addView(export,LinearLayout.LayoutParams(dp(68),dp(52)))
        panel.addView(head,LinearLayout.LayoutParams(-1,dp(52)))
        val workspace=row(true)
        val preview=MediaZoomView(this).apply{
            background=CheckerBackground(dp(14));contentDescription="Composição das camadas visíveis; use pinça para zoom"
        }
        workspace.addView(preview,LinearLayout.LayoutParams(0,-1,1f))
        val rail=row(false).apply{
            gravity=Gravity.TOP;setBackgroundColor(palette.surface);setPadding(dp(3),dp(3),dp(3),dp(3))
        }
        val railWidth=(resources.displayMetrics.widthPixels/resources.displayMetrics.density*.31f).toInt().coerceIn(112,170)
        workspace.addView(rail,LinearLayout.LayoutParams(dp(railWidth),-1))
        toggleLayers.setOnClickListener{
            val hide=rail.visibility==View.VISIBLE
            rail.visibility=if(hide)View.GONE else View.VISIBLE
            toggleLayers.text=if(hide)"‹" else "›"
            toggleLayers.contentDescription=if(hide)"Abrir painel de camadas" else "Recolher painel de camadas"
        }
        val railTitle=label("Camadas · $rasterCount",12f).apply{setTextColor(palette.ink);gravity=Gravity.CENTER}
        rail.addView(railTitle,LinearLayout.LayoutParams(-1,dp(34)))
        val list=row(false).apply{gravity=Gravity.TOP}
        val scroller=ScrollView(this).apply{isFillViewport=false;addView(list)}
        rail.addView(scroller,LinearLayout.LayoutParams(-1,0,1f))
        panel.addView(workspace,LinearLayout.LayoutParams(-1,0,1f))
        val pager=row(true)
        val pageLabel=label("",11f).apply{gravity=Gravity.CENTER;setTextColor(palette.muted)}
        val back=button("‹","Camadas anteriores"){}
        val next=button("›","Próximas camadas"){}
        pager.addView(back,LinearLayout.LayoutParams(dp(35),dp(42)))
        pager.addView(pageLabel,LinearLayout.LayoutParams(0,dp(42),1f))
        pager.addView(next,LinearLayout.LayoutParams(dp(35),dp(42)))
        rail.addView(pager)
        val status=label("Compondo…",12f).apply{setTextColor(palette.muted);maxLines=2;setPadding(dp(10),dp(3),dp(10),dp(3))}
        panel.addView(status,LinearLayout.LayoutParams(-1,dp(40)))
        val tools=row(true).apply{setBackgroundColor(palette.card)}
        val restore=button("Restaurar","Restaurar visibilidade original"){}
        val isolate=button("Isolar","Isolar camada selecionada"){}
        val more=button("Opções","Opções de camadas"){}
        listOf(restore,isolate,more).forEach{tools.addView(it,LinearLayout.LayoutParams(0,dp(48),1f))}
        panel.addView(tools,LinearLayout.LayoutParams(-1,dp(48)))
        val eyes=linkedMapOf<Int,ImageButton>()
        val cards=linkedMapOf<Int,View>()
        val thumbWorker=Executors.newSingleThreadExecutor()
        var thumbJob:java.util.concurrent.Future<*>?=null
        var thumbRevision=0;var start=0
        val thumbs=mutableListOf<Bitmap>()
        var ordered=nodes.map{it.index}
        val pageSize=16
        var closed=false;var revision=0
        var shown:Bitmap?=null;var rendered=false;var handedOff=false;var previewReady=false
        var checker=true
        fun updateEyes(){
            eyes.forEach{(i,eye)->
                val enabled=i in visible
                eye.setImageResource(if(enabled)R.drawable.ed_eye else R.drawable.ed_eye_off)
                eye.setColorFilter(if(enabled)palette.accent else palette.muted)
                eye.contentDescription=(if(enabled)"Ocultar " else "Mostrar ")+doc.layers.getValue(i).name
                eye.isSelected=enabled
            }
            cards.forEach{(i,card)->card.background=GradientDrawable().apply{
                setColor(if(i==selected)palette.card else palette.surface);cornerRadius=dp(7).toFloat()
                setStroke(dp(if(i==selected)2 else 1),if(i==selected)palette.accent else palette.line)
            }}
            isolate.isEnabled=selected!=null
        }
        fun refresh(){
            if(closed)return
            val token=++revision;val selection=visible.toSet()
            layerJob?.cancel(true);rendered=false;export.isEnabled=false;preview.setRegionSource(null,null)
            status.text=effectiveCount(selection).toString()+" / "+rasterCount+" visíveis · Atualizando…"
            layerJob=executor.submit{
                val bitmap=try{Bitmap.createBitmap(doc.render(selection,w,h),w,h,Bitmap.Config.ARGB_8888)}
                catch(_:Exception){null}catch(_:OutOfMemoryError){null}
                runOnUiThread{
                    if(dead||closed||token!=revision){bitmap?.recycle();return@runOnUiThread}
                    if(bitmap==null){status.text="Não foi possível compor a seleção.";return@runOnUiThread}
                    preview.setImageBitmap(bitmap)
                    if(!previewReady){preview.resetZoom();previewReady=true}
                    preview.setRegionSource(android.util.Size(doc.width,doc.height)){r,n->
                        val rw=(r.width()-1)/n+1;val rh=(r.height()-1)/n+1
                        Bitmap.createBitmap(doc.region(selection,r,n),rw,rh,Bitmap.Config.ARGB_8888)
                    }
                    shown?.recycle();shown=bitmap
                    status.text=effectiveCount(selection).toString()+" / "+rasterCount+" visíveis · "+doc.width+" × "+doc.height+doc.backgroundLabel
                    rendered=true;export.isEnabled=true
                }
            }
        }
        fun select(values:Set<Int>){visible.clear();visible.addAll(values);updateEyes();refresh()}
        fun details(i:Int){
            val layer=doc.layers.getValue(i)
            AlertDialog.Builder(this).setTitle(layer.name)
                .setMessage("Opacidade: "+(layer.opacity*100/255)+"%\nModo: "+layer.mode.trim()+doc.validationLabel)
                .setPositiveButton("Voltar",null).show()
        }
        fun clearThumbs(){
            ++thumbRevision;thumbJob?.cancel(true);thumbJob=null
            list.removeAllViews();eyes.clear();cards.clear();thumbs.forEach{it.recycle()};thumbs.clear()
        }
        fun showGroup(){
            clearThumbs()
            val token=thumbRevision
            ordered=nodes.filter{node->node.parents.none{it in collapsed}}.map{it.index}
            start=start.coerceAtMost(((ordered.size-1).coerceAtLeast(0)/pageSize)*pageSize)
            val end=minOf(start+pageSize,ordered.size)
            pageLabel.text=if(ordered.isEmpty())"0" else (start+1).toString()+"–"+end
            back.isEnabled=start>0;next.isEnabled=end<ordered.size
            val positions=ordered.subList(start,end).toList()
            val images=positions.map{i->
                val layer=doc.layers.getValue(i);val node=byIndex.getValue(i)
                val isGroup=layer.section in 1..2
                val item=row(false).apply{
                    gravity=Gravity.TOP;setPadding(dp(4+minOf(2,node.depth)*3),dp(3),dp(4),dp(3));isClickable=true
                    setOnClickListener{selected=i;updateEyes()};setOnLongClickListener{details(i);true}
                }
                cards[i]=item
                val heading=row(true)
                val name=label((if(isGroup)(if(i in collapsed)"› "else "⌄ ")else "")+layer.name,11f).apply{
                    setTextColor(palette.ink);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END
                    contentDescription="Selecionar "+layer.name
                    setOnClickListener{selected=i;if(isGroup){if(!collapsed.add(i))collapsed.remove(i);showGroup()}else updateEyes()}
                }
                heading.addView(name,LinearLayout.LayoutParams(0,dp(44),1f))
                val eye=ImageButton(this).apply{
                    background=ColorDrawable(Color.TRANSPARENT);setPadding(dp(8),dp(8),dp(8),dp(8));scaleType=ImageView.ScaleType.FIT_CENTER
                    setOnClickListener{if(!visible.add(i))visible.remove(i);updateEyes();refresh()}
                }
                eyes[i]=eye;heading.addView(eye,LinearLayout.LayoutParams(dp(44),dp(44)));item.addView(heading)
                val thumb=ImageView(this).apply{
                    scaleType=ImageView.ScaleType.FIT_CENTER;background=CheckerBackground(dp(5))
                    setImageResource(if(isGroup)R.drawable.mv_folder else R.drawable.mv_image)
                    contentDescription="Miniatura de "+layer.name
                    setOnClickListener{selected=i;if(isGroup){if(!collapsed.add(i))collapsed.remove(i);showGroup()}else updateEyes()}
                    setOnLongClickListener{details(i);true}
                }
                item.addView(thumb,LinearLayout.LayoutParams(-1,dp(62)))
                list.addView(item,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(4)})
                thumb
            }
            updateEyes();scroller.scrollTo(0,0)
            thumbJob=thumbWorker.submit{
                for((j,i) in positions.withIndex()){
                    if(Thread.currentThread().isInterrupted)break
                    if(doc.layers.getValue(i).section!=0)continue
                    val bitmap=try{val t=doc.thumbnail(i);Bitmap.createBitmap(t.pixels,t.width,t.height,Bitmap.Config.ARGB_8888)}
                    catch(_:Exception){null}catch(_:OutOfMemoryError){null}
                    if(bitmap!=null){
                        if(Thread.currentThread().isInterrupted){bitmap.recycle();break}
                        runOnUiThread{
                            if(dead||closed||token!=thumbRevision){bitmap.recycle();return@runOnUiThread}
                            thumbs.add(bitmap);images[j].setImageBitmap(bitmap)
                        }
                    }
                }
            }
        }
        restore.setOnClickListener{select(original)}
        isolate.setOnClickListener{
            val i=selected?:return@setOnClickListener
            val node=byIndex.getValue(i);val chosen=(node.parents+i).toMutableSet()
            if(doc.layers.getValue(i).section in 1..2)nodes.filter{i in it.parents}.forEach{chosen.add(it.index)}
            select(chosen)
        }
        more.setOnClickListener{
            val actions=listOf("Mostrar todas","Ocultar todas","Ajustar zoom",if(checker)"Fundo sólido"else "Fundo quadriculado","Detalhes da camada")
            AlertDialog.Builder(this).setTitle("Camadas").setItems(actions.toTypedArray()){_,which->
                when(which){0->select(all);1->select(emptySet());2->preview.resetZoom()
                    3->{checker=!checker;preview.background=if(checker)CheckerBackground(dp(14))else ColorDrawable(palette.background)}
                    4->selected?.let{details(it)}
                }
            }.show()
        }
        back.setOnClickListener{start=(start-pageSize).coerceAtLeast(0);showGroup()}
        next.setOnClickListener{if(start+pageSize<ordered.size){start+=pageSize;showGroup()}}
        dialog.setContentView(panel)
        dialog.setOnDismissListener{
            closed=true;++revision;layerJob?.cancel(true);layerJob=null;preview.setImageDrawable(null);preview.closeRegions();shown?.recycle()
            clearThumbs();thumbWorker.shutdownNow()
            if(!handedOff)doc.release()
            if(layerDialog===dialog)layerDialog=null
        }
        layerDialog=dialog;dialog.show()
        dialog.window?.apply{setBackgroundDrawable(ColorDrawable(palette.background));setDimAmount(0f);setLayout(-1,-1)}
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(panel){view,insets->
            val bars=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom);insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(panel)
        showGroup()
        export.setOnClickListener{
            if(!rendered)return@setOnClickListener
            val selection=visible.toSet()
            val reduced=doc.dimensions(3_000_000L,2048)
            val full=doc.width to doc.height
            val sizes=listOf(full,reduced).distinct()
            val labels=sizes.mapIndexed{i,(width,height)->(if(i==0)"Original"else "Reduzida")+" · "+width+" × "+height}
            var resolution=0
            AlertDialog.Builder(this).setTitle("Resolução do PNG · "+effectiveCount(selection)+" camadas")
                .setSingleChoiceItems(labels.toTypedArray(),0){_,which->resolution=which}
                .setNegativeButton("Cancelar",null).setPositiveButton("Salvar"){_,_->
                    val (ew,eh)=sizes[resolution];handedOff=true;dialog.dismiss();exportLayerSelection(doc,selection,ew,eh)
                }.show()
        }
        refresh()
    }
    private var layerExportDialog:AlertDialog?=null
    private var layerExportCancel:java.util.concurrent.atomic.AtomicBoolean?=null
    private var layerExportSource:PanelDocument?=null
    private fun exportLayerSelection(doc:PanelDocument,visible:Set<Int>,w:Int,h:Int){
        if(busy){doc.release();return}
        layerExportSource=doc
        busy=true;updateNav();setStatus("Exportando camadas…")
        val cancelled=java.util.concurrent.atomic.AtomicBoolean(false)
        layerExportCancel=cancelled
        val panel=row(false).apply{setPadding(dp(16),dp(8),dp(16),dp(8))}
        val progress=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=100}
        val caption=label("0% · "+w+" × "+h,13f).apply{setTextColor(palette.ink)}
        panel.addView(caption);panel.addView(progress)
        val dialog=AlertDialog.Builder(this).setTitle("Exportando PNG").setView(panel)
            .setNegativeButton("Cancelar",null).setCancelable(false).create()
        layerExportDialog=dialog;dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener{
            cancelled.set(true);it.isEnabled=false;caption.text="Cancelando…"
        }
        executor.execute{
            val result=try{
                val folder=session.bridge.exportFolder()
                val name=PandoraConflictNames.fit(doc.file.nameWithoutExtension,"_camadas.png")
                var target=File(folder,name)
                for(i in 1..10000){if(!target.exists())break;target=File(folder,PandoraConflictNames.candidate(name,false,i))}
                require(!target.exists()){"Nome de saída indisponível."}
                val raw=w.toLong()*h*4+h
                PandoraStorageErrors.requireSpace(folder,raw+raw/100+1_048_576)
                val temp=File.createTempFile(".pandora-layers-",".part",folder)
                try{
                    temp.outputStream().use{out->
                        var lastPercent=-1
                        PandoraStreamingPng.write(out,w,h){emit->
                            doc.renderBands(visible,w,h){start,rows,pixels->
                                if(cancelled.get())throw java.io.InterruptedIOException("Exportação cancelada.")
                                emit(start,rows,pixels)
                                val percent=(start+rows)*100/h
                                if(percent!=lastPercent){
                                    lastPercent=percent
                                    runOnUiThread{
                                        if(!dead&&busy&&!cancelled.get()){
                                            setStatus("Exportando camadas… "+percent+"%")
                                            progress.progress=percent;caption.text=percent.toString()+"% · "+w+" × "+h
                                        }
                                    }
                                }
                            }
                        }
                        out.fd.sync()
                    }
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeFile(temp.path,bounds)
                    require(bounds.outWidth==w&&bounds.outHeight==h&&temp.length()>0){"PNG inválido."}
                    require(doc.file.length()==doc.length&&doc.file.lastModified()==doc.modified){"Documento alterado."}
                    if(cancelled.get()||Thread.currentThread().isInterrupted)throw java.io.InterruptedIOException("Exportação cancelada.")
                    java.nio.file.Files.move(temp.toPath(),target.toPath())
                    runCatching{android.media.MediaScannerConnection.scanFile(this,arrayOf(target.path),null,null)}
                }finally{temp.delete()}
                Result.success(target.name)
            }catch(e:Exception){Result.failure<String>(e)}catch(_:OutOfMemoryError){Result.failure<String>(IllegalStateException("Memória insuficiente."))}
            finally{doc.release()}
            runOnUiThread{
                if(layerExportSource===doc)layerExportSource=null
                if(layerExportDialog===dialog){layerExportDialog=null;layerExportCancel=null;dialog.dismiss()}
                if(dead)return@runOnUiThread
                busy=false;updateNav();setStatus("")
                Toast.makeText(this,result.fold({"Salvo em Exportações: "+it},{it.message?:"Falha ao exportar."}),Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun showImageEditor(){
        val f=file?:return
        if(busy||isVideo||inTrash())return
        if(f.extension.lowercase() !in PandoraImageEdit.supported){
            Toast.makeText(this,"Editor disponível para JPEG, PNG, BMP e WebP estáticos.",Toast.LENGTH_LONG).show();return
        }
        val path=paths.getOrNull(index)?:return
        val token=generation;val size=f.length();val modified=f.lastModified()
        busy=true;updateNav();setStatus("Preparando edição…")
        executor.execute{
            val result=try{
                Result.success(ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)){decoder,info,_->
                    require(!info.isAnimated){"Imagens animadas não são editadas."}
                    val (w,h)=PandoraImageEdit.fit(info.size.width,info.size.height,640)
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;decoder.setTargetSize(w,h)
                })
            }catch(e:Exception){Result.failure<Bitmap>(e)}
            catch(_:OutOfMemoryError){Result.failure<Bitmap>(IllegalStateException("Memória insuficiente."))}
            runOnUiThread{
                if(dead||token!=generation){result.getOrNull()?.recycle();return@runOnUiThread}
                busy=false;updateNav();setStatus("")
                result.onSuccess{preview->imageEditDialog(f,path,modified,size,preview)}
                    .onFailure{Toast.makeText(this,it.message?:"Imagem indisponível.",Toast.LENGTH_LONG).show()}
            }
        }
    }

    private var imageEditorDialog:PandoraImageEditorDialog?=null
    private var imageOverlayTarget:PandoraImageEditorDialog?=null
    private val imageOverlayPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        val target=imageOverlayTarget;imageOverlayTarget=null
        if(uri!=null)prepareImageOverlay(uri,target)
    }
    private fun pickImageOverlay(){
        val target=imageEditorDialog?:return
        imageOverlayTarget=target
        try{imageOverlayPicker.launch(arrayOf("image/*"))}catch(_:Exception){
            imageOverlayTarget=null;Toast.makeText(this,"Não foi possível abrir o seletor de arquivos.",Toast.LENGTH_SHORT).show()
        }
    }
    private fun prepareImageOverlay(uri:android.net.Uri,target:PandoraImageEditorDialog?){
        if(target==null)return
        val token=generation
        executor.execute{
            var temporary:File?=null
            try{
                val file=File(cacheDir,"pandora-editor-overlay-"+UUID.randomUUID()+".img");temporary=file
                val input=contentResolver.openInputStream(uri)?:error("Imagem de sobreposição inacessível.")
                input.use{source->FileOutputStream(file).use{raw->
                    val out=raw.buffered();val buffer=ByteArray(65536);var total=0L
                    while(true){
                        if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
                        val count=source.read(buffer);if(count<0)break
                        total+=count;require(total<=16L*1024*1024){"Imagem de sobreposição grande demais."}
                        out.write(buffer,0,count)
                    }
                    require(total>0){"Imagem de sobreposição vazia."};out.flush();raw.fd.sync()
                }}
                runOnUiThread{
                    if(dead||token!=generation||imageEditorDialog!==target||!target.isShowing()){file.delete();return@runOnUiThread}
                    if(!target.setOverlay(file))file.delete()
                }
            }catch(e:Exception){
                temporary?.delete()
                runOnUiThread{if(!dead)Toast.makeText(this,"Não foi possível preparar a sobreposição: "+e.message,Toast.LENGTH_LONG).show()}
            }
        }
    }
    private fun imageEditDialog(source:File,path:String,modified:Long,size:Long,original:Bitmap){
        val dialog=PandoraImageEditorDialog(this,source,path,modified,size,original,originalImageSize(source),overlayPicker={pickImageOverlay()}){request,onSaved->saveImageEdit(request,onSaved)}
        dialog.onClosed={if(imageEditorDialog===dialog)imageEditorDialog=null;if(imageOverlayTarget===dialog)imageOverlayTarget=null}
        imageEditorDialog=dialog;dialog.show()
    }
    private fun saveImageEdit(request:org.json.JSONObject,onSaved:(File?)->Unit){
        busy=true;updateNav();setStatus("Editando…")
        val token=generation
        executor.execute{
            val answer=try{org.json.JSONObject(session.bridge.action("moduleImageEdit",request.toString()))}
            catch(e:Exception){org.json.JSONObject().put("ok",false).put("message",e.message)}
            catch(_:OutOfMemoryError){org.json.JSONObject().put("ok",false).put("message","Memória insuficiente.")}
            runOnUiThread{
                if(dead||token!=generation)return@runOnUiThread
                busy=false;updateNav();setStatus("")
                val outputPaths=answer.optJSONArray("outputPaths")
                val saved=if(answer.optBoolean("ok")&&outputPaths!=null&&outputPaths.length()>0)outputPaths.getString(0)else null
                onSaved(saved?.let{File(it)})
                Toast.makeText(this,answer.optString("message","Edição concluída."),Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun panoramaShell(content:View):android.app.Dialog{
        val dialog=android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar_Fullscreen)
        val root=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        root.addView(content,FrameLayout.LayoutParams(-1,-1))
        val close=Button(this).apply{text="Fechar 360°";setOnClickListener{dialog.dismiss()}}
        root.addView(close,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.RIGHT).apply{topMargin=dp(8);rightMargin=dp(8)})
        dialog.setContentView(root);dialog.setCancelable(true)
        return dialog
    }
    private fun showPanorama(){
        val f=file?:return
        if(busy||panoramaDialog!=null)return
        if(isVideo){
            val p=player?:return
            val size=p.videoSize
            if(size.height<=0||size.width.toFloat()/size.height !in 1.85f..2.15f){
                Toast.makeText(this,"Modo 360° para vídeos equiretangulares 2:1.",Toast.LENGTH_LONG).show();return
            }
            AlertDialog.Builder(this).setTitle("Vídeo panorâmico 360°")
                .setMessage("Use somente vídeos equiretangulares 2:1. Arraste para mudar a direção. O modo normal será restaurado ao fechar.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Abrir"){_,_->
                    if(player!==p||dead)return@setPositiveButton
                    val sphere=layoutInflater.inflate(R.layout.pandora_panorama_video,null,false) as PlayerView
                    val dialog=panoramaShell(sphere)
                    panoramaDialog=dialog
                    dialog.setOnDismissListener{
                        sphere.onPause()
                        if(player===p)PlayerView.switchTargetView(p,sphere,video)else sphere.player=null
                        panoramaDialog=null
                    }
                    dialog.show()
                    PlayerView.switchTargetView(p,video,sphere)
                    sphere.onResume()
                }.show()
            return
        }
        if(f.extension.lowercase() !in PandoraImageEdit.supported){
            Toast.makeText(this,"Imagem panorâmica estática compatível necessária.",Toast.LENGTH_LONG).show();return
        }
        val token=generation
        busy=true;updateNav();setStatus("Preparando panorama…")
        executor.execute{
            val result=try{
                Result.success(ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)){decoder,info,_->
                    require(!info.isAnimated&&info.size.height>0&&info.size.width.toFloat()/info.size.height in 1.85f..2.15f){"Use uma imagem equiretangular 2:1."}
                    val (w,h)=PandoraImageEdit.fit(info.size.width,info.size.height,2048)
                    decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;decoder.setTargetSize(w,h)
                })
            }catch(e:Exception){Result.failure<Bitmap>(e)}catch(_:OutOfMemoryError){Result.failure<Bitmap>(IllegalStateException("Memória insuficiente para panorama."))}
            runOnUiThread{
                if(dead||token!=generation){result.getOrNull()?.recycle();return@runOnUiThread}
                busy=false;updateNav();setStatus("")
                result.onSuccess{bitmap->
                    val view=PandoraPanoramaView(this,bitmap)
                    val dialog=panoramaShell(view);panoramaDialog=dialog
                    dialog.setOnDismissListener{view.onPause();bitmap.recycle();panoramaDialog=null}
                    dialog.show();view.onResume()
                }.onFailure{Toast.makeText(this,it.message?:"Panorama indisponível.",Toast.LENGTH_LONG).show()}
            }
        }
    }
    private fun showExport(){
        val f=file?:return
        if(isVideo||busy)return
        if(f.extension.equals("ipv",true)){
            val path=paths[index]
            AlertDialog.Builder(this).setTitle("Exportar prévia IPV")
                .setMessage("Copiar o PNG incorporado, na resolução em que foi salvo, sem redimensionar ou recodificar. Não exporta camadas individuais nem reconstrói o histórico. O projeto original permanece intacto.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Salvar PNG"){_,_->exportImage(ExportRequest(path,"image/png","png"))}.show()
            return
        }
        choose("Salvar como",listOf("PNG · sem perdas","JPG · fundo branco",if(android.os.Build.VERSION.SDK_INT>=30)"WebP · sem perdas"else "WebP · qualidade 95%")){i->
            val ext=listOf("png","jpg","webp")[i]
            val mime=listOf("image/png","image/jpeg","image/webp")[i]
            exportImage(ExportRequest(paths[index],mime,ext))
        }
    }
    private fun showExifRemoval(){
        val f=file?:return
        if(busy||isVideo)return
        if(f.extension.lowercase() !in setOf("jpg","jpeg","jpe")){
            Toast.makeText(this,"Cópia sem EXIF disponível inicialmente para JPEG.",Toast.LENGTH_LONG).show();return
        }
        AlertDialog.Builder(this).setTitle("Criar cópia sem EXIF")
            .setMessage("Salvar uma nova imagem PNG, sem copiar os metadados EXIF do JPEG. A orientação visual será preservada pelo decodificador. O original não será alterado. O PNG pode ser maior.")
            .setNegativeButton("Cancelar",null).setPositiveButton("Salvar cópia"){_,_->exportImage(ExportRequest(paths[index],"image/png","png",true))}.show()
    }
    private fun exportImage(request:ExportRequest){
        if(busy)return
        busy=true;updateNav();setStatus("Convertendo…")
        executor.execute{
            val result=runCatching{
                val source=session.bridge.viewerFile(request.path)
                val ext=source.extension.lowercase()
                val folder=session.bridge.exportFolder()
                val stem=source.nameWithoutExtension+if(request.privateCopy)" - sem EXIF" else ""
                var target=File(folder,stem+"."+request.ext)
                var suffix=1
                while(target.exists()){target=File(folder,stem+" ("+(suffix++)+")."+request.ext)}
                val temp=File(folder,".pandora-"+UUID.randomUUID()+".part")
                try{
                if(ext=="ipv"&&request.ext=="png"){
                    val info=PandoraIpvPreview.savedPreview(source)?:error("Prévia final IPV não reconhecida.")
                    PandoraStorageErrors.requireSpace(folder,info.size.toLong()+65536)
                    temp.outputStream().use{out->PandoraIpvPreview.copySavedPreview(source,out);out.fd.sync()}
                    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    BitmapFactory.decodeFile(temp.path,bounds)
                    require(bounds.outWidth==info.width&&bounds.outHeight==info.height&&temp.length()==info.size.toLong()){"PNG IPV inválido."}
                }else if(ext in setOf("rpgmvp","png_")&&request.ext=="png"){
                    val bytes=session.bridge.viewerRpg(source)
                    temp.outputStream().use{it.write(bytes)}
                }else{
                    val special=ext in setOf("svg","svgz","psd","psb","rpgmvp","png_","ipv")
                    val bitmap=if(special){
                        val d=decode(source,null)
                        val w=d.intrinsicWidth;val h=d.intrinsicHeight
                        require(w>0&&h>0&&w.toLong()*h<=16_000_000){"Imagem grande demais."}
                        Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also{out->d.setBounds(0,0,w,h);d.draw(Canvas(out))}
                    }else{
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(source)){decoder,info,_->
                            val maxPixels=if(request.privateCopy)PandoraMediaBudget.imagePixels(mediaMemory.memoryClass,mediaMemory.isLowRamDevice).toLong() else 16_000_000L
                            require(info.size.width.toLong()*info.size.height<=maxPixels){"Imagem grande demais para exportação integral nesta versão."}
                            decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE
                        }
                    }
                    var output=bitmap
                    try{
                        if(request.ext=="jpg"){
                            output=Bitmap.createBitmap(bitmap.width,bitmap.height,Bitmap.Config.ARGB_8888)
                            Canvas(output).apply{drawColor(Color.WHITE);drawBitmap(bitmap,0f,0f,null)}
                        }
                        val format=when(request.ext){"jpg"->Bitmap.CompressFormat.JPEG;"webp"->if(android.os.Build.VERSION.SDK_INT>=30)Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP;else->Bitmap.CompressFormat.PNG}
                        temp.outputStream().use{check(output.compress(format,95,it)){"Falha ao codificar."}}
                    }finally{if(output!==bitmap)output.recycle();bitmap.recycle()}
                }
                java.nio.file.Files.move(temp.toPath(),target.toPath())
                }finally{temp.delete()}
                target.name
            }
            runOnUiThread{
                if(dead)return@runOnUiThread
                busy=false;updateNav();setStatus("")
                Toast.makeText(this,if(result.isSuccess)"Salvo em Documents/Pandora/Exportações: "+result.getOrNull() else result.exceptionOrNull()?.message?:"Falha na conversão.",Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun showExif(){
        val f=file?:return
        executor.execute{
            val details=mutableListOf<Pair<String,String>>()
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            runCatching{BitmapFactory.decodeFile(f.absolutePath,bounds)}
            if(bounds.outWidth>0&&bounds.outHeight>0)details.add("Resolução original" to (bounds.outWidth.toString()+" × "+bounds.outHeight))
            runCatching{
                val exif=android.media.ExifInterface(f.absolutePath)
                val tags=listOf("Make" to "Fabricante","Model" to "Câmera","DateTimeOriginal" to "Data da captura","Orientation" to "Orientação","ExposureTime" to "Exposição","FNumber" to "Abertura","PhotographicSensitivity" to "ISO","FocalLength" to "Distância focal","Software" to "Software","WhiteBalance" to "Balanço de branco","Flash" to "Flash","LensMake" to "Fabricante da lente","LensModel" to "Lente","DateTimeDigitized" to "Digitalização","ExposureBiasValue" to "Compensação de exposição","ExposureProgram" to "Programa de exposição","MeteringMode" to "Medição","FocalLengthIn35mmFilm" to "Distância focal equivalente","ColorSpace" to "Espaço de cor","Artist" to "Autor","Copyright" to "Direitos autorais","GPSLatitude" to "Latitude (EXIF)","GPSLatitudeRef" to "Hemisfério latitude","GPSLongitude" to "Longitude (EXIF)","GPSLongitudeRef" to "Hemisfério longitude","GPSAltitude" to "Altitude (EXIF)")
                for((tag,label)in tags)exif.getAttribute(tag)?.takeIf{it.isNotBlank()}?.let{details.add(label to it)}
            }
            runOnUiThread{
                if(dead||file!=f)return@runOnUiThread
                val text=if(details.isEmpty())"Nenhum metadado compatível encontrado." else details.joinToString("\n\n"){it.first+": "+it.second}
                AlertDialog.Builder(this).setTitle("Metadados da imagem").setMessage(text).setPositiveButton("Voltar",null).show()
            }
        }
    }
    private fun applyImageBackground(){
        val d=image.drawable?:return
        val ext=file?.extension?.lowercase().orEmpty()
        val alpha=(d as? BitmapDrawable)?.bitmap?.hasAlpha()==true||ext in setOf("svg","svgz","png","png_","rpgmvp","webp","gif","apng","psd","psb","ipv")
        stage.background=selectedImageBackground(alpha)
    }
    private fun selectedImageBackground(alpha:Boolean=false):Drawable=when(imageBackground){
            "white"->ColorDrawable(Color.WHITE)
            "black"->ColorDrawable(Color.BLACK)
            "theme"->ColorDrawable(themeImageColor())
            "gray25"->ColorDrawable(0xff404040.toInt())
            "gray50"->ColorDrawable(0xff808080.toInt())
            "gray75"->ColorDrawable(0xffbfbfbf.toInt())
            "checker"->CheckerBackground(dp(12))
            else->if(alpha)CheckerBackground(dp(12))else ColorDrawable(themeImageColor())
        }
    private fun showBackground(){
        val keys=listOf("theme","gray25","gray50","gray75","checker","black","white")
        choose("Fundo da imagem",listOf("Tema atual","Cinza 25%","Cinza 50%","Cinza 75%","Quadriculado","Preto","Branco"),keys.indexOf(imageBackground)){i->
            imageBackground=keys[i];playbackPrefs.edit().putString("imageBackground",imageBackground).apply();applyImageBackground()
        }
    }
    private fun togglePixelZoom(){
        pixelZoom=!pixelZoom;image.forcePixels=pixelZoom
        playbackPrefs.edit().putBoolean("pixelZoom",pixelZoom).apply()
        Toast.makeText(this,if(pixelZoom)"Zoom de pixels ativado" else "Zoom normal",Toast.LENGTH_SHORT).show()
    }
    private fun choose(title:String,names:List<String>,selected:Int=-1,action:(Int)->Unit){
        val panel=row(false).apply{
            background=GradientDrawable().apply{
                setColor(palette.card)
                cornerRadius=dp(12).toFloat()
            };setPadding(dp(12),dp(10),dp(12),dp(8))
        }
        val fg=palette.ink
        panel.addView(label(title,16f).apply{setTextColor(fg);setPadding(dp(8),dp(5),dp(8),dp(12))})
        val list=row(false)
        val scroll=ScrollView(this).apply{addView(list)}
        panel.addView(scroll,LinearLayout.LayoutParams(-1,min(dp(names.size*44),max(dp(120),stage.height-dp(150)))))
        val dialog=AlertDialog.Builder(this).setView(panel).create()
        names.forEachIndexed{i,name->
            val item=row(true).apply{
                isClickable=true;isFocusable=true;setPadding(dp(8),0,dp(8),0)
                background=RippleDrawable(android.content.res.ColorStateList.valueOf(0x33b59a76),ColorDrawable(Color.TRANSPARENT),ColorDrawable(Color.WHITE))
                setOnClickListener{dialog.dismiss();action(i)}
            }
            val icon=ImageView(this).apply{setImageResource(if(i==selected)R.drawable.mv_check else R.drawable.mv_more);setColorFilter(fg)}
            item.addView(icon,LinearLayout.LayoutParams(dp(22),dp(22)))
            item.addView(label(name,14f).apply{setTextColor(fg);setPadding(dp(12),0,0,0)},LinearLayout.LayoutParams(0,-1,1f))
            list.addView(item,LinearLayout.LayoutParams(-1,dp(44)))
        }
        panel.addView(button("Cancelar"){dialog.dismiss()}.apply{setTextColor(fg)},LinearLayout.LayoutParams(-1,dp(44)))
        ui.removeCallbacks(autoHide);dialog.setOnDismissListener{scheduleHide()}
        dialog.show();dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    }
    private fun showTracks(type:Int){
        val p=player?:return
        val groups=p.currentTracks.groups.filter{it.type==type}
        val names=mutableListOf("Automática","Desativar")
        val options=mutableListOf<Pair<androidx.media3.common.Tracks.Group,Int>>()
        var selected=if(type in p.trackSelectionParameters.disabledTrackTypes)1 else 0
        for(group in groups)for(i in 0 until group.length){
            if(!group.isTrackSupported(i))continue
            val format=group.getTrackFormat(i)
            val label=listOfNotNull(format.label,format.language,format.sampleMimeType).joinToString(" · ").ifBlank{"Faixa "+(options.size+1)}
            options.add(group to i);names.add(label)
            if(group.isTrackSelected(i)&&p.trackSelectionParameters.overrides.containsKey(group.mediaTrackGroup))selected=names.lastIndex
        }
        if(options.isEmpty()){Toast.makeText(this,"Nenhuma faixa compatível encontrada.",Toast.LENGTH_SHORT).show();return}
        choose(if(type==C.TRACK_TYPE_TEXT)"Legendas" else "Faixas de áudio",names,selected){i->
            val current=player?:return@choose
            if(current!==p)return@choose
            val builder=p.trackSelectionParameters.buildUpon().clearOverridesOfType(type).setTrackTypeDisabled(type,i==1)
            if(i>1){val(group,track)=options[i-2];builder.addOverride(TrackSelectionOverride(group.mediaTrackGroup,listOf(track)))}
            p.trackSelectionParameters=builder.build()
        }
    }
    private fun applySubtitleStyle(){
        video.subtitleView?.apply{
            setFractionalTextSize(subtitleSize)
            setBottomPaddingFraction(subtitleBottom)
            setStyle(androidx.media3.ui.CaptionStyleCompat(Color.WHITE,if(subtitleDarkBackground)Color.BLACK else Color.TRANSPARENT,Color.TRANSPARENT,androidx.media3.ui.CaptionStyleCompat.EDGE_TYPE_OUTLINE,Color.BLACK,null))
        }
    }
    private fun showSubtitleStyle(){
        choose("Aparência das legendas",listOf("Tamanho","Posição vertical",if(subtitleDarkBackground)"Remover fundo escuro" else "Usar fundo escuro")){i->
            when(i){
                0->{val values=listOf(.035f,.0533f,.07f,.09f);choose("Tamanho",listOf("Pequeno","Médio","Grande","Extra grande"),values.indexOf(subtitleSize)){j->subtitleSize=values[j];playbackPrefs.edit().putFloat("subtitleSize",subtitleSize).apply();applySubtitleStyle()}}
                1->{val values=listOf(.04f,.08f,.15f,.25f);choose("Posição vertical",listOf("Baixa","Padrão","Elevada","Alta"),values.indexOf(subtitleBottom)){j->subtitleBottom=values[j];playbackPrefs.edit().putFloat("subtitleBottom",subtitleBottom).apply();applySubtitleStyle()}}
                else->{subtitleDarkBackground=!subtitleDarkBackground;playbackPrefs.edit().putBoolean("subtitleDarkBackground",subtitleDarkBackground).apply();applySubtitleStyle()}
            }
        }
    }
    private fun subtitleMime(uri:Uri):String?{
        val name=runCatching{contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0)else null}}.getOrNull().orEmpty().ifBlank{uri.lastPathSegment.orEmpty()}
        return when(name.substringAfterLast('.').lowercase()){
            "srt"->MimeTypes.APPLICATION_SUBRIP
            "vtt"->MimeTypes.TEXT_VTT
            "ssa","ass"->MimeTypes.TEXT_SSA
            "ttml","dfxp"->MimeTypes.APPLICATION_TTML
            else->null
        }
    }
    private fun videoItem(f:File):MediaItem{
        val builder=MediaItem.Builder().setUri(Uri.fromFile(f)).setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle(f.nameWithoutExtension).build())
        val uri=subtitleUri
        val mime=uri?.let{subtitleMime(it)}
        if(uri!=null&&mime!=null)builder.setSubtitleConfigurations(listOf(
            MediaItem.SubtitleConfiguration.Builder(uri).setMimeType(mime).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()
        ))
        return builder.build()
    }
    private fun showExternalSubtitles(){
        val f=file?:return
        val token=generation
        val p=player?:return
        executor.execute{
            val candidates=if(inTrash())emptyList()else runCatching{
                val folder=f.parentFile?:error("Pasta indisponível.")
                val matches=mutableListOf<File>()
                java.nio.file.Files.newDirectoryStream(folder.toPath()).use{children->
                    var inspected=0
                    for(entry in children){
                        if(++inspected>10000||token!=generation||Thread.currentThread().isInterrupted)break
                        if(java.nio.file.Files.isSymbolicLink(entry))continue
                        val child=entry.toFile()
                        val stem=child.nameWithoutExtension
                        if(child.extension.lowercase() in setOf("srt","vtt","ssa","ass","ttml","dfxp")&&
                            (stem.equals(f.nameWithoutExtension,true)||stem.startsWith(f.nameWithoutExtension+".",true))&&
                            child.isFile&&child.canRead()&&child.length() in 1L..4194304L&&child.canonicalFile.parentFile==folder.canonicalFile){
                            matches.add(child)
                            if(matches.size>=40)break
                        }
                    }
                }
                matches.sortedWith(compareBy<File>{!it.nameWithoutExtension.equals(f.nameWithoutExtension,true)}.thenBy{it.name.lowercase()})
            }.getOrDefault(emptyList())
            runOnUiThread{
                if(dead||generation!=token||player!==p)return@runOnUiThread
                val labels=mutableListOf("Escolher arquivo…","Remover legenda externa")
                labels.addAll(candidates.map{it.name})
                choose("Legendas externas",labels){i->
                    if(player!==p||generation!=token)return@choose
                    when(i){
                        0->pickExternalSubtitle()
                        1->removeExternalSubtitle()
                        else->attachSubtitle(Uri.fromFile(candidates[i-2]))
                    }
                }
            }
        }
    }
    private fun attachSubtitle(uri:Uri){
        val p=player?:return
        val f=file?:return
        val token=generation
        val playing=p.playWhenReady||resumeVideo
        executor.execute{
            val result=runCatching{
                val mime=subtitleMime(uri)?:error("Escolha uma legenda SRT, VTT, SSA, ASS ou TTML.")
                val ext=when(mime){MimeTypes.APPLICATION_SUBRIP->"srt";MimeTypes.TEXT_VTT->"vtt";MimeTypes.TEXT_SSA->"ass";else->"ttml"}
                val dir=File(cacheDir,"video-subtitles");require(dir.isDirectory||dir.mkdirs()){"Cache indisponível."}
                val out=File.createTempFile("external-", "."+ext,dir)
                try{
                    val input=contentResolver.openInputStream(uri)?:error("Legenda inacessível.")
                    input.use{src->out.outputStream().use{dst->
                        val buffer=ByteArray(8192);var total=0L
                        while(true){if(Thread.currentThread().isInterrupted)error("Leitura interrompida.");val n=src.read(buffer);if(n<0)break;total+=n;require(total<=4194304L){"Legenda maior que 4 MiB."};dst.write(buffer,0,n)}
                        require(total>0){"Legenda vazia."}
                    }}
                    out
                }catch(e:Exception){out.delete();throw e}
            }
            runOnUiThread{
                val cached=result.getOrNull()
                if(dead||token!=generation||player!==p){cached?.delete();return@runOnUiThread}
                result.onSuccess{out->
                    val position=p.currentPosition
                    subtitleUri=Uri.fromFile(out);subtitleOriginal=subtitleUri;subtitleOffset=0L;subtitlePath=paths[index]
                    p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build()
                    p.setMediaItem(videoItem(f),position);p.prepare();p.playWhenReady=p.playWhenReady||playing
                    Toast.makeText(this,"Legenda externa adicionada.",Toast.LENGTH_SHORT).show()
                }.onFailure{Toast.makeText(this,it.message?:"Não foi possível ler a legenda.",Toast.LENGTH_LONG).show()}
            }
        }
    }
    private fun removeExternalSubtitle(){
        val p=player?:return;val f=file?:return
        if(subtitleUri==null){Toast.makeText(this,"Nenhuma legenda externa adicionada.",Toast.LENGTH_SHORT).show();return}
        val position=p.currentPosition;val playing=p.playWhenReady
        subtitleUri=null;subtitleOriginal=null;subtitleOffset=0L;subtitlePath=null
        p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).build()
        p.setMediaItem(videoItem(f),position);p.prepare();p.playWhenReady=playing
    }
    private fun showSubtitleSync(){
        val original=subtitleOriginal
        val p=player
        val f=file
        if(original==null||p==null||f==null||subtitleMime(original)!=MimeTypes.APPLICATION_SUBRIP){
            Toast.makeText(this,"Anexe uma legenda SRT externa para ajustar o tempo.",Toast.LENGTH_SHORT).show();return
        }
        val values=listOf(-5000L,-3000L,-2000L,-1000L,-500L,0L,500L,1000L,2000L,3000L,5000L)
        choose("Sincronização da legenda SRT",values.map{v->if(v==0L)"Original (0 s)" else (if(v>0)"+ " else "− ")+kotlin.math.abs(v)/1000.0+" s"},values.indexOf(subtitleOffset)){i->
            val offset=values[i];val token=generation
            executor.execute{
                var generated:File?=null
                val result=runCatching{
                    if(offset==0L)original else{
                        val text=contentResolver.openInputStream(original)?.use{input->
                            val output=java.io.ByteArrayOutputStream()
                            val buffer=ByteArray(8192)
                            while(true){val read=input.read(buffer);if(read<0)break;require(output.size()+read<=4*1024*1024){"Legenda maior que 4 MB."};output.write(buffer,0,read)}
                            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
                        }?:error("Não foi possível ler a legenda.")
                        val shifted=PandoraSubtitleSync.shiftSrt(text,offset)
                        val dir=File(cacheDir,"video-subtitles");require(dir.isDirectory||dir.mkdirs()){"Cache indisponível."}
                        dir.listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>172800000L}?.forEach{it.delete()}
                        val out=File.createTempFile("shift-", ".srt",dir);generated=out
                        out.writeText(shifted,Charsets.UTF_8);Uri.fromFile(out)
                    }
                }
                runOnUiThread{
                    if(dead||generation!=token||player!==p||subtitleOriginal!=original){generated?.delete();return@runOnUiThread}
                    result.onSuccess{uri->
                        val position=p.currentPosition;val playing=p.playWhenReady
                        subtitleUri=uri;subtitleOffset=offset
                        p.trackSelectionParameters=p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false).build()
                        p.setMediaItem(videoItem(f),position);p.prepare();p.playWhenReady=playing
                    }.onFailure{generated?.delete();Toast.makeText(this,it.message?:"Não foi possível ajustar a legenda.",Toast.LENGTH_LONG).show()}
                }
            }
        }
    }
    private fun captureFrame(){
        val surface=video.videoSurfaceView as? TextureView
        val p=player
        if(surface==null||!surface.isAvailable||p==null||p.playbackState!=Player.STATE_READY){
            Toast.makeText(this,"Quadro ainda indisponível.",Toast.LENGTH_SHORT).show();return
        }
        val size=p.videoSize
        if(size.width<=0||size.height<=0){Toast.makeText(this,"Resolução indisponível.",Toast.LENGTH_SHORT).show();return}
        val bitmap=try{surface.getBitmap(size.width,size.height)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
        if(bitmap==null){Toast.makeText(this,"Não foi possível capturar o quadro.",Toast.LENGTH_SHORT).show();return}
        val name="Quadro_"+System.currentTimeMillis()+"_"+UUID.randomUUID().toString().take(8)+".png"
        executor.execute{
            val result=runCatching{
                val docs=android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOCUMENTS)
                val folder=File(docs,"Pandora/Capturas de vídeo")
                check(folder.isDirectory||folder.mkdirs()){"Sem acesso à pasta de capturas."}
                val target=File(folder,name)
                check(target.createNewFile()){"A captura já existe."}
                try{target.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)){"Falha ao salvar PNG."}}}
                catch(e:Exception){target.delete();throw e}
                android.media.MediaScannerConnection.scanFile(this,arrayOf(target.absolutePath),arrayOf("image/png"),null)
            }
            bitmap.recycle()
            runOnUiThread{if(!dead)Toast.makeText(this,if(result.isSuccess)"Captura salva em Documents/Pandora/Capturas de vídeo." else result.exceptionOrNull()?.message?:"Falha ao salvar.",Toast.LENGTH_LONG).show()}
        }
    }
    private fun showTimer(){
        val minutes=listOf(0,5,10,15,30,60,120)
        choose("Temporizador",minutes.map{if(it==0)"Desativar" else "$it minutos"},if(stopAt==0L)0 else -1){i->
            ui.removeCallbacks(stopTimer)
            stopAt=if(i==0)0L else android.os.SystemClock.elapsedRealtime()+minutes[i]*60000L
            if(i!=0)ui.postDelayed(stopTimer,minutes[i]*60000L)
            Toast.makeText(this,if(i==0)"Temporizador desativado" else "Pausa em "+minutes[i]+" min",Toast.LENGTH_SHORT).show()
        }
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
        if(dead||previewCache.get(path)!=null||previewRunning==path)return
        previewPending.add(path)
        pumpPreviews()
    }
    private fun pumpPreviews(){
        if(dead||previewRunning!=null||previewPending.isEmpty())return
        val current=paths.getOrNull(index)
        val next=paths.getOrNull(index+1)
        val previous=paths.getOrNull(index-1)
        val path=listOfNotNull(current,next,previous).firstOrNull{it in previewPending}?:previewPending.first()
        previewPending.remove(path);previewRunning=path
        previewWorker.execute{
            val bitmap=try{session.bridge.viewerThumbnail(path)}catch(_:Exception){null}catch(_:OutOfMemoryError){null}
            ui.post{
                if(dead){bitmap?.recycle();return@post}
                previewRunning=null
                if(bitmap!=null){
                    previewCache.put(path,bitmap)
                    thumbnailViews[path]?.apply{setImageBitmap(bitmap);scaleType=ImageView.ScaleType.CENTER_CROP}
                    if(file==null&&paths.getOrNull(index)==path){loadingPreview.setImageBitmap(bitmap);loadingPreview.visibility=View.VISIBLE;setStatus("")}
                    if((pageDragging||pageSettling)&&paths.getOrNull(index+pageDelta)==path)neighbor.setImageBitmap(bitmap)
                }
                pumpPreviews()
            }
        }
    }
    private fun renderThumbnails(){
        if(!::thumbnails.isInitialized)return
        val stamp=++thumbGeneration
        thumbnails.removeAllViews();thumbnailViews.clear();previewPending.clear()
        // Drop obsolete queued requests whenever the user changes page.
        listOf(index,index+1,index-1).filter{it in paths.indices}.forEach{requestPreview(paths[it])}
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
            neighbor.background=if(isVideoPath(target))ColorDrawable(Color.BLACK)else selectedImageBackground()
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
        val anim=image.drawable as? Animatable?:return
        animationPaused=!animationPaused
        if(animationPaused)anim.stop()else anim.start()
        animationButton.text=if(animationPaused)"Reproduzir animação" else "Pausar animação"
    }
    private fun pauseGif(){
        gif()?.stop();animationPaused=true;animationButton.text="Reproduzir animação"
    }
    private fun updateGifControls(){
        val drawable=gif()?:return
        if(!::gifSeek.isInitialized||gifDragging)return
        gifSeek.max=(drawable.numberOfFrames-1).coerceAtLeast(0)
        gifSeek.progress=drawable.currentFrameIndex.coerceIn(0,gifSeek.max)
        gifCount.text="Quadro "+(gifSeek.progress+1)+" / "+drawable.numberOfFrames+" · "+time(drawable.currentPosition.toLong())+" / "+time(drawable.duration.toLong())
    }
    private fun stepGif(delta:Int){
        val drawable=gif()?:return
        pauseGif();drawable.seekToFrame((drawable.currentFrameIndex+delta).coerceIn(0,drawable.numberOfFrames-1))
    }
    private fun showGifSpeed(){
        val speeds=listOf(.25f,.5f,.75f,1f,1.25f,1.5f,2f,3f)
        choose("Velocidade da animação",speeds.map{"$it×"},speeds.indexOf(gifSpeed)){i->gifSpeed=speeds[i];gif()?.setSpeed(gifSpeed)}
    }
    private fun exportGifFrames(all:Boolean){
        val drawable=gif()?:return
        val source=file?:return
        if(busy)return
        val frame=drawable.currentFrameIndex.coerceAtLeast(0)
        val frameCount=drawable.numberOfFrames
        if(all&&(frameCount>500||drawable.intrinsicWidth.toLong()*drawable.intrinsicHeight*frameCount>120_000_000L)){
            Toast.makeText(this,"Animação grande demais para exportar todos os quadros de uma vez.",Toast.LENGTH_LONG).show();return
        }
        pauseGif();busy=true;updateNav();setStatus("Exportando quadros…")
        executor.execute{
            val result=runCatching{
                val folder=session.bridge.exportFolder()
                val extension=if(all)"zip" else "png"
                val stem=source.nameWithoutExtension+if(all)"_quadros"else "_quadro_"+(frame+1)
                var target=File(folder,"$stem.$extension");var suffix=1
                while(target.exists()){target=File(folder,"$stem ("+(suffix++)+")."+extension)}
                val temp=File(folder,".pandora-"+UUID.randomUUID()+".part")
                val decoder=GifDrawable(source).apply{stop()}
                try{
                    if(all){
                        java.util.zip.ZipOutputStream(temp.outputStream().buffered()).use{zip->
                            for(i in 0 until frameCount){
                                if(Thread.currentThread().isInterrupted)throw InterruptedException("Exportação interrompida.")
                                val bitmap=decoder.seekToFrameAndGet(i)
                                try{
                                    zip.putNextEntry(java.util.zip.ZipEntry("quadro_"+(i+1).toString().padStart(4,'0')+".png"))
                                    check(bitmap.compress(Bitmap.CompressFormat.PNG,100,zip)){"Falha ao gravar quadro."}
                                    zip.closeEntry()
                                }finally{bitmap.recycle()}
                            }
                        }
                    }else{
                        val bitmap=decoder.seekToFrameAndGet(frame)
                        try{temp.outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it)){"Falha ao gravar quadro."}}}finally{bitmap.recycle()}
                    }
                    java.nio.file.Files.move(temp.toPath(),target.toPath())
                }finally{decoder.recycle();temp.delete()}
                target.name
            }
            runOnUiThread{
                if(dead)return@runOnUiThread
                busy=false;updateNav();setStatus("")
                Toast.makeText(this,if(result.isSuccess)"Salvo em Exportações: "+result.getOrNull() else result.exceptionOrNull()?.message?:"Falha na exportação.",Toast.LENGTH_LONG).show()
            }
        }
    }
    private fun resetVideoZoom(){
        videoZoom=1f;videoX=0f;videoY=0f;videoPinching=false;applyVideoZoom()
    }
    private fun applyVideoZoom(){
        if(!::video.isInitialized||!::stage.isInitialized)return
        val w=stage.width.toFloat();val h=stage.height.toFloat()
        if(w<=0||h<=0)return
        val size=player?.videoSize
        val turned=videoAngle%180f!=0f
        val boxW=if(turned)h else w;val boxH=if(turned)w else h
        val lp=video.layoutParams as FrameLayout.LayoutParams
        val width=boxW.toInt();val height=boxH.toInt()
        if(lp.width!=width||lp.height!=height||lp.gravity!=Gravity.CENTER){lp.width=width;lp.height=height;lp.gravity=Gravity.CENTER;video.layoutParams=lp}
        video.rotation=videoAngle
        val aspect=if(size!=null&&size.width>0&&size.height>0)size.width*size.pixelWidthHeightRatio/size.height else Float.NaN
        val bounds=PandoraVideoGestures.contentSize(boxW,boxH,aspect,videoFit)
        var rw=bounds.first;var rh=bounds.second
        if(turned){val tmp=rw;rw=rh;rh=tmp}
        val mx=max(0f,(rw*videoZoom-w)/2f);val my=max(0f,(rh*videoZoom-h)/2f)
        videoX=videoX.coerceIn(-mx,mx);videoY=videoY.coerceIn(-my,my)
        video.scaleX=videoZoom;video.scaleY=videoZoom
        video.translationX=videoX;video.translationY=videoY
    }
    private fun showVideoFit(){
        val names=arrayOf("Ajustar à tela","Preencher (cortar bordas)","Esticar","Ajustar à largura","Ajustar à altura")
        val modes=intArrayOf(androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FILL,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
            androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT)
        choose("Enquadramento do vídeo",names.toList(),modes.indexOfFirst{it==videoFit}){i->
            videoFit=modes[i];playbackPrefs.edit().putInt("videoFit",videoFit).apply();video.resizeMode=videoFit;resetVideoZoom()
        }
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
        val applied=(from+delta).coerceIn(0,p.duration)-from
        feedback.text=(if(applied<0)"−" else "+")+String.format(java.util.Locale.ROOT,"%.1f",abs(applied)/1000.0).removeSuffix(".0")+" s · "+time((from+delta).coerceIn(0,p.duration))
        feedback.visibility=View.VISIBLE;ui.removeCallbacks(clearFeedback);ui.postDelayed(clearFeedback,650)
        scheduleHide()
    }
    private fun showSeekUnavailable(){
        feedback.text="Este vídeo não permite buscar a posição."
        feedback.visibility=View.VISIBLE;ui.removeCallbacks(clearFeedback);ui.postDelayed(clearFeedback,1800)
    }
    private fun togglePlayback(){
        val p=player?:return
        if(p.playbackState==Player.STATE_IDLE){p.prepare();p.play()}
        else if(p.playbackState==Player.STATE_ENDED){p.seekTo(0);p.play()}
        else if(p.playWhenReady)p.pause()else p.play()
        updateTransport();scheduleHide()
    }
    private fun savePosition(){
        val p=player?:return
        val f=file?:return
        if(!rememberPosition||p.duration<=0||playingPath?.let{session.bridge.isExternalPath(it)}==true)return
        val position=p.currentPosition
        playingPath?.takeUnless{session.bridge.isReadOnlyViewerPath(it)}?.let{if(position>=1000||p.playbackState==Player.STATE_ENDED)PandoraVideoHistory.record(this,it,position,p.duration,p.playbackState==Player.STATE_ENDED)}
        PandoraVideoPosition.save(playbackPrefs,f,position,p.duration,p.playbackState==Player.STATE_ENDED)
    }
    private fun restartVideo(){
        val p=player?:return
        if(!p.isCurrentMediaItemSeekable||p.duration<=0){showSeekUnavailable();return}
        file?.let{PandoraVideoPosition.clear(playbackPrefs,it)}
        seekTo(0)
    }
    private fun updateVideoControls(){
        if(!::thumbScroll.isInitialized)return
        val movie=paths.getOrNull(index)?.let{isVideoPath(it)}==true
        footer.visibility=if(!movie||videoThumbs)View.VISIBLE else View.GONE
        if(::thumbsButton.isInitialized){thumbsButton.alpha=if(videoThumbs)1f else .65f;thumbsButton.contentDescription=if(videoThumbs)"Ocultar miniaturas" else "Mostrar miniaturas"}
        if(::backgroundButton.isInitialized){backgroundButton.isEnabled=!inTrash();backgroundButton.alpha=if(inTrash()).4f else 1f}
    }
    private fun setLocked(value:Boolean){
        locked=value
        cancelMediaGesture();gestureAllowed=false
        unlock.visibility=if(value&&!pip)View.VISIBLE else View.GONE
        feedback.visibility=View.GONE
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
        if(chrome&&!locked&&!busy&&!draggingSeek&&!horizontalSeek&&!verticalGesture&&!pageDragging&&player?.isPlaying==true)ui.postDelayed(autoHide,3500)
    }
    private fun setChrome(show:Boolean){
        chrome=show&&!locked
        val visible=if(chrome&&!pip)View.VISIBLE else View.GONE
        header.visibility=visible;controls.visibility=visible
        val system=WindowCompat.getInsetsController(window,stage)
        system.systemBarsBehavior=WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // Keep the same immersive viewport when toggling Pandora's overlay.
        // Android bars remain accessible with the system edge-swipe gesture.
        if(!pip)system.hide(WindowInsetsCompat.Type.systemBars())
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
        if(busy||paths.isEmpty()||inTrash())return
        val chosen=BooleanArray(paths.size)
        chosen[index]=true
        val names=paths.map{path->
            val a=JSONArray(path);a.getString(a.length()-1)+"  ·  "+(0 until a.length()-1).joinToString("/"){a.getString(it)}
        }.toTypedArray()
        val dialog=AlertDialog.Builder(this).setTitle("Selecionar mídias")
            .setMultiChoiceItems(names,chosen){_,which,checked->chosen[which]=checked}
            .setNegativeButton("Cancelar",null).setPositiveButton("Apagar…",null).create()
        dialog.setOnShowListener{
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
                val selected=paths.filterIndexed{i,_->chosen[i]}
                if(selected.isEmpty()){Toast.makeText(this,"Selecione pelo menos um arquivo.",Toast.LENGTH_SHORT).show();return@setOnClickListener}
                dialog.dismiss()
                askDeletion(selected)
            }
        }
        dialog.show()
    }
    private fun askDeletion(selected:List<String>){
        val choice=android.widget.CheckBox(this).apply{text="Mover para a lixeira";isChecked=true}
        val dialog=AlertDialog.Builder(this).setTitle("Apagar").setMessage("Calculando tamanho…").setView(choice)
            .setNegativeButton("Cancelar",null).setPositiveButton("Mover"){_,_->trashSelected(selected,!choice.isChecked)}.show()
        var size="Calculando tamanho…"
        fun update(){
            dialog.setMessage("${selected.size} arquivo(s) · 0 pastas · $size"+if(choice.isChecked)"" else "\nExclusão permanente. Não será possível recuperar os arquivos.")
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).text=if(choice.isChecked)"Mover" else "Excluir definitivamente"
        }
        choice.setOnCheckedChangeListener{_,_->update()}
        update()
        executor.execute{
            val bytes=runCatching{selected.sumOf{session.bridge.viewerFile(it).length()}}.getOrNull()
            runOnUiThread{if(!dead&&dialog.isShowing){size=bytes?.let{android.text.format.Formatter.formatFileSize(this,it)}?:"Tamanho indisponível";update()}}
        }
    }
    private fun trashSelected(selected:List<String>, permanent:Boolean){
        if(busy||selected.isEmpty()||selected.any{session.bridge.isArchivePath(it)||session.bridge.isExternalPath(it)})return
        val oldPath=paths[index];val oldIndex=index
        busy=true;++generation;releasePlayer();clearImage();updateNav();setStatus("Processando seleção…")
        val operation=PandoraOperation("viewer-trash");operation.total=selected.distinct().size
        activeTrashOperation=operation
        val progress=showTrashProgress(operation)
        trashProgressDialog=progress
        executor.execute{
            val removed=mutableSetOf<String>()
            var failures=0
            for(path in selected.distinct()){
                if(operation.cancelled)break
                val count=operation.done;val total=operation.total
                PandoraOperation.current.set(operation)
                val result=try{runCatching{session.bridge.viewerTrash(path,permanent)}}finally{PandoraOperation.current.remove();operation.total=total;operation.done=count+1}
                if(result.getOrNull()?.succeeded==1)removed.add(path)else failures++
            }
            runOnUiThread{
                activeTrashOperation=null;trashProgressDialog=null;progress.dismiss()
                if(dead)return@runOnUiThread
                paths.removeAll(removed)
                busy=false
                Toast.makeText(this,removed.size.toString()+" removido(s)"+(if(failures>0)" · "+failures+" falha(s)"else "")+(if(operation.cancelled)" · Cancelado"else ""),Toast.LENGTH_LONG).show()
                if(paths.isEmpty()){finish();return@runOnUiThread}
                index=paths.indexOf(oldPath).takeIf{it>=0}?:min(oldIndex,paths.lastIndex)
                load()
            }
        }
    }
    private fun showTrashProgress(operation:PandoraOperation):AlertDialog{
        val panel=row(false).apply{setPadding(dp(20),dp(12),dp(20),dp(12))}
        val fg=palette.ink
        val name=label("Preparando…",14f).apply{setTextColor(fg);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END}
        val item=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=1000}
        val total=ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal).apply{max=operation.total.coerceAtLeast(1)}
        val count=label("",12f).apply{setTextColor(fg)}
        panel.addView(name);panel.addView(item);panel.addView(count);panel.addView(total)
        val dialog=AlertDialog.Builder(this).setTitle("Apagar").setView(panel)
            .setNegativeButton("Cancelar",null).setPositiveButton("Ocultar",null)
            .setCancelable(false).create()
        val update=object:Runnable{override fun run(){
            if(activeTrashOperation!==operation||dead)return
            name.text=if(operation.cancelled)"Cancelando…" else operation.name.ifBlank{"Preparando…"}
            item.isIndeterminate=operation.size<=0
            if(operation.size>0)item.progress=(operation.bytes.coerceIn(0L,operation.size)*1000/operation.size).toInt()
            total.progress=operation.done;count.text=operation.done.toString()+" / "+operation.total+" itens"
            ui.postDelayed(this,250)
        }}
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener{operation.cancel();it.isEnabled=false}
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            dialog.hide();setStatus("Processando seleção…",true);retry.text="Mostrar progresso"
        }
        ui.post(update)
        return dialog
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
        if(inTrash())return
        val f=file?:return
        if(busy)return
        askDeletion(listOf(paths[index]))
    }
    private val infoFields=listOf("format" to "Formato","size" to "Tamanho","resolution" to "Resolução","duration" to "Duração","modified" to "Modificação","path" to "Caminho")
    private fun infoKeys()=playbackPrefs.getStringSet("detailFields",infoFields.map{it.first}.toSet()).orEmpty().toSet()
    private fun chooseInfoFields(){
        val current=infoKeys()
        val picked=BooleanArray(infoFields.size){infoFields[it].first in current}
        AlertDialog.Builder(this).setTitle("Detalhes do visualizador")
            .setMultiChoiceItems(infoFields.map{it.second}.toTypedArray(),picked){_,i,checked->picked[i]=checked}
            .setNegativeButton("Cancelar",null).setNeutralButton("Restaurar"){_,_->playbackPrefs.edit().remove("detailFields").apply()}
            .setPositiveButton("Salvar"){_,_->playbackPrefs.edit().putStringSet("detailFields",infoFields.filterIndexed{i,_->picked[i]}.map{it.first}.toSet()).apply()}.show()
    }
    private fun showInfo(){
        val f=file?:return
        val fields=infoKeys()
        val size=if(isVideo)player?.videoSize?.let{it.width.toString()+" × "+it.height}else image.originalSizeLabel()
        val duration=player?.duration?.takeIf{it>=0}?.let{(it/60000).toString()+" min "+(it/1000%60)+" s"}
        val values=linkedMapOf("format" to "Formato: "+f.extension.uppercase(),"size" to "Tamanho: "+android.text.format.Formatter.formatFileSize(this,f.length()),"resolution" to size?.let{"Resolução: "+it},"duration" to duration?.let{"Duração: "+it},"modified" to "Modificado: "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(f.lastModified())),"path" to if(paths.getOrNull(index)?.let{session.bridge.isExternalPath(it)}==true)"Arquivo externo (somente leitura)" else f.absolutePath)
        val text=listOf(f.name)+values.filterKeys{it in fields}.values.filterNotNull()
        AlertDialog.Builder(this).setTitle("Propriedades").setMessage(text.joinToString("\n\n")).setNeutralButton("Personalizar"){_,_->chooseInfoFields()}.setPositiveButton("OK",null).show()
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
    private fun showRotation(){
        if(busy||file==null)return
        choose(if(isVideo)"Girar vídeo" else "Girar imagem",listOf("Girar para direita","Girar para esquerda","Girar 180°")){i->
            val angle=listOf(90f,-90f,180f)[i]
            if(isVideo){videoAngle=(videoAngle+angle+360f)%360f;resetVideoZoom()}else image.rotateImage(angle)
        }
    }
    private fun persistPlayback(){
        playbackPrefs.edit().putBoolean("autoNext",autoNext).putBoolean("repeatVideo",repeatVideo)
            .putBoolean("autoStart",autoStart).putBoolean("remember",rememberPosition)
            .putBoolean("autoRotateVideo",autoRotateVideo).putBoolean("videoDeepZoom",videoDeepZoom).apply()
        player?.repeatMode=if(repeatVideo&&!autoNext)Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    private fun showMenu(){
        if(busy||file==null)return
        val panel=row(false).apply{
            background=GradientDrawable().apply{setColor(palette.card);cornerRadius=dp(8).toFloat();setStroke(dp(1),palette.line)}
            setPadding(dp(4),dp(4),dp(4),dp(4))
        }
        val fg=palette.ink
        val scroll=ScrollView(this).apply{addView(panel)}
        val popup=PopupWindow(scroll,min(dp(268),max(dp(160),stage.width-dp(16))),min(dp(540),max(dp(100),stage.height-dp(70))),true)
        popup.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));popup.isOutsideTouchable=true;popup.elevation=dp(8).toFloat()
        ui.removeCallbacks(autoHide);popup.setOnDismissListener{scheduleHide()}
        fun item(parent:LinearLayout,name:String,icon:Int=R.drawable.mv_info,close:Boolean=true,action:()->Unit):LinearLayout{
            val r=row(true).apply{setPadding(dp(8),0,dp(8),0);isClickable=true;isFocusable=true
                background=RippleDrawable(android.content.res.ColorStateList.valueOf(0x33dcc8a8),ColorDrawable(Color.TRANSPARENT),ColorDrawable(Color.WHITE))
                setOnClickListener{if(close)popup.dismiss();action()}}
            r.addView(ImageView(this).apply{setImageResource(icon);setColorFilter(fg)},LinearLayout.LayoutParams(dp(22),dp(22)))
            r.addView(label(name,13f).apply{setTextColor(fg);setPadding(dp(10),0,0,0)},LinearLayout.LayoutParams(0,-1,1f))
            parent.addView(r,LinearLayout.LayoutParams(-1,max(dp(42),(dp(42)*PandoraPalettes.textScale(this)).toInt())));return r
        }
        fun group(parent:LinearLayout,name:String):LinearLayout{
            val child=row(false).apply{visibility=View.GONE;setPadding(dp(12),0,0,0)}
            item(parent,name+"  ›",R.drawable.mv_more,false){child.visibility=if(child.visibility==View.VISIBLE)View.GONE else View.VISIBLE}
            parent.addView(child);return child
        }
        fun check(parent:LinearLayout,name:String,checked:Boolean,change:(Boolean)->Unit):CheckBox{
            val box=CheckBox(this).apply{text=name;textSize=13f*PandoraPalettes.textScale(this@PandoraMediaActivity);setTextColor(fg);buttonTintList=android.content.res.ColorStateList.valueOf(fg);isChecked=checked
                setOnCheckedChangeListener{_,value->change(value)}}
            parent.addView(box,LinearLayout.LayoutParams(-1,-2));return box
        }
        val rotations=group(panel,if(isVideo)"Girar vídeo" else "Girar imagem")
        listOf("Girar para direita" to 90f,"Girar para esquerda" to -90f,"Girar 180°" to 180f).forEach{(name,angle)->
            item(rotations,name,R.drawable.mv_rotate){if(isVideo){videoAngle=(videoAngle+angle+360f)%360f;resetVideoZoom()}else image.rotateImage(angle)}
        }
        item(panel,"Propriedades",R.drawable.mv_info){showInfo()}
        if(!inTrash())item(panel,"Renomear",R.drawable.mv_edit){renameCurrent()}
        item(panel,"Compartilhar",R.drawable.mv_share){external(true)}
        item(panel,"Abrir com",R.drawable.mv_open){external(false)}
        if(!inTrash()){
            item(panel,"Localizar na pasta",R.drawable.mv_folder){returnToExplorer("locate")}
            item(panel,"Apagar",R.drawable.mv_trash){confirmTrash()}
            item(panel,"Copiar",R.drawable.mv_copy){returnToExplorer("copy")}
            item(panel,"Cortar",R.drawable.mv_cut){returnToExplorer("cut")}
        }
        val improvements=group(panel,"Melhorias")
        if(isVideo){
            var repeatBox:CheckBox?=null
            check(improvements,"Próximo vídeo automático",autoNext){v->
                autoNext=v;if(v){repeatVideo=false;repeatBox?.isChecked=false};repeatBox?.isEnabled=!v;persistPlayback()
            }
            repeatBox=check(improvements,"Reproduzir em ciclo",repeatVideo){v->repeatVideo=v&&!autoNext;persistPlayback()}
            repeatBox?.isEnabled=!autoNext
            check(improvements,"Reproduzir vídeo automaticamente",autoStart){autoStart=it;persistPlayback()}
            check(improvements,"Lembrar posição da última reprodução do vídeo",rememberPosition){rememberPosition=it;persistPlayback()}
            check(improvements,"Habilitar rotação automática",autoRotateVideo){autoRotateVideo=it;persistPlayback();requestedOrientation=if(it)ActivityInfo.SCREEN_ORIENTATION_SENSOR else ActivityInfo.SCREEN_ORIENTATION_LOCKED}
            check(improvements,"Habilitar Zoom aprofundado",videoDeepZoom){videoDeepZoom=it;if(!it)resetVideoZoom();persistPlayback()}
            val gestures=group(improvements,"Gestos")
            check(gestures,"Buscar com toque duplo e deslize",videoGesturesEnabled){videoGesturesEnabled=it;playbackPrefs.edit().putBoolean("videoGesturesEnabled",it).apply()}
            check(gestures,"Brilho e volume nas laterais",sideGesturesEnabled){sideGesturesEnabled=it;playbackPrefs.edit().putBoolean("sideGesturesEnabled",it).apply()}
            check(gestures,"Trocar mídia com deslize nas bordas",pageGesturesEnabled){pageGesturesEnabled=it;playbackPrefs.edit().putBoolean("pageGesturesEnabled",it).apply()}
            item(gestures,"Intervalo do toque duplo: "+seekStepSeconds+" s",R.drawable.mv_forward){
                val values=PandoraVideoGestures.steps
                choose("Intervalo do toque duplo",values.map{"$it segundos"},values.indexOf(seekStepSeconds)){i->seekStepSeconds=values[i];playbackPrefs.edit().putInt("seekStepSeconds",seekStepSeconds).apply()}
            }
            item(gestures,"Alcance do deslize: "+swipeRangeSeconds+" s",R.drawable.mv_list){
                val values=PandoraVideoGestures.ranges
                choose("Alcance do deslize horizontal",values.map{"$it segundos por largura da tela"},values.indexOf(swipeRangeSeconds)){i->swipeRangeSeconds=values[i];playbackPrefs.edit().putInt("swipeRangeSeconds",swipeRangeSeconds).apply()}
            }
            val controls=group(improvements,"Controles de reprodução")
            item(controls,"Velocidade e qualidade",R.drawable.mv_playback_settings){showPlaybackOptions()}
            item(controls,"Redimensionar vídeo",R.drawable.mv_fullscreen){showVideoFit()}
            item(controls,"Visualizar em 360°",R.drawable.mv_fullscreen){showPanorama()}
            item(controls,"Janela pequena",R.drawable.mv_window){enterPip()}
            item(controls,"Capturar quadro",R.drawable.mv_image){captureFrame()}
            item(controls,"Lista de mídias",R.drawable.mv_list){showQueue()}
            check(improvements,"Mostrar miniaturas",videoThumbs){videoThumbs=it;playbackPrefs.edit().putBoolean("videoThumbs",it).apply();updateVideoControls()}
            check(improvements,"Reproduzir em segundo plano",backgroundVideo){setBackgroundVideo(it)}
            item(controls,"Legendas internas"){showTracks(C.TRACK_TYPE_TEXT)}
            item(controls,"Legendas externas ›"){showExternalSubtitles()}
            item(controls,"Recomeçar vídeo",R.drawable.mv_play){restartVideo()}
            item(controls,"Aparência das legendas"){showSubtitleStyle()}
            item(controls,"Sincronizar legenda SRT"){showSubtitleSync()}
            item(controls,"Faixas de áudio"){showTracks(C.TRACK_TYPE_AUDIO)}
            item(controls,"Temporizador"){showTimer()}
            item(controls,"Bloquear controles",R.drawable.mv_lock){setLocked(true)}
        }else{
            val background=group(improvements,"Fundo da imagem")
            val choices=listOf("theme" to "Tema atual","gray25" to "Cinza 25%","gray50" to "Cinza 50%","gray75" to "Cinza 75%","checker" to "Quadriculado","black" to "Preto","white" to "Branco")
            choices.forEach{(key,name)->item(background,(if(imageBackground==key)"✓ " else "")+name,R.drawable.mv_image){imageBackground=key;playbackPrefs.edit().putString("imageBackground",key).apply();applyImageBackground()}}
            item(improvements,"Espelhar horizontalmente",R.drawable.mv_image){image.mirror(true)}
            item(improvements,"Espelhar verticalmente",R.drawable.mv_image){image.mirror(false)}
            if(file?.extension?.lowercase() in setOf("psd","psb","ipv"))item(panel,"Camadas",R.drawable.mv_list){showPsdLayers()}
            if(!inTrash()&&file?.extension?.lowercase() in PandoraImageEdit.supported)item(panel,"Editar imagem",R.drawable.mv_edit){showImageEditor()}
            val details=group(panel,"Metadados e detalhes")
            item(details,"Metadados EXIF",R.drawable.mv_info){showExif()}
            item(details,"Personalizar detalhes",R.drawable.mv_info){chooseInfoFields()}
            val exports=group(panel,"Exportar imagem")
            item(exports,"Salvar como…",R.drawable.mv_copy){showExport()}
            if(file?.extension?.lowercase() in setOf("jpg","jpeg","jpe"))item(exports,"Criar cópia sem EXIF",R.drawable.mv_copy){showExifRemoval()}
            item(improvements,"Visualizar em 360°",R.drawable.mv_fullscreen){showPanorama()}
            if(gif()!=null){
                val animated=group(panel,"Animação GIF")
                item(animated,"Velocidade",R.drawable.mv_play){showGifSpeed()}
                item(animated,"Extrair quadro atual",R.drawable.mv_image){exportGifFrames(false)}
                item(animated,"Exportar todos os quadros (ZIP)",R.drawable.mv_copy){exportGifFrames(true)}
            }
            val imageGestures=group(improvements,"Gestos da imagem")
            check(imageGestures,"Zoom com um dedo",imageOneFingerZoom){imageOneFingerZoom=it;image.oneFingerEnabled=it;playbackPrefs.edit().putBoolean("imageOneFingerZoom",it).apply()}
            check(imageGestures,"Rotação com dois dedos",imageRotationGesture){imageRotationGesture=it;image.rotationEnabled=it;playbackPrefs.edit().putBoolean("imageRotationGesture",it).apply()}
            check(imageGestures,"Deslizar para cima para fechar",imageDismissGesture){imageDismissGesture=it;playbackPrefs.edit().putBoolean("imageDismissGesture",it).apply()}
            val zoom=group(improvements,"Zoom")
            item(zoom,"Zoom 1:1 (pixels da imagem)",R.drawable.mv_image){image.zoomOneToOne()}
            item(zoom,"Ajustar à tela",R.drawable.mv_image){image.resetZoom()}
            check(zoom,"Habilitar Zoom de pixels",pixelZoom){pixelZoom=it;image.forcePixels=it;playbackPrefs.edit().putBoolean("pixelZoom",it).apply()}
            check(zoom,"Habilitar Zoom aprofundado",imageDeepZoom){imageDeepZoom=it;image.deepZoom=it;playbackPrefs.edit().putBoolean("imageDeepZoom",it).apply()}
        }
        popup.showAsDropDown(menu,0,0,Gravity.END)
    }
    private fun showPlaybackOptions(){
        val p=player?:return
        val resolution=p.videoSize.let{if(it.height>0)"${it.width} × ${it.height}" else "Original"}
        val popup=PopupMenu(this,playbackMenuButton)
        popup.menu.add("Velocidade · "+p.playbackParameters.speed+"×").setOnMenuItemClickListener{showSpeed();true}
        popup.menu.add("Qualidade · "+resolution).setOnMenuItemClickListener{showQuality();true}
        ui.removeCallbacks(autoHide);popup.setOnDismissListener{scheduleHide()};popup.show()
    }
    private fun showQuality(){
        val p=player?:return
        val options=mutableListOf<Pair<androidx.media3.common.Tracks.Group,Int>>()
        val names=mutableListOf("Automática / original")
        var selected=0
        for(group in p.currentTracks.groups.filter{it.type==C.TRACK_TYPE_VIDEO})for(i in 0 until group.length){
            if(!group.isTrackSupported(i))continue
            val f=group.getTrackFormat(i)
            options.add(group to i)
            names.add(listOfNotNull(if(f.height>0)"${f.width} × ${f.height}"else null,if(f.bitrate>0)"${f.bitrate/1000} kbps"else null,f.label).joinToString(" · ").ifBlank{"Faixa "+options.size})
            if(group.isTrackSelected(i))selected=names.lastIndex
        }
        if(options.size<=1){AlertDialog.Builder(this).setTitle("Qualidade do vídeo").setMessage("Arquivo local: "+(names.getOrNull(1)?:"resolução original")+". Não há outras qualidades disponíveis neste arquivo.").setPositiveButton("OK",null).show();return}
        choose("Qualidade do vídeo",names,selected){i->
            if(player!==p)return@choose
            val b=p.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_VIDEO).setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,false)
            if(i>0){val (group,track)=options[i-1];b.addOverride(TrackSelectionOverride(group.mediaTrackGroup,listOf(track)))}
            p.trackSelectionParameters=b.build()
        }
    }
    private fun setBackgroundVideo(value:Boolean){
        backgroundVideo=value
        player?.let{p->if(value&&!inTrash()){if(!PandoraPlaybackService.arm(this,p,"video",paths.toList(),index))Toast.makeText(this,"Segundo plano indisponível.",Toast.LENGTH_SHORT).show()}else PandoraPlaybackService.disarm(this,p)}
    }
    private fun continueAudio(){
        val p=player?:return
        if(inTrash()){Toast.makeText(this,"Abra um vídeo fora da lixeira ou compactado.",Toast.LENGTH_SHORT).show();return}
        if(p.playbackState==Player.STATE_ENDED)p.seekTo(0)
        setBackgroundVideo(true);p.play()
        // Wait only for the foreground-service acknowledgement; do not leave the player on failure.
        val deadline=android.os.SystemClock.elapsedRealtime()+3000
        backgroundButton.isEnabled=false
        ui.post(object:Runnable{override fun run(){
            if(dead||player!==p)return
            if(handoffVideo()){finish();return}
            if(android.os.SystemClock.elapsedRealtime()<deadline){ui.postDelayed(this,150);return}
            backgroundButton.isEnabled=true;Toast.makeText(this@PandoraMediaActivity,"Segundo plano indisponível. Tente novamente.",Toast.LENGTH_SHORT).show()
        }})
    }
    private fun handoffVideo():Boolean{
        val p=player?:return false
        if(!backgroundVideo||inTrash()||!p.playWhenReady)return false
        savePosition()
        if(!PandoraPlaybackService.handoff(p))return false
        video.player=null;videoListener?.let{p.removeListener(it)};videoListener=null;player=null
        return true
    }
    private fun showSpeed(){
        val p=player?:return
        val rates=floatArrayOf(.25f,.5f,.75f,1f,1.25f,1.5f,1.75f,2f)
        choose("Velocidade de reprodução",rates.map{it.toString()+"×"},rates.indexOfFirst{it==p.playbackParameters.speed}){i->
            if(player===p)runCatching{p.setPlaybackSpeed(rates[i]);videoSpeed=rates[i];playbackPrefs.edit().putFloat("videoSpeed",videoSpeed).apply()}.onFailure{Toast.makeText(this,"Velocidade indisponível.",Toast.LENGTH_SHORT).show()}
        }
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
    private fun cancelMediaGesture(){
        swipe=false;horizontalSeek=false;verticalGesture=false;gestureConsumed=false
        if(imageDismissDrag&&::image.isInitialized){imageDismissDrag=false;image.translationY=0f;image.alpha=1f}
        if(::feedback.isInitialized){ui.removeCallbacks(clearFeedback);feedback.visibility=View.GONE}
        if(pageDragging)resetPageDrag()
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
                    cancelMediaGesture()
                    startX=e.rawX;startY=e.rawY
                    val loc=IntArray(2);stage.getLocationOnScreen(loc)
                    startRelativeX=startX-loc[0]
                    val relY=(startY-loc[1])/stage.height.coerceAtLeast(1)
                    pageZone=PandoraVideoGestures.pageZone(relY)
                    if(contains(header,startX,startY)||contains(controls,startX,startY))ui.removeCallbacks(autoHide)
                    swipe=!contains(header,startX,startY)&&!contains(controls,startX,startY)&&!contains(status,startX,startY)&&
                        ((!isVideo&&image.visibility==View.VISIBLE&&!image.zoomed)||(isVideo&&video.visibility==View.VISIBLE&&videoZoom<=1.01f))
                }
                MotionEvent.ACTION_MOVE->{
                    if(gestureConsumed&&!horizontalSeek&&!verticalGesture&&!pageDragging&&!imageDismissDrag)return true
                    if(e.pointerCount!=1||(!isVideo&&image.oneFingerInProgress))return super.dispatchTouchEvent(e)
                    val x=e.rawX-startX;val y=e.rawY-startY
                    val threshold=max(dp(12).toFloat(),android.view.ViewConfiguration.get(this).scaledTouchSlop.toFloat())
                    if(!isVideo&&imageDismissDrag){
                        image.translationY=PandoraImageGestures.dismissTranslation(y)
                        image.alpha=(1f-abs(image.translationY)/stage.height.coerceAtLeast(1)*.75f).coerceIn(.25f,1f)
                        return true
                    }
                    if(!isVideo&&swipe&&!gestureConsumed&&!pageDragging&&imageDismissGesture&&
                        PandoraImageGestures.canStartDismiss(x,y,threshold,image.zoomed)){
                        val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL;super.dispatchTouchEvent(cancel);cancel.recycle()
                        gestureConsumed=true;imageDismissDrag=true
                        image.translationY=PandoraImageGestures.dismissTranslation(y)
                        return true
                    }
                    if(isVideo&&swipe&&!gestureConsumed&&!pageDragging&&!verticalGesture&&!horizontalSeek&&sideGesturesEnabled&&
                        PandoraVideoGestures.vertical(x,y,threshold,startRelativeX,stage.width.toFloat())){
                        val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel);cancel.recycle()
                        gestureConsumed=true;beginVertical(startRelativeX)
                    }
                    if(verticalGesture){adjustVertical(y);return true}
                    if(isVideo&&swipe&&!pageDragging&&(!pageZone||!pageGesturesEnabled)&&videoGesturesEnabled&&(horizontalSeek||!gestureConsumed&&PandoraVideoGestures.horizontal(x,y,threshold))){
                        val p=player
                        if(p!=null&&p.duration>0&&p.isCurrentMediaItemSeekable){
                            if(!horizontalSeek){
                                val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL;super.dispatchTouchEvent(cancel);cancel.recycle()
                                horizontalSeek=true;gestureConsumed=true
                                horizontalBase=pendingSeek?.takeIf{android.os.SystemClock.elapsedRealtime()-pendingSeekTime<1800}?:p.currentPosition
                                ui.removeCallbacks(autoHide)
                            }
                            horizontalTarget=PandoraVideoGestures.target(horizontalBase,p.duration,x,stage.width.toFloat(),swipeRangeSeconds)
                            val delta=(horizontalTarget-horizontalBase)/1000
                            feedback.text=time(horizontalTarget)+" / "+time(p.duration)+"  ("+(if(delta>=0)"+" else "")+delta+" s)"
                            feedback.visibility=View.VISIBLE;ui.removeCallbacks(clearFeedback)
                            return true
                        }
                    }
                    if(swipe&&(!isVideo||pageZone&&pageGesturesEnabled)&&(pageDragging||!gestureConsumed&&PandoraVideoGestures.horizontal(x,y,threshold))){
                        if(!pageDragging){
                            val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL
                            super.dispatchTouchEvent(cancel);cancel.recycle();gestureConsumed=true;ui.removeCallbacks(autoHide)
                        }
                        dragPage(x);return true
                    }
                }
                MotionEvent.ACTION_POINTER_DOWN->{
                    swipe=false
                    if(gestureConsumed||horizontalSeek||verticalGesture||pageDragging){
                        cancelMediaGesture();gestureConsumed=true;scheduleHide();return true
                    }
                }
                MotionEvent.ACTION_POINTER_UP->{if(gestureConsumed)return true}
                MotionEvent.ACTION_CANCEL->{
                    val consumed=gestureConsumed||horizontalSeek||verticalGesture||pageDragging
                    cancelMediaGesture();scheduleHide();if(consumed)return true
                }
                MotionEvent.ACTION_UP->{
                    if(!isVideo&&imageDismissDrag){
                        val close=PandoraImageGestures.shouldDismiss(e.rawY-startY,max(dp(90).toFloat(),stage.height*.20f),image.zoomed)
                        cancelMediaGesture()
                        if(close)finish()
                        return true
                    }
                    if(horizontalSeek){val target=horizontalTarget;cancelMediaGesture();seekTo(target);scheduleHide();return true}
                    if(verticalGesture){cancelMediaGesture();scheduleHide();return true}
                    if(pageDragging){
                        val dx=e.rawX-startX
                        val commit=abs(dx)>max(dp(56).toFloat(),stage.width*.17f)&&index+pageDelta in paths.indices
                        swipe=false;gestureConsumed=false;finishPageDrag(commit);scheduleHide();return true
                    }
                    if(gestureConsumed){cancelMediaGesture();scheduleHide();return true}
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
            cancelMediaGesture()
            // Configuration changes do not recreate the player or reset position.
            val token=generation
            stage.post { if(!dead&&token==generation){resetPageDrag();applyVideoZoom();stage.requestApplyInsets();renderThumbnails()} }
        }
    }
    override fun onStop(){
        panoramaDialog?.dismiss();savePosition()
        if(!isInPictureInPictureMode){
            if(isVideo&&!subtitlePicking&&handoffVideo()){if(!isFinishing)finish()}
            else{resumeVideo=player?.playWhenReady==true;player?.pause();if(::image.isInitialized)(image.drawable as? Animatable)?.stop()}
        }
        super.onStop()
    }
    override fun onStart(){
        super.onStart()
        if(resumeVideo){player?.play();resumeVideo=false}
        if(::image.isInitialized&&!animationPaused)(image.drawable as? Animatable)?.start()
    }
    override fun onTrimMemory(level:Int){
        super.onTrimMemory(level)
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW){
            clearPrepared()
            if(::image.isInitialized)image.trimRegions()
            if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)previewCache.evictAll()
        }
    }
    override fun onDestroy(){
        layerDialog?.dismiss();layerJob?.cancel(true)
        layerExportCancel?.set(true);layerExportDialog?.dismiss();layerExportSource?.release();layerExportSource=null
        panoramaDialog?.dismiss()
        activeTrashOperation?.cancel();trashProgressDialog?.dismiss();trashProgressDialog=null;dead=true;++generation;ui.removeCallbacksAndMessages(null);executor.shutdownNow();clearPrepared();prepareWorker.shutdownNow();previewWorker.shutdownNow();previewPending.clear();previewCache.evictAll()
        if(::video.isInitialized)releasePlayer()
        if(::image.isInitialized){clearImage();image.closeRegions()}
        if(::session.isInitialized)session.onClose?.invoke()
        super.onDestroy()
    }
}

internal class MediaZoomView(context:android.content.Context):ImageView(context){
    private var zoom=1f;private var angle=0f;private var dx=0f;private var dy=0f
    private var flipX=1f;private var flipY=1f
    private var regionSource:((Rect,Int)->Bitmap?)?=null
    private var sourceSize:android.util.Size?=null
    @Volatile private var regionGeneration=0
    @Volatile private var regionsClosed=false
    private var regionBitmap:Bitmap?=null
    private var regionRect:RectF?=null
    private var regionDecoded:Rect?=null
    private var regionSample=0
    private var regionBusy=false
    private var oneToOne=false
    private val regionWorker=Executors.newSingleThreadExecutor()
    private val regionTask=Runnable{requestRegion()}
    private val regionBudget by lazy{
        val am=context.getSystemService(android.app.ActivityManager::class.java)
        minOf(3_000_000L,PandoraMediaBudget.regionPixels(am.memoryClass,am.isLowRamDevice).toLong()).toInt()
    }
    fun setRegionFile(f:File?,size:android.util.Size?=null){
        oneToOne=false
        val ext=f?.extension?.lowercase()
        val reader:((Rect,Int)->Bitmap?)?=when{
            f==null||size==null->null
            ext in setOf("psd","psb")-> {r,n->PandoraPsdPreview.region(f,r,n)}
            ext=="ipv"-> {r,n->
                val data=PandoraIpvPreview.read(f)
                PandoraImageRegions.png(data,r,n)
            }
            ext in setOf("jpg","jpeg","jpe","png","webp","heic","heif","avif","bmp")-> {r,n->
                PandoraImageRegions.file(f,r,n)
            }
            else->null
        }
        setRegionSource(size,reader)
    }
    fun setRegionSource(size:android.util.Size?,reader:((Rect,Int)->Bitmap?)?){
        sourceSize=size;regionSource=reader;trimRegions();scheduleRegion()
    }
    fun trimRegions(){
        regionGeneration++;removeCallbacks(regionTask);regionBitmap=null;regionRect=null;regionDecoded=null;regionSample=0;invalidate()
    }
    fun mirror(horizontal:Boolean){if(horizontal)flipX=-flipX else flipY=-flipY;resetZoom()}
    private fun wantsRegion():Boolean{
        val d=(drawable as? BitmapDrawable)?.bitmap?:return false
        val size=sourceSize?:return false
        return !regionsClosed&&regionSource!=null&&(size.width>d.width||size.height>d.height)&&(oneToOne||zoom>1.02f)
    }
    private fun scheduleRegion(){
        regionGeneration++;removeCallbacks(regionTask)
        if(wantsRegion())postDelayed(regionTask,50)
        else{regionBitmap=null;regionRect=null;regionDecoded=null;regionSample=0}
        invalidate()
    }
    private fun requestRegion(){
        if(regionBusy||!wantsRegion())return
        val reader=regionSource?:return
        val size=sourceSize?:return
        val d=drawable?:return
        val inverse=Matrix()
        if(!imageMatrix.invert(inverse))return
        val view=RectF(0f,0f,width.toFloat(),height.toFloat());inverse.mapRect(view)
        val dw=d.intrinsicWidth.toFloat();val dh=d.intrinsicHeight.toFloat()
        if(dw<=0||dh<=0||!view.intersect(0f,0f,dw,dh))return
        view.inset(-view.width()*.12f,-view.height()*.12f);view.intersect(0f,0f,dw,dh)
        val sw=size.width;val sh=size.height;val x=sw/dw;val y=sh/dh
        val region=Rect(floor(view.left*x).toInt().coerceIn(0,sw-1),floor(view.top*y).toInt().coerceIn(0,sh-1),
            ceil(view.right*x).toInt().coerceIn(1,sw),ceil(view.bottom*y).toInt().coerceIn(1,sh))
        if(region.width()<=0||region.height()<=0)return
        val sample=PandoraMediaBudget.regionSample(region.width(),region.height(),regionBudget.toLong())
        if(regionDecoded?.contains(region)==true&&regionSample<=sample)return
        val stamp=regionGeneration
        val rectangle=RectF(region.left/x,region.top/y,region.right/x,region.bottom/y)
        val n=sample
        regionBusy=true
        regionWorker.execute{
            var bitmap:Bitmap?=null
            try{if(stamp==regionGeneration&&!regionsClosed)bitmap=reader(region,n)}
            catch(_:Exception){}catch(_:OutOfMemoryError){}finally{
                val result=bitmap
                val posted=post{
                    regionBusy=false
                    if(!regionsClosed&&stamp==regionGeneration&&regionSource===reader&&wantsRegion()){
                        if(result!=null){regionBitmap=result;regionRect=rectangle;regionDecoded=Rect(region);regionSample=n;invalidate()}
                    }else result?.recycle()
                    if(!regionsClosed&&stamp!=regionGeneration&&wantsRegion()){
                        removeCallbacks(regionTask);postDelayed(regionTask,50)
                    }
                }
                if(!posted)result?.recycle()
            }
        }
    }
    override fun onDraw(canvas:Canvas){
        val bitmap=regionBitmap;val rect=regionRect
        if(bitmap==null||rect==null){super.onDraw(canvas);return}
        // Replace the preview in the tile area instead of blending alpha twice.
        val mapped=RectF(rect);imageMatrix.mapRect(mapped)
        canvas.save();canvas.clipOutRect(mapped);super.onDraw(canvas);canvas.restore()
        canvas.save();canvas.concat(imageMatrix)
        canvas.drawBitmap(bitmap,null,rect,Paint().apply{isFilterBitmap=!forcePixels})
        canvas.restore()
    }
    fun closeRegions(){regionsClosed=true;setRegionFile(null);regionWorker.shutdownNow()}
    var forcePixels=false
        set(value){field=value;applyMatrix()}
    var deepZoom=false
        set(value){field=value;if(!value&&zoom>6f)resetZoom()else applyMatrix()}
    var readingFit=PandoraReadingFit.CONTAIN
        set(value){field=PandoraReadingFit.normalize(value);resetZoom()}
    fun canTurnPage(vertical:Boolean):Boolean{
        if(zoomed||oneFingerInProgress)return false
        val d=drawable?:return false
        val rotated=angle%180f!=0f
        val w=if(rotated)d.intrinsicHeight else d.intrinsicWidth
        val h=if(rotated)d.intrinsicWidth else d.intrinsicHeight
        return PandoraReadingFit.canTurn(width.toFloat(),height.toFloat(),w.toFloat(),h.toFloat(),readingFit,vertical)
    }
    private fun fitScale():Float{
        val d=drawable?:return 1f
        val rotated=angle%180f!=0f
        val w=if(rotated)d.intrinsicHeight else d.intrinsicWidth
        val h=if(rotated)d.intrinsicWidth else d.intrinsicHeight
        return PandoraReadingFit.scale(width.toFloat(),height.toFloat(),w.toFloat(),h.toFloat(),readingFit)
    }
    private fun oneToOneFactor():Float{
        val d=drawable?:return 1f
        val bmp=(d as? BitmapDrawable)?.bitmap
        val w=sourceSize?.width?:bmp?.width?:d.intrinsicWidth
        val h=sourceSize?.height?:bmp?.height?:d.intrinsicHeight
        val pixelScale=min(w.toFloat()/d.intrinsicWidth.coerceAtLeast(1),h.toFloat()/d.intrinsicHeight.coerceAtLeast(1))
        return (pixelScale/fitScale()).coerceIn(.001f,128f)
    }
    fun originalSizeLabel():String?=sourceSize?.let{it.width.toString()+" × "+it.height}?:drawable?.let{it.intrinsicWidth.toString()+" × "+it.intrinsicHeight+" (prévia)"}
    fun zoomOneToOne(){
        if(drawable==null||width<=0||height<=0)return
        oneToOne=true;zoom=oneToOneFactor();dx=0f;dy=0f;applyMatrix()
    }
    private fun maxZoom():Float{
        if(!deepZoom)return max(6f,oneToOneFactor())
        val d=drawable?:return 64f
        val fit=min(width.toFloat()/d.intrinsicWidth.coerceAtLeast(1),height.toFloat()/d.intrinsicHeight.coerceAtLeast(1))
        return (8f/fit.coerceAtLeast(.001f)).coerceIn(32f,128f)
    }
    val zoomed:Boolean get()=abs(zoom-1f)>.01f
    var onTap:(()->Unit)?=null
    var oneFingerEnabled=true
    var rotationEnabled=false
    var oneFingerInProgress=false
        private set
    private var doubleX=0f
    private var doubleY=0f
    private var doubleBase=1f
    private var doubleMoved=false
    private var rotationStart:Float?=null
    private var rotationDelta=0f
    private fun pointerAngle(e:MotionEvent)=atan2(e.getY(1)-e.getY(0),e.getX(1)-e.getX(0))*180f/PI.toFloat()
    private var zoomAnimation:android.animation.ValueAnimator?=null
    private var multiTouch=false
    private var pinchIdA=-1;private var pinchIdB=-1
    private var pinchSpan=0f;private var pinchX=0f;private var pinchY=0f
    private var dragId=-1;private var dragX=0f;private var dragY=0f
    private fun transform(target:Float,fromX:Float,fromY:Float,toX:Float,toY:Float){
        val old=zoom
        zoom=target.coerceIn(min(1f,oneToOneFactor()),max(maxZoom(),oneToOneFactor()))
        val ratio=zoom/old
        dx=(dx-(fromX-width/2f))*ratio+toX-width/2f
        dy=(dy-(fromY-height/2f))*ratio+toY-height/2f
        oneToOne=false;applyMatrix()
    }
    private fun animateTap(x:Float,y:Float){
        zoomAnimation?.cancel()
        val target=if(zoomed)1f else min(maxZoom(),2.5f)
        zoomAnimation=android.animation.ValueAnimator.ofFloat(zoom,target).apply{
            duration=210
            interpolator=android.view.animation.DecelerateInterpolator()
            addUpdateListener{transform(it.animatedValue as Float,x,y,x,y)}
            start()
        }
    }
    private fun startPinch(e:MotionEvent,skip:Int=-1){
        val indices=(0 until e.pointerCount).filter{it!=skip}
        if(indices.size<2){pinchIdA=-1;pinchIdB=-1;return}
        val a=indices[0];val b=indices[1];pinchIdA=e.getPointerId(a);pinchIdB=e.getPointerId(b)
        pinchX=(e.getX(a)+e.getX(b))/2;pinchY=(e.getY(a)+e.getY(b))/2
        pinchSpan=hypot(e.getX(a)-e.getX(b),e.getY(a)-e.getY(b)).coerceAtLeast(1f)
    }
    private fun movePinch(e:MotionEvent){
        val a=e.findPointerIndex(pinchIdA);val b=e.findPointerIndex(pinchIdB)
        if(a<0||b<0){startPinch(e);return}
        val x=(e.getX(a)+e.getX(b))/2;val y=(e.getY(a)+e.getY(b))/2
        val span=hypot(e.getX(a)-e.getX(b),e.getY(a)-e.getY(b)).coerceAtLeast(1f)
        transform(zoom*span/pinchSpan,pinchX,pinchY,x,y)
        pinchX=x;pinchY=y;pinchSpan=span
    }
    private val gestures=GestureDetector(context,object:GestureDetector.SimpleOnGestureListener(){
        override fun onDown(e:MotionEvent)=true
        override fun onSingleTapConfirmed(e:MotionEvent):Boolean{performClick();return true}
        override fun onDoubleTap(e:MotionEvent):Boolean{
            if(!oneFingerEnabled){animateTap(e.x,e.y);return true}
            oneFingerInProgress=true;doubleX=e.x;doubleY=e.y;doubleBase=zoom;doubleMoved=false
            return true
        }
        override fun onDoubleTapEvent(e:MotionEvent):Boolean{
            if(!oneFingerInProgress)return true
            when(e.actionMasked){
                MotionEvent.ACTION_DOWN->{doubleX=e.x;doubleY=e.y;doubleBase=zoom}
                MotionEvent.ACTION_MOVE->{
                    val delta=e.y-doubleY
                    if(abs(delta)>ViewConfiguration.get(context).scaledTouchSlop||doubleMoved){
                        if(!doubleMoved){doubleY=e.y;doubleMoved=true;return true}
                        oneToOne=false
                        val old=zoom
                        zoom=(doubleBase*exp(-(e.y-doubleY)/height.coerceAtLeast(1)*3f)).coerceIn(1f,max(maxZoom(),oneToOneFactor()))
                        val ratio=zoom/old
                        dx=(dx-(doubleX-width/2f))*ratio+(doubleX-width/2f)
                        dy=(dy-(doubleY-height/2f))*ratio+(doubleY-height/2f)
                        applyMatrix()
                    }
                }
                MotionEvent.ACTION_UP->{
                    if(!doubleMoved)animateTap(doubleX,doubleY)
                    oneFingerInProgress=false
                }
                MotionEvent.ACTION_CANCEL->oneFingerInProgress=false
            }
            return true
        }
        override fun onScroll(e1:MotionEvent?,e2:MotionEvent,distanceX:Float,distanceY:Float):Boolean{
            if((zoomed||readingFit!=PandoraReadingFit.CONTAIN)&&!oneFingerInProgress&&!multiTouch){dx-=distanceX;dy-=distanceY;applyMatrix()};return true
        }
    })
    init{scaleType=ScaleType.MATRIX;isClickable=true;contentDescription="Imagem; toque duplo ou pinça para ampliar"}
    override fun performClick():Boolean{super.performClick();onTap?.invoke();return true}
    fun resetZoom(){zoomAnimation?.cancel();oneToOne=false;zoom=1f;dx=0f;dy=0f;applyMatrix()}
    fun reset(){angle=0f;flipX=1f;flipY=1f;resetZoom()}
    fun rotateImage(degrees:Float=90f){angle=(angle+degrees+360f)%360f;resetZoom()}
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int){
        super.onSizeChanged(w,h,oldw,oldh)
        val d=drawable
        if(oneToOne)zoom=oneToOneFactor()
        else if(zoomed&&oldw>0&&oldh>0&&d!=null){
            val rotated=angle%180f!=0f
            val rw=(if(rotated)d.intrinsicHeight else d.intrinsicWidth).toFloat()
            val rh=(if(rotated)d.intrinsicWidth else d.intrinsicHeight).toFloat()
            val previous=PandoraReadingFit.scale(oldw.toFloat(),oldh.toFloat(),rw,rh,readingFit)
            zoom=(zoom*previous/fitScale()).coerceIn(min(1f,oneToOneFactor()),max(maxZoom(),oneToOneFactor()))
        }
        applyMatrix()
    }
    override fun onTouchEvent(e:MotionEvent):Boolean{
        when(e.actionMasked){
            MotionEvent.ACTION_DOWN->{zoomAnimation?.cancel();multiTouch=false;dragId=-1}
            MotionEvent.ACTION_POINTER_DOWN->{
                if(!multiTouch){
                    oneFingerInProgress=false
                    val cancel=MotionEvent.obtain(e);cancel.action=MotionEvent.ACTION_CANCEL;gestures.onTouchEvent(cancel);cancel.recycle()
                }
                multiTouch=true
                if(e.findPointerIndex(pinchIdA)<0||e.findPointerIndex(pinchIdB)<0||e.pointerCount==2)startPinch(e)
                if(rotationEnabled&&e.pointerCount==2){rotationStart=pointerAngle(e);rotationDelta=0f}else rotationStart=null
            }
            MotionEvent.ACTION_MOVE->if(multiTouch){
                if(e.pointerCount>=2){
                    movePinch(e)
                    if(e.pointerCount==2&&rotationStart!=null)rotationDelta=(pointerAngle(e)-rotationStart!!+540f)%360f-180f
                }else if(e.pointerCount==1){
                    val i=e.findPointerIndex(dragId)
                    if(i>=0){val x=e.getX(i);val y=e.getY(i);dx+=x-dragX;dy+=y-dragY;dragX=x;dragY=y;applyMatrix()}
                }
            }
            MotionEvent.ACTION_POINTER_UP->{
                val delta=rotationDelta
                if(rotationStart!=null&&abs(delta)>=55f)rotateImage(if(delta>0)90f else -90f)
                rotationStart=null;rotationDelta=0f
                if(e.pointerCount>2){
                    val lifted=e.getPointerId(e.actionIndex)
                    if(lifted==pinchIdA||lifted==pinchIdB)startPinch(e,e.actionIndex)
                }else{val i=if(e.actionIndex==0)1 else 0;dragId=e.getPointerId(i);dragX=e.getX(i);dragY=e.getY(i)}
            }
            MotionEvent.ACTION_CANCEL->{rotationStart=null;rotationDelta=0f;oneFingerInProgress=false}
        }
        if(!multiTouch&&e.pointerCount==1)gestures.onTouchEvent(e)
        if(e.actionMasked==MotionEvent.ACTION_UP||e.actionMasked==MotionEvent.ACTION_CANCEL){multiTouch=false;dragId=-1}
        return true
    }
    private fun applyMatrix(){
        val d=drawable?:return
        val w=d.intrinsicWidth.toFloat();val h=d.intrinsicHeight.toFloat()
        if(w<=0||h<=0||width<=0||height<=0)return
        val rotated=angle%180f!=0f;val rw=if(rotated)h else w;val rh=if(rotated)w else h
        val scale=PandoraReadingFit.scale(width.toFloat(),height.toFloat(),rw,rh,readingFit)*zoom
        (d as? BitmapDrawable)?.isFilterBitmap=!(forcePixels&&scale>=1f)
        val mx=max(0f,(rw*scale-width)/2);val my=max(0f,(rh*scale-height)/2)
        dx=dx.coerceIn(-mx,mx);dy=dy.coerceIn(-my,my)
        imageMatrix=Matrix().apply{postTranslate(-w/2,-h/2);postScale(flipX,flipY);postRotate(angle);postScale(scale,scale);postTranslate(width/2f+dx,height/2f+dy)}
        scheduleRegion()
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

private class CheckerBackground(private val cell:Int):Drawable(){
    private val paint=Paint()
    override fun draw(canvas:Canvas){
        val b=bounds
        paint.color=0xffeee0c8.toInt();canvas.drawRect(b,paint)
        paint.color=0xffcbb99c.toInt()
        var y=b.top;var row=0
        while(y<b.bottom){var x=b.left+(if(row%2==0)0 else cell)
            while(x<b.right){canvas.drawRect(x.toFloat(),y.toFloat(),min(x+cell,b.right).toFloat(),min(y+cell,b.bottom).toFloat(),paint);x+=cell*2}
            y+=cell;row++
        }
    }
    override fun setAlpha(alpha:Int){}
    override fun setColorFilter(colorFilter:ColorFilter?){}
    override fun getOpacity()=PixelFormat.OPAQUE
}
