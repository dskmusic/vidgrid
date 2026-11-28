package com.dskmusic.vidgrid.ui

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.player.MosaicPlayer
import com.dskmusic.vidgrid.render.Geometry
import com.dskmusic.vidgrid.render.MosaicSurfaceView
import kotlin.math.roundToInt

class Mosaic(val view: MosaicSurfaceView, val player: MosaicPlayer)

/** Crea la vista GL y su reproductor; los libera al salir. */
@Composable
fun rememberMosaic(): Mosaic {
    val ctx = LocalContext.current
    val m = remember { MosaicSurfaceView(ctx).let { Mosaic(it, MosaicPlayer(ctx, it)) } }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> m.view.onResume()
                Lifecycle.Event.ON_PAUSE -> { m.player.pause(); m.view.onPause() }
                else -> {}
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); m.player.release() }
    }
    LaunchedEffect(m) {
        while (true) androidx.compose.runtime.withFrameNanos { m.player.tick() }
    }
    return m
}

/** Vista previa GL con la relación de aspecto dada y, encima, el overlay (rectángulos de celdas en px). */
@Composable
fun MosaicPreview(
    m: Mosaic, p: Project, ratio: Float, modifier: Modifier = Modifier,
    overlay: @Composable (rects: List<RectF>, size: IntSize) -> Unit = { _, _ -> },
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier.aspectRatio(ratio).onSizeChanged { size = it }) {
        // Al girar la pantalla el AndroidView se recrea: se suelta la vista GL de su padre anterior antes de reutilizarla.
        AndroidView(factory = { (m.view.parent as? android.view.ViewGroup)?.removeView(m.view); m.view }, modifier = Modifier.fillMaxSize())
        if (size.width > 0) overlay(Geometry.cellRects(p.layout, p.style, size.width.toFloat(), size.height.toFloat()), size)
    }
}

/** Overlay del editor: toque en celda, arrastre largo para intercambiar, "+" en celdas vacías y número de celda. */
/** Acciones que aparecen dentro de cada celda del preview. */
class CellActions(
    val onRecord: (Int) -> Unit, val onImport: (Int) -> Unit, val onEdit: (Int) -> Unit, val onClear: (Int) -> Unit,
    val onDuplicate: (Int) -> Unit, val onMute: (Int) -> Unit,
)

@Composable
private fun CellBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Int = 38, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size((size * 0.55f).dp), tint = Color.White) }
}

/**
 * Overlay del editor (solo pestaña Celdas): toque para seleccionar, arrastre largo para intercambiar y los botones de grabar,
 * importar, editar y vaciar dentro de la propia celda.
 */
@Composable
fun CellOverlay(p: Project, rects: List<RectF>, selected: Int, actions: CellActions, onTap: (Int) -> Unit, onSwap: (Int, Int) -> Unit) {
    val d = LocalDensity.current
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragTo by remember { mutableIntStateOf(-1) }
    // Estado actualizado: si los rects/callbacks cambian durante un gesto (p. ej. al reproducir), el gesto no se reinicia.
    val rectsNow by rememberUpdatedState(rects)
    val tapNow by rememberUpdatedState(onTap)
    val swapNow by rememberUpdatedState(onSwap)
    fun hit(o: Offset) = rectsNow.indexOfFirst { o.x >= it.left && o.x <= it.right && o.y >= it.top && o.y <= it.bottom }
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { o -> hit(o).takeIf { it >= 0 }?.let(tapNow) } }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { o -> dragFrom = hit(o); dragTo = dragFrom },
                    onDrag = { c, _ -> dragTo = hit(c.position) },
                    onDragEnd = { if (dragFrom >= 0 && dragTo >= 0 && dragFrom != dragTo) swapNow(dragFrom, dragTo); dragFrom = -1; dragTo = -1 },
                    onDragCancel = { dragFrom = -1; dragTo = -1 },
                )
            },
    ) {
        rects.forEachIndexed { i, r ->
            val c = p.cells.getOrNull(i)
            val has = c?.hasMedia == true
            val hot = i == selected || i == dragFrom || (i == dragTo && dragFrom >= 0)
            Box(
                Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                    .size(with(d) { r.width().toDp() }, with(d) { r.height().toDp() })
                    .then(if (hot) Modifier.border(3.dp, accent, RoundedCornerShape(6.dp)) else Modifier),
            ) {
                Text(
                    "${i + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp),
                )
                if (!has) {
                    // Celda vacía: grabar o importar directamente aquí.
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CellBtn(Icons.Default.Videocam, "rec", 46) { actions.onRecord(i) }
                        CellBtn(Icons.Default.FileOpen, "import", 46) { actions.onImport(i) }
                    }
                } else if (i == selected) {
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.align(Alignment.BottomCenter).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CellBtn(Icons.Default.Videocam, "rec") { actions.onRecord(i) }
                        CellBtn(Icons.Default.FileOpen, "import") { actions.onImport(i) }
                        CellBtn(Icons.Default.Edit, "edit") { actions.onEdit(i) }
                        CellBtn(Icons.Default.ContentCopy, "duplicate") { actions.onDuplicate(i) }
                        CellBtn(if (c?.muted == true) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "mute") { actions.onMute(i) }
                        CellBtn(Icons.Default.Delete, "clear") { actions.onClear(i) }
                    }
                }
            }
        }
    }
}


