package com.dskmusic.vidgrid.ui

import android.Manifest
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp
import com.dskmusic.vidgrid.export.ExportManager
import com.dskmusic.vidgrid.export.ExportOptions
import com.dskmusic.vidgrid.export.Exporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExportScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val p = vm.project ?: return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = VidGridApp.prefs
    val st by ExportManager.state.collectAsStateWithLifecycle()
    var res by remember { mutableIntStateOf(prefs.exportRes) }
    var mbps by remember { mutableIntStateOf(prefs.bitrate) }
    var spaceErr by remember { mutableStateOf(false) }
    // Al salir de la pantalla se descarta un resultado/error ya visto (si no hay exportación en marcha).
    DisposableEffect(Unit) { onDispose { ExportManager.clear() } }

    // Miniatura del proyecto (la que se usa en Inicio) para la vista previa.
    val thumb by produceState<ImageBitmap?>(null, p.id) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(VidGridApp.store.thumb(p.id).path)?.asImageBitmap() }
    }

    val short = if (p.cells.size > 4) minOf(res, 720) else res
    val (w, h) = Exporter.outputSize(p, short)
    val estMb = (mbps * 1_000_000L / 8 * (p.durationMs / 1000f) / 1_000_000f + p.durationMs / 1000f * 0.016f).toInt() + 1

    fun launch() {
        val need = estMb * 1_000_000L * 2
        if (StatFs(ctx.cacheDir.path).availableBytes < need) { spaceErr = true; return }
        spaceErr = false
        prefs.exportRes = res; prefs.bitrate = mbps
        scope.launch {
            withContext(Dispatchers.IO) { VidGridApp.store.save(p) }
            ExportManager.start(ctx, p.id, ExportOptions(short, mbps))
        }
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { launch() }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.export)) }, navigationIcon = { BackButton(onBack) }) }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp, vertical = 8.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val mine = st.projectId == p.id
            when {
                st.running -> RunningView(thumb, st.progress, onCancel = { ExportManager.requestCancel(ctx) })
                mine && st.result != null -> {
                    DoneHeader()
                    // Vista previa del vídeo exportado, parada por defecto y con controles de reproducción.
                    FitBox(p.ratio, Modifier.weight(1f).fillMaxWidth()) { mod -> ResultPreview(st.result!!, p.ratio, mod) }
                    Text(stringResource(R.string.saved_in), Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                        Button({
                            val i = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, st.result).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(i, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Text(stringResource(R.string.share)) }
                        OutlinedButton({
                            ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(st.result, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
                        }) { Text(stringResource(R.string.open)) }
                        OutlinedButton(onBack) { Text(stringResource(R.string.back)) }
                    }
                }
                else -> {
                    if (mine && st.error != null) {
                        val e = st.error!!
                        Text(
                            if (e.startsWith("DECODER:")) stringResource(R.string.err_decoder, e.split(":").getOrElse(1) { "?" }) else stringResource(R.string.export_failed) + "\n" + e,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (mine && st.cancelled) Text(stringResource(R.string.export_cancelled), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (spaceErr) Text(stringResource(R.string.err_space), color = MaterialTheme.colorScheme.error)

                    // Vista previa grande con las medidas finales encima.
                    FitBox(p.ratio, Modifier.weight(1f).fillMaxWidth()) { mod ->
                        Box(mod.clip(RoundedCornerShape(18.dp)).background(Color(0xFF15151B)), contentAlignment = Alignment.Center) {
                            val t = thumb
                            if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Default.Movie, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(RoundedCornerShape(50)).background(Color(0xB3000000)).padding(horizontal = 12.dp, vertical = 4.dp),
                            ) { Text("${w}×$h · ${fmtTime(p.durationMs)}", color = Color.White, fontSize = 12.sp) }
                        }
                    }

                    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.resolution), style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(720, 1080).forEach { r -> FilterChip(res == r, { res = r }, { Text("${r}p") }) }
                            }
                            if (p.cells.size > 4) Text(stringResource(R.string.experimental_res), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            LabeledSlider(stringResource(R.string.bitrate), mbps.toFloat(), 2f..24f, "$mbps Mbps") { mbps = it.toInt() }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                Stat("MP4")
                                Stat("H.264 / AAC")
                                Stat("30 fps")
                                Stat("~$estMb MB")
                            }
                        }
                    }
                    Button({
                        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else launch()
                    }, Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Text(stringResource(R.string.start_export)) }
                }
            }
        }
    }
}

@Composable
private fun Stat(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Exportando: anillo de progreso con degradado (animado suave) sobre la miniatura, brillo que respira, porcentaje y tiempo restante. */
@Composable
private fun ColumnScope.RunningView(thumb: ImageBitmap?, progress: Float, onCancel: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val accent2 = MaterialTheme.colorScheme.tertiary
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(500), label = "prog")
    // Tiempo restante estimado a partir de lo transcurrido.
    var startMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { startMs = System.currentTimeMillis() }
    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1)
    val eta = if (progress > 0.04f && startMs > 0) (elapsed / progress * (1f - progress) / 1000f).toInt() else -1
    // El brillo se lee solo al dibujar (no recompone la pantalla en cada fotograma).
    val pulse = rememberInfiniteTransition(label = "glow").animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Reverse), label = "pulse",
    )
    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(260.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.30f * pulse.value), Color.Transparent)), radius = size.minDimension * 0.72f)
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(190.dp).clip(CircleShape).background(Color(0xFF15151B))) {
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
            }
            Canvas(Modifier.size(230.dp)) {
                val sw = 12.dp.toPx()
                val inset = sw / 2
                val arcSize = Size(size.width - sw, size.height - sw)
                drawArc(Color.White.copy(alpha = 0.10f), -90f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(sw))
                drawArc(
                    Brush.sweepGradient(listOf(accent, accent2, accent)), -90f, 360f * shown, false, Offset(inset, inset), arcSize,
                    style = Stroke(sw, cap = StrokeCap.Round),
                )
            }
            Text("${(shown * 100).toInt()}%", fontSize = 46.sp, fontWeight = FontWeight.Bold)
        }
    }
    Text(stringResource(R.string.exporting), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(
        if (eta >= 0) stringResource(R.string.export_eta, "${eta / 60}:${"%02d".format(eta % 60)}") else stringResource(R.string.export_eta_calc),
        Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    Text(stringResource(R.string.export_bg_hint), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center) {
        OutlinedButton(onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

/** Cabecera del resultado: check verde que aparece con un pequeño rebote. */
@Composable
private fun DoneHeader() {
    val s = remember { Animatable(0f) }
    LaunchedEffect(Unit) { s.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).scale(s.value).clip(CircleShape).background(Color(0xFF00C853)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Check, null, Modifier.size(24.dp), tint = Color.White)
        }
        Text(stringResource(R.string.export_done), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge)
    }
}

/** Reproductor del vídeo exportado: empieza parado y muestra siempre los controles. */
@Composable
private fun ResultPreview(uri: android.net.Uri, ratio: Float, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val player = remember(uri) {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(androidx.media3.common.MediaItem.fromUri(uri)); prepare(); playWhenReady = false
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { c ->
            androidx.media3.ui.PlayerView(c).apply {
                useController = true; this.player = player; controllerShowTimeoutMs = 1000; controllerHideOnTouch = true
                resizeMode = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT; setShowNextButton(false); setShowPreviousButton(false)
            }
        },
        modifier = modifier.aspectRatio(ratio.coerceIn(0.4f, 2f)).clip(RoundedCornerShape(12.dp)),
    )
}

