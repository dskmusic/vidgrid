package com.dskmusic.vidgrid.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.dskmusic.vidgrid.data.CardLayer
import com.dskmusic.vidgrid.data.CardSpec
import com.dskmusic.vidgrid.data.Cards
import com.dskmusic.vidgrid.data.Style
import kotlin.math.max
import kotlin.math.min

/** Dibujo con Canvas de las capas de las plantillas (lo usan la GL y las vistas previas del selector). */
object CardText {
    private val fonts = HashMap<String, Typeface>()

    @Synchronized
    fun font(ctx: Context, id: String): Typeface = fonts.getOrPut(id) {
        val (file, wght) = when (id) {
            "poppins" -> "poppins_regular.ttf" to 0
            "poppins_bold" -> "poppins_bold.ttf" to 0
            "montserrat" -> "montserrat.ttf" to 400
            "montserrat_black" -> "montserrat.ttf" to 900
            "playfair" -> "playfair_display.ttf" to 500
            "playfair_bold" -> "playfair_display.ttf" to 800
            "dancing_script" -> "dancing_script.ttf" to 600
            "caveat" -> "caveat.ttf" to 600
            "oswald" -> "oswald.ttf" to 500
            "lora" -> "lora.ttf" to 500
            "shadows" -> "shadows_into_light.ttf" to 0
            "press_start" -> "press_start_2p.ttf" to 0
            else -> "$id.ttf" to 0
        }
        try {
            if (wght > 0) Typeface.Builder(ctx.assets, "fonts/$file").setFontVariationSettings("'wght' $wght").build() ?: Typeface.DEFAULT_BOLD
            else Typeface.createFromAsset(ctx.assets, "fonts/$file")
        } catch (_: Exception) {
            Typeface.DEFAULT_BOLD
        }
    }

    /** Rectángulo liso sin giro ni degradado: se dibuja directamente como quad de color. */
    fun isPlainRect(l: CardLayer) = l.rect && !l.oval && l.rot == 0f && l.cornerRadius == 0f && l.gradient.size < 2

    /** Bitmap (ARGB premultiplicado) de la capa (texto o forma) para un lienzo de w×h, ya girado. */
    fun render(ctx: Context, l: CardLayer, w: Float, h: Float): Bitmap {
        val b = if (l.rect) shape(l, w, h) else text(ctx, l, w, h)
        if (l.rot == 0f) return b
        val m = Matrix().apply { postRotate(l.rot) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { b.recycle() }
    }

    private fun shape(l: CardLayer, w: Float, h: Float): Bitmap {
        val circle = l.oval && l.h == 0f
        val bw = max(2, (if (circle) l.w * min(w, h) else l.w * w).toInt()).coerceAtMost(4096)
        val bh = max(2, (if (circle) l.w * min(w, h) else l.h * h).toInt()).coerceAtMost(4096)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        if (l.gradient.size >= 2) p.shader = LinearGradient(0f, 0f, bw.toFloat(), 0f, l.gradient.toIntArray(), null, Shader.TileMode.CLAMP) else p.color = l.color
        val r = RectF(0f, 0f, bw.toFloat(), bh.toFloat())
        val cv = Canvas(bmp)
        if (l.oval) cv.drawOval(r, p) else {
            val rad = l.cornerRadius * min(bw, bh)
            cv.drawRoundRect(r, rad, rad, p)
        }
        return bmp
    }

    private fun text(ctx: Context, l: CardLayer, w: Float, h: Float): Bitmap {
        val px0 = max(8f, l.size * min(w, h))
        val txt = if (l.upper) l.text.uppercase() else l.text
        val lines = txt.lines()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font(ctx, l.font); textSize = px0; letterSpacing = l.spacing; if (l.italic) textSkewX = -0.22f
        }
        val bgOn = l.bg != 0
        val widest = lines.maxOf { paint.measureText(it) }
        val limit = l.maxW * w - if (bgOn) 2f * l.bgPad * px0 else 0f
        if (widest > limit && limit > 10f) paint.textSize = px0 * limit / widest
        val px = paint.textSize
        val lw = lines.maxOf { paint.measureText(it) }
        val outer = px * (0.25f + l.shadow * 2f + l.stroke)
        val padH = if (bgOn) px * l.bgPad else 0f
        val padV = padH * 0.7f
        val lh = px * l.lineSp
        val bw = (lw + 2 * padH + 2 * outer).toInt().coerceIn(2, 4096)
        val bh = (lh * lines.size + 2 * padV + 2 * outer + px * 0.3f).toInt().coerceIn(2, 4096)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        if (bgOn) {
            val r = RectF(outer, outer, bw - outer, bh - outer)
            val rad = l.bgRadius * r.height()
            cv.drawRoundRect(r, rad, rad, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = l.bg })
        }
        val dy = if (l.shadowDy < 0f) l.shadow * 0.35f else l.shadowDy
        lines.forEachIndexed { i, line ->
            val lwi = paint.measureText(line)
            val x = when (l.align) { 0 -> outer + padH; 2 -> bw - outer - padH - lwi; else -> (bw - lwi) / 2f }
            val y = outer + padV + px * 0.85f + i * lh
            if (l.stroke > 0f) {
                val sp = Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = px * l.stroke; color = l.strokeColor; strokeJoin = Paint.Join.ROUND }
                cv.drawText(line, x, y, sp)
            }
            val fp = Paint(paint)
            if (l.gradient.size >= 2) {
                fp.shader = if (l.gradientAngle == 90f) LinearGradient(0f, y - px, 0f, y, l.gradient.toIntArray(), null, Shader.TileMode.CLAMP)
                else LinearGradient(x, 0f, x + lwi, 0f, l.gradient.toIntArray(), null, Shader.TileMode.CLAMP)
            } else fp.color = l.color
            if (l.shadow > 0f) fp.setShadowLayer(px * l.shadow, l.shadowDx * px, dy * px, if (l.shadowColor != 0) l.shadowColor else 0xCC000000.toInt())
            cv.drawText(line, x, y, fp)
        }
        return bmp
    }

    /** Vista previa estática (estado final) de una plantilla sobre el fondo de la tarjeta, con los textos del usuario. */
    fun preview(ctx: Context, spec: CardSpec, base: Style, w: Int, h: Int, es: Boolean): Bitmap {
        val style = Cards.bgStyle(spec, base)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        if (style.bgType == 1) bg.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), style.bg1, style.bg2, Shader.TileMode.CLAMP) else bg.color = style.bg1
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
        val fw = w.toFloat()
        val fh = h.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (l0 in Cards.layersFor(spec, es)) {
            val l = if (l0.dynamic == "countdown") l0.copy(text = (spec.durationMs / 1000).toString()) else l0
            val cx0 = fw / 2 + l.x * fw
            val cy = fh / 2 + l.y * fh
            if (isPlainRect(l)) {
                p.color = l.color
                cv.drawRect(RectF(cx0 - l.w * fw / 2, cy - l.h * fh / 2, cx0 + l.w * fw / 2, cy + l.h * fh / 2), p)
            } else {
                val b = render(ctx, l, fw, fh)
                val cx = cx0 + if (l.rect) 0f else when (l.align) { 0 -> b.width / 2f; 2 -> -b.width / 2f; else -> 0f }
                cv.drawBitmap(b, cx - b.width / 2f, cy - b.height / 2f, p)
                b.recycle()
            }
        }
        return out
    }
}
