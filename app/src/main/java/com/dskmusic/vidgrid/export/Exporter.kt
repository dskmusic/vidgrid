package com.dskmusic.vidgrid.export

import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.view.Surface
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.render.MosaicGl
import java.io.File
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

class ExportOptions(val shortSide: Int = 720, val bitrateMbps: Int = 8, val fps: Int = 30)

/** EGL con la superficie de entrada del codificador (EGL_RECORDABLE_ANDROID). */
private class EglCore(surface: Surface) {
    val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    val context: EGLContext
    val eglSurface: EGLSurface

    init {
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL init" }
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, 0x3142, 1, EGL14.EGL_NONE,
        )
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, attribs, 0, cfgs, 0, 1, n, 0) && n[0] > 0) { "EGL config" }
        context = EGL14.eglCreateContext(display, cfgs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        eglSurface = EGL14.eglCreateWindowSurface(display, cfgs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) { "EGL current" }
    }

    fun present(ns: Long) {
        EGLExt.eglPresentationTimeANDROID(display, eglSurface, ns)
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, eglSurface)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglTerminate(display)
    }
}

/** Decodifica un vídeo a la textura de una celda y avanza a un instante dado (hilo GL de la exportación). */
/** Origen de los fotogramas de una celda al exportar: un vídeo decodificado o una imagen/GIF. */
private interface CellSource {
    val effStartUs: Long
    val width: Int
    val height: Int
    val shown: Boolean
    fun advanceTo(srcUs: Long)
    fun release()
}

/** Imagen fija o GIF: se dibuja en la SurfaceTexture de la celda como si fuera un fotograma de vídeo. */
private class StillSource(file: File, kind: Int, texId: Int, private val stMatrix: FloatArray, frameHandler: Handler, override val effStartUs: Long) : CellSource {
    private val feeder = com.dskmusic.vidgrid.render.StillFeeder(file, kind)
    private val st = SurfaceTexture(texId)
    private val surface: Surface
    private val latch = Semaphore(0)
    private var last = -1L
    override val width = feeder.bufW
    override val height = feeder.bufH
    override var shown = false

    init {
        st.setDefaultBufferSize(feeder.bufW, feeder.bufH)
        st.setOnFrameAvailableListener({ latch.release() }, frameHandler)
        surface = Surface(st)
    }

    override fun advanceTo(srcUs: Long) {
        val ms = srcUs / 1000
        val key = if (feeder.kind == 2) ms / 33 else 0L
        if (key == last) return
        last = key
        feeder.draw(surface, ms)
        if (latch.tryAcquire(2, TimeUnit.SECONDS)) {
            st.updateTexImage(); st.getTransformMatrix(stMatrix); shown = true
        }
    }

    override fun release() { surface.release(); st.release() }
}

private class CellDecoder(path: String, texId: Int, private val stMatrix: FloatArray, frameHandler: Handler, override val effStartUs: Long, val endUs: Long) : CellSource {
    private val ex = MediaExtractor()
    private val codec: MediaCodec
    private val st = SurfaceTexture(texId)
    private val surface: Surface
    private val latch = Semaphore(0)
    private val info = MediaCodec.BufferInfo()
    private var pendingIdx = -1
    private var pendingPts = 0L
    private var eosIn = false
    private var eosOut = false
    override var width = 0
    override var height = 0
    override var shown = false

    init {
        st.setOnFrameAvailableListener({ latch.release() }, frameHandler)
        surface = Surface(st)
        ex.setDataSource(path)
        val idx = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
        ex.selectTrack(idx)
        val fmt = ex.getTrackFormat(idx)
        val rot = if (fmt.containsKey(MediaFormat.KEY_ROTATION)) fmt.getInteger(MediaFormat.KEY_ROTATION) else 0
        val w = fmt.getInteger(MediaFormat.KEY_WIDTH)
        val h = fmt.getInteger(MediaFormat.KEY_HEIGHT)
        width = if (rot == 90 || rot == 270) h else w
        height = if (rot == 90 || rot == 270) w else h
        codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, surface, null, 0)
        codec.start()
        ex.seekTo(effStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
    }

