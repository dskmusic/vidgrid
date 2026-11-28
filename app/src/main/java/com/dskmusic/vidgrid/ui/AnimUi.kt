package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.data.Style
import com.dskmusic.vidgrid.render.CellAnim

/** Tipos de animación: 0 entrada, 1 bucle, 2 salida. */
private fun countOf(kind: Int) = when (kind) { 0 -> CellAnim.ENTRY_COUNT; 1 -> CellAnim.LOOP_COUNT; else -> CellAnim.OUT_COUNT }

/** Mosaico de muestra 2×2 que reproduce de verdad la animación elegida (en bucle) con la misma función que el render. */
@Composable
fun CellAnimPreview(kind: Int, id: Int, base: Style, modifier: Modifier = Modifier) {
    val s = base.copy(
        anim = if (kind == 0) id else 0, animLoop = if (kind == 1) id else 0, animOut = if (kind == 2) id else 0,
        animDur = 600, stagger = 120,
    )
    val contentMs = 1700L
    val cycle = if (kind == 1) 6283L else contentMs + 500L
    var t by remember { mutableLongStateOf(0L) }
    LaunchedEffect(kind, id) {
        var start = -1L
        while (true) androidx.compose.runtime.withFrameNanos { n -> if (start < 0) start = n; t = ((n - start) / 1_000_000L) % cycle }
    }
    val cols = listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF), Color(0xFFFF4081), Color(0xFFFFAB40))
    Canvas(modifier.background(Color(0xFF15151B))) {
        val g = size.width * 0.06f
        val cw = (size.width - 3 * g) / 2
        val ch = (size.height - 3 * g) / 2
        for (i in 0 until 4) {
            val pose = CellAnim.pose(s, i, 4, t, contentMs, true)
            if (pose.alpha <= 0.01f) continue
            val cx = g + (i % 2) * (cw + g) + cw / 2 + pose.dx * size.width
            val cy = g + (i / 2) * (ch + g) + ch / 2 + pose.dy * size.height
            val w = cw * pose.sx
            val h = ch * pose.sy
            rotate(Math.toDegrees(pose.rot.toDouble()).toFloat(), Offset(cx, cy)) {
                clipRect(cx - w / 2, cy - h / 2, cx - w / 2 + w * pose.rx, cy - h / 2 + h * pose.ry) {
                    drawRoundRect(cols[i].copy(alpha = pose.alpha), Offset(cx - w / 2, cy - h / 2), Size(w, h), CornerRadius(size.width * 0.04f))
                }
            }
        }
    }
}

/** Fila "nombre actual + Elegir…" que abre la lista a pantalla completa con las animaciones reproduciéndose. */
@Composable
fun AnimPickerRow(title: Int, kind: Int, selected: Int, base: Style, onPick: (Int) -> Unit) {
    val names = stringArrayResource(when (kind) { 0 -> R.array.anim_in_names; 1 -> R.array.anim_loop_names; else -> R.array.anim_out_names })
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CellAnimPreview(kind, selected, base, Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)))
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(names.getOrElse(selected) { "" }, style = MaterialTheme.typography.titleSmall)
        }
        OutlinedButton({ open = true }) { Text(stringResource(R.string.choose)) }
    }
    if (open) {
        Dialog({ open = false }, DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(Modifier.systemBarsPadding()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BackButton { open = false }
                        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                    }
                    LazyVerticalGrid(
                        GridCells.Adaptive(100.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        itemsIndexed(List(countOf(kind)) { it }) { _, id ->
                            Column(Modifier.clickable { onPick(id); open = false }, horizontalAlignment = Alignment.CenterHorizontally) {
                                CellAnimPreview(
                                    kind, id, base,
                                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                                        .then(if (id == selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier),
                                )
                                Text(names.getOrElse(id) { "" }, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.fillMaxWidthFraction(f: Float) = this.then(Modifier.fillMaxWidth(f))

