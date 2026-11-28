package com.dskmusic.vidgrid.render

import android.graphics.Bitmap
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.view.Surface
import com.dskmusic.vidgrid.data.MediaUtil
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * Fuente de una celda que es una imagen fija (kind 1) o un GIF animado (kind 2): se dibuja con Canvas en la Surface de la
 * celda, que llega a la GL como un fotograma más (igual que un vídeo).
 */
class StillFeeder(file: File, val kind: Int) {
    private var bmp: Bitmap? = null
    private var movie: Movie? = null
    var bufW = 1
    var bufH = 1
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private var frame: Bitmap? = null

    init {
        var w = 1
        var h = 1
        if (kind == 2) movie = Movie.decodeFile(file.path)?.also { w = it.width().coerceAtLeast(1); h = it.height().coerceAtLeast(1) }
        if (movie == null) bmp = MediaUtil.loadBitmap(file, 1280)?.also { w = it.width; h = it.height }
        val s = min(1f, 1280f / max(w, h))
        bufW = max(2, (w * s).toInt())
        bufH = max(2, (h * s).toInt())
    }

    /** Dibuja la imagen (o el fotograma del GIF en [tMs]) en la superficie. */
    fun draw(surface: Surface, tMs: Long) {
        val c = try { surface.lockCanvas(null) } catch (_: Exception) { null } ?: return
        try {
            c.drawColor(0, PorterDuff.Mode.CLEAR)
            val m = movie
            if (m != null) {
                val d = max(1, m.duration())
                // Se compone el fotograma a su tamaño original y se escala con filtro (más nítido que escalar el Movie).
                val fb = frame ?: Bitmap.createBitmap(max(1, m.width()), max(1, m.height()), Bitmap.Config.ARGB_8888).also { frame = it }
                fb.eraseColor(0)
                m.setTime((tMs % d).toInt())
                m.draw(android.graphics.Canvas(fb), 0f, 0f)
                c.drawBitmap(fb, null, Rect(0, 0, c.width, c.height), paint)
            } else bmp?.let { c.drawBitmap(it, null, Rect(0, 0, c.width, c.height), paint) }
        } finally {
            surface.unlockCanvasAndPost(c)
        }
    }
}