    private fun fetch(): Boolean {
        var spins = 0
        while (true) {
            while (!eosIn) {
                val ii = codec.dequeueInputBuffer(0)
                if (ii < 0) break
                val ib = codec.getInputBuffer(ii)!!
                val sz = ex.readSampleData(ib, 0)
                val t = ex.sampleTime
                if (sz < 0 || t > endUs + 200_000) {
                    codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); eosIn = true
                } else {
                    codec.queueInputBuffer(ii, 0, sz, t, 0); ex.advance()
                }
            }
            val oi = codec.dequeueOutputBuffer(info, 10_000)
            if (oi >= 0) {
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                    codec.releaseOutputBuffer(oi, false); eosOut = true; return false
                }
                pendingIdx = oi; pendingPts = info.presentationTimeUs
                return true
            }
            check(++spins < 3000) { "Decoder stalled" }
        }
    }

    /** Deja en la textura el último fotograma con pts <= srcUs. */
    override fun advanceTo(srcUs: Long) {
        while (true) {
            if (pendingIdx < 0) {
                if (eosOut || !fetch()) return
            }
            if (pendingPts > srcUs && shown) return
            // (si aún no se ha mostrado nada, se enseña el primer fotograma aunque sea posterior)
            codec.releaseOutputBuffer(pendingIdx, true)
            pendingIdx = -1
            if (latch.tryAcquire(2, TimeUnit.SECONDS)) {
                st.updateTexImage()
                st.getTransformMatrix(stMatrix)
                shown = true
            }
        }
    }

    override fun release() {
        try { codec.stop() } catch (_: Exception) {}
        codec.release(); ex.release(); surface.release(); st.release()
    }
}

object Exporter {
    fun outputSize(p: Project, shortSide: Int): Pair<Int, Int> {
        val r = p.ratio
        val even = { v: Float -> max(2, (v / 2f).roundToInt() * 2) }
        return if (r >= 1f) even(shortSide * r) to even(shortSide.toFloat()) else even(shortSide.toFloat()) to even(shortSide / r)
    }

