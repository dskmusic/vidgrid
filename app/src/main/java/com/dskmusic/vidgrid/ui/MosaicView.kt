package com.dskmusic.vidgrid.ui

import android.graphics.RectF
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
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
        if (size.width > 0) overlay(Geometry.cellRects(p, size.width.toFloat(), size.height.toFloat()), size)
    }
}

/** Overlay del editor: toque en celda, arrastre largo para intercambiar, "+" en celdas vacías y número de celda. */
/** Acciones que aparecen dentro de cada celda del preview. */
class CellActions(
    val onRecord: (Int) -> Unit, val onImport: (Int) -> Unit, val onEdit: (Int) -> Unit, val onClear: (Int) -> Unit,
    val onDuplicate: (Int) -> Unit, val onMute: (Int) -> Unit, val onDecorate: (Int) -> Unit,
)

@Composable
private fun CellBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, size: Int = 38,
    bg: Color = Color.Black.copy(alpha = 0.62f), onClick: () -> Unit,
) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(bg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, Modifier.size((size * 0.55f).dp), tint = Color.White) }
}

/**
 * Overlay del editor (pestaña Celdas): toque para seleccionar y los botones dentro de cada celda (vaciar en rojo arriba a la
 * derecha, el resto repartidos abajo). Modo normal: arrastre largo para intercambiar celdas. Modo libre ([free]): arrastrar una
 * celda la mueve, pellizcar la redimensiona y se pueden montar unas sobre otras (el orden de capas se elige en el panel).
 */
@Composable
fun CellOverlay(
    p: Project, rects: List<RectF>, canvas: androidx.compose.ui.unit.IntSize, selected: Int, actions: CellActions, free: Boolean,
    onRect: (Int, List<Float>) -> Unit, onTap: (Int) -> Unit, onSwap: (Int, Int) -> Unit,
) {
    val d = LocalDensity.current
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragTo by remember { mutableIntStateOf(-1) }
    // Estado actualizado: si los rects/callbacks cambian durante un gesto (p. ej. al reproducir), el gesto no se reinicia.
    val rectsNow by rememberUpdatedState(rects)
    val pNow by rememberUpdatedState(p)
    val selNow by rememberUpdatedState(selected)
    val tapNow by rememberUpdatedState(onTap)
    val swapNow by rememberUpdatedState(onSwap)
    val rectNow by rememberUpdatedState(onRect)
    // La celda de más arriba (según z) que contiene el punto.
    fun hit(o: Offset): Int = com.dskmusic.vidgrid.render.Geometry.order(pNow).asReversed().firstOrNull { i ->
        rectsNow.getOrNull(i)?.let { o.x >= it.left && o.x <= it.right && o.y >= it.top && o.y <= it.bottom } == true
    } ?: -1
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { o -> hit(o).takeIf { it >= 0 }?.let(tapNow) } }
            .pointerInput(free) {
                if (free) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val i = selNow
                        val r = rectsNow.getOrNull(i) ?: return@detectTransformGestures
                        val cw = canvas.width.toFloat().coerceAtLeast(1f)
                        val ch = canvas.height.toFloat().coerceAtLeast(1f)
                        val nw = (r.width() * zoom).coerceIn(cw * 0.1f, cw * 1.5f)
                        val nh = (r.height() * zoom).coerceIn(ch * 0.1f, ch * 1.5f)
                        val cx = (r.centerX() + pan.x).coerceIn(0f, cw)
                        val cy = (r.centerY() + pan.y).coerceIn(0f, ch)
                        rectNow(i, listOf((cx - nw / 2) / cw, (cy - nh / 2) / ch, (cx + nw / 2) / cw, (cy + nh / 2) / ch))
                    }
                } else {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o -> dragFrom = hit(o); dragTo = dragFrom },
                        onDrag = { c, _ -> dragTo = hit(c.position) },
                        onDragEnd = { if (dragFrom >= 0 && dragTo >= 0 && dragFrom != dragTo) swapNow(dragFrom, dragTo); dragFrom = -1; dragTo = -1 },
                        onDragCancel = { dragFrom = -1; dragTo = -1 },
                    )
                }
            },
    ) {
        // Las barras de botones se dibujan por encima de todas las celdas: primero las celdas (en orden de capas), luego la seleccionada.
        val order = com.dskmusic.vidgrid.render.Geometry.order(p).let { o -> if (selected in o) o.filter { it != selected } + selected else o }
        order.forEach { i ->
            val r = rects.getOrNull(i) ?: return@forEach
            val c = p.cells.getOrNull(i)
            val has = c?.hasMedia == true
            val hot = i == selected || (!free && (i == dragFrom || (i == dragTo && dragFrom >= 0)))
            val wDp = with(d) { r.width().toDp() }
            // En celdas estrechas los botones se hacen más pequeños y se reparten en dos filas.
            val narrow = wDp < 230.dp
            val btn = if (narrow) 30 else 38
            Box(
                Modifier.offset { IntOffset(r.left.roundToInt(), r.top.roundToInt()) }
                    .size(wDp, with(d) { r.height().toDp() })
                    .then(if (hot) Modifier.border(3.dp, accent, RoundedCornerShape(6.dp)) else Modifier),
            ) {
                Text(
                    "${i + 1}", color = Color.White, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp),
                )
                if (!has) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CellBtn(Icons.Default.Videocam, "rec", 46) { actions.onRecord(i) }
                        CellBtn(Icons.Default.FileOpen, "import", 46) { actions.onImport(i) }
                    }
                } else if (i == selected && !free) {
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) {
                        CellBtn(Icons.Default.Delete, "clear", btn, Color(0xE6E53935)) { actions.onClear(i) }
                    }
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly, verticalArrangement = Arrangement.spacedBy(6.dp),
                        maxItemsInEachRow = if (narrow) 3 else 6,
                    ) {
                        CellBtn(Icons.Default.Videocam, "rec", btn) { actions.onRecord(i) }
                        CellBtn(Icons.Default.FileOpen, "import", btn) { actions.onImport(i) }
                        CellBtn(Icons.Default.Edit, "edit", btn) { actions.onEdit(i) }
                        CellBtn(Icons.Default.AutoAwesome, "decorate", btn) { actions.onDecorate(i) }
                        CellBtn(Icons.Default.ContentCopy, "duplicate", btn) { actions.onDuplicate(i) }
                        CellBtn(if (c?.muted == true) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "mute", btn) { actions.onMute(i) }
                    }
                }
            }
        }
    }
}
