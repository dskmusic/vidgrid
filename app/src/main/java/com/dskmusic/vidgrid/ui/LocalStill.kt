package com.dskmusic.vidgrid.ui

import android.graphics.Bitmap
import android.graphics.Movie
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.dskmusic.vidgrid.data.MediaUtil
import java.io.File
import kotlin.math.max

/** Imagen o GIF de una celda mostrado como guía en la pantalla de grabación (recortado a cubrir, como en el mosaico). [restart] reinicia el GIF. */
@Composable
fun LocalStill(file: File, kind: Int, restart: Int, modifier: Modifier = Modifier.fillMaxSize()) {
    val bmp = remember(file) { MediaUtil.loadBitmap(file, 720) }
    val movie = remember(file, kind) { if (kind == 2) try { Movie.decodeFile(file.path) } catch (_: Exception) { null } else null }
    val frame = remember(movie) { movie?.takeIf { it.width() > 0 && it.height() > 0 }?.let { Bitmap.createBitmap(it.width(), it.height(), Bitmap.Config.ARGB_8888) } }
    var t by remember(restart) { mutableLongStateOf(0L) }
    LaunchedEffect(movie, restart) {
        if (movie != null) {
            var s = -1L
            while (true) androidx.compose.runtime.withFrameNanos { n -> if (s < 0) s = n; t = (n - s) / 1_000_000L }
        }
    }
    Canvas(modifier) {
        val tt = t
        val src: Bitmap? = if (movie != null && frame != null) {
            frame.eraseColor(0)
            movie.setTime((tt % max(1, movie.duration())).toInt())
            movie.draw(android.graphics.Canvas(frame), 0f, 0f)
            frame
        } else bmp
        src?.let { b ->
            val sc = max(size.width / b.width, size.height / b.height)
            val dw = (b.width * sc).toInt().coerceAtLeast(1)
            val dh = (b.height * sc).toInt().coerceAtLeast(1)
            clipRect(0f, 0f, size.width, size.height) {
                drawImage(b.asImageBitmap(), dstOffset = IntOffset(((size.width - dw) / 2).toInt(), ((size.height - dh) / 2).toInt()), dstSize = IntSize(dw, dh))
            }
        }
    }
}
