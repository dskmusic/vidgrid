package com.dskmusic.vidgrid.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.export.CellFx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.render.MosaicSurfaceView
import com.dskmusic.vidgrid.render.RenderState
import com.dskmusic.vidgrid.render.StillFeeder
import java.io.File
import kotlin.math.abs

/**
 * Reproduce el mosaico en la vista previa: un ExoPlayer por celda dibujando en su SurfaceTexture, y un reloj maestro
 * que reparte play/pausa/seek y corrige derivas. Hilo principal.
 */
class MosaicPlayer(private val ctx: Context, private val view: MosaicSurfaceView) {
    private val players = arrayOfNulls<ExoPlayer>(MAX_CELLS)
    private val keys = arrayOfNulls<String>(MAX_CELLS)
    private val lastFix = LongArray(MAX_CELLS)
    // Celdas de imagen/GIF: se dibujan con Canvas en la Surface de la celda (sin ExoPlayer).
    private val feeders = arrayOfNulls<StillFeeder>(MAX_CELLS)
    private val fkeys = arrayOfNulls<String>(MAX_CELLS)
    private val needDraw = BooleanArray(MAX_CELLS)
    private val feederUsed = BooleanArray(MAX_CELLS)
    private var surfaces: Array<Surface?> = arrayOfNulls(MAX_CELLS)
    // Celdas con efectos de audio: se renderiza su audio a un WAV (en segundo plano) y suena en vez del original.
    private val fxPlayers = arrayOfNulls<ExoPlayer>(MAX_CELLS)
    private val fxKeys = arrayOfNulls<String>(MAX_CELLS)     // WAV cargado en cada reproductor
    private val fxWant = arrayOfNulls<String>(MAX_CELLS)     // WAV que se está renderizando (o falló: no se reintenta)
    private val fxJobs = arrayOfNulls<Job>(MAX_CELLS)
    private val fxScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mp = arrayOfNulls<ExoPlayer>(4)          // 0 general, 1 intro, 2 mosaico, 3 final
    private val mpKey = arrayOfNulls<String>(4)
    private val mpOn = BooleanArray(4)

    var project: Project? = null
        private set
    private var dir: File = File(".")
    var playing by mutableStateOf(false)
        private set
    var posMs by mutableLongStateOf(0L)
        private set
    /** Hay más celdas con vídeo que decodificadores: las sobrantes se quedan en marcador. */
    var overBudget by mutableStateOf(false)
        private set
    /** Rango de bucle (por defecto todo el mosaico). */
    var loopStart = 0L
    var loopEnd = -1L

    /** Tiempo propio de la celda [i] en la posición [pos] (negativo = aún no ha empezado). */
    private fun cellLocal(p: Project, i: Int, pos: Long) = pos - p.introMs - p.cellStart(i)
    private fun cellLocal0(p: Project, i: Int, pos: Long) = cellLocal(p, i, pos).coerceAtLeast(0L)
    /** Se llama al llegar al final (con [onEnd] la reproducción no vuelve a empezar sola: lo decide quien escucha, p. ej. pasar a la escena siguiente). */
    var onEnd: (() -> Unit)? = null
    private var baseMs = 0L
    private var baseT = 0L

    init {
        // WAV de efectos antiguos de sesiones anteriores.
        ctx.cacheDir.listFiles()?.filter { it.name.startsWith("fx_") && it.lastModified() < System.currentTimeMillis() - 30 * 60_000L }?.forEach { it.delete() }
        view.onSurfaces = { s ->
            surfaces = s
            for (k in 0 until MAX_CELLS) needDraw[k] = true
            project?.let { drawFeeders(it, posMs) }
            for (i in 0 until MAX_CELLS) players[i]?.setVideoSurface(s[i])
        }
    }

    private fun p0() = project ?: Project("", "")
    private fun newPlayer(i: Int): ExoPlayer {
        val pl = ExoPlayer.Builder(ctx).build()
        pl.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                view.setVideoSize(i, videoSize.width, videoSize.height)
            }

