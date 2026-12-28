package com.mxlfall.pandora

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.IdentityHashMap

/** One listening session per actual player; survives viewer/service handoff.
 * Only genuine playing time counts, not seeks, tab visits or paused time. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object PandoraMusicSession {
    private const val STORE = "pandora.music.history.v1"
    private const val MAX_HISTORY = 5000
    private val handler = Handler(Looper.getMainLooper())
    private val sessions = IdentityHashMap<ExoPlayer, Session>()
    fun key(file: File): String {
        val path = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
        return MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 255).toString(16).padStart(2,'0') }
    }
    private fun decode(value: Any?): Pair<Long, Long> {
        val parts = (value as? String).orEmpty().split(':', limit=2)
        return (parts.getOrNull(0)?.toLongOrNull()?.coerceAtLeast(0) ?: 0L) to
            (parts.getOrNull(1)?.toLongOrNull()?.coerceAtLeast(0) ?: 0L)
    }
    fun history(context: Context): String {
        val result = JSONObject()
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE).all.forEach { (key, value) ->
            val (count,time)=decode(value)
            if(count>0 && time>0)result.put(key,JSONObject().put("count",count).put("time",time))
        }
        return result.toString()
    }
    @Synchronized fun clear(context: Context) {
        context.getSharedPreferences(STORE,Context.MODE_PRIVATE).edit().clear().apply()
    }
    @Synchronized private fun record(context: Context,key: String) {
        val prefs=context.getSharedPreferences(STORE,Context.MODE_PRIVATE)
        val all=prefs.all
        val edit=prefs.edit()
        val count=decode(all[key]).first.coerceAtMost(Long.MAX_VALUE-1)+1
        if(!all.containsKey(key)&&all.size>=MAX_HISTORY){
            all.entries.sortedBy{decode(it.value).second}.take(all.size-MAX_HISTORY+1).forEach{edit.remove(it.key)}
        }
        edit.putString(key,"$count:${System.currentTimeMillis()}").apply()
    }
    fun attach(context: Context,player: ExoPlayer,recordHistory: Boolean) {
        if(sessions.containsKey(player))return
        val session=Session(context.applicationContext,player,recordHistory)
        sessions[player]=session
        player.addListener(session)
        handler.post(session)
    }
    fun release(player: ExoPlayer) {
        val s=sessions.remove(player)?:return
        handler.removeCallbacks(s)
        player.removeListener(s)
    }
    fun remaining(player: ExoPlayer): Long = sessions[player]?.let {
        (it.deadline-SystemClock.elapsedRealtime()).coerceAtLeast(0)
    } ?: 0
    fun sleep(player: ExoPlayer,minutes: Int) {
        sleepFor(player,if(minutes in 1..180)minutes*60_000L else 0)
    }
    internal fun sleepFor(player: ExoPlayer,durationMs: Long) {
        val session=sessions[player]?:return
        session.deadline=if(durationMs>0)SystemClock.elapsedRealtime()+durationMs else 0
    }
    private class Session(val context: Context,val player: ExoPlayer,val recordHistory:Boolean): Player.Listener,Runnable {
        var deadline=0L
        private var started=SystemClock.elapsedRealtime()
        private var wasPlaying=player.isPlaying
        private var listened=0L
        private var counted=false
        private fun advance(now:Long){
            if(wasPlaying)listened+=(now-started).coerceIn(0,2000)
            started=now
            wasPlaying=player.isPlaying
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            listened=0;counted=false;started=SystemClock.elapsedRealtime();wasPlaying=player.isPlaying
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) { advance(SystemClock.elapsedRealtime()) }
        override fun run(){
            val now=SystemClock.elapsedRealtime()
            advance(now)
            if(recordHistory&&!counted&&listened>=3000){
                val uri=player.currentMediaItem?.localConfiguration?.uri
                if(uri?.scheme=="file")uri.path?.let{record(context,key(File(it)))}
                counted=true
            }
            if(deadline>0&&now>=deadline){deadline=0;player.pause()}
            handler.postDelayed(this,500)
        }
    }
}
