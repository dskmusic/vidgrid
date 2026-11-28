package com.dskmusic.vidgrid.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import kotlin.random.Random

/** Aproximación por CPU de los filtros GLSL, solo para las miniaturas del selector de filtros. */
object FilterPreview {
    private fun cm(vararg v: Float) = ColorMatrixColorFilter(ColorMatrix(v))

    fun apply(src: Bitmap, f: Int): Bitmap {
        val w = src.width
        val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        when (f) {
            1 -> p.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            2 -> p.colorFilter = cm(.393f, .769f, .189f, 0f, 0f, .349f, .686f, .168f, 0f, 0f, .272f, .534f, .131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            3 -> p.colorFilter = cm(.63f, .22f, .06f, 0f, 14f, .1f, .55f, .06f, 0f, 8f, .08f, .13f, .42f, 0f, 4f, 0f, 0f, 0f, 1f, 0f)
            4 -> p.colorFilter = cm(1.1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, .85f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            5 -> p.colorFilter = cm(.85f, 0f, 0f, 0f, 0f, 0f, .98f, 0f, 0f, 0f, 0f, 0f, 1.15f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)
            6 -> p.colorFilter = cm(1.5f, 0f, 0f, 0f, -64f, 0f, 1.5f, 0f, 0f, -64f, 0f, 0f, 1.5f, 0f, -64f, 0f, 0f, 0f, 1f, 0f)
            12 -> p.colorFilter = cm(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)
        }
        when (f) {
            7 -> {
                c.drawBitmap(src, 0f, 0f, p)
                val g = Paint().apply { shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) * 0.7f, intArrayOf(0x00000000, 0xCC000000.toInt()), floatArrayOf(0.35f, 1f), Shader.TileMode.CLAMP) }
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), g)
            }
            8 -> {
                val s = Bitmap.createScaledBitmap(src, maxOf(w / 10, 2), maxOf(h / 10, 2), true)
                c.drawBitmap(s, null, Rect(0, 0, w, h), p)
            }
            9 -> {
                val s = Bitmap.createScaledBitmap(src, maxOf(w / 14, 2), maxOf(h / 14, 2), false)
                c.drawBitmap(s, null, Rect(0, 0, w, h), Paint())   // sin filtro: píxeles nítidos
            }
            10 -> {
                val rnd = Random(7)
                c.drawBitmap(src, 0f, 0f, p)
                val r = Paint().apply { colorFilter = cm(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, .5f, 0f); xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.ADD) }
                c.drawBitmap(src, 3f, 0f, r)
                repeat(5) {
                    val y = rnd.nextInt(0, h - 6); val hh = rnd.nextInt(3, h / 8 + 4); val dx = rnd.nextInt(-14, 14)
                    c.drawBitmap(src, Rect(0, y, w, minOf(y + hh, h)), Rect(dx, y, w + dx, minOf(y + hh, h)), p)
                }
            }
            11 -> {
                c.drawBitmap(src, Rect(0, 0, w / 2, h), Rect(0, 0, w / 2, h), p)
                c.save(); c.scale(-1f, 1f, w / 2f, 0f)
                c.drawBitmap(src, Rect(0, 0, w / 2, h), Rect(0, 0, w / 2, h), p)
                c.restore()
            }
            else -> c.drawBitmap(src, 0f, 0f, p)
        }
        return out
    }
}
