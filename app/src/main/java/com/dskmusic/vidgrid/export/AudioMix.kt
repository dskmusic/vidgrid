package com.dskmusic.vidgrid.export

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import com.dskmusic.vidgrid.data.MusicTrack
import com.dskmusic.vidgrid.data.Project
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class Pcm(val data: ShortArray, val rate: Int, val ch: Int)

class EncodedAudio(val format: MediaFormat, val chunks: List<Pair<ByteArray, MediaCodec.BufferInfo>>)

class ExportCancelled : Exception()

/** Mezcla de audio del mosaico: decodifica cada celda (+ música), aplica velocidad/volumen y codifica AAC. */
object AudioMix {
    const val RATE = 44100

    /** Decodifica a PCM 16-bit el tramo [fromUs, toUs] de la primera pista de audio, o null si no hay. */
    fun decode(path: String, fromUs: Long, toUs: Long, cancelled: () -> Boolean): Pcm? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(path)
            val idx = (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: return null
            ex.selectTrack(idx)
            val fmt = ex.getTrackFormat(idx)
            ex.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0)
            codec.start()
            var rate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var buf = ShortArray(1 shl 18)
            var n = 0
            val info = MediaCodec.BufferInfo()
            var inDone = false
            var outDone = false
            while (!outDone) {
                if (cancelled()) throw ExportCancelled()
                if (!inDone) {
                    val ii = codec.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val ib = codec.getInputBuffer(ii)!!
                        val sz = ex.readSampleData(ib, 0)
                        val t = ex.sampleTime
                        if (sz < 0 || t > toUs) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            codec.queueInputBuffer(ii, 0, sz, t, 0); ex.advance()
                        }
                    }
                }
                val oi = codec.dequeueOutputBuffer(info, 5000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val of = codec.outputFormat
                    rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else if (oi >= 0) {
                    if (info.size > 0) {
                        val ob = codec.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sb = ob.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        var cnt = sb.remaining()
                        // descarta lo anterior a fromUs
                        val skipFrames = if (info.presentationTimeUs < fromUs) ((fromUs - info.presentationTimeUs) * rate / 1_000_000L).toInt() else 0
                        val skip = min(skipFrames * ch, cnt)
                        sb.position(sb.position() + skip); cnt -= skip
                        if (n + cnt > buf.size) buf = buf.copyOf(max(buf.size * 2, n + cnt))
                        sb.get(buf, n, cnt); n += cnt
                    }
                    codec.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
            return Pcm(buf.copyOf(n), rate, ch)
        } catch (e: ExportCancelled) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            codec?.release()
            ex.release()
        }
    }

    private fun mixInto(out: FloatArray, total: Int, pcm: Pcm, speed: Float, vol: Float, loop: Boolean, startFrame: Int = 0) {
        val srcFrames = pcm.data.size / pcm.ch
        if (srcFrames < 2) return
        val ratio = pcm.rate.toDouble() / RATE * speed
        for (n in startFrame until total) {
            var sp = (n - startFrame) * ratio
            if (loop) sp %= (srcFrames - 1) else if (sp >= srcFrames - 1) break
            val i0 = sp.toInt()
            val fr = (sp - i0).toFloat()
            val l0 = pcm.data[i0 * pcm.ch].toFloat()
            val l1 = pcm.data[(i0 + 1) * pcm.ch].toFloat()
            val r0 = if (pcm.ch > 1) pcm.data[i0 * pcm.ch + 1].toFloat() else l0
            val r1 = if (pcm.ch > 1) pcm.data[(i0 + 1) * pcm.ch + 1].toFloat() else l1
            out[2 * n] += (l0 + (l1 - l0) * fr) * vol / 32768f
            out[2 * n + 1] += (r0 + (r1 - r0) * fr) * vol / 32768f
        }
    }

    /** Mezcla una pista de música en su sección: en bucle si es más corta, con volumen y fundidos de entrada/salida. */
    private fun mixTrack(out: FloatArray, total: Int, pcm: Pcm, tr: MusicTrack) {
        val srcFrames = pcm.data.size / pcm.ch
        if (srcFrames < 2) return
        val from = (tr.from * RATE / 1000).toInt().coerceIn(0, total)
        val to = (tr.to * RATE / 1000).toInt().coerceIn(from, total)
        val ratio = pcm.rate.toDouble() / RATE
        for (n in from until to) {
            val sp = ((n - from) * ratio) % (srcFrames - 1)
            val i0 = sp.toInt()
            val fr = (sp - i0).toFloat()
            val g = tr.music.vol * tr.fade(n * 1000L / RATE)
            val l0 = pcm.data[i0 * pcm.ch].toFloat()
            val l1 = pcm.data[(i0 + 1) * pcm.ch].toFloat()
            val r0 = if (pcm.ch > 1) pcm.data[i0 * pcm.ch + 1].toFloat() else l0
            val r1 = if (pcm.ch > 1) pcm.data[(i0 + 1) * pcm.ch + 1].toFloat() else l1
            out[2 * n] += (l0 + (l1 - l0) * fr) * g / 32768f
            out[2 * n + 1] += (r0 + (r1 - r0) * fr) * g / 32768f
        }
    }

    /** PCM estéreo 44.1 kHz intercalado de todo el mosaico, o null si no hay ninguna fuente de audio. */
    fun mix(p: Project, scenes: List<Project>, dir: File, totalMs: Long, cancelled: () -> Boolean): ShortArray? {
        val total = (totalMs * RATE / 1000).toInt()
        val out = FloatArray(total * 2)
        var any = false
        // Audio de las celdas de cada escena, colocado en su momento (inicio de la escena + intro + inicio propio de la celda).
        var offMs = 0L
        for (sp in scenes) {
            sp.cells.forEachIndexed { i, c ->
                val src = if (c.kind == 0) c.path else c.audio
                if (!c.hasMedia || src == null || c.muted || c.volume <= 0f) return@forEachIndexed
                // Con efectos el audio ya viene renderizado (velocidad incluida) y dura lo que la celda.
                val pcm = (if (c.fx.on) CellFx.render(File(dir, src), c, cancelled) else decode(File(dir, src).path, c.effStartMs * 1000, c.endMs * 1000, cancelled))
                    ?: return@forEachIndexed
                mixInto(out, total, pcm, if (c.fx.on) 1f else c.speed, c.volume * p.cellsVol, false, ((offMs + sp.introMs + sp.cellStart(i)) * RATE / 1000).toInt())
                any = true
            }
            offMs += sp.durationMs
        }
        // Música: con una sola escena como siempre; con varias, la general abarca todo el vídeo y cada escena puede tener la suya.
        val tracks = if (scenes.size == 1) scenes[0].musicTracks() else buildList {
            if (p.music.on) add(MusicTrack(0, p.music, 0, totalMs))
            var o = 0L
            for (sp in scenes) { if (sp.sceneMusic.on) add(MusicTrack(2, sp.sceneMusic, o, o + sp.durationMs)); o += sp.durationMs }
        }
        for (tr in tracks) {
            val m = tr.music
            val pcm = decode(File(dir, m.path!!).path, m.startMs * 1000, m.clipEnd * 1000, cancelled) ?: continue
            mixTrack(out, total, pcm, tr)
            any = true
        }
        if (!any) return null
        var peak = 1f
        for (v in out) peak = max(peak, abs(v))
        val g = 32767f / peak
        return ShortArray(out.size) { (out[it] * g).toInt().toShort() }
    }

    fun encodeAac(pcm: ShortArray, cancelled: () -> Boolean): EncodedAudio {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        enc.start()
        val chunks = ArrayList<Pair<ByteArray, MediaCodec.BufferInfo>>()
        var outFmt: MediaFormat? = null
        var pos = 0
        var inDone = false
        var outDone = false
        val info = MediaCodec.BufferInfo()
        try {
            while (!outDone) {
                if (cancelled()) throw ExportCancelled()
                if (!inDone) {
                    val ii = enc.dequeueInputBuffer(5000)
                    if (ii >= 0) {
                        val ib = enc.getInputBuffer(ii)!!
                        ib.clear()
                        var n = min(ib.capacity() / 2, pcm.size - pos)
                        n -= n % 2
                        if (n <= 0) {
                            enc.queueInputBuffer(ii, 0, 0, (pos / 2) * 1_000_000L / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true
                        } else {
                            ib.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(pcm, pos, n)
                            enc.queueInputBuffer(ii, 0, n * 2, (pos / 2) * 1_000_000L / RATE, 0)
                            pos += n
                        }
                    }
                }
                val oi = enc.dequeueOutputBuffer(info, 5000)
                if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    outFmt = enc.outputFormat
                } else if (oi >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val ob = enc.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        ob.get(bytes)
                        chunks.add(bytes to MediaCodec.BufferInfo().also { it.set(0, info.size, info.presentationTimeUs, info.flags) })
                    }
                    enc.releaseOutputBuffer(oi, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outDone = true
                }
            }
        } finally {
            try { enc.stop() } catch (_: Exception) {}
            enc.release()
        }
        return EncodedAudio(outFmt ?: fmt, chunks)
    }
}