    /** Exporta y devuelve el Uri/archivo final en Movies/VidGrid. Bloqueante: llamar desde un hilo de fondo. */
    fun export(ctx: Context, p: Project, dir: File, opt: ExportOptions, onProgress: (Float) -> Unit, cancelled: () -> Boolean): Uri {
        val scenes = p.sceneProjects()
        val totalMs = scenes.sumOf { it.durationMs }
        val short = if (p.maxCells > 4) minOf(opt.shortSide, 720) else opt.shortSide
        val (w0, h0) = outputSize(p, short)
        // Algunos codificadores hardware rechazan tamaños no alineados: si el tamaño no está soportado se redondea a múltiplos de 16.
        val caps = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).let { e ->
                e.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities.also { e.release() }
            }
        } catch (_: Exception) { null }
        val (w, h) = if (caps == null || caps.isSizeSupported(w0, h0)) w0 to h0 else ((w0 + 15) / 16 * 16) to ((h0 + 15) / 16 * 16)
        val tmp = File(ctx.cacheDir, "export_${System.currentTimeMillis()}.mp4")
        var muxer: MediaMuxer? = null
        var venc: MediaCodec? = null
        var egl: EglCore? = null
        var decs = arrayOfNulls<CellSource>(MAX_CELLS)
        val thread = HandlerThread("vg-frames").apply { start() }
        try {
            // 1) audio
            val pcm = AudioMix.mix(p, scenes, dir, totalMs, cancelled)
            onProgress(0.05f)
            val audio = pcm?.let { AudioMix.encodeAac(it, cancelled) }
            onProgress(0.10f)

            // 2) codificador de vídeo + EGL
            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, opt.bitrateMbps * 1_000_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, opt.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            venc = enc
            enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inSurface = enc.createInputSurface()
            enc.start()
            egl = EglCore(inSurface)
            val gl = MosaicGl(ctx)
            gl.init()

            val handler = Handler(thread.looper)

            // 4) bucle de fotogramas
            val mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            var vTrack = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            fun drain(end: Boolean) {
                var spins = 0
                while (true) {
                    val idx = enc.dequeueOutputBuffer(info, if (end) 10_000 else 0)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!end || ++spins > 500) return
                        continue
                    }
                    if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        vTrack = mux.addTrack(enc.outputFormat)
                        val aTrack = audio?.let { mux.addTrack(it.format) } ?: -1
                        mux.start()
                        started = true
                        audio?.chunks?.forEach { (b, bi) -> mux.writeSampleData(aTrack, java.nio.ByteBuffer.wrap(b), bi) }
                        continue
                    }
                    if (idx < 0) continue
                    val buf = enc.getOutputBuffer(idx)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && started) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        mux.writeSampleData(vTrack, buf, info)
                    }
                    enc.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }

            // 5) escena a escena: se abren los decodificadores de la escena, se dibujan sus fotogramas y se liberan antes de la siguiente.
            val totalFrames = scenes.sumOf { (it.durationMs * opt.fps / 1000).toInt().coerceAtLeast(1) }
            var doneFrames = 0
            var baseMs = 0L
            for ((si, sp) in scenes.withIndex()) {
                decs = arrayOfNulls(MAX_CELLS)
                java.util.Arrays.fill(gl.has, false); java.util.Arrays.fill(gl.vw, 0); java.util.Arrays.fill(gl.vh, 0)
                sp.cells.forEachIndexed { i, c ->
                    if (!c.hasMedia || i >= MAX_CELLS) return@forEachIndexed
                    val d: CellSource = try {
                        if (c.kind != 0) StillSource(File(dir, c.path!!), c.kind, gl.oesTex[i], gl.st[i], handler, c.effStartMs * 1000)
                        else CellDecoder(File(dir, c.path!!).path, gl.oesTex[i], gl.st[i], handler, c.effStartMs * 1000, c.endMs * 1000)
                    } catch (e: Exception) {
                        throw IllegalStateException("DECODER:${if (scenes.size > 1) "${si + 1}." else ""}${i + 1}:${e.message}", e)
                    }
                    decs[i] = d
                    gl.vw[i] = d.width; gl.vh[i] = d.height
                }
                try {
                    val frames = (sp.durationMs * opt.fps / 1000).toInt().coerceAtLeast(1)
                    val prev = scenes.getOrNull(si - 1)
                    for (f in 0 until frames) {
                        if (cancelled()) throw ExportCancelled()
                        val localUs = f * 1_000_000L / opt.fps
                        for (i in 0 until MAX_CELLS) {
                            val d = decs[i] ?: continue
                            val c = sp.cells[i]
                            val ct = localUs - (sp.introMs + sp.cellStart(i)) * 1000
                            d.advanceTo(d.effStartUs + (max(0L, ct) * c.speed).toLong())
                            gl.has[i] = d.shown
                        }
                        gl.draw(w, h, sp, dir, localUs / 1000, true)
                        val dip = com.dskmusic.vidgrid.data.dipAlpha(localUs / 1000, sp.durationMs, sp.transition, sp.transMs, prev?.transition ?: 0, prev?.transMs ?: 0, si < scenes.lastIndex)
                        if (dip > 0.001f) gl.dip(w, h, dip)
                        egl.present((baseMs * 1000 + localUs) * 1000)
                        drain(false)
                        doneFrames++
                        onProgress(0.10f + 0.88f * doneFrames / totalFrames)
                    }
                } finally {
                    decs.forEach { it?.release() }
                    decs = arrayOfNulls(MAX_CELLS)
                }
                baseMs += sp.durationMs
            }
            enc.signalEndOfInputStream()
            drain(true)
            check(started) { "Muxer sin datos" }
            mux.stop()
            mux.release(); muxer = null
            onProgress(0.99f)
            val safe = p.name.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().replace(" ", "_").take(40).ifBlank { "video" }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
            return saveToGallery(ctx, tmp, "VidGrid_${safe}_$stamp.mp4")
        } finally {
            decs.forEach { it?.release() }
            try { venc?.stop() } catch (_: Exception) {}
            venc?.release()
            egl?.release()
            try { muxer?.release() } catch (_: Exception) {}
            thread.quitSafely()
            tmp.delete()
        }
    }

    private fun saveToGallery(ctx: Context, src: File, name: String): Uri {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VidGrid")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: error("MediaStore")
            ctx.contentResolver.openOutputStream(uri)!!.use { o -> src.inputStream().use { it.copyTo(o) } }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            return uri
        }
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "VidGrid").apply { mkdirs() }
        val out = File(d, name)
        src.copyTo(out, overwrite = true)
        MediaScannerConnection.scanFile(ctx, arrayOf(out.path), arrayOf("video/mp4"), null)
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.DATA, out.path)
        }
        return ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: Uri.fromFile(out)
    }
}