            // Si la superficie GL se recrea (giro de pantalla) el códec puede fallar: se reintenta en la misma posición.
            override fun onPlayerError(error: PlaybackException) {
                val c = project?.cells?.getOrNull(i) ?: return
                pl.prepare()
                pl.seekTo((cellLocal0(p0(), i, posMs) * c.speed).toLong())
            }
        })
        surfaces[i]?.let { pl.setVideoSurface(it) }
        return pl
    }

    /** Aplica el proyecto: crea/recrea los reproductores cuyo medio o recorte cambió y actualiza velocidad y volumen. */
    fun update(p: Project, mediaDir: File) {
        project = p
        dir = mediaDir
        var budget = CodecBudget.previewPlayers()
        var over = false
        for (i in 0 until MAX_CELLS) {
            val c = p.cells.getOrNull(i)
            if (c != null && c.hasMedia && c.kind != 0) {
                if (c.audio == null) { players[i]?.release(); players[i] = null; keys[i] = null }
                else {
                    // Celda de solo audio: fondo como imagen + un reproductor sin vídeo (no gasta decodificador).
                    val pl = players[i] ?: newPlayer(i).also { players[i] = it }
                    val key = "a|${c.audio}|${c.effStartMs}|${c.endMs}"
                    if (key != keys[i]) {
                        keys[i] = key
                        val clip = MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(c.effStartMs).setEndPositionMs(c.endMs.coerceAtLeast(c.effStartMs + 100)).build()
                        pl.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(File(dir, c.audio))).setClippingConfiguration(clip).build())
                        pl.prepare()
                        pl.seekTo((cellLocal0(p, i, posMs) * c.speed).toLong())
                        pl.playWhenReady = playing && cellLocal(p, i, posMs) >= 0
                    }
                    pl.setPlaybackParameters(PlaybackParameters(c.speed, c.speed))
                    pl.volume = if (c.muted) 0f else c.volume * p.cellsVol
                }
                val fk = "${c.path}|${c.kind}"
                if (fkeys[i] != fk) {
                    fkeys[i] = fk
                    val f = StillFeeder(File(dir, c.path!!), c.kind)
                    feeders[i] = f
                    view.setBufferSize(i, f.bufW, f.bufH); view.setVideoSize(i, f.bufW, f.bufH); view.resetCell(i)
                    needDraw[i] = true; feederUsed[i] = true
                }
                continue
            }
            if (feeders[i] != null) {
                feeders[i] = null; fkeys[i] = null
                if (feederUsed[i]) { feederUsed[i] = false; view.renewSurface(i) }
            }
            if (c == null || !c.hasMedia) {
                if (players[i] != null) { players[i]?.release(); players[i] = null; keys[i] = null; view.resetCell(i) }
                continue
            }
            if (players[i] == null) {
                if (budget <= 0) { over = true; continue }
                players[i] = newPlayer(i)
            }
            budget--
            val pl = players[i]!!
            val key = "${c.path}|${c.effStartMs}|${c.endMs}"
            if (key != keys[i]) {
                keys[i] = key
                view.resetCell(i)
                val clip = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.effStartMs).setEndPositionMs(c.endMs.coerceAtLeast(c.effStartMs + 100)).build()
                pl.setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(File(dir, c.path!!))).setClippingConfiguration(clip).build())
                pl.prepare()
                pl.seekTo((cellLocal0(p, i, posMs) * c.speed).toLong())
                pl.playWhenReady = playing && cellLocal(p, i, posMs) >= 0
            }
            pl.setPlaybackParameters(PlaybackParameters(c.speed, c.speed))   // el tono sube con la velocidad, igual que en la exportación
            pl.volume = if (c.muted) 0f else c.volume * p.cellsVol
        }
        overBudget = over
        updateFx(p)
        drawFeeders(p, posMs)
        updateMusic(p)
        view.state = RenderState(p, dir, posMs, playing)
    }

    private fun dropFx(i: Int) {
        fxJobs[i]?.cancel(); fxJobs[i] = null; fxWant[i] = null
        fxPlayers[i]?.release(); fxPlayers[i] = null; fxKeys[i] = null
    }

    /** Crea/actualiza el audio con efectos de cada celda. Mientras se renderiza suena el original sin efectos. */
    private fun updateFx(p: Project) {
        for (i in 0 until MAX_CELLS) {
            val c = p.cells.getOrNull(i)
            val src = c?.let { if (it.kind == 0) it.path else it.audio }
            if (c == null || !c.hasMedia || src == null || !c.fx.on) { dropFx(i); continue }
            val key = CellFx.key(src, c)
            val f = File(ctx.cacheDir, "fx_$key.wav")
            if (f.exists()) {
                if (fxKeys[i] != key) {
                    fxPlayers[i]?.release()
                    fxPlayers[i] = ExoPlayer.Builder(ctx).build().apply {
                        setMediaItem(MediaItem.fromUri(Uri.fromFile(f)))
                        prepare()
                        seekTo(cellLocal0(p, i, posMs))
                        playWhenReady = playing && cellLocal(p, i, posMs) >= 0
                    }
                    fxKeys[i] = key
                }
                fxPlayers[i]?.volume = if (c.muted) 0f else c.volume * p.cellsVol
                players[i]?.volume = 0f
            } else {
                fxPlayers[i]?.release(); fxPlayers[i] = null; fxKeys[i] = null
                if (fxWant[i] != key) {
                    fxWant[i] = key
                    fxJobs[i]?.cancel()
                    val file = File(dir, src)
                    fxJobs[i] = fxScope.launch {
                        delay(600)   // espera a que se deje de mover el deslizador
                        val pcm = try { CellFx.render(file, c) { !isActive } } catch (_: Exception) { null }
                        if (pcm != null && isActive) {
                            val tmp = File(ctx.cacheDir, "fx_$key.tmp")
                            CellFx.writeWav(tmp, pcm)
                            tmp.renameTo(f)
                            withContext(Dispatchers.Main) { project?.let { update(it, dir) } }
                        }
                    }
                }
            }
        }
    }

    /** Dibuja las celdas de imagen/GIF: las fijas una vez (o al recrear superficies); los GIF en cada fotograma. */
    private fun drawFeeders(p: Project, pos: Long) {
        for (i in 0 until MAX_CELLS) {
            val f = feeders[i] ?: continue
            val sf = surfaces[i] ?: continue
            if (f.kind != 2 && !needDraw[i]) continue
            val c = p.cells.getOrNull(i) ?: continue
            // El SurfaceTexture se crea después (hilo GL) y se recrea al volver a la app: sin este ajuste el búfer queda en 1×1 y la imagen sale borrosa.
            view.setBufferSize(i, f.bufW, f.bufH)
            f.draw(sf, c.effStartMs + (cellLocal0(p, i, pos) * c.speed).toLong())
            needDraw[i] = false
        }
    }

    private fun updateMusic(p: Project) {
        val tracks = p.musicTracks().associateBy { it.slot }
        for (slot in 0..3) {
            val tr = tracks[slot]
            if (tr == null) { mp[slot]?.release(); mp[slot] = null; mpKey[slot] = null; continue }
            val m = tr.music
            val key = "${m.path}|${m.startMs}|${m.clipEnd}"
            if (mpKey[slot] != key) {
                mp[slot]?.release()
                val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(m.startMs).setEndPositionMs(m.clipEnd.coerceAtLeast(m.startMs + 500)).build()
                mp[slot] = ExoPlayer.Builder(ctx).build().apply {
                    repeatMode = Player.REPEAT_MODE_ALL
                    setMediaItem(MediaItem.Builder().setUri(Uri.fromFile(File(dir, m.path!!))).setClippingConfiguration(clip).build())
                    prepare()
                    playWhenReady = false
                }
                mpKey[slot] = key
                mpOn[slot] = false
            }
        }
        musicApply(p, posMs)
    }

    /** Arranca/para cada pista según su sección y aplica volumen y fundidos. */
    private fun musicApply(p: Project, pos: Long) {
        for (tr in p.musicTracks()) {
            val pl = mp[tr.slot] ?: continue
            val inside = pos >= tr.from && pos < tr.to
            val want = playing && inside
            if (want != mpOn[tr.slot]) { mpOn[tr.slot] = want; pl.playWhenReady = want }
            pl.volume = tr.music.vol * tr.fade(pos)
        }
    }

    private fun musicSeek(p: Project, pos: Long) {
        for (tr in p.musicTracks()) {
            val pl = mp[tr.slot] ?: continue
            pl.seekTo(((pos - tr.from).coerceAtLeast(0L)) % tr.music.clipLen)
        }
        musicApply(p, pos)
    }

    fun play() {
        val p = project ?: return
        if (posMs >= endOf(p)) seek(loopStart)
        playing = true
        baseMs = posMs; baseT = SystemClock.elapsedRealtime()
        for (i in 0 until MAX_CELLS) { players[i]?.playWhenReady = cellLocal(p, i, posMs) >= 0; fxPlayers[i]?.playWhenReady = cellLocal(p, i, posMs) >= 0 }
        musicApply(p, posMs)
        view.state = RenderState(p, dir, posMs, true)
    }

    fun pause() {
        playing = false
        players.forEach { it?.playWhenReady = false }
        fxPlayers.forEach { it?.playWhenReady = false }
        project?.let { musicApply(it, posMs) }
        project?.let { view.state = RenderState(it, dir, posMs, false) }
    }

    fun toggle() = if (playing) pause() else play()

    fun seek(ms: Long) {
        val p = project ?: return
        posMs = ms.coerceIn(0L, endOf(p))
        baseMs = posMs; baseT = SystemClock.elapsedRealtime()
        for (i in 0 until MAX_CELLS) {
            val c = p.cells.getOrNull(i) ?: continue
            players[i]?.seekTo((cellLocal0(p, i, posMs) * c.speed).toLong())
            fxPlayers[i]?.seekTo(cellLocal0(p, i, posMs))
        }
        drawFeeders(p, posMs)
        if (playing) for (i in 0 until MAX_CELLS) { players[i]?.playWhenReady = cellLocal(p, i, posMs) >= 0; fxPlayers[i]?.playWhenReady = cellLocal(p, i, posMs) >= 0 }
        musicSeek(p, posMs)
        view.state = RenderState(p, dir, posMs, playing)
    }

    private fun endOf(p: Project) = if (loopEnd > 0) loopEnd else p.durationMs

    /** Se llama en cada fotograma de Compose. */
    fun tick() {
        val p = project ?: return
        if (!playing) return
        val now = SystemClock.elapsedRealtime()
        val pos = baseMs + (now - baseT)
        if (pos >= endOf(p)) {
            val cb = onEnd
            if (cb != null) { pause(); cb(); return }
            seek(loopStart)
            return
        }
        posMs = pos
        musicApply(p, pos)
        drawFeeders(p, pos)
        for (i in 0 until MAX_CELLS) {
            val fp = fxPlayers[i]
            if (fp != null) {
                val l = cellLocal0(p, i, pos)
                if (!fp.playWhenReady && cellLocal(p, i, pos) >= 0) fp.playWhenReady = true
                if (fp.playbackState == Player.STATE_READY && fp.isPlaying && abs(fp.currentPosition - l) > 600) fp.seekTo(l)
            }
            val pl = players[i] ?: continue
            val c = p.cells.getOrNull(i) ?: continue
            val lpos = cellLocal0(p, i, pos)
            // Cada celda arranca en su momento (tras la intro y según el modo de reproducción).
            if (!pl.playWhenReady && cellLocal(p, i, pos) >= 0) pl.playWhenReady = true
            if (pl.playbackState == Player.STATE_READY && pl.isPlaying && now - lastFix[i] > 3000 &&
                abs(pl.currentPosition - lpos * c.speed) > 600 && lpos * c.speed < c.endMs - c.effStartMs - 300
            ) {
                lastFix[i] = now
                pl.seekTo((lpos * c.speed).toLong())
            }
        }
        view.state = RenderState(p, dir, pos, true)
    }

    fun release() {
        view.onSurfaces = null
        players.forEachIndexed { i, p -> p?.release(); players[i] = null }
        for (i in 0 until MAX_CELLS) fxPlayers[i]?.release().also { fxPlayers[i] = null }
        fxScope.cancel()
        for (k in 0..3) { mp[k]?.release(); mp[k] = null }
    }
}





