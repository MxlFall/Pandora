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
    private data class Slot(val token:String,val player:ExoPlayer,val kind:String,var owned:Boolean=false,var ready:Boolean=false)
    companion object{
        private const val CHANNEL="pandora.playback"
        private const val ID=8304
        private var slot:Slot?=null
        fun arm(context:Context,player:ExoPlayer,kind:String):Boolean{
            if(slot?.player===player)return true
            stopExisting(context)
            val next=Slot(UUID.randomUUID().toString(),player,kind)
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
            return true
        }
        fun disarm(context:Context,player:ExoPlayer){
            if(slot?.player!==player)return
            slot=null
            context.stopService(Intent(context,PandoraPlaybackService::class.java))
        }
        fun stopExisting(context:Context){
            val old=slot?:return
            slot=null
            if(old.owned)runCatching{old.player.release()}else runCatching{old.player.pause()}
            context.stopService(Intent(context,PandoraPlaybackService::class.java))
        }
    }
    private val handler=Handler(Looper.getMainLooper())
    private val positionTick=object:Runnable{override fun run(){val current=attached?:return;if(slot!==current)return;saveVideoPosition(current);handler.postDelayed(this,5000)}}
    private var attached:Slot?=null
    private var session:MediaSession?=null
    private val listener=object:Player.Listener{
        override fun onEvents(player:Player,events:Player.Events){if(attached?.player===player)refresh()}
    }
    override fun onBind(intent:Intent?):IBinder?=null
    override fun onCreate(){
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL,"Reprodução do Pandora",NotificationManager.IMPORTANCE_LOW).apply{setShowBadge(false)})
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
        val current=slot
        if(current==null){stopSelf(startId);return START_NOT_STICKY}
        if(attached!==current){
            detach()
            attached=current
            session=MediaSession(this,"Pandora").apply{
                setCallback(object:MediaSession.Callback(){
                    override fun onPlay(){control("play")}
                    override fun onPause(){control("pause")}
                    override fun onStop(){control("stop")}
                    override fun onSeekTo(pos:Long){if(slot===current&&current.player.isCurrentMediaItemSeekable)current.player.seekTo(pos.coerceAtLeast(0))}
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
            handler.removeCallbacks(positionTick);handler.postDelayed(positionTick,5000)
            refresh()
        }catch(e:Exception){
            current.ready=false
            if(slot===current){slot=null;if(current.owned)runCatching{current.player.release()}}
            stopSelf(startId);return START_NOT_STICKY
        }
        if(intent?.getStringExtra("token")==current.token)intent?.action?.let{control(it)}
        return START_NOT_STICKY
    }
    private fun openApp():PendingIntent=PendingIntent.getActivity(this,0,
        Intent(this,PandoraWebActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun action(name:String):PendingIntent=PendingIntent.getService(this,name.hashCode(),
        Intent(this,PandoraPlaybackService::class.java).setAction(name).putExtra("token",attached?.token),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    private fun control(name:String){
        val current=attached?:return
        if(slot!==current)return
        val p=current.player
        when(name){
            "play"->{if(p.playbackState==Player.STATE_ENDED)p.seekTo(0);p.play()}
            "pause"->p.pause()
            "toggle"->{if(p.playWhenReady)p.pause()else{if(p.playbackState==Player.STATE_ENDED)p.seekTo(0);p.play()}}
            "previous"->{if(p.hasPreviousMediaItem())p.seekToPreviousMediaItem()else if(p.isCurrentMediaItemSeekable)p.seekBack()}
            "next"->{if(p.hasNextMediaItem())p.seekToNextMediaItem()else if(p.isCurrentMediaItemSeekable)p.seekForward()}
            "stop"->{p.pause();saveVideoPosition(current);slot=null;detach();if(current.owned)p.release();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();return}
        }
        refresh()
    }
    private fun title(p:ExoPlayer):String=p.mediaMetadata.title?.toString()?.takeIf{it.isNotBlank()}
        ?:p.currentMediaItem?.localConfiguration?.uri?.lastPathSegment?:"Pandora"
    private fun notification():Notification{
        val current=attached?:error("Sem reprodução")
        val p=current.player
        val playing=p.playWhenReady
        return Notification.Builder(this,CHANNEL)
            .setSmallIcon(R.mipmap.ic_pandora).setContentTitle(title(p))
            .setContentText(if(current.kind=="video")"Vídeo · somente áudio em segundo plano" else p.mediaMetadata.artist?.toString()?:"Música")
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(playing)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_previous,"Anterior / voltar",action("previous")).build())
            .addAction(Notification.Action.Builder(if(playing)android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,if(playing)"Pausar" else "Reproduzir",action("toggle")).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_media_next,"Próximo / avançar",action("next")).build())
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Encerrar",action("stop")).build())
            .setDeleteIntent(action("stop"))
            .setStyle(Notification.MediaStyle().setMediaSession(session?.sessionToken).setShowActionsInCompactView(0,1,2)).build()
    }
    private fun refresh(){
        val current=attached?:return
        if(slot!==current||!current.ready)return
        val p=current.player
        val state=when{
            p.playbackState==Player.STATE_BUFFERING->PlaybackState.STATE_BUFFERING
            p.playbackState==Player.STATE_ENDED->PlaybackState.STATE_STOPPED
            p.isPlaying->PlaybackState.STATE_PLAYING
            else->PlaybackState.STATE_PAUSED
        }
        session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title(p))
            .putString(MediaMetadata.METADATA_KEY_ARTIST,p.mediaMetadata.artist?.toString().orEmpty())
            .putLong(MediaMetadata.METADATA_KEY_DURATION,p.duration.coerceAtLeast(0)).build())
        session?.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(state,p.currentPosition,if(p.isPlaying)p.playbackParameters.speed else 0f).build())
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
        val key="pos."+UUID.nameUUIDFromBytes((file.absolutePath+":"+file.lastModified()+":"+file.length()).toByteArray()).toString()
        val pos=p.currentPosition;val edit=prefs.edit()
        if(p.playbackState==Player.STATE_ENDED||pos<3000||p.duration-pos<2000)edit.remove(key)else edit.putLong(key,pos)
        edit.apply()
    }
    private fun detach(){
        handler.removeCallbacks(positionTick)
        attached?.player?.let{runCatching{it.removeListener(listener)}}
        attached=null;session?.release();session=null
    }
    override fun onDestroy(){
        val old=attached
        if(old!=null&&slot===old)saveVideoPosition(old)
        detach()
        if(old!=null&&slot===old){
            slot=null
            if(old.owned)runCatching{old.player.release()}
        }
        super.onDestroy()
    }
}
