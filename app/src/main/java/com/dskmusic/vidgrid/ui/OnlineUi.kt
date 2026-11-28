package com.dskmusic.vidgrid.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.data.OItem
import com.dskmusic.vidgrid.data.OType
import com.dskmusic.vidgrid.data.OnlineApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Vídeo remoto en streaming (sin descargarlo) con controles que se ocultan solos. */
@Composable
private fun RemoteVideo(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(url) { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true; repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL } }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(
        factory = { c -> PlayerView(c).apply { useController = true; this.player = player; controllerShowTimeoutMs = 1500; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT } },
        modifier = modifier,
    )
}

/**
 * Contenido online para una celda: fotos, ilustraciones, vectores, vídeos y memes (GIF). Al tocar uno se abre una vista previa
 * grande (vídeo en streaming, imagen o GIF animado) con "Volver a la lista" (conserva la posición) e "Insertar" (descarga y añade).
 */
@Composable
fun OnlinePicker(dir: File, onDismiss: () -> Unit, onPicked: (fileName: String, label: String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var type by remember { mutableStateOf(OType.PHOTO) }
    var provider by remember { mutableStateOf("Pexels") }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<OItem?>(null) }
    val gridState = rememberLazyGridState()      // fuera del if: la posición de la lista se conserva al volver del detalle
    val es = java.util.Locale.getDefault().language == "es"
    val labels = mapOf(
        OType.PHOTO to R.string.online_photos, OType.ILLUSTRATION to R.string.online_illustrations, OType.VECTOR to R.string.online_vectors,
        OType.VIDEO to R.string.online_videos, OType.MEME to R.string.online_memes,
    )

    fun insert(item: OItem) {
        busy = true
        scope.launch {
            val ext = when (item.kind) { 0 -> "mp4"; 2 -> "gif"; else -> "jpg" }
            val f = File(dir, "on_${System.currentTimeMillis()}.$ext")
            val ok = withContext(Dispatchers.IO) { OnlineApi.download(item.download, f) }
            busy = false
            if (ok) onPicked(f.name, item.title.ifBlank { item.provider })
            else Toast.makeText(ctx, ctx.getString(R.string.err_import), Toast.LENGTH_LONG).show()
        }
    }

    Dialog({ if (detail != null && !busy) detail = null else if (!busy) onDismiss() }, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                val d = detail
                if (d != null) {
                    Column(Modifier.systemBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackButton { if (!busy) detail = null }
                            Text(d.title.ifBlank { d.provider }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text(d.provider, Modifier.padding(end = 16.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
                            if (d.kind == 0) RemoteVideo(d.download, Modifier.fillMaxSize())
                            else RemoteImage(d.preview, Modifier.fillMaxSize(), maxSide = 720)
                        }
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                            OutlinedButton({ detail = null }, Modifier.weight(1f), enabled = !busy) { Text(stringResource(R.string.back_to_list)) }
                            Button({ insert(d) }, Modifier.weight(1f), enabled = !busy) { Text(stringResource(R.string.insert)) }
                        }
                    }
                } else {
                    Column(Modifier.systemBarsPadding()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BackButton(onDismiss)
                            OutlinedTextField(
                                query, { query = it }, Modifier.weight(1f).padding(end = 12.dp), singleLine = true,
                                placeholder = { Text(stringResource(R.string.online_search_hint)) },
                            )
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(OType.values().toList()) { t ->
                                FilterChip(type == t, { type = t; provider = OnlineApi.providersFor(t).first() }, { Text(stringResource(labels.getValue(t))) })
                            }
                        }
                        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(OnlineApi.providersFor(type)) { pr -> FilterChip(provider == pr, { provider = pr }, { Text(pr) }) }
                        }
                        if (!OnlineApi.hasKey(provider)) {
                            Text(stringResource(R.string.online_no_key), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            val results by produceState<List<OItem>?>(null, type, provider, query) {
                                value = null
                                delay(450)
                                value = withContext(Dispatchers.IO) { try { OnlineApi.search(provider, type, query, if (es) "es" else "en") } catch (_: Exception) { emptyList() } }
                            }
                            val shown = results   // copia local: el estado puede volver a null mientras la rejilla se compone
                            when {
                                shown == null -> Text(stringResource(R.string.loading), Modifier.padding(24.dp))
                                shown.isEmpty() -> Text(stringResource(R.string.no_results), Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                else -> LazyVerticalGrid(
                                    GridCells.Adaptive(110.dp), state = gridState, contentPadding = PaddingValues(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(shown, key = { it.provider + it.id }) { item ->
                                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).clickable { detail = item }) {
                                            RemoteImage(item.thumb, Modifier.fillMaxSize())
                                            if (item.kind == 0) Text("▶", Modifier.align(Alignment.Center), color = Color.White, fontSize = 26.sp, textAlign = TextAlign.Center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (busy) Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Text(stringResource(R.string.downloading), Modifier.padding(top = 12.dp), color = Color.White)
                    }
                }
            }
        }
    }
}
