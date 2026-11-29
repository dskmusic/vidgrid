package com.dskmusic.vidgrid.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.camera.Guides
import com.dskmusic.vidgrid.camera.Metronome
import com.dskmusic.vidgrid.camera.hasHeadphones
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.player.CodecBudget
import com.dskmusic.vidgrid.render.Geometry
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

private suspend fun <T> ListenableFuture<T>.await(ctx: android.content.Context): T = suspendCancellableCoroutine { c ->
    addListener({ try { c.resume(get()) } catch (e: Exception) { c.resumeWithException(e) } }, ContextCompat.getMainExecutor(ctx))
}

@Composable
fun RecordScreen(vm: EditorViewModel, index: Int, startFront: Boolean, onBack: () -> Unit) {
    val ctx = LocalContext.current
    fun camOk() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var ok by remember { mutableStateOf(camOk()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = camOk() }
    if (!ok) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.perm_title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(stringResource(R.string.perm_body), Modifier.padding(vertical = 16.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }) { Text(stringResource(R.string.grant)) }
            androidx.compose.material3.TextButton(onBack) { Text(stringResource(R.string.back)) }
        }
        return
    }
    RecordContent(vm, index, startFront, onBack)
}

@Composable
private fun RecordContent(vm: EditorViewModel, index: Int, startFront: Boolean, onBack: () -> Unit) {
    val p = vm.project ?: return
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val prefs = VidGridApp.prefs
    val view = LocalView.current
    val d = LocalDensity.current

    var front by remember { mutableStateOf(startFront) }
    var phase by remember { mutableIntStateOf(0) }        // 0 reposo, 1 cuenta atrás, 2 grabando, 3 guardando
    var count by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var cd by remember { mutableIntStateOf(prefs.countdown) }
    var offset by remember { mutableIntStateOf(prefs.syncOffset) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val headphones = remember { hasHeadphones(ctx) }
    @Suppress("UNUSED_VARIABLE") val redraw = tick   // releer: los reproductores de guía cambian fuera de Compose

    val guides = remember { Guides(ctx, p, vm.dir) }
    val eye = remember { mutableStateListOf<Boolean>().apply { repeat(MAX_CELLS) { add(false) } } }
    val snd = remember { mutableStateListOf<Boolean>().apply { repeat(MAX_CELLS) { add(true) } } }
    var visualOnly by remember { mutableStateOf(false) }
    val previewView = remember {
        PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
    }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var cancelled by remember { mutableStateOf(false) }
    var cdJob by remember { mutableStateOf<Job?>(null) }
    // Solo audio: sin cámara, la celda se queda con un fondo y se graba con el micrófono.
    var audioOnly by remember { mutableStateOf(false) }
    val bg = BgSpec()   // fondo por defecto: se cambia luego en el editor de la celda
    var showEcho by remember { mutableStateOf(false) }
    if (showEcho) androidx.compose.material3.AlertDialog(
        onDismissRequest = { showEcho = false },
        title = { Text(stringResource(R.string.recording)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.set_echo), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.material3.Switch(prefs.echoCancel, { prefs.echoCancel = it })
                }
                Text(stringResource(R.string.set_echo_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.set_mic_aec), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.material3.Switch(prefs.micAec, { prefs.micAec = it })
                }
                Text(stringResource(R.string.set_mic_aec_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.metro_sound), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    androidx.compose.material3.Switch(prefs.metroSound, { prefs.metroSound = it })
                }
                Text(stringResource(R.string.metro_sound_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton({ showEcho = false }) { Text(stringResource(R.string.ok)) } },
    )
    var mr by remember { mutableStateOf<MediaRecorder?>(null) }
    var audioFile by remember { mutableStateOf<File?>(null) }

    // Metrónomo: suena (AudioTrack en bucle) con auriculares o si se activa en ajustes; si no, solo se ve (puntos).
    val metro = remember { Metronome() }
    var metroT0 by remember { mutableLongStateOf(0L) }      // cuándo empezó a sonar el compás (reloj del sistema)
    var recT0 by remember { mutableLongStateOf(0L) }        // cuándo empezó la grabación
    var pulse by remember { mutableIntStateOf(-1) }
    val pulses = Metronome.SIGS[prefs.metroSig.coerceIn(0, Metronome.SIGS.lastIndex)].second
    val metroSound = prefs.metroSound || headphones
    LaunchedEffect(phase, prefs.metroOn, prefs.metroBpm, pulses) {
        if (!prefs.metroOn || (phase != 1 && phase != 2)) { pulse = -1; return@LaunchedEffect }
        val pm = 60_000L / prefs.metroBpm
        while (true) { pulse = (((SystemClock.elapsedRealtime() - metroT0) / pm) % pulses).toInt(); delay(15) }
    }

    // Guías por defecto: todas las celdas con vídeo hasta el límite de decodificadores (las de solo audio no gastan decodificador).
    LaunchedEffect(Unit) {
        var n = 0
        p.cells.forEachIndexed { i, c ->
            if (i != index && c.hasMedia && (c.audio != null || (c.kind == 0 && n < CodecBudget.recordGuides()))) { eye[i] = true; if (c.audio == null) n++ }
        }
    }
    LaunchedEffect(eye.toList(), snd.toList(), visualOnly) {
        for (i in 0 until MAX_CELLS) if (i != index) guides.apply(i, eye[i], snd[i] && !visualOnly)
        tick++
    }
    val alive = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose {
            alive[0] = false; view.keepScreenOn = false; recording?.close(); guides.release(); metro.stop()
            mr?.let { try { it.stop() } catch (_: Exception) {}; it.release(); audioFile?.delete() }
        }
    }

    // Cámara
    LaunchedEffect(front, audioOnly) {
        try {
            val provider = ProcessCameraProvider.getInstance(ctx).await(ctx)
            provider.unbindAll()
            if (audioOnly) { videoCapture = null; return@LaunchedEffect }
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val recorder = Recorder.Builder()
                .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()
            val vc = VideoCapture.withOutput(recorder)
            provider.bindToLifecycle(owner, if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA, preview, vc)
            videoCapture = vc
        } catch (e: Exception) {
            errorRes = R.string.err_camera
        }
    }
    DisposableEffect(owner) { onDispose { try { ProcessCameraProvider.getInstance(ctx).get().unbindAll() } catch (_: Exception) {} } }

    // Previsualizar las guías sin grabar: todas a la vez o una a una desde su propio botón.
    val beep = remember { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 90) }
    DisposableEffect(beep) { onDispose { beep.release() } }
    val tileOn = remember { BooleanArray(MAX_CELLS) }
    var stillClock by remember { mutableIntStateOf(0) }       // reinicia los GIF cuando empieza la grabación o una vista previa
    LaunchedEffect(phase) { if (phase == 2) stillClock++ }
    var previewAll by remember { mutableStateOf(false) }
    fun togglePreviewAll() {
        previewAll = !previewAll
        stillClock++
        guides.pauseAll(); guides.rewind()
        tileOn.fill(false)
        if (previewAll) guides.playAll()
    }
    fun toggleTile(i: Int) {
        val pl = guides.players[i] ?: return
        previewAll = false
        if (tileOn[i]) { pl.pause(); pl.seekTo(0); tileOn[i] = false } else {
            guides.players.forEachIndexed { k, o -> if (k != i) { o?.pause(); o?.seekTo(0) } }
            tileOn.fill(false)
            pl.seekTo(0); pl.play(); tileOn[i] = true
        }
        tick++
    }

    /** Guías que están sonando por el altavoz (sin auriculares): se guardan en la celda para poder quitar su eco al procesar el audio. */
    fun echoRefs(): List<com.dskmusic.vidgrid.data.EchoRef> {
        if (!prefs.echoCancel || headphones) return emptyList()
        val guidesRefs = if (visualOnly) emptyList() else p.cells.mapIndexedNotNull { i, c ->
            val src = if (c.kind == 0) c.path else c.audio
            if (i == index || !c.hasMedia || src == null || guides.players[i] == null || !snd[i] || c.muted || c.volume <= 0f) null
            else com.dskmusic.vidgrid.data.EchoRef(src, c.effStartMs, c.endMs, c.speed, c.volume)
        }
        // Clic del metrónomo por el altavoz: referencia sintética con la fase del compás cuando empezó la grabación.
        val clickRef = if (prefs.metroOn && metroSound) {
            val barMs = 60_000L * pulses / prefs.metroBpm
            listOf(com.dskmusic.vidgrid.data.EchoRef("", ((recT0 - metroT0) % barMs).coerceAtLeast(0), 0, 1f, 1f, prefs.metroBpm, pulses))
        } else emptyList()
        return guidesRefs + clickRef
    }

    fun startAudio() {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { errorRes = R.string.err_mic; phase = 0; return }
        if (StatFs(vm.dir.path).availableBytes < 50L * 1024 * 1024) { errorRes = R.string.err_space; phase = 0; return }
        val f = File(vm.dir, "r_${System.currentTimeMillis()}.m4a")
        cancelled = false
        try {
            @Suppress("DEPRECATION") val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            // VOICE_COMMUNICATION activa la cancelación de eco del sistema (algo más "telefónico" según el móvil).
            r.setAudioSource(if (prefs.micAec) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128_000)
            r.setOutputFile(f.path)
            r.prepare(); r.start()
            mr = r; audioFile = f
            recT0 = SystemClock.elapsedRealtime()
            guides.playAll(); phase = 2
            val t0 = SystemClock.elapsedRealtime()
            scope.launch { while (phase == 2) { elapsedMs = SystemClock.elapsedRealtime() - t0; delay(100) } }
        } catch (e: Exception) {
            f.delete(); errorRes = R.string.err_record; phase = 0
        }
    }

    fun finishAudio(cancel: Boolean) {
        val r = mr
        val f = audioFile
        mr = null
        var ok = true
        try { r?.stop() } catch (_: Exception) { ok = false }   // stop() falla si la grabación fue demasiado corta
        r?.release()
        guides.pauseAll()
        if (cancel || !ok || f == null || f.length() < 1024) {
            f?.delete(); if (!cancel) errorRes = R.string.err_record
            phase = 0; guides.rewind(); return
        }
        prefs.syncOffset = offset
        vm.setAudioCell(index, f.name, bg, offset, echoRefs())
        onBack()
    }

    fun startRec() {
        if (audioOnly) { startAudio(); return }
        val vc = videoCapture ?: run { errorRes = R.string.err_camera; phase = 0; return }
        if (StatFs(vm.dir.path).availableBytes < 150L * 1024 * 1024) { errorRes = R.string.err_space; phase = 0; return }
        val f = File(vm.dir, "r_${System.currentTimeMillis()}.mp4")
        cancelled = false
        try {
            var pending = vc.output.prepareRecording(ctx, FileOutputOptions.Builder(f).build())
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) pending = pending.withAudioEnabled()
            recording = pending.start(ContextCompat.getMainExecutor(ctx)) { ev ->
                when (ev) {
                    is VideoRecordEvent.Start -> { recT0 = SystemClock.elapsedRealtime(); guides.playAll(); phase = 2 }
                    is VideoRecordEvent.Status -> elapsedMs = ev.recordingStats.recordedDurationNanos / 1_000_000
                    is VideoRecordEvent.Finalize -> {
                        if (!alive[0]) { f.delete(); return@start }   // la pantalla ya se cerró (atrás): no tocar el proyecto
                        guides.pauseAll(); metro.stop()
                        recording = null
                        if (cancelled || (ev.hasError() && !f.exists())) {
                            f.delete(); phase = 0; guides.rewind()
                        } else if (ev.hasError() && f.length() < 1024) {
                            f.delete(); errorRes = R.string.err_record; phase = 0; guides.rewind()
                        } else {
                            prefs.syncOffset = offset
                            vm.setCellMedia(index, f.name, front, offset, refs = echoRefs())
                            onBack()
                        }
                    }
                    else -> {}
                }
            }
        } catch (e: Exception) {
            errorRes = R.string.err_camera; phase = 0
        }
    }

    fun begin() {
        errorRes = null
        phase = 1
        previewAll = false; tileOn.fill(false)
        guides.pauseAll()
        guides.rewind()
        cdJob = scope.launch {
            if (prefs.metroOn) {
                // Cuenta de entrada de un compás con el metrónomo (que sigue sonando al empezar a grabar).
                val pm = 60_000L / prefs.metroBpm
                metroT0 = SystemClock.elapsedRealtime()
                if (metroSound) metro.start(prefs.metroBpm, pulses)
                for (n in 1..pulses) {
                    count = n
                    delay((metroT0 + n * pm - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                }
            } else for (n in cd downTo 1) {
                count = n
                if (n <= 3) beep.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 150)   // pitidos en los últimos 3 segundos
                delay(1000)
            }
            count = 0
            startRec()
        }
    }

    fun stop(cancel: Boolean) {
        metro.stop()
        if (phase == 1) { cdJob?.cancel(); phase = 0; count = 0; return }
        cancelled = cancel
        phase = 3
        if (audioOnly) finishAudio(cancel) else recording?.stop()
    }

    // Atrás durante la cuenta atrás o la grabación: cancela (descarta el clip) y se queda en la pantalla.
    androidx.activity.compose.BackHandler(enabled = phase != 0) { stop(true) }

    // Parada automática cuando terminan todas las guías.
    LaunchedEffect(phase) {
        if (phase == 2) while (true) {
            delay(250)
            if (guides.allEnded()) { stop(false); break }
        }
    }
    LaunchedEffect(errorRes) { errorRes?.let { Toast.makeText(ctx, ctx.getString(it), Toast.LENGTH_LONG).show() } }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ if (phase == 0) onBack() else stop(true) }) { Icon(Icons.Default.Close, null, tint = Color.White) }
            Text(stringResource(R.string.recording_cell, index + 1), color = Color.White, modifier = Modifier.weight(1f))
            if (prefs.metroOn && pulse >= 0) Row(Modifier.padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                repeat(pulses) { k -> Box(Modifier.size(10.dp).clip(CircleShape).background(if (pulse == k) (if (k == 0) Color(0xFFFF5252) else Color.White) else Color(0xFF555555))) }
            }
            if (phase == 2) Text(fmtTime(elapsedMs), color = Color(0xFFFF5252), fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 16.dp))
            IconButton({ front = !front }, enabled = phase == 0 && !audioOnly) { Icon(Icons.Default.Cameraswitch, null, tint = Color.White) }
        }
        if (!headphones && guides.activeCount > 0 && !visualOnly) {
            Text(stringResource(R.string.headphones_tip), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = Color(0xFFFFC400), style = MaterialTheme.typography.bodySmall)
        }
        FitBox(p.ratio, Modifier.weight(1f).fillMaxWidth().padding(8.dp)) { mod ->
            var size by remember { mutableStateOf(IntSize.Zero) }
            Box(mod.aspectRatio(p.ratio).background(Color(0xFF15151B)).onSizeChanged { size = it }) {
                if (size.width > 0) {
                    val rects = Geometry.cellRects(p, size.width.toFloat(), size.height.toFloat())
                    rects.forEachIndexed { i, r ->
                        Box(
                            Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                                .size(with(d) { r.width().toDp() }, with(d) { r.height().toDp() })
                                .clip(RoundedCornerShape(with(d) { (p.style.radius * size.width / 1000f).toDp() }))
                                .background(Color(0xFF22222A)),
                        ) {
                            if (i == index) {
                                if (audioOnly) BgPreview(bg, Modifier.fillMaxSize()) else AndroidView({ previewView }, Modifier.fillMaxSize())
                            } else if (p.cells.getOrNull(i)?.let { it.hasMedia && it.kind != 0 } == true) {
                                // Imagen o GIF: siempre visible como guía; el GIF arranca a la vez que la grabación.
                                LocalStill(File(vm.dir, p.cells[i].path!!), p.cells[i].kind, stillClock)
                                // Celda de solo audio: su audio es una guía más (solo se puede silenciar).
                                if (p.cells[i].audio != null) IconButton({ snd[i] = !snd[i]; visualOnly = false }, Modifier.align(Alignment.BottomCenter).size(36.dp), enabled = phase == 0) {
                                    Icon(if (snd[i] && !visualOnly) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, null, tint = Color.White)
                                }
                            } else if (p.cells.getOrNull(i)?.hasMedia == true) {
                                if (eye[i]) {
                                    // key: cada celda/medio tiene su propia vista (nunca se reutiliza la de otra celda).
                                    androidx.compose.runtime.key(i, p.cells[i].path) {
                                        AndroidView(
                                            factory = { android.view.LayoutInflater.from(it).inflate(R.layout.guide_player, null) as PlayerView },
                                            update = { it.player = guides.players[i] }, modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Row(Modifier.align(Alignment.BottomCenter)) {
                                    if (eye[i]) IconButton({ toggleTile(i) }, Modifier.size(36.dp), enabled = phase == 0) {
                                        Icon(if (tileOn[i]) Icons.Default.Stop else Icons.Default.PlayArrow, null, tint = Color.White)
                                    }
                                    IconButton(
                                        {
                                            if (!eye[i] && guides.activeCount >= CodecBudget.recordGuides()) {
                                                Toast.makeText(ctx, ctx.getString(R.string.guide_limit, CodecBudget.recordGuides()), Toast.LENGTH_SHORT).show()
                                            } else eye[i] = !eye[i]
                                        },
                                        Modifier.size(36.dp), enabled = phase == 0,
                                    ) { Icon(if (eye[i]) Icons.Default.Visibility else Icons.Default.VisibilityOff, null, tint = Color.White) }
                                    IconButton({ snd[i] = !snd[i]; visualOnly = false }, Modifier.size(36.dp), enabled = phase == 0 && eye[i]) {
                                        Icon(if (snd[i] && !visualOnly) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, null, tint = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
                if (phase == 1 && count > 0) {
                    Text("$count", Modifier.align(Alignment.Center), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Dos filas fijas (nunca se parten): guías y cuenta atrás.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    visualOnly, { visualOnly = !visualOnly }, { Text(stringResource(R.string.visual_only), maxLines = 1, softWrap = false) }, enabled = phase == 0,
                    leadingIcon = { Icon(if (visualOnly) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(18.dp)) },
                )
                FilterChip(
                    previewAll, { togglePreviewAll() },
                    { Text(stringResource(if (previewAll) R.string.stop_guides else R.string.test_guides), maxLines = 1, softWrap = false) },
                    enabled = phase == 0 && guides.activeCount > 0,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⏱", color = Color.White)
                listOf(0, 3, 5, 10).forEach { s -> FilterChip(cd == s, { cd = s; prefs.countdown = s }, { Text(if (s == 0) "0" else "${s}s", maxLines = 1, softWrap = false) }, enabled = phase == 0) }
            }
            FilterChip(audioOnly, { audioOnly = !audioOnly }, { Text(stringResource(R.string.audio_only), maxLines = 1, softWrap = false) }, enabled = phase == 0)
            // Estado de la reducción de eco en una línea; el engranaje abre los dos ajustes sin salir de aquí.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val onC = Color(0xFF66BB6A)
                val offC = Color(0xFF9E9E9E)
                @Composable fun pill(label: Int, on: Boolean) {
                    val col = if (on) onC else offC
                    Text(
                        stringResource(label) + ": " + stringResource(if (on) R.string.ind_on else R.string.ind_off),
                        Modifier.clip(RoundedCornerShape(50)).background(col.copy(alpha = 0.22f)).padding(horizontal = 10.dp, vertical = 4.dp),
                        color = col, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false,
                    )
                }
                pill(R.string.ind_echo, prefs.echoCancel && !headphones)
                if (audioOnly) pill(R.string.ind_mic, prefs.micAec)
                if (headphones) Text(stringResource(R.string.ind_headphones), color = offC, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                IconButton({ showEcho = true }, Modifier.size(32.dp), enabled = phase == 0) { Icon(Icons.Default.Settings, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
            }
            // Metrónomo: el icono indica si suena (altavoz) o solo se ve (puntos).
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    prefs.metroOn, { prefs.metroOn = !prefs.metroOn }, { Text(stringResource(R.string.metronome), maxLines = 1, softWrap = false) }, enabled = phase == 0,
                    leadingIcon = { Icon(if (metroSound) Icons.AutoMirrored.Filled.VolumeUp else Icons.Default.Visibility, null, Modifier.size(18.dp)) },
                )
                if (prefs.metroOn) {
                    FilterChip(false, { prefs.metroSig = (prefs.metroSig + 1) % Metronome.SIGS.size }, { Text(Metronome.SIGS[prefs.metroSig.coerceIn(0, Metronome.SIGS.lastIndex)].first, maxLines = 1, softWrap = false) }, enabled = phase == 0)
                    Text("${prefs.metroBpm}", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Slider(prefs.metroBpm.toFloat(), { prefs.metroBpm = it.toInt() }, Modifier.weight(1f), valueRange = 40f..240f, enabled = phase == 0)
                }
            }
            Text(stringResource(R.string.sync_offset) + ": $offset ms", color = Color.White, style = MaterialTheme.typography.labelMedium)
            Slider(offset.toFloat(), { offset = it.toInt() }, Modifier.fillMaxWidth(), valueRange = 0f..1000f, enabled = phase == 0)
        }
        Box(Modifier.fillMaxWidth().padding(bottom = 12.dp), contentAlignment = Alignment.Center) {
            val rec = phase == 2 || phase == 1
            Box(
                Modifier.size(72.dp).clip(CircleShape).background(Color.White)
                    .padding(6.dp).clip(CircleShape).background(if (rec) Color(0xFF424242) else Color(0xFFE53935))
                    .let { if (phase == 3) it else it.clickable { if (phase == 0) begin() else stop(false) } },
                contentAlignment = Alignment.Center,
            ) { if (rec) Icon(Icons.Default.Stop, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
        }
    }
}






