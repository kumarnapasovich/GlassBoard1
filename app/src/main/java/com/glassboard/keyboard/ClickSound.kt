package com.glassboard.keyboard

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Synthesized clicks. Each key family has its own sound so you can tell them apart by ear. */
class ClickSound(volumePercent: Int) {

    enum class Kind(val freq: Double, val ms: Int, val decay: Double, val noise: Double) {
        LETTER(2600.0, 9, 520.0, 0.25),     // short, bright
        MODIFIER(1700.0, 14, 360.0, 0.35),  // shift, 123, ABC, emoji, globe
        ACTION(2100.0, 22, 240.0, 0.20),    // return / search / send
        SPACE(900.0, 18, 300.0, 0.50),      // soft, low
        DELETE(1300.0, 11, 460.0, 0.45)     // backspace
    }

    private val volume = (volumePercent.coerceIn(0, 100) / 100f)
    private val tracks: Map<Kind, AudioTrack?> = Kind.values().associateWith { makeTrack(it) }

    private fun makeTrack(kind: Kind): AudioTrack? = try {
        val rate = 44100
        val n = rate * kind.ms / 1000
        val rnd = Random(kind.ordinal + 1)
        val pcm = ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val env = exp(-t * kind.decay)
            val tone = sin(2 * Math.PI * kind.freq * t)
            val noise = rnd.nextDouble() * 2 - 1
            val mix = (1 - kind.noise) * tone + kind.noise * noise
            (mix * env * 0.45 * Short.MAX_VALUE).toInt().toShort()
        }
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        AudioTrack(attrs, format, pcm.size * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE)
            .also { it.write(pcm, 0, pcm.size) }
    } catch (_: Exception) {
        null
    }

    fun play(kind: Kind) {
        val t = tracks[kind] ?: return
        try {
            t.stop()
            t.setVolume(volume)
            t.setPlaybackHeadPosition(0)
            t.play()
        } catch (_: Exception) {
            // Sound is optional.
        }
    }

    fun release() {
        tracks.values.forEach {
            try {
                it?.release()
            } catch (_: Exception) {
            }
        }
    }
}
