package com.glassboard.keyboard

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** A short synthesized key click, independent of the system "touch sounds" setting. */
class ClickSound {
    private val track: AudioTrack?

    init {
        val rate = 44100
        val n = rate * 12 / 1000
        val rnd = Random(7)
        val pcm = ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val env = exp(-t * 420.0)
            val tone = sin(2 * Math.PI * 2200 * t)
            val noise = rnd.nextDouble() * 2 - 1
            ((0.5 * tone + 0.5 * noise) * env * 0.4 * Short.MAX_VALUE).toInt().toShort()
        }
        track = try {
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
    }

    fun play() {
        val t = track ?: return
        try {
            t.stop()
            t.setPlaybackHeadPosition(0)
            t.play()
        } catch (_: Exception) {
            // Sound is optional.
        }
    }

    fun release() {
        try {
            track?.release()
        } catch (_: Exception) {
        }
    }
}
