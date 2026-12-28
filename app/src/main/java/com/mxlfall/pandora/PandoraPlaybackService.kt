package com.mxlfall.pandora

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import java.util.UUID

/** Main-thread-only ownership protocol. A visible viewer owns its player until
 * handoff. The service owns it only after the viewer detaches its listener/view.
 * Never persist a player, an Activity, or a protected archive's cached file. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PandoraPlaybackService:Service(){
    private data class Slot(val token:String,val player:ExoPlayer,val kind:String,var owned:Boolean=false,var ready:Boolean=false,var paths:List<String> = emptyList(),var index:Int=0)
    companion object{
        private const val CHANNEL="pandora.playback"
        private const val ID=8304
        private var slot:Slot?=null
        private var instance:PandoraPlaybackService?=null
        @Volatile private var snapshot="{}"
        @Volatile private var musicSnapshot="{}"
        fun videoSnapshot():String=snapshot
        fun musicSnapshot():String=musicSnapshot
        fun musicQueue():Pair<List<java.io.File>,Int>?{
            val current=slot?.takeIf{it.owned&&it.ready&&it.kind=="music"}?:return null
            val p=current.player
            val files=(0 until p.mediaItemCount).map{i->val uri=p.getMediaItemAt(i).localConfiguration?.uri?:return null;if(uri.scheme!="file")return null;java.io.File(uri.path?:return null)}
            return if(p.currentMediaItemIndex in files.indices)files to p.currentMediaItemIndex else null
        }
        fun claimMusic(files:List<java.io.File>):ExoPlayer?{
            val current=slot?:return null
            if(musicQueue()?.first!=files)return null
            current.owned=false;musicSnapshot="{}"
            return current.player
        }
        fun musicControl(action:String){val current=slot?:return;if(current.kind=="music"&&current.owned&&action in setOf("toggle","previous","next","stop"))instance?.control(action)}
        fun musicSeek(position:Long){
            val current=slot?.takeIf{it.owned&&it.kind=="music"}?:return
            val p=current.player
            if(p.duration>0&&p.isCurrentMediaItemSeekable){p.seekTo(position.coerceIn(0,p.duration));instance?.refresh()}
        }
        fun videoQueue():Pair<List<String>,Int>?=slot?.takeIf{it.owned&&it.kind=="video"&&it.index in it.paths.indices}?.let{it.paths to it.index}
        fun claimVideo(file:java.io.File):ExoPlayer?{
            val current=slot?:return null
            if(!current.owned||!current.ready||current.kind!="video")return null
            val uri=current.player.currentMediaItem?.localConfiguration?.uri?:return null
            if(uri.scheme!="file"||uri.path!=file.absolutePath)return null
            current.owned=false;snapshot="{}"
            current.player.trackSelectionParameters=current.player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,false).build()
            return current.player
        }
        fun videoControl(action:String){val current=slot?:return;if(current.kind=="video"&&current.owned&&action in setOf("toggle","previous","next","stop"))instance?.control(action)}
        fun arm(context:Context,player:ExoPlayer,kind:String,paths:List<String> = emptyList(),index:Int=0):Boolean{
            if(slot?.player===player){slot?.let{it.paths=paths;it.index=index};return true}
            stopExisting(context)
            val next=Slot(UUID.randomUUID().toString(),player,kind,paths=paths,index=index)
            slot=next
            return try{
                context.startForegroundService(Intent(context,PandoraPlaybackService::class.java).putExtra("token",next.token))
                true
            }catch(e:Exception){if(slot===next)slot=null;false}
        }
        fun handoff(player:ExoPlayer):Boolean{
            val current=slot?:return false
            if(current.player!==player||!current.ready)return false
            current.owned=true
            if(current.kind=="video")player.trackSelectionParameters=player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO,true).build()
            instance?.refresh()
            return true
        }
        fun disarm(context:Context,player:ExoPlayer){
            if(slot?.player!==player)return
            slot=null;snapshot="{}";musicSnapshot="{}";instance?.detach()
            context.stopService(Intent(context,PandoraPlaybackService::class.java))
        }
        fun stopExisting(context:Context){
            val old=slot?:return
            instance?.saveVideoPosition(old);slot=null;snapshot="{}";musicSnapshot="{}";instance?.detach()
            if(old.owned)runCatching{PandoraMusicSession.release(old.player);PandoraAudioEffects.release(old.player);old.player.release()}else runCatching{old.player.pause()}
            context.stopService(Intent(context,PandoraPlaybackService::class.java))
        }
    }
    private val handler=Handler(Looper.getMainLooper())
    private val positionTick=object:Runnable{override fun run(){val current=attached?:return;if(slot!==current)return;if(current.kind=="music")updateMusicSnapshot(current)else saveVideoPosition(current);handler.postDelayed(this,if(current.kind=="music")1000 else 5000)}}
    private var attached:Slot?=null
    private var session:MediaSession?=null
    private val listener=object:Player.Listener{
        override fun onEvents(player:Player,events:Player.Events){if(attached?.player===player)refresh()}
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){
        super.onCreate();instance=this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"Reprodução do Pandora",NotificationManager.IMPORTANCE_LOW).apply{setShowBadge(false)})
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        val current=slot
        if(current==null){stopSelf(startId);return START_NOT_STICKY}
        // Notification actions address one playback session only. Stale controls cannot affect a new player.
        if(intent?.action!=null){
            if(intent.getStringExtra("token")==current.token&&attached===current&&current.ready)control(intent.action.orEmpty())
            return START_NOT_STICKY
        }
        if(intent?.getStringExtra("token")!=current.token)return START_NOT_STICKY
        if(attached!==current){
            detach()
            attached=current
            session=MediaSession(this,"Pandora").apply{
                setCallback(object:MediaSession.Callback(){
                    override fun onPlay(){control("play")}
                    override fun onPause(){control("pause")}
                    override fun onStop(){control("stop")}
                    override fun onSeekTo(pos:Long){if(slot===current&&current.player.isCurrentMediaItemSeekable){val p=current.player;p.seekTo(pos.coerceIn(0,p.duration.coerceAtLeast(0)));refresh()}}
                    override fun onFastForward(){control("forward")}
                    override fun onRewind(){control("rewind")}
                    override fun onSkipToNext(){control("next")}
                    override fun onSkipToPrevious(){control("previous")}
                },handler)
                setSessionActivity(openApp())
                isActive=true
            }
            current.player.addListener(listener)
        }
        try{
            // Start while viewer is visible, not at the moment the screen locks.
            startForeground(ID,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            current.ready=true
            handler.removeCallbacks(positionTick);handler.postDelayed(positionTick,if(current.kind=="music")1000 else 5000)
            refresh()
        }catch(e:Exception){
            current.ready=false
            if(slot===current){slot=null;if(current.owned)runCatching{PandoraMusicSession.release(current.player);PandoraAudioEffects.release(current.player);current.player.release()}}
            stopSelf(startId);return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }
    private fun openApp():PendingIntent=PendingIntent.getActivity(this,0,
        Intent(this,PandoraWebActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun action(name:String):PendingIntent=PendingIntent.getService(this,name.hashCode(),
        Intent(this,PandoraPlaybackService::class.java).setAction(name)
            .setData(android.net.Uri.parse("pandora://playback/"+attached?.token+"/"+name)).putExtra("token",attached?.token),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun control(name:String){
        val current=attached?:return
        if(slot!==current)return
        val p=current.player
        fun resume(){if(p.playbackState==Player.STATE_IDLE)p.prepare();if(p.playbackState==Player.STATE_ENDED&&p.isCurrentMediaItemSeekable)p.seekTo(0);p.play()}
        when(name){
            "play"->resume()
            "pause"->p.pause()
            "toggle"->{if(p.playWhenReady&&p.playbackState!=Player.STATE_ENDED&&p.playbackState!=Player.STATE_IDLE)p.pause()else resume()}
            "previous"->{if(p.hasPreviousMediaItem())p.seekToPreviousMediaItem()else seekStep(current,-1)}
            "next"->{if(p.hasNextMediaItem())p.seekToNextMediaItem()else seekStep(current,1)}
            "rewind"->seekStep(current,-1)
            "forward"->seekStep(current,1)
            "stop"->{p.pause();saveVideoPosition(current);slot=null;snapshot="{}";musicSnapshot="{}";detach();if(current.owned){PandoraMusicSession.release(p);PandoraAudioEffects.release(p);p.release()};stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return}
        }
        refresh()
    }
    private fun step(current:Slot):Long=if(current.kind=="video")PandoraVideoGestures.step(getSharedPreferences("pandora.playback.v2",MODE_PRIVATE).getInt("seekStepSeconds",10))*1000L else 10000L
    private fun seekStep(current:Slot,direction:Int){val p=current.player;if(p.isCurrentMediaItemSeekable&&p.duration>0)p.seekTo((p.currentPosition+direction*step(current)).coerceIn(0L,p.duration))}
    private fun title(p:ExoPlayer):String=p.mediaMetadata.title?.toString()?.takeIf{it.isNotBlank()}
        ?:p.currentMediaItem?.localConfiguration?.uri?.lastPathSegment?:"Pandora"
    private var lastArtwork:ByteArray?=null
    private var artwork:android.graphics.Bitmap?=null
    private fun artworkFor(p:ExoPlayer):android.graphics.Bitmap?{
        val bytes=p.mediaMetadata.artworkData
        if(bytes===lastArtwork)return artwork
        lastArtwork=bytes;artwork=null
        if(bytes==null||bytes.isEmpty()||bytes.size>8*1024*1024)return null
        artwork=runCatching{
            val bounds=android.graphics.BitmapFactory.Options().apply{inJustDecodeBounds=true}
            android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            if(bounds.outWidth<=0||bounds.outHeight<=0)null else{
                var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>256)sample*=2
                android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size,android.graphics.BitmapFactory.Options().apply{inSampleSize=sample})
            }
        }.getOrNull();return artwork
    }
    private fun notification():Notification{
        val current=attached?:error("Sem reprodução")
        val p=current.player
        val playing=p.playWhenReady&&p.playbackState!=Player.STATE_ENDED&&p.playbackState!=Player.STATE_IDLE
        val previous=p.hasPreviousMediaItem();val next=p.hasNextMediaItem()
        val subtitle=if(current.kind=="video")"Vídeo · áudio em segundo plano" else listOfNotNull(p.mediaMetadata.artist?.toString()?.takeIf{it.isNotBlank()},p.mediaMetadata.albumTitle?.toString()?.takeIf{it.isNotBlank()}).joinToString(" · ").ifBlank{"Música"}
        return Notification.Builder(this,CHANNEL)
            .setColor(PandoraPalettes.get(this).accent)
            .setSmallIcon(R.drawable.pandora_notification).setContentTitle(title(p))
            .setContentText(subtitle).apply{if(current.kind=="music")artworkFor(p)?.let{setLargeIcon(it)}}.setShowWhen(false).setCategory(Notification.CATEGORY_TRANSPORT)
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(playing)
            .addAction(Notification.Action.Builder(if(previous)R.drawable.mv_previous else R.drawable.mv_rewind,if(previous)"Faixa anterior" else "Voltar "+step(current)/1000+" segundos",action("previous")).build())
            .addAction(Notification.Action.Builder(if(playing)R.drawable.mv_pause else R.drawable.mv_play,if(playing)"Pausar" else "Reproduzir",action("toggle")).build())
            .addAction(Notification.Action.Builder(if(next)R.drawable.mv_next else R.drawable.mv_forward,if(next)"Próxima faixa" else "Avançar "+step(current)/1000+" segundos",action("next")).build())
            .addAction(Notification.Action.Builder(R.drawable.pandora_notification_stop,"Encerrar reprodução",action("stop")).build())
            .setDeleteIntent(action("stop"))
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0,1,2)).build()
    }
    private fun updateMusicSnapshot(current:Slot){
        val p=current.player
        musicSnapshot=if(current.owned&&current.kind=="music")org.json.JSONObject()
            .put("active",true).put("kind","music").put("title",title(p))
            .put("artist",p.mediaMetadata.artist?.toString().orEmpty())
            .put("playing",p.playWhenReady&&p.playbackState!=Player.STATE_ENDED&&p.playbackState!=Player.STATE_IDLE)
            .put("position",p.currentPosition.coerceAtLeast(0)).put("duration",p.duration.coerceAtLeast(0))
            .put("seekable",p.isCurrentMediaItemSeekable&&p.duration>0)
            .put("previous",p.hasPreviousMediaItem()).put("next",p.hasNextMediaItem())
            .put("sleepRemaining",PandoraMusicSession.remaining(p)).toString()else "{}"
    }
    private fun refresh(){
        val current=attached?:return
        if(slot!==current||!current.ready)return
        val p=current.player
        snapshot=if(current.owned&&current.kind=="video")org.json.JSONObject().put("active",true).put("title",title(p)).put("playing",p.playWhenReady&&p.playbackState!=Player.STATE_ENDED&&p.playbackState!=Player.STATE_IDLE).toString()else "{}"
        updateMusicSnapshot(current)
        val state=when{
            p.playerError!=null->PlaybackState.STATE_ERROR
            p.playbackState==Player.STATE_BUFFERING&&p.playWhenReady->PlaybackState.STATE_BUFFERING
            p.playbackState==Player.STATE_ENDED->PlaybackState.STATE_STOPPED
            p.isPlaying->PlaybackState.STATE_PLAYING
            else->PlaybackState.STATE_PAUSED
        }
        session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title(p))
            .putString(MediaMetadata.METADATA_KEY_ARTIST,p.mediaMetadata.artist?.toString().orEmpty())
            .putString(MediaMetadata.METADATA_KEY_ALBUM,p.mediaMetadata.albumTitle?.toString().orEmpty())
            .apply{if(current.kind=="music")artworkFor(p)?.let{putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART,it)}}
            .putLong(MediaMetadata.METADATA_KEY_DURATION,if(p.isCurrentMediaItemSeekable)p.duration.coerceAtLeast(0)else -1L).build())
        session?.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                (if(p.isCurrentMediaItemSeekable)PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND else 0L) or
                (if(p.hasNextMediaItem()||p.isCurrentMediaItemSeekable)PlaybackState.ACTION_SKIP_TO_NEXT else 0L) or
                (if(p.hasPreviousMediaItem()||p.isCurrentMediaItemSeekable)PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L))
            .setState(state,p.currentPosition,if(p.isPlaying)p.playbackParameters.speed else 0f,android.os.SystemClock.elapsedRealtime()).build())
        runCatching{getSystemService(NotificationManager::class.java).notify(ID,notification())}
    }
    private fun saveVideoPosition(current:Slot){
        if(!current.owned||current.kind!="video")return
        val p=current.player
        val prefs=getSharedPreferences("pandora.playback.v2",MODE_PRIVATE)
        if(!prefs.getBoolean("remember",true)||p.duration<=0)return
        val uri=p.currentMediaItem?.localConfiguration?.uri?:return
        if(uri.scheme!="file")return
        val file=java.io.File(uri.path?:return)
        val pos=p.currentPosition
        current.paths.getOrNull(current.index)?.let{PandoraVideoHistory.record(this,it,pos,p.duration,p.playbackState==Player.STATE_ENDED)}
        PandoraVideoPosition.save(prefs,file,pos,p.duration,p.playbackState==Player.STATE_ENDED)
    }
    private fun detach(){
        handler.removeCallbacks(positionTick)
        attached?.player?.let{runCatching{it.removeListener(listener)}}
        attached=null;session?.release();session=null;lastArtwork=null;artwork=null
    }
    override fun onDestroy(){
        val old=attached
        if(old!=null&&slot===old)saveVideoPosition(old)
        detach()
        if(old!=null&&slot===old){
            slot=null
            if(old.owned)runCatching{PandoraMusicSession.release(old.player);PandoraAudioEffects.release(old.player);old.player.release()}
        }
        if(instance===this){instance=null;snapshot="{}";musicSnapshot="{}"}
        super.onDestroy()
    }
}
