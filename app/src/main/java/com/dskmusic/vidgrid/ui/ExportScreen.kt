package com.dskmusic.vidgrid.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.StatFs
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
        Column(Modifier.padding(pad).padding(16.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val mine = st.projectId == p.id
            when {
                st.running -> {
                    Text(stringResource(R.string.exporting) + " ${(st.progress * 100).toInt()}%", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator({ st.progress }, Modifier.fillMaxWidth())
                    Text(stringResource(R.string.export_bg_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton({ ExportManager.requestCancel(ctx) }) { Text(stringResource(R.string.cancel)) }
                }
                mine && st.result != null -> {
                    Text(stringResource(R.string.export_done), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    // Vista previa del vídeo exportado, parada por defecto y con controles de reproducción.
                    FitBox(p.ratio, Modifier.weight(1f).fillMaxWidth()) { mod -> ResultPreview(st.result!!, p.ratio, mod) }
                    Text(stringResource(R.string.saved_in), Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.CenterHorizontally)) {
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
                    if (mine && st.cancelled) Text(stringResource(R.string.export_cancelled))
                    if (spaceErr) Text(stringResource(R.string.err_space), color = MaterialTheme.colorScheme.error)
                    Text(stringResource(R.string.resolution), style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(720, 1080).forEach { r -> FilterChip(res == r, { res = r }, { Text("${r}p") }) }
                    }
                    if (p.cells.size > 4) Text(stringResource(R.string.experimental_res), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    LabeledSlider(stringResource(R.string.bitrate), mbps.toFloat(), 2f..24f, "$mbps Mbps") { mbps = it.toInt() }
                    Text("MP4 · H.264/AAC · 30 fps · ${w}×$h · ${fmtTime(p.durationMs)} · ~$estMb MB", style = MaterialTheme.typography.bodyMedium)
                    Button({
                        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else launch()
                    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.start_export)) }
                }
            }
        }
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
        modifier = modifier.androidx_ratio(ratio).androidx_clip(),
    )
}

private fun Modifier.androidx_ratio(r: Float) = this.then(Modifier.aspectRatio(r.coerceIn(0.4f, 2f)))
private fun Modifier.androidx_clip() = this.then(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)))


