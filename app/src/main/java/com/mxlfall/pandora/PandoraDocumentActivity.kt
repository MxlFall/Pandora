package com.mxlfall.pandora

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.text.SpannableString
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.WindowInsetsCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.zip.ZipFile
import kotlin.math.*

internal data class PandoraDocumentSession(val files:List<File>,val index:Int,val kind:String,val resumeMusic:Boolean=false,val shuffle:Boolean?=null,val onClose:(()->Unit)?=null)
internal object PandoraDocumentSessions {
    private val sessions=ConcurrentHashMap<String,PandoraDocumentSession>()
    @Synchronized fun put(session:PandoraDocumentSession):String{require(sessions.size<8){"Muitas aberturas de documentos pendentes."};return UUID.randomUUID().toString().also{sessions[it]=session}}
    fun take(token:String):PandoraDocumentSession?=sessions.remove(token)
}

/** Read-only native document viewers. No HTML/script execution or archive extraction. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PandoraDocumentActivity:ComponentActivity(){
    private lateinit var session:PandoraDocumentSession
    private var index=0
    private val file:File get(){
        if(session.kind=="audio"){
            val uri=player?.currentMediaItem?.localConfiguration?.uri
            if(uri?.scheme=="file")uri.path?.let{return File(it)}
        }
        return session.files[index.coerceIn(session.files.indices)]
    }
    private fun audioCount()=player?.mediaItemCount?:session.files.size
    private lateinit var root:LinearLayout
    private lateinit var stage:FrameLayout
    private lateinit var title:TextView
    private lateinit var counter:TextView
    private lateinit var message:TextView
    private lateinit var previous:Button
    private lateinit var next:Button
    private lateinit var previousFile:Button
    private lateinit var nextFile:Button
    private lateinit var action:Button
    private lateinit var textView:TextView
    private lateinit var textScroll:ScrollView
    private lateinit var pageImage:MediaZoomView
    private lateinit var audioPanel:LinearLayout
    private lateinit var audioSeek:SeekBar
    private lateinit var audioTime:TextView
    private lateinit var audioDuration:TextView
    private lateinit var audioTrackPosition:TextView
    private lateinit var play:ImageButton
    private lateinit var audioName:TextView
    private lateinit var audioArtist:TextView
    private lateinit var artwork:ImageView
    private lateinit var lyricsScroll:ScrollView
    private lateinit var lyricsText:TextView
    private lateinit var lyricsToggle:ImageButton
    private var lyricsVisible=false
    private var lyricsRequest=0
    private var lyricsDocument:PandoraLyrics.Document?=null
    private var lyricsActive=-2
    private var lyricsHighlight:android.text.style.ForegroundColorSpan?=null
    private val lyricsDirectory by lazy{File(filesDir,"music-lyrics")}
    private var lyricsPickerActive=false
    private var lyricsImportSource:File?=null
    private var lyricsExportBytes:ByteArray?=null
    private var lyricsTransferBusy=false
    private val importLyricsPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()){uri->
        lyricsPickerActive=false
        val source=lyricsImportSource;lyricsImportSource=null
        if(uri!=null&&source!=null&&!dead){
            lyricsTransferBusy=true
            worker.execute{
                val result=runCatching{
                    (contentResolver.openInputStream(uri)?:error("Arquivo indisponível.")).use{PandoraLyrics.import(lyricsDirectory,source,it)}
                }
                ui.post{
                    lyricsTransferBusy=false
                    if(dead)return@post
                    result.onSuccess{toast("Letra importada.");if(file==source&&lyricsVisible)loadLyrics()}
                        .onFailure{toast(it.message?:"Não foi possível importar a letra.")}
                }
            }
        }
    }
    private val exportLyricsPicker=registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")){uri->
        lyricsPickerActive=false
        val bytes=lyricsExportBytes;lyricsExportBytes=null
        if(uri!=null&&bytes!=null&&!dead){
            lyricsTransferBusy=true
            worker.execute{
                val result=runCatching{
                    (contentResolver.openOutputStream(uri,"wt")?:error("Destino indisponível.")).use{it.write(bytes)}
                }
                ui.post{
                    lyricsTransferBusy=false
                    if(!dead)result.onSuccess{toast("Letra exportada.")}
                        .onFailure{toast("Não foi possível exportar. Confira o destino.")}
                }
            }
        }
    }
    private lateinit var shuffle:ImageButton
    private lateinit var repeat:ImageButton
    private var player:ExoPlayer?=null
    private var audioListener:Player.Listener?=null
    private var backgroundMusic=false
    private val playbackPrefs by lazy{getSharedPreferences("pandora.playback.v2",MODE_PRIVATE)}
    private var page=0L
    private var pages=1L
    private var currentText=""
    private var textSize=14f
    private var wrap=true
    private var numberLines=false
    private var zoom=1f
    private var searching=""
    private var comicNames:List<String>?=null
    private var bookPages:List<String>?=null
    private var bookChapters=mutableListOf<Pair<String,Int>>()
    private val bookKind get()=session.kind in setOf("docx","epub","fb2")
    private val readingKey get()=PandoraReading.key(file)
    private fun temporarySource()=::session.isInitialized&&session.files.any{PandoraPathPolicy.isInside(cacheDir.canonicalPath,it.canonicalPath)}
    private var resumeScrollPage=-1L
    private var resumeScrollFraction=0f
    private var restoringTextScroll=false
    private fun rememberTextScroll(){
        val prefs=getSharedPreferences("pandora.reading",MODE_PRIVATE)
        resumeScrollPage=page
        resumeScrollFraction=prefs.getFloat("scroll_"+readingKey,0f).coerceIn(0f,1f)
        restoringTextScroll=false
    }
    private fun currentScrollFraction():Float?{
        if(visualPages||restoringTextScroll||!::textScroll.isInitialized||textScroll.height<=0)return null
        val range=(textView.height-textScroll.height).coerceAtLeast(1)
        return (textScroll.scrollY.toFloat()/range).coerceIn(0f,1f)
    }
    private fun saveReading(){
        if(::session.isInitialized&&!temporarySource()&&(bookKind||session.kind=="text"||visualPages)&&displayedPage>=0){
            PandoraReading.save(this,readingKey,displayedPage,pages,displayedThrough,if(bookKind)textSize else null,currentScrollFraction())
        }
    }
    private var light=false
    @Volatile private var dead=false
    private var changingSeek=false
    private var bitmap:Bitmap?=null
    private val documentMemory by lazy{getSystemService(android.app.ActivityManager::class.java)}
    private val pagePixels by lazy{PandoraMediaBudget.documentPixels(documentMemory.memoryClass,documentMemory.isLowRamDevice)}
    private val adjacentLimit by lazy{PandoraMediaBudget.adjacentBytes(documentMemory.memoryClass,documentMemory.isLowRamDevice)}
    private val adjacent=linkedMapOf<Long,Rendered>()
    private var displayedPage=-1L
    private var displayedThrough=-1L
    private var pageLoading=false
    private var rightToLeft=false
    private var verticalPages=false
    private var cropComicMargins=false
    private var dualComicPages=false
    private var readingFit=PandoraReadingFit.CONTAIN
    private val spreadMode get()=session.kind=="cbz"&&dualComicPages
    private lateinit var neighborPage:ImageView
    private var pageDragging=false
    private var pageSettling=false
    private var pageDelta=0
    private val visualPages get()=session.kind in setOf("pdf","cbz")
    @Volatile private var generation=0
    private val worker=Executors.newSingleThreadExecutor()
    private val pagePickerWorker=Executors.newSingleThreadExecutor()
    private var pagePickerDialog:AlertDialog?=null
    private var pagePickerJob:java.util.concurrent.Future<*>?=null
    private var pagePickerGeneration=0
    private val ui=Handler(Looper.getMainLooper())
    private val palette by lazy{PandoraPalettes.get(this)}
    private val ink get()=palette.ink
    private val surface get()=palette.background
    private val card get()=palette.card
    private val accent get()=palette.accent
    private fun dp(n:Int)=(n*resources.displayMetrics.density).roundToInt()
    private fun row(vertical:Boolean=false)=LinearLayout(this).apply{orientation=if(vertical)LinearLayout.VERTICAL else LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun label(value:String,size:Float=14f)=TextView(this).apply{text=value;textSize=size*PandoraPalettes.textScale(this@PandoraDocumentActivity);setTextColor(ink)}
    private fun TextView.controlIcon(res:Int,withText:Boolean=true){
        val drawable=getDrawable(res)?.mutate()?:return
        drawable.setTint(ink);drawable.setBounds(0,0,dp(18),dp(18))
        if(withText){setCompoundDrawablesRelative(drawable,null,null,null);compoundDrawablePadding=dp(4)}
        else{text="";setCompoundDrawablesRelative(null,drawable,null,null)}
    }
    private fun button(value:String,desc:String=value,click:()->Unit)=Button(this).apply{
        text=value;contentDescription=desc;isAllCaps=false;textSize=12f*PandoraPalettes.textScale(this@PandoraDocumentActivity);setTextColor(ink);minWidth=dp(40);minimumWidth=dp(40)
        setPadding(dp(5),0,dp(5),0)
        background=android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x44b59a76),
            GradientDrawable().apply{setColor(card);cornerRadius=dp(6).toFloat()},null)
        when(desc){
            "Voltar"->controlIcon(R.drawable.mv_back,false)
            "Propriedades"->controlIcon(R.drawable.mv_info,false)
            "Mais opções"->controlIcon(R.drawable.mv_more,false)
            "Faixa anterior","Anterior"->controlIcon(R.drawable.mv_previous,false)
            "Próxima faixa","Próximo"->controlIcon(R.drawable.mv_next,false)
            "Reproduzir"->controlIcon(R.drawable.mv_play)
            "−10 s"->controlIcon(R.drawable.mv_rewind)
            "+10 s"->controlIcon(R.drawable.mv_forward)
            "Aleatório"->controlIcon(R.drawable.mv_shuffle)
            "Repetir"->controlIcon(R.drawable.mv_repeat)
            "Fila de reprodução","Ir para"->controlIcon(R.drawable.mv_list)
        }
        setOnClickListener{click()}
    }
    private fun LinearLayout.addWeighted(view:View,height:Int=44){addView(view,LinearLayout.LayoutParams(0,dp(height),1f).apply{setMargins(dp(2),dp(2),dp(2),dp(2))})}
    override fun onCreate(savedInstanceState:Bundle?){
        light=PandoraPalettes.key(this)=="light"
        setTheme(palette.style)
        super.onCreate(savedInstanceState)
        val value=PandoraDocumentSessions.take(intent.getStringExtra("session").orEmpty())
        if(value==null){finish();return}
        session=value;index=value.index
        backgroundMusic=backgroundAllowed()&&playbackPrefs.getBoolean("musicBackground",true)
        rightToLeft=getSharedPreferences("pandora.reading",MODE_PRIVATE).getBoolean("rtl_"+session.kind,false)
        verticalPages=getSharedPreferences("pandora.reading",MODE_PRIVATE).getBoolean("vertical_"+session.kind,false)
        cropComicMargins=getSharedPreferences("pandora.reading",MODE_PRIVATE).getBoolean("crop_comic_margins",false)
        dualComicPages=getSharedPreferences("pandora.reading",MODE_PRIVATE).getBoolean("dual_comic_pages",false)
        readingFit=PandoraReadingFit.normalize(getSharedPreferences("pandora.reading",MODE_PRIVATE).getInt("fit_"+session.kind,0))
        if(bookKind){
            val prefs=getSharedPreferences("pandora.reading",MODE_PRIVATE)
            page=prefs.getLong(readingKey,0L).coerceAtLeast(0L);textSize=prefs.getFloat("font",16f).coerceIn(10f,30f)
        }
        if(visualPages||session.kind=="text")page=getSharedPreferences("pandora.reading",MODE_PRIVATE).getLong(readingKey,0L).coerceAtLeast(0L)
        if(bookKind||session.kind=="text")rememberTextScroll()
        root=row(true).apply{setBackgroundColor(surface)}
        val header=row().apply{setPadding(dp(5),dp(3),dp(5),dp(3));setBackgroundColor(card)}
        header.addView(button("‹","Voltar"){finish()},LinearLayout.LayoutParams(dp(44),dp(48)))
        title=label(if(session.kind=="audio")"Reproduzindo"else file.name,15f).apply{isSingleLine=true;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(dp(8),0,dp(5),0)}
        header.addView(title,LinearLayout.LayoutParams(0,dp(48),1f).apply{gravity=Gravity.CENTER_VERTICAL})
        header.addView(button("ⓘ","Propriedades"){info()},LinearLayout.LayoutParams(dp(44),dp(48)))
        header.addView(button("⋮","Mais opções"){menu()},LinearLayout.LayoutParams(dp(44),dp(48)))
        root.addView(header)
        stage=FrameLayout(this)
        root.addView(stage,LinearLayout.LayoutParams(-1,0,1f))
        textView=label("",textSize).apply{this.textSize=this@PandoraDocumentActivity.textSize;typeface=if(bookKind)Typeface.SERIF else Typeface.MONOSPACE;setPadding(dp(12),dp(10),dp(12),dp(10));setTextIsSelectable(true);if(bookKind)setLineSpacing(dp(3).toFloat(),1.12f)}
        textScroll=ScrollView(this).apply{setFillViewport(true);visibility=View.GONE}
        textScroll.addView(textView,FrameLayout.LayoutParams(-1,-2))
        stage.addView(textScroll,FrameLayout.LayoutParams(-1,-1))
        pageImage=MediaZoomView(this).apply{visibility=View.GONE;setBackgroundColor(surface);this.readingFit=this@PandoraDocumentActivity.readingFit}
        stage.addView(pageImage,FrameLayout.LayoutParams(-1,-1))
        neighborPage=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;visibility=View.GONE;setBackgroundColor(surface)}
        stage.addView(neighborPage,FrameLayout.LayoutParams(-1,-1))
        audioPanel=row(true).apply{gravity=Gravity.CENTER;setPadding(dp(12),dp(8),dp(12),dp(8));visibility=View.GONE}
        artwork=ImageView(this).apply{setImageResource(android.R.drawable.ic_media_play);setColorFilter(accent);scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(card);contentDescription="Capa do álbum"}
        val artworkStage=FrameLayout(this)
        artworkStage.addView(artwork,FrameLayout.LayoutParams(-1,-1))
        lyricsText=label("",17f).apply{gravity=Gravity.CENTER_HORIZONTAL;setPadding(dp(12),dp(16),dp(12),dp(16));setLineSpacing(dp(8).toFloat(),1.1f)}
        lyricsScroll=ScrollView(this).apply{visibility=View.GONE;setBackgroundColor(card);isFillViewport=true;addView(lyricsText,FrameLayout.LayoutParams(-1,-2))}
        artworkStage.addView(lyricsScroll,FrameLayout.LayoutParams(-1,-1))
        artworkStage.background=GradientDrawable().apply{setColor(card);cornerRadius=dp(8).toFloat()}
        artworkStage.clipToOutline=true
        audioPanel.addView(artworkStage,LinearLayout.LayoutParams(-1,0,1f).apply{bottomMargin=dp(10)})
        val playbackControls=row(true).apply{gravity=Gravity.CENTER;setPadding(dp(4),0,dp(4),0)}
        audioTrackPosition=label("",11f).apply{gravity=Gravity.CENTER;setTextColor(accent);setPadding(0,0,0,dp(4))}
        playbackControls.addView(audioTrackPosition,LinearLayout.LayoutParams(-1,-2))
        audioName=label("",19f).apply{gravity=Gravity.CENTER;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;typeface=Typeface.DEFAULT_BOLD}
        playbackControls.addView(audioName,LinearLayout.LayoutParams(-1,-2))
        audioArtist=label("",13f).apply{gravity=Gravity.CENTER;maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END;setPadding(0,dp(3),0,0)}
        playbackControls.addView(audioArtist,LinearLayout.LayoutParams(-1,-2))
        val times=row().apply{setPadding(dp(7),0,dp(7),dp(2))}
        audioTime=label("0:00",12f).apply{gravity=Gravity.START}
        audioDuration=label("0:00",12f).apply{gravity=Gravity.END}
        times.addView(audioTime,LinearLayout.LayoutParams(0,-2,1f))
        times.addView(audioDuration,LinearLayout.LayoutParams(0,-2,1f))
        audioSeek=SeekBar(this).apply{max=1000;progressTintList=android.content.res.ColorStateList.valueOf(accent);contentDescription="Posição do áudio"
            setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                override fun onStartTrackingTouch(bar:SeekBar){changingSeek=true}
                override fun onProgressChanged(bar:SeekBar,value:Int,fromUser:Boolean){
                    if(fromUser)player?.let{p->if(p.duration>0)audioTime.text=time(p.duration*value/1000)}
                }
                override fun onStopTrackingTouch(bar:SeekBar){player?.let{if(it.duration>0&&it.isCurrentMediaItemSeekable)it.seekTo(it.duration*bar.progress/1000)};changingSeek=false}
            })}
        playbackControls.addView(audioSeek,LinearLayout.LayoutParams(-1,dp(36)).apply{topMargin=dp(5)})
        playbackControls.addView(times,LinearLayout.LayoutParams(-1,-2))
        val transport=row()
        shuffle=transportButton(R.drawable.mv_shuffle,"Aleatório"){
            player?.let{it.shuffleModeEnabled=!it.shuffleModeEnabled;playbackPrefs.edit().putBoolean("musicShuffle",it.shuffleModeEnabled).apply()}
        }
        repeat=transportButton(R.drawable.mv_repeat,"Repetir"){
            player?.let{
                it.repeatMode=when(it.repeatMode){
                    Player.REPEAT_MODE_OFF->Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL->Player.REPEAT_MODE_ONE
                    else->Player.REPEAT_MODE_OFF
                }
                playbackPrefs.edit().putInt("musicRepeat",it.repeatMode).apply()
                toast(repeat.contentDescription.toString())
            }
        }
        play=transportButton(R.drawable.mv_play,"Reproduzir"){
            val p=player?:return@transportButton
            if(p.playbackState==Player.STATE_ENDED||p.playbackState==Player.STATE_IDLE){
                if(p.playbackState==Player.STATE_IDLE)p.prepare()else p.seekTo(0)
                p.play()
            }else if(p.playWhenReady)p.pause()else p.play()
        }.apply{
            background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(accent)}
            setColorFilter(surface)
        }
        transport.addWeighted(shuffle,52)
        transport.addWeighted(transportButton(R.drawable.mv_previous,"Faixa anterior"){player?.seekToPrevious()},52)
        transport.addView(play,LinearLayout.LayoutParams(dp(56),dp(56)))
        transport.addWeighted(transportButton(R.drawable.mv_next,"Próxima faixa"){move(1)},52)
        transport.addWeighted(repeat,52)
        playbackControls.addView(transport,LinearLayout.LayoutParams(-1,-2))
        val extras=row()
        extras.addWeighted(transportButton(R.drawable.mv_list,"Fila de reprodução"){audioQueue()})
        lyricsToggle=transportButton(R.drawable.mv_lyrics,"Exibir letras"){toggleLyrics()}
        extras.addWeighted(lyricsToggle)
        extras.addWeighted(transportButton(R.drawable.mv_rewind,"Voltar 10 segundos"){player?.seekBack()})
        extras.addWeighted(transportButton(R.drawable.mv_forward,"Avançar 10 segundos"){player?.seekForward()})
        extras.addWeighted(transportButton(R.drawable.mv_audio_background,"Segundo plano"){continueMusic()})
        playbackControls.addView(extras,LinearLayout.LayoutParams(-1,-2))
        audioPanel.addView(playbackControls,LinearLayout.LayoutParams(-1,-2))
        // Reuse the same controls and player when the available viewport changes.
        // Side-by-side arrangement avoids squeezing the cover to zero height in landscape.
        var widePlayer=false
        audioPanel.addOnLayoutChangeListener{_,left,top,right,bottom,_,_,_,_->
            val width=right-left;val height=bottom-top
            if(width<=0||height<=0)return@addOnLayoutChangeListener
            val wide=width>=dp(560)&&width>height
            if(wide==widePlayer)return@addOnLayoutChangeListener
            widePlayer=wide
            audioPanel.orientation=if(wide)LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            artworkStage.layoutParams=if(wide)LinearLayout.LayoutParams(0,-1,1f).apply{rightMargin=dp(12)}
                else LinearLayout.LayoutParams(-1,0,1f).apply{bottomMargin=dp(10)}
            playbackControls.layoutParams=if(wide)LinearLayout.LayoutParams(0,-2,1f)
                else LinearLayout.LayoutParams(-1,-2)
        }
        stage.addView(audioPanel,FrameLayout.LayoutParams(-1,-1))
        message=label("",14f).apply{gravity=Gravity.CENTER;setPadding(dp(16),dp(10),dp(16),dp(10));setBackgroundColor(card);visibility=View.GONE}
        stage.addView(message,FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        val footer=row(true).apply{setBackgroundColor(card);setPadding(dp(3),dp(3),dp(3),dp(3))}
        counter=label("",12f).apply{gravity=Gravity.CENTER};footer.addView(counter,LinearLayout.LayoutParams(-1,dp(24)))
        val footerButtons=row()
        previousFile=button("«","Arquivo anterior"){changeFile(-1)};footerButtons.addWeighted(previousFile)
        previous=button("‹","Página anterior"){move(-1)};footerButtons.addWeighted(previous)
        action=button("Menu"){navigationMenu()};footerButtons.addWeighted(action)
        next=button("›","Próxima página"){move(1)};footerButtons.addWeighted(next)
        nextFile=button("»","Próximo arquivo"){changeFile(1)};footerButtons.addWeighted(nextFile)
        footer.addView(footerButtons,LinearLayout.LayoutParams(-1,-2))
        if(session.kind!="audio")root.addView(footer)
        setContentView(root)
        ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->
            val p=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(p.left,p.top,p.right,p.bottom);insets
        }
        ViewCompat.requestApplyInsets(root)
        if(session.kind=="hex")wrap=false
        if(session.kind=="audio"){openAudio();ui.post(tick)}else load()
        if(visualPages||bookKind||session.kind=="text"){
            pageImage.onTap={readingChrome(!exitFullScreen.isEnabled)}
            onBackPressedDispatcher.addCallback(this,exitFullScreen)
        }
    }
    private val exitFullScreen=object:androidx.activity.OnBackPressedCallback(false){
        override fun handleOnBackPressed(){readingChrome(false)}
    }
    private fun readingChrome(full:Boolean){
        exitFullScreen.isEnabled=full
        val visibility=if(full)View.GONE else View.VISIBLE
        root.getChildAt(0).visibility=visibility
        root.getChildAt(root.childCount-1).visibility=visibility
        val bars=androidx.core.view.WindowCompat.getInsetsController(window,root)
        bars.systemBarsBehavior=androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if(full)bars.hide(WindowInsetsCompat.Type.systemBars())else bars.show(WindowInsetsCompat.Type.systemBars())
    }
    private fun orientationMenu(){
        val values=intArrayOf(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
        AlertDialog.Builder(this).setTitle("Orientação").setSingleChoiceItems(arrayOf("Sistema","Retrato","Paisagem"),
            values.indexOf(requestedOrientation)){d,n->d.dismiss();requestedOrientation=values[n]}.show()
    }
    private fun status(value:String){message.text=value;message.visibility=if(value.isBlank())View.GONE else View.VISIBLE}
    private fun nav(){
        val audio=session.kind=="audio"
        val position=if(audio)(player?.currentMediaItemIndex?:index).toLong()else page
        val count=if(audio)audioCount().toLong()else pages
        val last=if(spreadMode)PandoraComicSpread.last(position,count,true)else position
        counter.text=(if(last>position)"${position+1}–${last+1}"else (position+1).toString())+" / "+count
        if(audio&&::audioTrackPosition.isInitialized){
            val caption="Faixa "+(position+1)+" de "+count
            if(audioTrackPosition.text.toString()!=caption)audioTrackPosition.text=caption
        }
        previous.isEnabled=if(audio)player?.hasPreviousMediaItem()==true else position>0;next.isEnabled=if(audio)player?.hasNextMediaItem()==true else PandoraComicSpread.step(position,1,spreadMode)<count
        previousFile.isEnabled=!pageLoading&&index>0;nextFile.isEnabled=!pageLoading&&index<session.files.lastIndex
        action.isEnabled=count>1||session.files.size>1
    }
    private fun move(delta:Int){
        if(session.kind=="audio"){player?.let{if(delta<0)it.seekToPreviousMediaItem()else it.seekToNextMediaItem()}}
        else{val target=PandoraComicSpread.step(page,delta,spreadMode);if(target in 0 until pages){page=target;load()}}
    }
    private fun jump(){
        val count=if(session.kind=="audio")audioCount().toLong()else pages
        val input=EditText(this).apply{inputType=android.text.InputType.TYPE_CLASS_NUMBER;hint="1 – $count"}
        AlertDialog.Builder(this).setTitle(if(session.kind=="audio")"Faixa"else "Página").setView(input).setNegativeButton("Cancelar",null)
            .setPositiveButton("Ir"){_,_->val n=input.text.toString().toLongOrNull();if(n!=null&&n in 1..count){
                if(session.kind=="audio"){player?.seekTo((n-1).toInt(),0L)}else{page=n-1;load()}
            }else toast("Posição inválida.")}.show()
    }
    private fun changeFile(delta:Int){
        if(session.files.size<2||pageLoading)return
        val target=(index+delta).coerceIn(session.files.indices)
        if(target==index)return
        saveReading()
        index=target
        (bookPages as? PandoraBookReader.DiskBackedPages)?.close()
        bookPages=null
        bookChapters.clear()
        adjacent.values.forEach{it.bitmap?.recycle()};adjacent.clear()
        bitmap?.recycle();bitmap=null;displayedPage=-1;displayedThrough=-1
        if(::pageImage.isInitialized)pageImage.setImageDrawable(null)
        pages=1L
        comicNames=null;currentText=""
        title.text=file.name
        val prefs=getSharedPreferences("pandora.reading",MODE_PRIVATE)
        page=if(visualPages||bookKind||session.kind=="text")prefs.getLong(readingKey,0L).coerceAtLeast(0L)else 0L
        if(bookKind||session.kind=="text")rememberTextScroll()
        load();nav()
    }
    private fun navigationMenu(){
        val items=mutableListOf<Pair<String,()->Unit>>()
        if(visualPages)items.add("Páginas (miniaturas)" to {pagePicker()})
        items.add("Ir para página" to {jump()})
        if(bookChapters.isNotEmpty())items.add("Capítulos (${bookChapters.size})" to {chapterMenu()})
        if(session.files.size>1)items.add("Arquivo (${session.files.size})" to {chooseFile()})
        if(items.size==1){items[0].second();return}
        AlertDialog.Builder(this).setTitle("Navegação")
            .setItems(items.map{it.first}.toTypedArray()){d,which->d.dismiss();items[which].second()}.show()
    }
    private fun chapterMenu(){
        if(bookChapters.isEmpty())return
        AlertDialog.Builder(this).setTitle("Capítulos")
            .setItems(bookChapters.map{it.first}.toTypedArray()){d,which->
                d.dismiss()
                page=bookChapters[which].second.toLong()
                load()
            }
            .setNegativeButton("Cancelar",null).show()
    }
    private fun chooseFile(){
        val names=session.files.map{it.name}
        AlertDialog.Builder(this).setTitle("Arquivo")
            .setSingleChoiceItems(names.toTypedArray(),index.coerceIn(names.indices)){d,which->
                d.dismiss();if(which!=index)changeFile(which-index)
            }
            .setNegativeButton("Cancelar",null).show()
    }
    private fun pagePicker(){
        if(!visualPages||pageLoading||displayedPage<0||editingPdf){toast("Aguarde a página.");return}
        pagePickerDialog?.dismiss()
        val source=file;val kind=session.kind;val count=pages;val names=comicNames;val crop=cropComicMargins
        val content=row(true).apply{setPadding(dp(10),dp(4),dp(10),dp(4))}
        val controls=row()
        val heading=label("",12f).apply{gravity=Gravity.CENTER}
        val grid=android.widget.GridLayout(this).apply{columnCount=3;useDefaultMargins=false}
        val scroller=ScrollView(this).apply{addView(grid)}
        val back=button("‹","Grupo anterior"){}
        val forward=button("›","Próximo grupo"){}
        controls.addWeighted(back)
        controls.addView(heading,LinearLayout.LayoutParams(0,dp(44),2f))
        controls.addWeighted(forward)
        content.addView(controls)
        content.addView(scroller,LinearLayout.LayoutParams(-1,dp(340)))
        val dialog=AlertDialog.Builder(this).setTitle("Páginas").setView(content)
            .setNeutralButton("Ir para número"){_,_->jump()}.setNegativeButton("Voltar",null).create()
        var start=PandoraPagePicker.start(displayedPage,count)
        fun renderGroup(){
            val token=++pagePickerGeneration
            pagePickerJob?.cancel(true)
            grid.removeAllViews()
            val end=PandoraPagePicker.end(start,count)
            heading.text="${start+1}–${end} / $count"
            back.isEnabled=start>0
            forward.isEnabled=end<count
            val positions=(start until end).toList()
            val width=((resources.displayMetrics.widthPixels-dp(64))/3).coerceIn(dp(48),dp(135))
            val cells=positions.map{position->
                val cell=row(true).apply{gravity=Gravity.CENTER;setPadding(dp(3),dp(3),dp(3),dp(3))}
                val image=ImageView(this).apply{scaleType=ImageView.ScaleType.FIT_CENTER;setBackgroundColor(card);setImageResource(R.drawable.mv_image);setColorFilter(accent)}
                cell.addView(image,LinearLayout.LayoutParams(-1,dp(78)))
                val current=position==displayedPage||spreadMode&&position==PandoraComicSpread.last(displayedPage,count,true)
                val caption=label((position+1).toString(),12f).apply{gravity=Gravity.CENTER;if(current){setTextColor(accent);typeface=Typeface.DEFAULT_BOLD}}
                cell.addView(caption,LinearLayout.LayoutParams(-1,dp(24)))
                cell.contentDescription="Página "+(position+1)+(if(current)", atual"else "")
                cell.setOnClickListener{dialog.dismiss();page=position;load()}
                grid.addView(cell,android.widget.GridLayout.LayoutParams().apply{this.width=width;this.height=dp(112)})
                image
            }
            scroller.scrollTo(0,0)
            pagePickerJob=pagePickerWorker.submit{
                for((i,position) in positions.withIndex()){
                    if(Thread.currentThread().isInterrupted)break
                    val preview=try{
                        if(kind=="pdf")pdf(source,position,60_000L).bitmap
                        else comic(source,position,names,crop,60_000L).bitmap
                    }catch(_:Exception){null}catch(_:OutOfMemoryError){null}
                    if(preview!=null){
                        if(Thread.currentThread().isInterrupted){preview.recycle();break}
                        val posted=ui.post{
                            if(dead||token!=pagePickerGeneration||!dialog.isShowing){preview.recycle();return@post}
                            cells[i].clearColorFilter();cells[i].setImageBitmap(preview)
                        }
                        if(!posted)preview.recycle()
                    }
                }
            }
        }
        back.setOnClickListener{start=(start-PandoraPagePicker.BATCH).coerceAtLeast(0);renderGroup()}
        forward.setOnClickListener{if(start+PandoraPagePicker.BATCH<count){start+=PandoraPagePicker.BATCH;renderGroup()}}
        dialog.setOnDismissListener{
            ++pagePickerGeneration;pagePickerJob?.cancel(true);pagePickerJob=null
            grid.removeAllViews()
            if(pagePickerDialog===dialog)pagePickerDialog=null
        }
        pagePickerDialog=dialog;dialog.show();renderGroup()
    }

    private data class Rendered(val count:Long,val text:String?=null,val bitmap:Bitmap?=null,val names:List<String>?=null)
    private fun load(){
        page=PandoraComicSpread.anchor(page,spreadMode)
        val token=++generation;val target=page;val source=file;val kind=session.kind;val names=comicNames;val crop=cropComicMargins
        val dual=spreadMode;val rtl=rightToLeft
        resetPageMotion()
        pageLoading=true
        if(visualPages){
            val cached=adjacent.remove(target)
            if(cached!=null){showRendered(cached,target);return}
        }
        status(if(visualPages&&bitmap!=null)"" else "Carregando…");nav()
        worker.execute{
            if(token!=generation)return@execute
            val result=try{Result.success(when(kind){
                "text"->Rendered(PandoraDocumentFormats.count(source.length(),PandoraDocumentFormats.TEXT_BYTES),PandoraDocumentFormats.textPage(source,target))
                 "hex"->{
                    val hex=PandoraDocumentFormats.hex(PandoraDocumentFormats.read(source,target*PandoraDocumentFormats.HEX_BYTES,PandoraDocumentFormats.HEX_BYTES),target*PandoraDocumentFormats.HEX_BYTES)
                    val metadata=if(target==0L&&source.extension.lowercase() in setOf("bin","prx","elf","pmf","at3","sfo","rpyc"))
                        runCatching{PandoraGameMetadata.describe(source)+"\n\n"}.getOrDefault("Cabeçalho inválido.\n\n")else ""
                    Rendered(PandoraDocumentFormats.count(source.length(),PandoraDocumentFormats.HEX_BYTES),metadata+hex)
                }
                "docx","epub","fb2"->{
                    val content=bookPages?:PandoraBookReader.read(source,kind,cacheDir,chapterSink={title,start->bookChapters.add(title to start)}).also{
                        if(dead){(it as? PandoraBookReader.DiskBackedPages)?.close();throw InterruptedException("Leitura interrompida.")}
                        bookPages=it
                    }
                    Rendered(content.size.toLong(),content[target.coerceIn(0,content.lastIndex.toLong()).toInt()])
                }
                "pdf"->pdf(source,target)
                "cbz"->if(dual)comicSpread(source,target,names,crop,rtl)else comic(source,target,names,crop)
                else->error("Formato indisponível.")
            })}catch(e:Exception){Result.failure(e)}catch(e:OutOfMemoryError){Result.failure(IllegalStateException("Página grande demais."))}
            if(dead||token!=generation){result.getOrNull()?.bitmap?.recycle();return@execute}
            ui.post{
                if(dead||token!=generation){result.getOrNull()?.bitmap?.recycle();return@post}
                result.onSuccess{r->showRendered(r,target)}.onFailure{
                    pageLoading=false
                    if(displayedPage>=0)page=displayedPage
                    status(it.message?:"Não foi possível abrir o arquivo.");nav()
                }
            }
        }
    }
    private fun showRendered(r:Rendered,target:Long){
        pages=r.count.coerceAtLeast(1);comicNames=r.names?:comicNames
        if(target>=pages){r.bitmap?.recycle();page=pages-1;load();return}
        if(r.text!=null){
            textScroll.visibility=View.VISIBLE;pageImage.visibility=View.GONE
            currentText=r.text;showText();textScroll.scrollTo(0,0)
            val fraction=if(target==resumeScrollPage)resumeScrollFraction else 0f
            resumeScrollPage=-1L
            restoringTextScroll=fraction>0f
            if(restoringTextScroll){
                val token=generation
                textView.doOnLayout{
                    textScroll.post{
                        if(dead||generation!=token||displayedPage!=target)return@post
                        val range=(textView.height-textScroll.height).coerceAtLeast(0)
                        textScroll.scrollTo(0,(range*fraction).roundToInt())
                        restoringTextScroll=false;saveReading()
                    }
                }
            }
        }else{
            resetPageMotion()
            textScroll.visibility=View.GONE;pageImage.visibility=View.VISIBLE;resetZoom()
            val previous=bitmap;val previousPage=displayedPage
            pageImage.setImageBitmap(r.bitmap);pageImage.reset();bitmap=r.bitmap;displayedPage=target
            if(previous!=null&&previous!==r.bitmap){
                if(visualPages&&!spreadMode&&previousPage>=0&&abs(previousPage-target)==1L)
                    remember(previousPage,Rendered(pages,bitmap=previous,names=comicNames))
                else previous.recycle()
            }
        }
        displayedPage=target
        displayedThrough=PandoraComicSpread.last(target,pages,spreadMode)
        pageLoading=false;status("");nav();saveReading()
        if(visualPages&&!spreadMode)prefetch()
    }
    private fun remember(position:Long,rendered:Rendered){
        adjacent.put(position,rendered)?.bitmap?.let{if(it!==rendered.bitmap&&it!==bitmap)it.recycle()}
        while(adjacent.size>2||adjacent.values.sumOf{it.bitmap?.allocationByteCount?.toLong()?:0L}>adjacentLimit){
            val pinned=if(pageDragging||pageSettling)displayedPage+pageDelta else -1L
            val key=adjacent.keys.filter{it!=pinned}.maxByOrNull{abs(it-displayedPage)}?:break
            adjacent.remove(key)?.bitmap?.let{if(it!==bitmap)it.recycle()}
        }
    }
    private fun prefetch(){
        val token=generation;val current=displayedPage;val source=file;val kind=session.kind;val names=comicNames;val crop=cropComicMargins
        val wanted=listOf(current+1,current-1).filter{it in 0 until pages&&!adjacent.containsKey(it)}
        for(position in wanted)worker.execute{
            if(dead||token!=generation)return@execute
            val r=try{if(kind=="pdf")pdf(source,position)else comic(source,position,names,crop)}
            catch(_:Exception){null}catch(_:OutOfMemoryError){null}
            if(r!=null&&(dead||token!=generation)){r.bitmap?.recycle();return@execute}
            if(r!=null)ui.post{
                if(dead||token!=generation||displayedPage!=current){r.bitmap?.recycle();return@post}
                remember(position,r)
                if(pageDragging&&readingFit==PandoraReadingFit.CONTAIN&&current+pageDelta==position&&adjacent[position]===r){neighborPage.setImageBitmap(r.bitmap);neighborPage.visibility=View.VISIBLE}
            }
        }
    }

    private fun pdf(source:File,index:Long,budget:Long=pagePixels):Rendered{
        val fd=ParcelFileDescriptor.open(source,ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer=try{PdfRenderer(fd)}catch(e:Exception){fd.close();throw e}
        renderer.use{r->
            require(r.pageCount>0){"PDF vazio."}
            r.openPage(index.coerceIn(0,r.pageCount.toLong()-1).toInt()).use{p->
                val scale=minOf(2.0,2200.0/max(p.width,p.height),sqrt(budget.toDouble()/(p.width.toDouble()*p.height)))
                val b=Bitmap.createBitmap(max(1,(p.width*scale).toInt()),max(1,(p.height*scale).toInt()),Bitmap.Config.ARGB_8888)
                try{b.eraseColor(Color.WHITE);p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);return Rendered(r.pageCount.toLong(),bitmap=b)}
                catch(e:Exception){b.recycle();throw e}
            }
        }
    }
    private fun trimComicPage(rendered:Rendered,enabled:Boolean):Rendered{
        val original=rendered.bitmap?:return rendered
        if(!enabled)return rendered
        return try{
            val row=IntArray(original.width);val column=IntArray(original.height)
            val crop=PandoraComicMargins.find(original.width,original.height,{y->
                original.getPixels(row,0,row.size,0,y,row.size,1)
                row.all(PandoraComicMargins::white)
            },{x->
                original.getPixels(column,0,1,x,0,1,column.size)
                column.all(PandoraComicMargins::white)
            })?:return rendered
            val cropped=Bitmap.createBitmap(original,crop.left,crop.top,crop.right-crop.left,crop.bottom-crop.top)
            if(cropped!==original)original.recycle()
            rendered.copy(bitmap=cropped)
        }catch(_:Exception){rendered}catch(_:OutOfMemoryError){rendered}
    }

    private fun comicSpread(source:File,index:Long,known:List<String>?,crop:Boolean,rtl:Boolean):Rendered{
        if(index==0L)return comic(source,index,known,crop)
        val budget=(pagePixels/4).coerceAtLeast(1L)
        val first=comic(source,index,known,crop,budget)
        if(index>=first.count-1)return first
        val one=first.bitmap?:error("Página indisponível.")
        var two:Bitmap?=null
        var combined:Bitmap?=null
        try{
            val second=comic(source,index+1,first.names,crop,budget).bitmap?:error("Página indisponível.")
            two=second
            val left=if(rtl)second else one
            val right=if(rtl)one else second
            val rawWidth=left.width+right.width
            val rawHeight=max(left.height,right.height)
            val scale=minOf(1.0,sqrt(pagePixels.toDouble()/(rawWidth.toDouble()*rawHeight)),2200.0/max(rawWidth,rawHeight))
            val lw=max(1,(left.width*scale).toInt());val rw=max(1,(right.width*scale).toInt())
            val lh=max(1,(left.height*scale).toInt());val rh=max(1,(right.height*scale).toInt())
            val height=max(lh,rh)
            val output=Bitmap.createBitmap(lw+rw,height,Bitmap.Config.ARGB_8888)
            combined=output
            output.eraseColor(Color.WHITE)
            val canvas=android.graphics.Canvas(output)
            val paint=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(left,null,android.graphics.Rect(0,(height-lh)/2,lw,(height-lh)/2+lh),paint)
            canvas.drawBitmap(right,null,android.graphics.Rect(lw,(height-rh)/2,lw+rw,(height-rh)/2+rh),paint)
            return first.copy(bitmap=output)
        }catch(e:Exception){combined?.recycle();throw e}
        catch(e:OutOfMemoryError){combined?.recycle();throw e}
        finally{one.recycle();two?.recycle()}
    }

    private fun comic(source:File,index:Long,known:List<String>?,crop:Boolean,budget:Long=pagePixels):Rendered{
        if(source.extension.lowercase() !in setOf("cbr","cb7","cbt"))return trimComicPage(zipComic(source,index,known,budget),crop)
        val names=known?:PandoraArchiveFormats.allItems(source)
            .filter{!it.folder && PandoraDocumentFormats.comicPage(it.path)}
            .map{it.path}.sortedWith(PandoraDocumentFormats.pageOrder)
        require(names.size in 1..5000){"Sem páginas compatíveis ou mais de 5000 páginas."}
        val path=names[index.coerceIn(0,names.lastIndex.toLong()).toInt()]
        val temp=File.createTempFile("comic-", ".page",cacheDir)
        try{
            temp.outputStream().use{PandoraArchiveFormats.read(source,path,it,32L*1024*1024)}
            val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
            BitmapFactory.decodeFile(temp.path,bounds)
            require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem inválida."}
            var sample=1
            while(bounds.outWidth.toLong()*bounds.outHeight/(sample.toLong()*sample)>budget||max(bounds.outWidth,bounds.outHeight)/sample>2200)sample*=2
            val image=BitmapFactory.decodeFile(temp.path, BitmapFactory.Options().apply{inSampleSize=sample})?:error("Imagem incompatível.")
            return trimComicPage(Rendered(names.size.toLong(),bitmap=image,names=names),crop)
        }finally{temp.delete()}
    }
    private fun zipComic(source:File,index:Long,known:List<String>?,budget:Long):Rendered=ZipFile(source,PandoraArchiveEncoding.charset(source)).use{zip->
        val names=known?:run{
            val list=mutableListOf<String>();val entries=zip.entries();var examined=0
            while(entries.hasMoreElements()){
                require(++examined<=20000){"Quadrinho com entradas demais."}
                val entry=entries.nextElement()
                if(!entry.isDirectory&&PandoraDocumentFormats.comicPage(entry.name))list.add(entry.name)
            }
            require(list.size<=5000){"Quadrinho com páginas demais."}
            list.sortedWith(PandoraDocumentFormats.pageOrder)
        }
        require(names.isNotEmpty()){"Nenhuma página compatível no CBZ."}
        val entry=zip.getEntry(names[index.coerceIn(0,names.lastIndex.toLong()).toInt()])?:error("Página não encontrada.")
        require(entry.size in 1L..32L*1024*1024){"Página compactada grande demais."}
        // BitmapFactory only needs a sampled decode. Reopen the entry for the
        // bounds pass and actual image instead of retaining up to 32 MiB twice.
        fun stream():java.io.InputStream=object:java.io.FilterInputStream(zip.getInputStream(entry)){
            var bytes=0L
            private fun account(n:Long){
                if(Thread.currentThread().isInterrupted)throw java.io.IOException("Leitura interrompida.")
                if(n>0){bytes+=n;require(bytes<=entry.size&&bytes<=32L*1024*1024){"Página grande demais."}}
            }
            override fun read():Int=super.read().also{if(it>=0)account(1)}
            override fun read(b:ByteArray,off:Int,len:Int):Int=super.read(b,off,len).also{account(it.toLong())}
            override fun skip(n:Long):Long=super.skip(n).also{account(it)}
        }
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        stream().use{BitmapFactory.decodeStream(it,null,bounds)}
        require(bounds.outWidth>0&&bounds.outHeight>0){"Imagem inválida."}
        var sample=1
        while(bounds.outWidth.toLong()*bounds.outHeight/(sample.toLong()*sample)>budget||max(bounds.outWidth,bounds.outHeight)/sample>2200)sample*=2
        val b=stream().use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})}?:error("Página incompatível.")
        Rendered(names.size.toLong(),bitmap=b,names=names)
    }
    private fun showText(){
        textView.textSize=textSize
        textView.setHorizontallyScrolling(!wrap)
        val display=if(numberLines&&session.kind=="text")currentText.split('\n').mapIndexed{i,line->(i+1).toString().padStart(4,' ')+" │ "+line}.joinToString("\n")else currentText
        val s=SpannableString(display)
        if(session.kind=="text"&&file.extension.lowercase() in setOf("json","js","ts","kt","java","py","xml","html","css","lua","c","cpp","rs","go")){
            val pattern=Regex("\\b(?:true|false|null|val|var|fun|class|return|if|else|for|while|import|def|const|let|function|public|private)\\b")
            pattern.findAll(display).take(1200).forEach{match->s.setSpan(android.text.style.ForegroundColorSpan(if(light)0xff89551b.toInt()else 0xffe8b875.toInt()),match.range.first,match.range.last+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}
        }
        if(searching.isNotEmpty()){
            var start=0;var count=0
            while(count<500){val at=display.indexOf(searching,start,ignoreCase=true);if(at<0)break
                s.setSpan(BackgroundColorSpan(0x80b59a76.toInt()),at,at+searching.length,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);start=at+searching.length;count++}
        }
        textView.text=s
    }
    private fun search(){
        val input=EditText(this).apply{setText(searching);hint="Texto nesta página"}
        AlertDialog.Builder(this).setTitle("Buscar nesta página").setView(input).setNegativeButton("Cancelar",null)
            .setPositiveButton("Buscar"){_,_->searching=input.text.toString();showText();if(searching.isNotEmpty()&&!currentText.contains(searching,true))toast("Não encontrado nesta página.")}.show()
    }
    private fun resetZoom(){pageImage.resetZoom()}
    private var swipePage=false
    private var startX=0f
    private var startY=0f
    private fun resetPageMotion(){
        pageDragging=false;pageSettling=false;pageDelta=0
        pageImage.animate().cancel();pageImage.translationX=0f;pageImage.translationY=0f
        neighborPage.animate().cancel();neighborPage.translationX=0f;neighborPage.translationY=0f
        neighborPage.visibility=View.GONE;neighborPage.setImageDrawable(null)
    }
    private fun translatePage(view:View,value:Float){
        if(verticalPages)view.translationY=value else view.translationX=value
    }
    private fun animatePage(view:View,value:Float)=if(verticalPages)view.animate().translationY(value)else view.animate().translationX(value)
    private fun dragPage(distance:Float){
        val extent=(if(verticalPages)stage.height else stage.width).toFloat().coerceAtLeast(1f)
        val direction=if(distance<0)1 else -1
        val logical=if(rightToLeft) -direction else direction
        val delta=(PandoraComicSpread.step(displayedPage,logical,spreadMode)-displayedPage).toInt()
        val available=displayedPage+delta in 0 until pages
        val offset=if(available)distance.coerceIn(-extent,extent)else distance*.18f
        pageDragging=true;pageDelta=delta
        translatePage(pageImage,offset)
        val next=if(available&&readingFit==PandoraReadingFit.CONTAIN)adjacent[displayedPage+delta]?.bitmap else null
        neighborPage.setImageBitmap(next);neighborPage.visibility=if(next==null)View.GONE else View.VISIBLE
        translatePage(neighborPage,offset+direction*extent)
    }
    private fun settlePage(commit:Boolean){
        val target=displayedPage+pageDelta
        val extent=(if(verticalPages)stage.height else stage.width).toFloat()
        val sign=if(pageDelta<0)-1 else 1
        val delta=if(rightToLeft) -sign else sign
        val ready=commit&&readingFit==PandoraReadingFit.CONTAIN&&adjacent.containsKey(target)
        pageDragging=false;pageSettling=true
        animatePage(neighborPage,if(ready)0f else delta*extent).setDuration(135).start()
        animatePage(pageImage,if(ready)-delta*extent else 0f).setDuration(135).withEndAction{
            if(dead)return@withEndAction
            resetPageMotion()
            if(commit&&target in 0 until pages){page=target;load()}
        }.start()
    }
    override fun dispatchTouchEvent(event:android.view.MotionEvent):Boolean{
        if(::pageImage.isInitialized&&pageImage.visibility==View.VISIBLE&&visualPages){
            if(pageSettling)return true
            when(event.actionMasked){
                android.view.MotionEvent.ACTION_DOWN->{
                    val rect=android.graphics.Rect()
                    swipePage=!pageLoading&&bitmap!=null&&pageImage.canTurnPage(verticalPages)&&pageImage.getGlobalVisibleRect(rect)&&rect.contains(event.rawX.toInt(),event.rawY.toInt())
                    startX=event.rawX;startY=event.rawY
                }
                android.view.MotionEvent.ACTION_MOVE->{
                    val dx=event.rawX-startX;val dy=event.rawY-startY
                    val main=if(verticalPages)dy else dx;val cross=if(verticalPages)dx else dy
                    if(!pageImage.oneFingerInProgress&&swipePage&&(pageDragging||(pageImage.canTurnPage(verticalPages)&&abs(main)>dp(12)&&abs(main)>abs(cross)*1.35f))){
                        if(!pageDragging){val cancel=android.view.MotionEvent.obtain(event);cancel.action=android.view.MotionEvent.ACTION_CANCEL;super.dispatchTouchEvent(cancel);cancel.recycle()}
                        dragPage(main);return true
                    }
                }
                android.view.MotionEvent.ACTION_POINTER_DOWN,android.view.MotionEvent.ACTION_CANCEL->{
                    swipePage=false
                    if(pageDragging){resetPageMotion();return true}
                }
                android.view.MotionEvent.ACTION_UP->{
                    swipePage=false
                    if(pageDragging){
                        val distance=if(verticalPages)event.rawY-startY else event.rawX-startX
                        val extent=if(verticalPages)stage.height else stage.width
                        val commit=abs(distance)>max(dp(48).toFloat(),extent*.16f)&&displayedPage+pageDelta in 0 until pages
                        settlePage(commit);return true
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }
    private fun bookmarks(){
        if(pageLoading||displayedPage<0){toast("Aguarde a página.");return}
        val prefs=getSharedPreferences("pandora.reading",MODE_PRIVATE)
        val key="marks_"+readingKey
        val saved=prefs.getStringSet(key,emptySet()).orEmpty().mapNotNull{it.toLongOrNull()}.filter{it in 0 until pages}.sorted()
        val at=displayedPage
        val options=listOf(if(at in saved)"Remover marcador atual" else "Marcar página ${at+1}")+saved.map{"Página ${it+1}"}
        AlertDialog.Builder(this).setTitle("Marcadores").setItems(options.toTypedArray()){_,which->
            if(which==0){
                val changed=if(at in saved)saved-at else saved+at
                prefs.edit().putStringSet(key,changed.map{it.toString()}.toSet()).apply()
            }else{page=saved[which-1];load()}
        }.show()
    }
    private fun readingFitMenu(){
        AlertDialog.Builder(this).setTitle("Ajuste da página")
            .setSingleChoiceItems(arrayOf("Página inteira","Ajustar à largura","Ajustar à altura"),readingFit){dialog,choice->
                if(pageSettling||pageLoading){toast("Aguarde a página.");dialog.dismiss();return@setSingleChoiceItems}
                resetPageMotion();readingFit=choice;pageImage.readingFit=choice
                getSharedPreferences("pandora.reading",MODE_PRIVATE).edit().putInt("fit_"+session.kind,choice).apply()
                dialog.dismiss()
            }.setNegativeButton("Voltar",null).show()
    }

    private fun toggleComicSpread(){
        if(pageLoading||displayedPage<0||pageSettling){toast("Aguarde a página.");return}
        dualComicPages=!dualComicPages
        getSharedPreferences("pandora.reading",MODE_PRIVATE).edit().putBoolean("dual_comic_pages",dualComicPages).apply()
        reloadComicLayout()
    }
    private fun reloadComicLayout(){
        resetPageMotion()
        adjacent.values.forEach{it.bitmap?.recycle()};adjacent.clear()
        page=PandoraComicSpread.anchor(displayedPage,spreadMode)
        // Do not reinsert the previous bitmap into the cache under a changed layout.
        pageImage.setImageDrawable(null);bitmap?.recycle();bitmap=null
        load()
    }

    private fun toggleComicMargins(){
        if(pageLoading||displayedPage<0||pageSettling){toast("Aguarde a página.");return}
        cropComicMargins=!cropComicMargins
        getSharedPreferences("pandora.reading",MODE_PRIVATE).edit().putBoolean("crop_comic_margins",cropComicMargins).apply()
        reloadComicLayout()
    }

    private fun pageDirection(){
        AlertDialog.Builder(this).setTitle("Direção das páginas")
            .setSingleChoiceItems(arrayOf("Ocidental • esquerda para direita","Vertical","Mangá • direita para esquerda"),if(verticalPages)1 else if(rightToLeft)2 else 0){dialog,which->
                if(pageLoading||pageSettling){toast("Aguarde a página.");dialog.dismiss();return@setSingleChoiceItems}
                val oldRtl=rightToLeft
                resetPageMotion();verticalPages=which==1;rightToLeft=which==2
                getSharedPreferences("pandora.reading",MODE_PRIVATE).edit().putBoolean("vertical_"+session.kind,verticalPages).putBoolean("rtl_"+session.kind,rightToLeft).apply()
                if(spreadMode&&oldRtl!=rightToLeft&&displayedPage>=0)reloadComicLayout()
                dialog.dismiss()
            }.setNegativeButton("Cancelar",null).show()
    }
    private fun transportButton(icon:Int, caption:String, action:()->Unit)=ImageButton(this).apply{
        setImageResource(icon)
        setColorFilter(ink)
        setBackgroundColor(Color.TRANSPARENT)
        contentDescription=caption
        tooltipText=caption
        setOnClickListener{action()}
    }

    private fun chooseOutput(){
        val p=player?:return
        val manager=getSystemService(android.media.AudioManager::class.java)
        val devices=runCatching{manager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).filter{
            it.type in setOf(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                android.media.AudioDeviceInfo.TYPE_USB_HEADSET,android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
                android.media.AudioDeviceInfo.TYPE_HDMI,android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
                android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER,android.media.AudioDeviceInfo.TYPE_HEARING_AID)
        }}.getOrDefault(emptyList())
        val labels=listOf("Padrão do Android")+devices.map{
            when(it.type){
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER->"Alto-falante"
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES->"Fone com fio"
                else->it.productName.toString().ifBlank{"Saída ${it.id}"}
            }
        }
        AlertDialog.Builder(this).setTitle("Saída de áudio preferida").setItems(labels.toTypedArray()){_,n->
            runCatching{p.setPreferredAudioDevice(devices.getOrNull(n-1))}
                .onSuccess{toast("Preferência enviada. O Android controla a saída disponível.")}
                .onFailure{toast("Saída indisponível.")}
        }.setNegativeButton("Cancelar",null).show()
    }

    private fun equalizer(){
        val p=player?:return
        val unavailable="Equalizador indisponível para esta saída de áudio."
        val effect=PandoraAudioEffects.open(p,playbackPrefs,true)?:return toast(unavailable)
        runCatching{
            val panel=row(true).apply{setPadding(dp(20),0,dp(20),dp(8))}
            val enabled=CheckBox(this).apply{text="Ativar equalizador";setTextColor(ink);isChecked=effect.enabled}
            panel.addView(enabled)
            val range=effect.bandLevelRange
            val bands=(0 until effect.numberOfBands.toInt()).map{n->
                val band=n.toShort()
                val hz=effect.getCenterFreq(band)
                val name=label("")
                val bar=SeekBar(this)
                fun update(level:Int){name.text="${hz/1000} Hz  ·  %+.1f dB".format(level/100f)}
                bar.max=range[1]-range[0]
                bar.progress=effect.getBandLevel(band)-range[0]
                bar.contentDescription="${hz/1000} Hz"
                update(bar.progress+range[0])
                bar.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
                    override fun onProgressChanged(b:SeekBar,v:Int,user:Boolean){update(v+range[0])}
                    override fun onStartTrackingTouch(b:SeekBar){}
                    override fun onStopTrackingTouch(b:SeekBar){}
                })
                panel.addView(name)
                panel.addView(bar,LinearLayout.LayoutParams(-1,dp(44)))
                hz to bar
            }
            panel.addView(Button(this).apply{
                text="Zerar ajustes (plano)"
                setOnClickListener{bands.forEach{(_,bar)->bar.progress=(0-range[0]).coerceIn(0,bar.max)}}
            })
            AlertDialog.Builder(this).setTitle("Equalizador").setView(ScrollView(this).apply{addView(panel)})
                .setNegativeButton("Cancelar",null).setPositiveButton("Aplicar"){_,_->
                    runCatching{
                        val edit=playbackPrefs.edit()
                        bands.forEachIndexed{n,(hz,bar)->
                            val level=bar.progress+range[0]
                            effect.setBandLevel(n.toShort(),level.toShort())
                            edit.putInt(PandoraAudioEffects.key(hz),level)
                        }
                        effect.enabled=enabled.isChecked
                        check(effect.enabled==enabled.isChecked)
                        edit.putBoolean("musicEqualizer",effect.enabled).apply()
                    }.onFailure{PandoraAudioEffects.release(p);PandoraAudioEffects.open(p,playbackPrefs);toast(unavailable)}
                }.show()
        }.onFailure{toast(unavailable)}
    }

    private fun sleepTimer(){
        val p=player?:return
        val remaining=PandoraMusicSession.remaining(p)
        val durations=intArrayOf(15,30,45,60,90,120,0)
        val title=if(remaining>0)"Temporizador · ${(remaining+59999)/60000} min restantes" else "Temporizador de sono"
        AlertDialog.Builder(this).setTitle(title)
            .setItems(durations.map{if(it==0)"Desativar" else "Pausar em $it min"}.toTypedArray()){_,i->
                if(player===p){
                    PandoraMusicSession.sleep(p,durations[i])
                    toast(if(durations[i]==0)"Temporizador desativado." else "Pausa em ${durations[i]} min.")
                }
            }.setNegativeButton("Voltar",null).show()
    }
    private fun audioModes(){
        val p=player?:return
        shuffle.contentDescription=if(p.shuffleModeEnabled)"Desativar aleatório" else "Ativar aleatório"
        shuffle.setColorFilter(if(p.shuffleModeEnabled)accent else ink)
        repeat.contentDescription=when(p.repeatMode){Player.REPEAT_MODE_ALL->"Repetir tudo";Player.REPEAT_MODE_ONE->"Repetir uma faixa";else->"Repetição desativada"}
        repeat.setColorFilter(if(p.repeatMode==Player.REPEAT_MODE_OFF)ink else accent)
        repeat.setImageResource(if(p.repeatMode==Player.REPEAT_MODE_ONE)R.drawable.mv_repeat_one else R.drawable.mv_repeat)
        nav()
    }
    private fun audioQueue(){
        val p=player?:return
        val items=(0 until p.mediaItemCount).map{p.getMediaItemAt(it)}
        if(items.isEmpty())return
        fun unchanged()=player===p&&p.mediaItemCount==items.size&&items.indices.all{p.getMediaItemAt(it)==items[it]}
        val labels=items.mapIndexed{i,item->
            val name=item.localConfiguration?.uri?.path?.let{File(it).nameWithoutExtension}?:item.mediaMetadata.title?.toString()?:"Faixa"
            (i+1).toString()+". "+name
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Fila de reprodução ("+items.size+")")
            .setSingleChoiceItems(labels,p.currentMediaItemIndex){dialog,i->
                dialog.dismiss()
                if(!unchanged()){toast("A fila mudou.");audioQueue();return@setSingleChoiceItems}
                val actions=linkedMapOf<String,()->Unit>()
                actions["Reproduzir agora"]={p.seekTo(i,0L);p.play()}
                val current=p.currentMediaItemIndex
                if(i!=current&&!p.shuffleModeEnabled){
                    val target=PandoraMusicQueue.nextPosition(i,current,items.size)
                    if(target!=null)actions["Reproduzir a seguir"]={p.moveMediaItem(i,target)}
                }
                if(i>0)actions["Mover para cima"]={p.moveMediaItem(i,i-1)}
                if(i<items.lastIndex)actions["Mover para baixo"]={p.moveMediaItem(i,i+1)}
                if(i!=current)actions["Remover da fila"]={
                    if(i!=p.currentMediaItemIndex)p.removeMediaItem(i)else toast("A faixa está em reprodução.")
                }
                AlertDialog.Builder(this).setTitle("Faixa "+(i+1))
                    .setItems(actions.keys.toTypedArray()){_,choice->
                        if(!unchanged()){toast("A fila mudou.");audioQueue();return@setItems}
                        if(actions.keys.elementAt(choice)=="Reproduzir a seguir"&&p.currentMediaItemIndex!=current){
                            toast("A faixa atual mudou. Escolha novamente.");audioQueue();return@setItems
                        }
                        actions.values.elementAt(choice).invoke();nav();audioQueue()
                    }.setNegativeButton("Voltar"){_,_->audioQueue()}.show()
            }
            .setNeutralButton("Manter atual"){_,_->
                AlertDialog.Builder(this).setTitle("Limpar demais faixas?")
                    .setMessage("A faixa em reprodução e os arquivos originais serão mantidos.")
                    .setNegativeButton("Cancelar"){_,_->audioQueue()}
                    .setPositiveButton("Limpar"){_,_->
                        if(!unchanged()){toast("A fila mudou.");audioQueue();return@setPositiveButton}
                        val current=p.currentMediaItemIndex
                        if(current in items.indices){
                            if(current+1<p.mediaItemCount)p.removeMediaItems(current+1,p.mediaItemCount)
                            if(current>0)p.removeMediaItems(0,current)
                        }
                        nav();audioQueue()
                    }.show()
            }.setNegativeButton("Voltar",null).show()
    }
    private fun lyricsTransferMenu(){
        if(lyricsTransferBusy||lyricsPickerActive){toast("Aguarde a operação de letras.");return}
        val source=file
        val actions=linkedMapOf<String,()->Unit>(
            "Importar LRC" to {
                lyricsImportSource=source;lyricsPickerActive=true
                try{importLyricsPicker.launch(arrayOf("*/*"))}
                catch(e:Exception){lyricsPickerActive=false;lyricsImportSource=null;toast("Seletor de arquivos indisponível.")}
            },
            "Exportar LRC" to {
                lyricsTransferBusy=true
                worker.execute{
                    val result=runCatching{PandoraLyrics.export(source,lyricsDirectory)}
                    ui.post{
                        lyricsTransferBusy=false
                        if(dead)return@post
                        result.onSuccess{bytes->
                            lyricsExportBytes=bytes;lyricsPickerActive=true
                            try{exportLyricsPicker.launch(source.nameWithoutExtension.take(120)+".lrc")}
                            catch(e:Exception){lyricsPickerActive=false;lyricsExportBytes=null;toast("Seletor de arquivos indisponível.")}
                        }.onFailure{toast(it.message?:"Letra indisponível.")}
                    }
                }
            }
        )
        if(PandoraLyrics.hasImported(lyricsDirectory,source))actions["Remover letra importada"]={
            AlertDialog.Builder(this).setTitle("Remover letra importada?")
                .setMessage("A música e os arquivos LRC externos serão mantidos.")
                .setNegativeButton("Cancelar",null).setPositiveButton("Remover"){_,_->
                    lyricsTransferBusy=true
                    worker.execute{
                        val result=runCatching{PandoraLyrics.removeImported(lyricsDirectory,source)}
                        ui.post{
                            lyricsTransferBusy=false
                            if(dead)return@post
                            result.onSuccess{toast("Letra removida.");if(file==source&&lyricsVisible)loadLyrics()}
                                .onFailure{toast(it.message?:"Falha ao remover a letra.")}
                        }
                    }
                }.show()
        }
        AlertDialog.Builder(this).setTitle("Letras").setItems(actions.keys.toTypedArray()){_,i->actions.values.elementAt(i).invoke()}
            .setNegativeButton("Voltar",null).show()
    }

    private fun toggleLyrics(){
        lyricsVisible=!lyricsVisible
        lyricsToggle.setImageResource(if(lyricsVisible)R.drawable.mv_image else R.drawable.mv_lyrics)
        lyricsToggle.setColorFilter(if(lyricsVisible)accent else ink)
        lyricsToggle.contentDescription=if(lyricsVisible)"Exibir capa" else "Exibir letras"
        lyricsToggle.tooltipText=lyricsToggle.contentDescription
        lyricsScroll.visibility=if(lyricsVisible)View.VISIBLE else View.GONE
        artwork.visibility=if(lyricsVisible)View.GONE else View.VISIBLE
        if(lyricsVisible)loadLyrics()else{++lyricsRequest;lyricsDocument=null;lyricsHighlight=null;lyricsText.text=""}
    }

    private fun loadLyrics(){
        if(!lyricsVisible||dead)return
        val request=++lyricsRequest
        val source=file
        lyricsDocument=null;lyricsHighlight=null;lyricsActive=-2
        lyricsText.text="Lendo letras…";lyricsScroll.scrollTo(0,0)
        worker.execute{
            val result=runCatching{PandoraLyrics.load(source,lyricsDirectory)}
            ui.post{
                if(dead||!lyricsVisible||request!=lyricsRequest||file!=source)return@post
                result.onSuccess{doc->
                    lyricsDocument=doc
                    if(doc==null)lyricsText.text="Nenhuma letra disponível. Coloque um arquivo LRC com o mesmo nome da música na mesma pasta ou adicione uma letra incorporada pelo editor MP3."
                    else{
                        lyricsText.setText(SpannableString(doc.text),TextView.BufferType.SPANNABLE)
                        updateLyrics(player?.currentPosition?:0L)
                    }
                }.onFailure{lyricsText.text="Não foi possível ler a letra. Use um LRC em UTF-8 ou UTF-16, de até 256 KiB."}
            }
        }
    }

    private fun updateLyrics(position:Long){
        if(!lyricsVisible)return
        val doc=lyricsDocument?:return
        if(doc.cues.isEmpty())return
        val active=doc.activeAt(position)
        if(active==lyricsActive)return
        val display=lyricsText.text as? android.text.Spannable?:return
        lyricsActive=active
        lyricsHighlight?.let{display.removeSpan(it)};lyricsHighlight=null
        if(active<0){lyricsScroll.scrollTo(0,0);return}
        val start=doc.starts[active]
        val end=start+doc.cues[active].text.length
        if(end>start){
            val span=android.text.style.ForegroundColorSpan(accent)
            display.setSpan(span,start,end,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);lyricsHighlight=span
        }
        lyricsText.post{
            if(!lyricsVisible||lyricsDocument!==doc||lyricsActive!=active)return@post
            val layout=lyricsText.layout?:return@post
            val line=layout.getLineForOffset(start.coerceAtMost(display.length))
            val y=layout.getLineTop(line)+lyricsText.paddingTop-lyricsScroll.height/3
            lyricsScroll.smoothScrollTo(0,y.coerceAtLeast(0))
        }
    }

    private fun audioMetadata(metadata:androidx.media3.common.MediaMetadata){
        audioName.text=metadata.title?.toString()?.takeIf{it.isNotBlank()}?:file.nameWithoutExtension
        audioArtist.text=listOfNotNull(metadata.artist?.toString(),metadata.albumTitle?.toString(),(metadata.recordingYear?:metadata.releaseYear)?.toString()).filter{it.isNotBlank()}.distinct().joinToString(" · ").ifBlank{file.extension.uppercase()}
        artwork.setImageResource(android.R.drawable.ic_media_play);artwork.setColorFilter(accent)
        val bytes=metadata.artworkData?:return
        if(bytes.size>8*1024*1024)return
        val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
        if(bounds.outWidth<=0||bounds.outHeight<=0)return
        var sample=1
        while(max(bounds.outWidth,bounds.outHeight)/sample>1024)sample*=2
        BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})?.let{
            artwork.clearColorFilter();artwork.setImageBitmap(it)
        }
    }
    private fun openAudio(){
        val source=file;title.text="Reproduzindo";audioName.text=source.nameWithoutExtension;audioPanel.visibility=View.VISIBLE;status("")
        try{
            val resumed=if(session.resumeMusic)PandoraPlaybackService.claimMusic(session.files)else null
            if(resumed==null)PandoraPlaybackService.stopExisting(this)
            val p=resumed?:ExoPlayer.Builder(applicationContext).setSeekBackIncrementMs(10000).setSeekForwardIncrementMs(10000).build()
            player=p
            PandoraMusicSession.attach(this,p,backgroundAllowed())
            p.setAudioAttributes(androidx.media3.common.AudioAttributes.Builder().setUsage(androidx.media3.common.C.USAGE_MEDIA).setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
            p.setHandleAudioBecomingNoisy(true)
            val listener=object:Player.Listener{
                override fun onAudioSessionIdChanged(audioSessionId:Int){
                    if(player===p)PandoraAudioEffects.open(p,playbackPrefs)
                }
                override fun onPlayerError(error:PlaybackException){if(player===p)status("Áudio indisponível: "+error.errorCodeName)}
                override fun onMediaItemTransition(mediaItem:MediaItem?,reason:Int){
                    if(player!==p)return
                    index=p.currentMediaItemIndex.coerceIn(0,(p.mediaItemCount-1).coerceAtLeast(0));status("");audioMetadata(p.mediaMetadata);nav();if(lyricsVisible)loadLyrics()
                }
                override fun onTimelineChanged(timeline:androidx.media3.common.Timeline,reason:Int){
                    if(player===p&&p.mediaItemCount>0){index=p.currentMediaItemIndex.coerceIn(0,p.mediaItemCount-1);nav()}
                }
                override fun onMediaMetadataChanged(mediaMetadata:androidx.media3.common.MediaMetadata){if(player===p)audioMetadata(mediaMetadata)}
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled:Boolean){audioModes()}
                override fun onRepeatModeChanged(repeatMode:Int){audioModes()}
                override fun onIsPlayingChanged(isPlaying:Boolean){if(player===p&&isPlaying&&backgroundMusic&&backgroundAllowed())PandoraPlaybackService.arm(this@PandoraDocumentActivity,p,"music")}
            }
            audioListener=listener;p.addListener(listener)
            if(resumed==null){
                p.setMediaItems(session.files.map{MediaItem.fromUri(Uri.fromFile(it))},index,0L)
                p.shuffleModeEnabled=session.shuffle?:playbackPrefs.getBoolean("musicShuffle",false)
                p.repeatMode=playbackPrefs.getInt("musicRepeat",Player.REPEAT_MODE_OFF).coerceIn(0,2)
                p.setPlaybackSpeed(playbackPrefs.getFloat("musicSpeed",1f).coerceIn(.5f,2f))
                p.prepare();p.playWhenReady=true
            }else{index=p.currentMediaItemIndex.coerceIn(session.files.indices);audioMetadata(p.mediaMetadata)}
            PandoraAudioEffects.open(p,playbackPrefs)
            audioModes()
            if(backgroundMusic&&backgroundAllowed())PandoraPlaybackService.arm(this,p,"music")
        }catch(e:Exception){status(e.message?:"Áudio indisponível.")}
    }
    private fun backgroundAllowed()=!temporarySource()
    private fun setBackgroundMusic(value:Boolean){
        backgroundMusic=value
        playbackPrefs.edit().putBoolean("musicBackground",value).apply()
        player?.let{p->if(value&&backgroundAllowed()){if(!PandoraPlaybackService.arm(this,p,"music"))toast("Segundo plano indisponível.")}else PandoraPlaybackService.disarm(this,p)}
    }
    private fun continueMusic(){
        val p=player?:return
        if(!backgroundAllowed()){toast("Abra o arquivo fora do compactado.");return}
        if(p.playbackState==Player.STATE_ENDED)p.seekTo(0)
        setBackgroundMusic(true);p.play()
        val deadline=android.os.SystemClock.elapsedRealtime()+3000
        ui.post(object:Runnable{override fun run(){
            if(dead||player!==p)return
            if(handoffMusic()){finish();return}
            if(android.os.SystemClock.elapsedRealtime()<deadline){ui.postDelayed(this,150);return}
            toast("Segundo plano indisponível. Tente novamente.")
        }})
    }
    private fun handoffMusic():Boolean{
        val p=player?:return false
        if(!backgroundMusic||!backgroundAllowed()||!PandoraPlaybackService.handoff(p))return false
        audioListener?.let{p.removeListener(it)};audioListener=null;player=null;return true
    }
    private fun time(ms:Long):String{val seconds=ms.coerceAtLeast(0)/1000;return "%d:%02d".format(seconds/60,seconds%60)}
    private val tick=object:Runnable{
        override fun run(){if(dead)return
            player?.let{p->
                val duration=p.duration.coerceAtLeast(0)
                val position=p.currentPosition
                val totalText=time(duration)
                if(audioDuration.text.toString()!=totalText)audioDuration.text=totalText
                updateLyrics(position)
                if(!changingSeek){
                    val elapsed=time(position)
                    if(audioTime.text.toString()!=elapsed)audioTime.text=elapsed
                    audioSeek.progress=if(duration>0)(position.coerceIn(0,duration)*1000/duration).toInt()else 0
                }
                audioSeek.isEnabled=duration>0&&p.isCurrentMediaItemSeekable
                val playing=p.isPlaying
                val caption=if(playing)"Pausar"else "Reproduzir"
                if(play.contentDescription!=caption){play.contentDescription=caption;play.tooltipText=caption;play.setImageResource(if(playing)R.drawable.mv_pause else R.drawable.mv_play)}
            }
            ui.postDelayed(this,250)
        }
    }
    private var editingPdf=false
    private fun choosePdfPages(cut:Boolean){
        if(editingPdf||pageLoading||displayedPage<0){toast("Aguarde o carregamento do PDF.");return}
        val body=row(true).apply{setPadding(dp(20),dp(8),dp(20),dp(8))}
        body.addView(label("Páginas de 1 a $pages. Exemplo: 1, 3-5"))
        val input=EditText(this).apply{setSingleLine(true);setText((displayedPage+1).toString());selectAll()}
        body.addView(input)
        body.addView(label(if(cut)"O PDF extraído será salvo em Documents/Pandora/PDF. Escolha onde aplicar o corte." else "O original será mantido. Saída: Documents/Pandora/PDF."))
        val builder=AlertDialog.Builder(this).setTitle(if(cut)"Cortar páginas do PDF"else "Extrair páginas do PDF").setView(body).setNegativeButton("Cancelar",null)
        if(cut){
            builder.setPositiveButton("Criar cópia",null)
            if(!temporarySource())builder.setNeutralButton("Editar original",null)
        }else builder.setPositiveButton("Extrair",null)
        val dialog=builder.create();dialog.show()
        fun submit(mode:PandoraPdfEditor.Mode){
            val value=input.text.toString()
            val selection=runCatching{PandoraPdfSelection.parse(value,pages.toInt())}.getOrElse{input.error=it.message;return}
            if(cut&&selection.size>=pages){input.error="Mantenha pelo menos uma página.";return}
            dialog.dismiss()
            if(mode==PandoraPdfEditor.Mode.CUT_ORIGINAL)AlertDialog.Builder(this).setTitle("Modificar original?").setMessage("As páginas selecionadas serão removidas deste PDF após salvar e verificar o PDF extraído. Não será criada uma cópia integral do original. Esta operação não é uma remoção segura de informações confidenciais.").setNegativeButton("Cancelar",null).setPositiveButton("Confirmar corte"){_,_->editPdf(value,mode)}.show()
            else editPdf(value,mode)
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{submit(if(cut)PandoraPdfEditor.Mode.CUT_COPY else PandoraPdfEditor.Mode.EXTRACT)}
        if(cut&&!temporarySource())dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener{submit(PandoraPdfEditor.Mode.CUT_ORIGINAL)}
    }
    private fun editPdf(selection:String,mode:PandoraPdfEditor.Mode){
        if(editingPdf||dead)return
        if(mode==PandoraPdfEditor.Mode.CUT_ORIGINAL&&temporarySource()){toast("Arquivo temporário: crie uma cópia.");return}
        val source=file
        editingPdf=true
        val dialog=AlertDialog.Builder(this).setTitle("Processando PDF").setMessage("Preparando e verificando os arquivos…").setCancelable(false).create();dialog.show()
        worker.execute{
            val result=try{Result.success(PandoraPdfEditor.edit(applicationContext,source,selection,mode))}catch(e:Exception){Result.failure(e)}catch(e:OutOfMemoryError){Result.failure(IllegalStateException("Memória insuficiente para editar o PDF."))}
            if(result.isSuccess)getSharedPreferences("pandora.document.changes",MODE_PRIVATE).edit().putBoolean("changed",true).apply()
            ui.post{
                editingPdf=false
                if(dead)return@post
                dialog.dismiss()
                result.onSuccess{out->
                    if(out.replaced){
                        ++generation;resetPageMotion();adjacent.values.forEach{it.bitmap?.recycle()};adjacent.clear()
                        pageImage.setImageDrawable(null);bitmap?.recycle();bitmap=null;displayedPage=-1;displayedThrough=-1;page=0;load()
                    }
                    AlertDialog.Builder(this).setTitle("PDF salvo").setMessage("Extraído: "+out.extracted.name+"\n"+(if(out.replaced)"Original atualizado."else out.remainder?.let{"Cópia editada: "+it.name}?:"Original mantido.")+"\n\nDocuments/Pandora/PDF").setPositiveButton("OK",null).show()
                }.onFailure{AlertDialog.Builder(this).setTitle("Não foi possível concluir").setMessage(it.message?:"Falha na operação de PDF.").setPositiveButton("OK",null).show()}
            }
        }
    }
    private var exportingPage=false
    private fun savePageImage(){
        val current=bitmap
        if(!visualPages||current==null||displayedPage<0||pageLoading||exportingPage){toast("Aguarde a página.");return}
        val number=displayedPage+1
        val name=file.nameWithoutExtension.replace(Regex("[^\\p{L}\\p{N}._-]"),"_").take(100)
        val copy=try{current.copy(Bitmap.Config.ARGB_8888,false)}catch(_:OutOfMemoryError){null}?:run{toast("Memória insuficiente.");return}
        exportingPage=true
        worker.execute{
            val result=runCatching{
                val root=android.os.Environment.getExternalStorageDirectory()
                val folder=File(root,"Documents/Pandora/Imagens da Biblioteca")
                require(PandoraPathPolicy.isChild(root.canonicalPath,folder.canonicalPath)&& (folder.isDirectory||folder.mkdirs())){"Pasta de destino indisponível."}
                val target=File(folder,name+"_p"+number+"_"+UUID.randomUUID().toString().take(8)+".png")
                val pending=File(folder,"."+target.name+".part")
                try{
                    pending.outputStream().buffered().use{require(copy.compress(Bitmap.CompressFormat.PNG,100,it)){"Não foi possível guardar a imagem."}}
                    java.nio.file.Files.move(pending.toPath(),target.toPath())
                }finally{pending.delete()}
                android.media.MediaScannerConnection.scanFile(applicationContext,arrayOf(target.absolutePath),arrayOf("image/png"),null)
                target.name
            }
            copy.recycle()
            ui.post{exportingPage=false;if(!dead)toast(result.fold({"Imagem guardada: "+it},{it.message?:"Falha ao guardar imagem."}))}
        }
    }
    private fun info(){
        val f=file
        AlertDialog.Builder(this).setTitle("Propriedades").setMessage(f.name+"\n\nTamanho: "+android.text.format.Formatter.formatFileSize(this,f.length())+"\n\nFormato: "+f.extension.uppercase()+"\n\n"+(if(temporarySource())"Arquivo temporário (somente leitura)" else f.absolutePath)).setPositiveButton("Voltar",null).show()
    }
    private fun external(share:Boolean){
        runCatching{
            val uri=FileProvider.getUriForFile(this,packageName+".files",file)
            val mime=android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())?:"*/*"
            val intent=if(share)Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,uri)else Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent,if(share)"Compartilhar"else "Abrir com"))
        }.onFailure{toast("Não foi possível abrir externamente.")}
    }
    private fun menu(){
        val actions=linkedMapOf<String,()->Unit>("Propriedades" to {info()},"Compartilhar" to {external(true)},"Abrir com" to {external(false)})
        if(session.kind in setOf("text","hex","docx","epub","fb2")){
            actions["Buscar nesta página"]={search()}
            actions["Aumentar texto"]={textSize=(textSize+2).coerceAtMost(30f);showText();saveReading()}
            actions["Diminuir texto"]={textSize=(textSize-2).coerceAtLeast(10f);showText();saveReading()}
            actions[if(wrap)"Desativar quebra de linha"else "Ativar quebra de linha"]={wrap=!wrap;showText()}
            if(session.kind=="text")actions[if(numberLines)"Ocultar números de linha"else "Numerar linhas da página"]={numberLines=!numberLines;showText()}
            actions["Copiar página"]={
                val cm=getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Pandora",currentText));toast("Página copiada.")
            }
        }
        if(visualPages||bookKind||session.kind=="text"){
            actions["Tela cheia"]={readingChrome(true)}
            actions["Orientação"]={orientationMenu()}
        }
        if(!temporarySource()&&(visualPages||bookKind||session.kind=="text"))actions["Marcadores"]={bookmarks()}
        if(visualPages){
            actions["Direção das páginas"]={pageDirection()}
            actions["Ajuste da página"]={readingFitMenu()}
            actions["Miniaturas das páginas"]={pagePicker()}
            if(session.kind=="cbz"){
                actions[if(spreadMode)"Página única"else "Páginas duplas"]={toggleComicSpread()}
                actions[if(cropComicMargins)"Mostrar margens originais"else "Recortar margens brancas"]={toggleComicMargins()}
            }
            actions[if(session.kind=="cbz"&&(cropComicMargins||spreadMode))"Guardar imagem exibida"else "Guardar imagem"]={savePageImage()}
            actions["Restaurar zoom"]={resetZoom()}
        }
        if(session.kind=="pdf"){
            actions["Extrair páginas"]={choosePdfPages(false)}
            actions["Cortar páginas"]={choosePdfPages(true)}
        }
        if(session.kind=="audio"){
            actions[if(lyricsVisible)"Exibir capa"else "Exibir letras"]={toggleLyrics()}
            actions["Importar e exportar letras"]={lyricsTransferMenu()}
            actions["Saída de áudio"]={chooseOutput()}
            actions["Equalizador"]={equalizer()}
            actions["Temporizador de sono"]={sleepTimer()}
            actions["Velocidade"]={
                val speeds=listOf(.5f,.75f,1f,1.25f,1.5f,2f)
                AlertDialog.Builder(this).setTitle("Velocidade").setItems(speeds.map{"$it×"}.toTypedArray()){_,i->player?.let{p->p.setPlaybackSpeed(speeds[i]);playbackPrefs.edit().putFloat("musicSpeed",speeds[i]).apply()}}.show()
            }
            actions["Fila de reprodução"]={audioQueue()}
            actions["Ir para faixa"]={jump()}
            if(backgroundAllowed())actions[if(backgroundMusic)"Desativar segundo plano" else "Ativar segundo plano"]={setBackgroundMusic(!backgroundMusic)}

        }
        val labels=actions.keys.toList()
        val adapter=object:ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){
            override fun getView(position:Int,convertView:View?,parent:android.view.ViewGroup):View{
                val view=super.getView(position,convertView,parent) as TextView
                val title=labels[position]
                val res=when{
                    title=="Propriedades"->R.drawable.mv_info
                    title=="Compartilhar"->R.drawable.mv_share
                    title=="Abrir com"->R.drawable.mv_open
                    title.startsWith("Buscar")->R.drawable.mv_search
                    title.startsWith("Copiar")->R.drawable.mv_copy
                    title=="Direção das páginas"->R.drawable.mv_page_direction
                    title=="Guardar imagem"->R.drawable.mv_image
                    title=="Extrair páginas"->R.drawable.mv_copy
                    title=="Cortar páginas"->R.drawable.mv_cut
                    title.contains("segundo plano")->R.drawable.mv_audio_background
                    title=="Restaurar zoom"->R.drawable.mv_restore
                    title=="Velocidade"->R.drawable.mv_forward
                    else->R.drawable.mv_list
                }
                view.textSize=13f*PandoraPalettes.textScale(this@PandoraDocumentActivity);view.setTextColor(ink);view.controlIcon(res)
                view.setPadding(dp(14),dp(5),dp(14),dp(5));view.minHeight=dp(40)
                return view
            }
        }
        AlertDialog.Builder(this).setTitle("Opções").setAdapter(adapter){_,i->actions.values.elementAt(i).invoke()}.setNegativeButton("Voltar",null).show()
    }
    private fun toast(value:String)=Toast.makeText(this,value,Toast.LENGTH_SHORT).show()
    override fun onStop(){
        saveReading()
        // A system document picker temporarily covers this Activity. Do not hand
        // off and finish the player while awaiting the selected URI.
        if(!lyricsPickerActive){
            if(::session.isInitialized&&session.kind=="audio"&&handoffMusic()){if(!isFinishing)finish()}else player?.pause()
        }
        super.onStop()
    }
    override fun onDestroy(){dead=true;++generation;pagePickerDialog?.dismiss();pagePickerJob?.cancel(true);pagePickerWorker.shutdownNow();ui.removeCallbacksAndMessages(null);worker.shutdownNow();player?.let{p->audioListener?.let{p.removeListener(it)};PandoraPlaybackService.disarm(this,p);PandoraMusicSession.release(p);PandoraAudioEffects.release(p);p.release()};audioListener=null;player=null;if(::pageImage.isInitialized){pageImage.animate().cancel();pageImage.setImageDrawable(null);pageImage.closeRegions()};if(::neighborPage.isInitialized){neighborPage.animate().cancel();neighborPage.setImageDrawable(null)};adjacent.values.forEach{it.bitmap?.recycle()};adjacent.clear();bitmap?.recycle();if(::session.isInitialized)session.onClose?.invoke();(bookPages as? PandoraBookReader.DiskBackedPages)?.close();super.onDestroy()}
}
