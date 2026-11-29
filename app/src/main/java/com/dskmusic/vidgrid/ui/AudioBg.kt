package com.dskmusic.vidgrid.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.dskmusic.vidgrid.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.sin

/** Fondo de una celda de solo audio: [mode] 0 color, 1 degradado, 2 imagen de la galería. */
data class BgSpec(
    val mode: Int = 1,
    val c1: Int = 0xFF1B1B3A.toInt(),
    val c2: Int = 0xFF693668.toInt(),
    val angle: Float = 45f,
    val uri: Uri? = null,
)

/** Color o degradado cuadrado (la celda lo recorta como cualquier imagen). Para el modo imagen se usa el archivo importado, no esto. */
fun renderBg(s: BgSpec, size: Int): Bitmap {
    val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = s.c1
    if (s.mode == 1) {
        val r = size / 2f
        val a = Math.toRadians(s.angle.toDouble())
        val dx = (cos(a) * r).toFloat()
        val dy = (sin(a) * r).toFloat()
        paint.shader = LinearGradient(r - dx, r - dy, r + dx, r + dy, s.c1, s.c2, Shader.TileMode.CLAMP)
    }
    Canvas(b).drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    return b
}

private fun previewBitmap(ctx: Context, s: BgSpec): Bitmap? {
    if (s.mode != 2) return renderBg(s, 256)
    val u = s.uri ?: return null
    return try {
        ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 }) }
    } catch (_: Exception) { null }
}

@Composable
fun BgPreview(spec: BgSpec, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, spec) { value = withContext(Dispatchers.IO) { previewBitmap(ctx, spec)?.asImageBitmap() } }
    bmp?.let { Image(it, null, modifier, contentScale = ContentScale.Crop) }
}

@Composable
fun BgPicker(spec: BgSpec, enabled: Boolean = true, onChange: (BgSpec) -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) onChange(spec.copy(mode = 2, uri = u)) }
    val req = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(R.string.bg_color, R.string.bg_gradient, R.string.bg_image).forEachIndexed { m, r ->
                FilterChip(
                    spec.mode == m, { if (m == 2 && spec.uri == null) pick.launch(req) else onChange(spec.copy(mode = m)) },
                    { Text(stringResource(r), maxLines = 1, softWrap = false) }, enabled = enabled,
                )
            }
        }
        if (spec.mode < 2) ColorField(stringResource(R.string.color), spec.c1) { onChange(spec.copy(c1 = it)) }
        if (spec.mode == 1) {
            ColorField(stringResource(R.string.color) + " 2", spec.c2) { onChange(spec.copy(c2 = it)) }
            LabeledSlider(stringResource(R.string.bg_angle), spec.angle, 0f..360f, "${spec.angle.toInt()}°") { onChange(spec.copy(angle = it)) }
        }
        if (spec.mode == 2) OutlinedButton({ pick.launch(req) }, enabled = enabled) { Text(stringResource(R.string.pick_image)) }
    }
}
