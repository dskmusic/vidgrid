package com.dskmusic.vidgrid.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.composed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dskmusic.vidgrid.R
import com.dskmusic.vidgrid.VidGridApp
import java.util.Locale

fun fmtTime(ms: Long): String {
    val m = ms.coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d.%d", m / 60000, (m / 1000) % 60, (m % 1000) / 100)
}

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Slider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onChange, valueRange = range)
    }
}

/** Muestra de color; al tocarla abre el selector. */
@Composable
fun ColorSwatch(color: Int, size: Int = 36, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color(color))
            .border(2.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable(onClick = onClick),
    )
}

@Composable
fun ColorPickerDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val hsv = remember {
        val a = FloatArray(3); android.graphics.Color.colorToHSV(initial, a); a
    }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val cur = Color.hsv(h, s, v)
    var hex by remember { mutableStateOf(String.format("%06X", initial and 0xFFFFFF)) }
    fun syncHex() { hex = String.format("%06X", cur.toArgb() and 0xFFFFFF) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pick_color)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Canvas(
                    Modifier.fillMaxWidth().height(160.dp).clip(RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            detectTapGestures { o -> s = (o.x / size.width).coerceIn(0f, 1f); v = 1f - (o.y / size.height).coerceIn(0f, 1f); syncHex() }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { c, _ -> s = (c.position.x / size.width).coerceIn(0f, 1f); v = 1f - (c.position.y / size.height).coerceIn(0f, 1f); syncHex() }
                        },
                ) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(h, 1f, 1f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val c = Offset(s * size.width, (1f - v) * size.height)
                    drawCircle(Color.White, 10.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
                    drawCircle(Color.Black, 12.dp.toPx(), c, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
                Box(Modifier.fillMaxWidth().height(32.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 10.dp).clip(RoundedCornerShape(16.dp))) {
                        drawRect(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }), size = Size(size.width, size.height))
                    }
                    Slider(
                        value = h, onValueChange = { h = it; syncHex() }, valueRange = 0f..359.9f,
                        colors = SliderDefaults.colors(activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(cur).border(2.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    OutlinedTextField(
                        value = hex, singleLine = true, label = { Text("HEX") },
                        onValueChange = { t ->
                            val c = t.trim().removePrefix("#").uppercase().take(6)
                            hex = c
                            if (c.length == 6 && c.all { it in "0123456789ABCDEF" }) {
                                val a = FloatArray(3)
                                android.graphics.Color.colorToHSV(0xFF000000.toInt() or c.toInt(16), a)
                                h = a[0]; s = a[1]; v = a[2]
                            }
                        },
                    )
                }
                val recents = VidGridApp.prefs.recents
                if (recents.isNotEmpty()) {
                    Text(stringResource(R.string.recent), style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(recents) { c ->
                            ColorSwatch(c, 32) {
                                val a = FloatArray(3); android.graphics.Color.colorToHSV(c, a)
                                h = a[0]; s = a[1]; v = a[2]; hex = String.format("%06X", c and 0xFFFFFF)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { val c = cur.toArgb(); VidGridApp.prefs.addRecent(c); onPick(c) }) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Muestra de color con su diálogo incorporado. */
@Composable
fun ColorField(label: String, color: Int, onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        ColorSwatch(color) { open = true }
    }
    if (open) ColorPickerDialog(color, { open = false }) { onChange(it); open = false }
}

/** Logo de la app (el icono) con esquinas redondeadas. */
@Composable
fun AppLogo(size: androidx.compose.ui.unit.Dp) {
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_fg), null,
        Modifier.size(size).clip(RoundedCornerShape(size / 4)),
    )
}

/** "VidGrid" grande + "by DSK" pequeño, con tipografía propia y un degradado que fluye por las letras. */
@Composable
fun AppTitle(fontSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, animate: Boolean = true) {
    val shift = if (animate) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "title")
        t.animateFloat(
            0f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(4500, easing = androidx.compose.animation.core.LinearEasing)),
            label = "shift",
        ).value
    } else 0.3f
    val span = with(androidx.compose.ui.platform.LocalDensity.current) { fontSize.toPx() * 7f }
    val colors = listOf(Color(0xFF00E5FF), Color(0xFF7C4DFF), Color(0xFFFF4081), Color(0xFFFFAB40), Color(0xFF00E5FF))
    val brush = Brush.linearGradient(colors, Offset(shift * span, 0f), Offset(shift * span + span, 0f), androidx.compose.ui.graphics.TileMode.Repeated)
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Text(
            "VidGrid",
            style = androidx.compose.ui.text.TextStyle(
                brush = brush, fontSize = fontSize, fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif, letterSpacing = 0.5.sp,
            ),
        )
        Text(
            "by DSK",
            Modifier.padding(start = 6.dp, bottom = (fontSize.value * 0.12f).dp),
            style = androidx.compose.ui.text.TextStyle(
                brush = brush, fontSize = fontSize * 0.42f, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            ),
        )
    }
}



/** Scroll vertical con un pequeño "rebote" al entrar (baja un poco y vuelve) para que el usuario sepa que hay más contenido. */
fun Modifier.hintedScroll(once: BooleanArray? = null, enabled: Boolean = true): Modifier = this.composed {
    val st = androidx.compose.foundation.rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(700)
        // Una sola vez por pantalla ([once]) y nunca con el panel minimizado ([enabled] = false).
        if (!enabled || once?.get(0) == true) return@LaunchedEffect
        if (st.maxValue > 40) {
            once?.set(0, true)
            val d = (st.maxValue / 2).coerceIn(40, 120)
            st.animateScrollTo(d, androidx.compose.animation.core.tween(320))
            st.animateScrollTo(0, androidx.compose.animation.core.tween(380))
        }
    }
    this.verticalScroll(st)
}




