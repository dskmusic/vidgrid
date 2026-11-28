package com.dskmusic.vidgrid.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.opengl.Matrix
import com.dskmusic.vidgrid.data.CardLayer
import com.dskmusic.vidgrid.data.CardSpec
import com.dskmusic.vidgrid.data.Cards
import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.Layouts
import com.dskmusic.vidgrid.data.MAX_CELLS
import com.dskmusic.vidgrid.data.Project
import com.dskmusic.vidgrid.data.Style
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object Geometry {
    /** Rectángulos de las celdas en píxeles (y hacia abajo) aplicando margen exterior y separación. */
    fun cellRects(layoutId: String, s: Style, w: Float, h: Float): List<RectF> {
        val m = s.margin * w / 1000f
        val g = s.gap * w / 1000f
        val aw = w - 2 * m
        val ah = h - 2 * m
        return Layouts.byId(layoutId).rects.map { f ->
            RectF(
                m + f[0] * aw + if (f[0] > 0.001f) g / 2 else 0f,
                m + f[1] * ah + if (f[1] > 0.001f) g / 2 else 0f,
                m + f[2] * aw - if (f[2] < 0.999f) g / 2 else 0f,
                m + f[3] * ah - if (f[3] < 0.999f) g / 2 else 0f,
            )
        }
    }
}

/** Animación de entrada: devuelve (alpha, escala, desplazamiento vertical como fracción del alto). */
private fun entryAnim(s: Style, i: Int, tMs: Long, animate: Boolean): FloatArray {
    if (!animate || s.anim == 0) return floatArrayOf(1f, 1f, 0f)
    val p = ((tMs - i.toLong() * s.stagger) / 600f).coerceIn(0f, 1f)
    val e = 1f - (1f - p) * (1f - p) * (1f - p)
    return when (s.anim) {
        1 -> floatArrayOf(e, 1f, 0f)
        2 -> floatArrayOf(e, 1f, (1f - e) * 0.25f)
        else -> floatArrayOf(e, 0.5f + 0.5f * e, 0f)
    }
}

/**
 * Compositor del mosaico (hilo GL). Lo usan la vista previa (GLSurfaceView) y la exportación (EGL del codificador).
 * El host rellena [oesTex] con SurfaceTextures, [st] (matriz de cada una), [vw]/[vh] (tamaño del vídeo) y [has].
 */
class MosaicGl(private val ctx: Context) {
    private var cellProg = 0
    private var flatProg = 0
    val oesTex = IntArray(MAX_CELLS)
    val st = Array(MAX_CELLS) { FloatArray(16).also { Matrix.setIdentityM(it, 0) } }
    @Volatile var vw = IntArray(MAX_CELLS)
    @Volatile var vh = IntArray(MAX_CELLS)
    @Volatile var has = BooleanArray(MAX_CELLS)

