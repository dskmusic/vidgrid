package com.dskmusic.vidgrid.camera

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.data.Project
import java.io.File

/** Reproductores guía (las demás celdas) durante la grabación: arrancan todos a la vez con [playAll]. */
class Guides(private val ctx: Context, private val p: Project, private val dir: File) {
    val players = arrayOfNulls<ExoPlayer>(MAX_CELLS)

    /** Crea/actualiza/libera el reproductor de la celda [i] según el ojo (vídeo) y el altavoz (audio). */
    fun apply(i: Int, eye: Boolean, sound: Boolean) {
        val c = p.cells.getOrNull(i)
        if (c == null || !c.hasMedia || !eye || (c.kind != 0 && c.audio == null)) { players[i]?.release(); players[i] = null; return }
        val pl = players[i] ?: ExoPlayer.Builder(ctx).build().also { n ->
            players[i] = n
            val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(c.effStartMs).setEndPositionMs(c.endMs.coerceAtLeast(c.effStartMs + 100)).build()
            n.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(File(dir, c.audio ?: c.path!!))).setClippingConfiguration(clip).build())
            n.setPlaybackParameters(PlaybackParameters(c.speed, c.speed))
            n.prepare()
            n.playWhenReady = false
        }
        pl.volume = if (sound && !c.muted) c.volume else 0f
    }

    val activeCount get() = players.count { it != null }
    fun playAll() = players.forEach { it?.play() }
    fun pauseAll() = players.forEach { it?.pause() }
    fun rewind() = players.forEach { it?.seekTo(0) }
    /** Todas las guías activas han terminado. */
    fun allEnded() = activeCount > 0 && players.all { it == null || it.playbackState == Player.STATE_ENDED }
    fun release() = players.forEachIndexed { i, pl -> pl?.release(); players[i] = null }
}

fun hasHeadphones(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        when (it.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_USB_HEADSET -> true
            else -> false
        }
    }
}

