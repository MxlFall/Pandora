package com.mxlfall.pandora

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PandoraMusicRuntimeTest {
    private val instrumentation get()=InstrumentationRegistry.getInstrumentation()
    private val context get()=instrumentation.targetContext
    private fun main(block:()->Unit)=instrumentation.runOnMainSync(block)
    private fun waitFor(label:String,condition:()->Boolean){
        val deadline=SystemClock.elapsedRealtime()+20000
        while(SystemClock.elapsedRealtime()<deadline){if(condition())return;Thread.sleep(100)}
        fail("Tempo limite: $label")
    }
    // Silent PCM fixture, no external audio or media asset.
    private fun wav(file:File){
        val size=12000*2*15
        val header=ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(36+size).put("WAVEfmt ".toByteArray())
        header.putInt(16).putShort(1).putShort(1).putInt(12000).putInt(24000).putShort(2).putShort(16)
        header.put("data".toByteArray()).putInt(size)
        file.outputStream().use{it.write(header.array());it.write(ByteArray(size))}
    }
    @Test fun playbackHistoryAndSleepTimerUseRealPlayer(){
        val folder=File(context.cacheDir,"music-runtime-"+UUID.randomUUID()).apply{mkdirs()}
        val first=File(folder,"a.wav").also{wav(it)}
        val second=File(folder,"b.wav").also{wav(it)}
        val a=PandoraMusicSession.key(first);val b=PandoraMusicSession.key(second)
        assertNotEquals(a,b)
        lateinit var player:ExoPlayer
        var created:ExoPlayer?=null
        fun count(key:String)=JSONObject(PandoraMusicSession.history(context)).optJSONObject(key)?.optLong("count")?:0L
        fun playing():Boolean{var value=false;main{value=player.isPlaying};return value}
        try{
            main{
                player=ExoPlayer.Builder(context).build().also{created=it}
                PandoraMusicSession.attach(context,player,true)
                player.setMediaItems(listOf(first,second).map{MediaItem.fromUri(Uri.fromFile(it))})
                player.prepare()
            }
            Thread.sleep(1000)
            assertEquals(0L,count(a))
            main{player.play()}
            waitFor("primeira reprodução"){count(a)==1L}
            main{player.pause();player.seekTo(0)}
            Thread.sleep(1000)
            assertEquals(1L,count(a))
            // Re-attach on reopening without duplicate listener/count.
            main{PandoraMusicSession.attach(context,player,true);player.play()}
            Thread.sleep(1500)
            assertEquals(1L,count(a))
            main{player.seekToNextMediaItem();player.play()}
            waitFor("segunda reprodução"){count(b)==1L}
            assertTrue(playing())
            main{PandoraMusicSession.sleepFor(player,1200)}
            waitFor("temporizador"){!playing()}
            main{assertEquals(0L,PandoraMusicSession.remaining(player))}
            assertEquals(1L,count(b))
            main{player.play();PandoraMusicSession.sleepFor(player,1000);PandoraMusicSession.sleep(player,0)}
            Thread.sleep(1800)
            assertTrue("Temporizador cancelado não pode pausar",playing())
        }finally{
            created?.let{p->main{PandoraMusicSession.release(p);p.release()}}
            context.getSharedPreferences("pandora.music.history.v1",0).edit().remove(a).remove(b).commit()
            folder.deleteRecursively()
        }
    }
}
