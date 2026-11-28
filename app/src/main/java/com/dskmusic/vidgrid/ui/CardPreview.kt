package com.dskmusic.vidgrid.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.dskmusic.vidgrid.data.CardLayer
import com.dskmusic.vidgrid.data.CardSpec
import com.dskmusic.vidgrid.data.Cards
import com.dskmusic.vidgrid.data.Style
import com.dskmusic.vidgrid.render.CardAnim
import com.dskmusic.vidgrid.render.CardText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Entry(val layer: CardLayer, val img: ImageBitmap?)

/**
 * Vista previa ANIMADA de una pantalla de plantilla (en bucle), dibujada con Compose a partir de las mismas poses que usa el
 * render GL, con el fondo de la tarjeta y los textos del usuario. [restart] cambia para reiniciar la animación.
 */
@Composable
fun CardAnimPreview(spec: CardSpec, base: Style, es: Boolean, modifier: Modifier = Modifier, restart: Int = 0) {
    val ctx = LocalContext.current
    BoxWithConstraints(modifier) {
        val wpx = constraints.maxWidth
        val hpx = constraints.maxHeight
        val entries by produceState<List<Entry>>(emptyList(), spec.template, spec.texts, wpx, hpx) {
            value = withContext(Dispatchers.Default) {
                Cards.layersFor(spec, es).map { l0 ->
                    val l = if (l0.dynamic == "countdown") l0.copy(text = (spec.durationMs / 1000).toString()) else l0
                    Entry(l, if (CardText.isPlainRect(l)) null else CardText.render(ctx, l, wpx.toFloat(), hpx.toFloat()).asImageBitmap())
                }
            }
        }
        var t by remember { mutableLongStateOf(0L) }
        LaunchedEffect(spec.template, spec.durationMs, restart) {
            var start = -1L
            while (true) {
                androidx.compose.runtime.withFrameNanos { n ->
                    if (start < 0) start = n
                    t = ((n - start) / 1_000_000L) % (spec.durationMs + 900L)
                }
            }
        }
        val style = Cards.bgStyle(spec, base)
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (style.bgType == 1) {
                val a = Math.toRadians(style.bgAngle.toDouble())
                val dx = Math.cos(a).toFloat() * w / 2
                val dy = -Math.sin(a).toFloat() * h / 2
                val cols = if (style.bg3On) listOf(Color(style.bg1), Color(style.bg2), Color(style.bg3)) else listOf(Color(style.bg1), Color(style.bg2))
                drawRect(Brush.linearGradient(cols, Offset(w / 2 - dx, h / 2 - dy), Offset(w / 2 + dx, h / 2 + dy)))
            } else drawRect(Color(style.bg1))
            val total = spec.durationMs.toFloat()
            for (en in entries) {
                val l = en.layer
                val plain = en.img == null
                var qw = if (plain) l.w * w else en.img!!.width.toFloat()
                var qh = if (plain) l.h * h else en.img!!.height.toFloat()
                val ps = CardAnim.pose(l, t, true, w, h, total, qw, qh) ?: continue
                qw *= ps.scale
                qh *= ps.scale
                val cx = w / 2f + l.x * w + ps.dx + if (l.rect) 0f else when (l.align) { 0 -> qw / 2f; 2 -> -qw / 2f; else -> 0f }
                val cy = h / 2f + l.y * h + ps.dy
                val left = cx - qw / 2f
                val top = cy - qh / 2f
                val sw = qw * ps.rx
                val sh = qh * ps.ry
                val sx = if (ps.centerX) left + (qw - sw) / 2f else left
                val sy = if (ps.centerY) top + (qh - sh) / 2f else top
                clipRect(sx, sy, sx + sw, sy + sh) {
                    if (plain) drawRect(Color(l.color).copy(alpha = Color(l.color).alpha * ps.alpha), Offset(left, top), Size(qw, qh))
                    else drawImage(en.img!!, dstOffset = IntOffset(left.toInt(), top.toInt()), dstSize = IntSize(qw.toInt().coerceAtLeast(1), qh.toInt().coerceAtLeast(1)), alpha = ps.alpha)
                }
            }
        }
    }
}
