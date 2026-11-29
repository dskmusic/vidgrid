package com.dskmusic.vidgrid.camera

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Metrónomo: un compás ya sintetizado que se repite en bucle sin cortes (AudioTrack estático), así el tempo es exacto.
 * El primer pulso es más agudo y fuerte; en 6/8 el cuarto pulso es medio.
 */
class Metronome {
    private var track: AudioTrack? = null

    fun start(bpm: Int, pulses: Int) {
        stop()
        val data = bar(bpm, pulses)
        try {
            val t = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(data.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(data, 0, data.size)
            t.setLoopPoints(0, data.size, -1)
            t.play()
            track = t
        } catch (_: Exception) {
            track = null
        }
    }

    fun stop() {
        track?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        track = null
    }

    companion object {
        const val RATE = 44100
        /** Compases disponibles: texto y número de pulsos. */
        val SIGS = listOf("2/4" to 2, "3/4" to 3, "4/4" to 4, "5/4" to 5, "6/8" to 6)

        /** Un compás de [pulses] pulsos a [bpm] (mono, 44.1 kHz). */
        fun bar(bpm: Int, pulses: Int): ShortArray {
            val fpp = RATE * 60 / bpm.coerceIn(30, 300)
            val out = ShortArray(fpp * pulses)
            val len = min(fpp, RATE / 40)          // clic de 25 ms
            for (p in 0 until pulses) {
                val (f, a) = when {
                    p == 0 -> 1600.0 to 0.9
                    pulses == 6 && p == 3 -> 1200.0 to 0.65
                    else -> 1000.0 to 0.5
                }
                for (i in 0 until len) out[p * fpp + i] = (sin(2 * PI * f * i / RATE) * exp(-i / (RATE * 0.006)) * a * 32767).toInt().toShort()
            }
            return out
        }
    }
}
