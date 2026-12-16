package com.mxlfall.pandora

import android.content.SharedPreferences
import android.media.audiofx.Equalizer
import androidx.media3.exoplayer.ExoPlayer

/** One effect for the active queue. Only called on the player (main) thread. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal object PandoraAudioEffects {
    private var owner: ExoPlayer? = null
    private var session = 0
    private var equalizer: Equalizer? = null

    fun key(frequency: Int) = "musicBand_$frequency"

    fun open(player: ExoPlayer, prefs: SharedPreferences, configure: Boolean = false): Equalizer? {
        val id = player.audioSessionId
        if (id <= 0) return null
        if (owner === player && session == id) return equalizer
        owner?.let { release(it) }
        if (!configure && !prefs.getBoolean("musicEqualizer", false)) return null
        return runCatching {
            val effect = Equalizer(0, id)
            owner = player
            session = id
            equalizer = effect
            check(effect.hasControl())
            val range = effect.bandLevelRange
            for (i in 0 until effect.numberOfBands.toInt()) {
                val band = i.toShort()
                val saved = prefs.getInt(key(effect.getCenterFreq(band)), 0)
                effect.setBandLevel(band, saved.coerceIn(range[0].toInt(), range[1].toInt()).toShort())
            }
            effect.enabled = prefs.getBoolean("musicEqualizer", false)
            effect
        }.onFailure { release(player) }.getOrNull()
    }

    fun release(player: ExoPlayer) {
        if (owner !== player) return
        runCatching { equalizer?.release() }
        owner = null
        equalizer = null
        session = 0
    }
}