    private val locs = HashMap<String, Int>()
    private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)); position(0)
    }

    private var bgKey: String? = null
    private var bgTex = 0
    private var bgW = 1
    private var bgH = 1
    private var titleKey: String? = null
    private var titleTex = 0
    private var titleW = 1
    private var titleH = 1

    private fun asset(n: String) = ctx.assets.open("shaders/$n").bufferedReader().use { it.readText() }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "Shader: " + GLES20.glGetShaderInfoLog(s) }
        return s
    }

    private fun link(vs: String, fs: String): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "Link: " + GLES20.glGetProgramInfoLog(p) }
        return p
    }

    /** Llamar con el contexto GL actual. */
    fun init() {
        val vs = asset("quad.vert")
        cellProg = link(vs, asset("cell.frag"))
        flatProg = link(vs, asset("flat.frag"))
        locs.clear()
        GLES20.glGenTextures(MAX_CELLS, oesTex, 0)
        for (t in oesTex) {
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, t)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        bgKey = null; bgTex = 0; titleKey = null; titleTex = 0
        cardTex.clear()
    }

    private fun u(prog: Int, n: String) = locs.getOrPut("$prog:$n") { GLES20.glGetUniformLocation(prog, n) }

    private fun setRect(prog: Int, l: Float, t: Float, r: Float, b: Float, w: Float, h: Float) {
        GLES20.glUniform4f(u(prog, "uRect"), l / w * 2 - 1, 1 - b / h * 2, r / w * 2 - 1, 1 - t / h * 2)
    }

    private fun strip(prog: Int) {
        val a = GLES20.glGetAttribLocation(prog, "aPos")
        GLES20.glEnableVertexAttribArray(a)
        GLES20.glVertexAttribPointer(a, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glDisableVertexAttribArray(a)
    }

    private fun color(loc: Int, c: Int, aMul: Float = 1f) =
        GLES20.glUniform4f(loc, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f, (c ushr 24) / 255f * aMul)

    fun draw(w: Int, h: Int, p: Project, dir: File, timeMs: Long, animate: Boolean) {
        val fw = w.toFloat()
        val fh = h.toFloat()
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)

        // Fases: intro (tarjeta) · mosaico · salida (tarjeta). En pausa, la tarjeta solo se ve si el cabezal está dentro de ella.
        val intro = p.introMs
        val outroStart = intro + p.contentMs
        if (intro > 0 && timeMs < intro && (animate || timeMs > 0)) { drawCard(p.intro, p, dir, timeMs, animate, fw, fh); return }
        if (p.outroMs > 0 && timeMs >= outroStart && (animate || timeMs > outroStart)) { drawCard(p.outro, p, dir, timeMs - outroStart, animate, fw, fh); return }
        val t = (timeMs - intro).coerceAtLeast(0L)
        drawBackground(p.style, dir, fw, fh)
        val rects = Geometry.cellRects(p.layout, p.style, fw, fh)
        for (i in rects.indices) drawCell(i, p.cells.getOrNull(i) ?: Cell(), rects[i], p.style, fw, fh, t, animate)
        drawTitle(p, fw, fh)
    }

    private fun drawBackground(s: Style, dir: File, w: Float, h: Float) {
        GLES20.glUseProgram(flatProg)
        setRect(flatProg, 0f, 0f, w, h, w, h)
        var mode = s.bgType
        if (mode == 2 && !bindBgImage(s.bgImage, dir)) mode = 0
        GLES20.glUniform1f(u(flatProg, "uAlpha"), 1f)
        GLES20.glUniform1i(u(flatProg, "uMode"), mode)
        color(u(flatProg, "uC1"), s.bg1)
        color(u(flatProg, "uC2"), s.bg2)
        color(u(flatProg, "uC3"), s.bg3)
        GLES20.glUniform1f(u(flatProg, "uUse3"), if (s.bg3On) 1f else 0f)
        val a = Math.toRadians(s.bgAngle.toDouble())
        GLES20.glUniform2f(u(flatProg, "uDir"), Math.cos(a).toFloat(), Math.sin(a).toFloat())
        val ia = bgW.toFloat() / bgH
        val ca = w / h
        if (ia > ca) GLES20.glUniform2f(u(flatProg, "uCrop"), ca / ia, 1f) else GLES20.glUniform2f(u(flatProg, "uCrop"), 1f, ia / ca)
        GLES20.glUniform1i(u(flatProg, "uImg"), 1)
        strip(flatProg)
    }

    private fun newTex(bmp: Bitmap): Int {
        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        return t[0]
    }

    private fun bindBgImage(name: String?, dir: File): Boolean {
        if (name == null) return false
        val f = File(dir, name)
        val key = "${f.path}:${f.lastModified()}"
        if (key != bgKey) {
            if (bgTex != 0) GLES20.glDeleteTextures(1, intArrayOf(bgTex), 0)
            bgTex = 0
            bgKey = key
            try {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, o)
                var ss = 1
                while (max(o.outWidth, o.outHeight) / ss > 2048) ss *= 2
                val bmp = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = ss })
                if (bmp != null) {
                    bgW = bmp.width; bgH = bmp.height
                    bgTex = newTex(bmp)
                    bmp.recycle()
                }
            } catch (_: Throwable) {
            }
        }
        if (bgTex == 0) return false
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bgTex)
        return true
    }

    private fun drawCell(i: Int, c: Cell, r: RectF, s: Style, w: Float, h: Float, tMs: Long, animate: Boolean) {
        val an = entryAnim(s, i, tMs, animate)
        if (an[0] <= 0.001f) return
        val sw = r.width() * an[1]
        val sh = r.height() * an[1]
        val cx = r.centerX()
        val cy = r.centerY() + an[2] * h
        val glowSz = when (s.shadow) { 1 -> w * 0.025f; 2 -> w * 0.035f; else -> 0f }
        val glowOff = if (s.shadow == 1) w * 0.008f else 0f
        val pad = glowSz + glowOff + 2f
        val pr = cellProg
        GLES20.glUseProgram(pr)
        setRect(pr, cx - sw / 2 - pad, cy - sh / 2 - pad, cx + sw / 2 + pad, cy + sh / 2 + pad, w, h)
        GLES20.glUniform2f(u(pr, "uQuadPx"), sw + 2 * pad, sh + 2 * pad)
        GLES20.glUniform2f(u(pr, "uCellPx"), sw, sh)

        val odd = c.rot % 2 == 1
        val vww = if (vw[i] > 0) vw[i] else 16
        val vhh = if (vh[i] > 0) vh[i] else 9
        val disp = if (odd) vhh.toFloat() / vww else vww.toFloat() / vhh
        val ca = sw / sh
        val cropX = if (disp > ca) ca / disp else 1f
        val cropY = if (disp > ca) 1f else disp / ca
        val zoom = max(1f, c.zoom)
        GLES20.glUniform2f(u(pr, "uCrop"), cropX, cropY)
        GLES20.glUniform3f(u(pr, "uXf"), zoom, c.panX * (1f - cropX / zoom) / 2f, c.panY * (1f - cropY / zoom) / 2f)
        GLES20.glUniform2f(u(pr, "uFlip"), if (c.flipH) -1f else 1f, if (c.flipV) -1f else 1f)
        GLES20.glUniform1f(u(pr, "uRot"), (c.rot and 3).toFloat())
        GLES20.glUniform1i(u(pr, "uFilter"), c.filter)
        GLES20.glUniform4f(u(pr, "uAdj"), c.brightness, c.contrast, c.saturation, c.sharpness)
        GLES20.glUniform1f(u(pr, "uTime"), tMs / 1000f)
        GLES20.glUniform1f(u(pr, "uHas"), if (has[i] && c.hasMedia) 1f else 0f)
        GLES20.glUniform2f(u(pr, "uTexel"), 1f / vww, 1f / vhh)
        GLES20.glUniform1f(u(pr, "uRadius"), s.radius * w / 1000f * an[1])
        val bw = if (c.borderOverride) c.borderW else s.border
        val bc = if (c.borderOverride) c.borderColor else s.borderColor
        GLES20.glUniform1f(u(pr, "uBorder"), bw * w / 1000f)
        color(u(pr, "uBorderColor"), bc)
        when (s.shadow) {
            1 -> GLES20.glUniform4f(u(pr, "uGlow"), 0f, 0f, 0f, 0.55f)
            2 -> color(u(pr, "uGlow"), s.glowColor, 0.9f)
            else -> GLES20.glUniform4f(u(pr, "uGlow"), 0f, 0f, 0f, 0f)
        }
        GLES20.glUniform2f(u(pr, "uGlowP"), max(glowSz, 1f), glowOff)
        GLES20.glUniform1f(u(pr, "uAlpha"), an[0])

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex[i])
        GLES20.glUniform1i(u(pr, "uTex"), 0)
        GLES20.glUniformMatrix4fv(u(pr, "uSt"), 1, false, st[i], 0)
        strip(pr)
    }

    private fun drawTitle(p: Project, w: Float, h: Float) {
        if (p.title.isBlank()) return
        val px = max(8f, p.titleSize / 100f * h)
        val key = "${p.title}|${p.titleColor}|$px|${p.titleFont}"
        if (key != titleKey) {
            if (titleTex != 0) GLES20.glDeleteTextures(1, intArrayOf(titleTex), 0)
            titleKey = key
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = px
                color = p.titleColor
                typeface = when (p.titleFont) {
                    1 -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                    2 -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    3 -> Typeface.create("cursive", Typeface.BOLD)
                    4 -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
                    else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                setShadowLayer(px * 0.12f, 0f, 0f, 0xCC000000.toInt())
            }
            val lines = p.title.lines()
            val pad = px * 0.4f
            val lh = paint.fontSpacing
            val bw = (lines.maxOf { paint.measureText(it) } + 2 * pad).toInt().coerceIn(2, 4096)
            val bh = (lh * lines.size + 2 * pad).toInt().coerceIn(2, 4096)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bmp)
            lines.forEachIndexed { i, l ->
                cv.drawText(l, (bw - paint.measureText(l)) / 2f, pad - paint.fontMetrics.ascent + i * lh, paint)
            }
            titleW = bw; titleH = bh
            titleTex = newTex(bmp)
            bmp.recycle()
        }
        GLES20.glUseProgram(flatProg)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, titleTex)
        GLES20.glUniform1f(u(flatProg, "uAlpha"), 1f)
        GLES20.glUniform1i(u(flatProg, "uMode"), 2)
        GLES20.glUniform2f(u(flatProg, "uCrop"), 1f, 1f)
        GLES20.glUniform1i(u(flatProg, "uImg"), 1)
        val cx = p.titleX * w
        val cy = p.titleY * h
        val x0 = min(max(cx - titleW / 2f, 0f), max(w - titleW, 0f))
        val y0 = min(max(cy - titleH / 2f, 0f), max(h - titleH, 0f))
        setRect(flatProg, x0, y0, x0 + titleW, y0 + titleH, w, h)
        strip(flatProg)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
    }
    // ---------------- Tarjetas de intro / salida ----------------
    private class CardTex(val id: Int, val w: Int, val h: Int)
    private val cardTex = HashMap<String, CardTex>()

    private fun layerTex(l: CardLayer, w: Float, h: Float): CardTex {
        val key = l.copy(x = 0f, y = 0f, delay = 0, inA = null, outA = null, loop = null).hashCode().toString() + "|" + w + "|" + h
        cardTex[key]?.let { return it }
        if (cardTex.size > 40) { GLES20.glDeleteTextures(cardTex.size, cardTex.values.map { it.id }.toIntArray(), 0); cardTex.clear() }
        val bmp = CardText.render(ctx, l, w, h)
        val tex = CardTex(newTex(bmp), bmp.width, bmp.height)
        bmp.recycle()
        cardTex[key] = tex
        return tex
    }

    private fun drawCard(spec: CardSpec, p: Project, dir: File, tc: Long, animate: Boolean, w: Float, h: Float) {
        drawBackground(Cards.bgStyle(spec, p.style), dir, w, h)
        val es = java.util.Locale.getDefault().language == "es"
        val total = spec.durationMs.toFloat()
        for (l0 in Cards.layersFor(spec, es)) {
            val l = if (l0.dynamic == "countdown") l0.copy(text = Math.ceil((spec.durationMs - tc) / 1000.0).toInt().coerceAtLeast(0).toString()) else l0
            val plain = CardText.isPlainRect(l)
            var tex: CardTex? = null
            var qw: Float
            var qh: Float
            if (plain) { qw = l.w * w; qh = l.h * h } else { tex = layerTex(l, w, h); qw = tex.w.toFloat(); qh = tex.h.toFloat() }
            val ps = CardAnim.pose(l, tc, animate, w, h, total, qw, qh) ?: continue
            qw *= ps.scale
            qh *= ps.scale
            val cx = w / 2f + l.x * w + ps.dx + if (l.rect) 0f else when (l.align) { 0 -> qw / 2f; 2 -> -qw / 2f; else -> 0f }
            val cy = h / 2f + l.y * h + ps.dy
            val left = cx - qw / 2f
            val top = cy - qh / 2f

            GLES20.glUseProgram(flatProg)
            setRect(flatProg, left, top, left + qw, top + qh, w, h)
            GLES20.glUniform1f(u(flatProg, "uAlpha"), ps.alpha)
            if (ps.rx < 1f || ps.ry < 1f) {
                GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                val sw = qw * ps.rx
                val sh = qh * ps.ry
                val sx = if (ps.centerX) left + (qw - sw) / 2f else left
                val sy = if (ps.centerY) top + (qh - sh) / 2f else top
                GLES20.glScissor(sx.toInt(), (h - sy - sh).toInt(), sw.toInt() + 1, sh.toInt() + 1)
            }
            if (plain) {
                GLES20.glUniform1i(u(flatProg, "uMode"), 0)
                color(u(flatProg, "uC1"), l.color)
            } else {
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex!!.id)
                GLES20.glUniform1i(u(flatProg, "uMode"), 2)
                GLES20.glUniform2f(u(flatProg, "uCrop"), 1f, 1f)
                GLES20.glUniform1i(u(flatProg, "uImg"), 1)
            }
            strip(flatProg)
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
    }
}
