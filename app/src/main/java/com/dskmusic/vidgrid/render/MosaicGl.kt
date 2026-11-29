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
    /** Rectángulos de las celdas teniendo en cuenta la posición libre de cada una (si la tiene). */
    fun cellRects(p: Project, w: Float, h: Float): List<RectF> =
        cellRects(p.layout, p.style, w, h).mapIndexed { i, r ->
            p.cells.getOrNull(i)?.rect?.takeIf { it.size == 4 }?.let { RectF(it[0] * w, it[1] * h, it[2] * w, it[3] * h) } ?: r
        }

    /** Orden de dibujo: de abajo (z menor) a arriba. */
    fun order(p: Project): List<Int> = p.cells.indices.sortedBy { p.cells[it].z }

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
        ovCache.clear()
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
        val rects = Geometry.cellRects(p, fw, fh)
        for (i in Geometry.order(p)) {
            if (i !in rects.indices) continue
            val cell = p.cells.getOrNull(i) ?: Cell()
            // Tiempo propio de la celda (según el modo de reproducción): negativo = aún no empezó.
            val start = p.cellStart(i)
            val ct = t - start
            if (cell.hasMedia && ((ct < 0 && p.waitHidden) || (ct >= cell.lenMs && p.endHide))) continue
            if (p.playMode == 0) drawCell(i, cell, rects[i], p.style, fw, fh, t, animate, rects.size, p.contentMs)
            else drawCell(i, cell, rects[i], p.style, fw, fh, ct.coerceAtLeast(0L), animate && ct >= 0, 1, (p.contentMs - start).coerceAtLeast(1L), 0)
            // Decoraciones de esta celda: recortadas a su rectángulo.
            if (cell.overlays.isNotEmpty()) drawOverlayList(cell.overlays, dir, t, animate, fw, fh, rects[i].left, rects[i].top, rects[i].width(), rects[i].height(), p.contentMs, rects[i])
        }
        drawTitle(p, fw, fh)
        drawOverlays(p, dir, t, animate, fw, fh)
    }

    /** Velo negro para el fundido entre escenas (alfa 0..1). */
    fun dip(w: Int, h: Int, alpha: Float) {
        val fw = w.toFloat(); val fh = h.toFloat()
        GLES20.glUseProgram(flatProg)
        setRect(flatProg, 0f, 0f, fw, fh, fw, fh)
        GLES20.glUniform1f(u(flatProg, "uAlpha"), alpha.coerceIn(0f, 1f))
        GLES20.glUniform1i(u(flatProg, "uMode"), 0)
        color(u(flatProg, "uC1"), 0xFF000000.toInt())
        GLES20.glUniform1f(u(flatProg, "uUse3"), 0f)
        strip(flatProg)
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

    private fun drawCell(i: Int, c: Cell, r: RectF, s: Style, w: Float, h: Float, tMs: Long, animate: Boolean, count: Int, contentMs: Long, poseIdx: Int = i) {
        val an = CellAnim.pose(s, poseIdx, count, tMs, contentMs, animate)
        if (an.alpha <= 0.001f) return
        val sw = r.width() * an.sx
        val sh = r.height() * an.sy
        val cx = r.centerX() + an.dx * w
        val cy = r.centerY() + an.dy * h
        val glowSz = when (s.shadow) { 1 -> w * 0.025f; 2 -> w * 0.035f; else -> 0f }
        val glowOff = if (s.shadow == 1) w * 0.008f else 0f
        val pad = glowSz + glowOff + 2f
        val pr = cellProg
        GLES20.glUseProgram(pr)
        // Con giro el quad debe contener la diagonal de la celda.
        val qw = if (an.rot != 0f) kotlin.math.hypot(sw, sh) + 2 * pad else sw + 2 * pad
        val qh = if (an.rot != 0f) qw else sh + 2 * pad
        setRect(pr, cx - qw / 2, cy - qh / 2, cx + qw / 2, cy + qh / 2, w, h)
        GLES20.glUniform2f(u(pr, "uQuadPx"), qw, qh)
        GLES20.glUniform1f(u(pr, "uRotRad"), an.rot)
        GLES20.glUniform2f(u(pr, "uReveal"), an.rx, an.ry)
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
        GLES20.glUniform1f(u(pr, "uRadius"), s.radius * w / 1000f * min(an.sx, an.sy))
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
        GLES20.glUniform1f(u(pr, "uAlpha"), an.alpha)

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
    // ---------------- Emojis, formas y stickers ----------------
    private class OvTex(val id: Int, val w: Int, val h: Int, val movie: android.graphics.Movie?, val frame: Bitmap?, var key: Long = -1, val nat: Bitmap? = null)
    private val ovCache = HashMap<String, OvTex>()

    private fun ovTex(o: com.dskmusic.vidgrid.data.Overlay, px: Int, dir: File, tMs: Long): OvTex? {
        val key = "${o.kind}|${o.content}|${o.color}|$px"
        var e = ovCache[key]
        if (e == null) {
            if (ovCache.size > 60) { GLES20.glDeleteTextures(ovCache.size, ovCache.values.map { it.id }.toIntArray(), 0); ovCache.clear() }
            val made: Triple<Bitmap, android.graphics.Movie?, Boolean>? = when (o.kind) {
                0 -> {
                    val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                    val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = px * 0.78f; textAlign = Paint.Align.CENTER }
                    val fm = pt.fontMetrics
                    Canvas(b).drawText(o.content, px / 2f, px / 2f - (fm.ascent + fm.descent) / 2f, pt)
                    Triple(b, null, false)
                }
                3 -> {
                    // Texto: varias líneas centradas, en negrita y con sombra para que se lea sobre cualquier vídeo.
                    val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = px * 0.30f; color = o.color; typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                        setShadowLayer(px * 0.03f, 0f, 0f, 0xCC000000.toInt())
                    }
                    val lines = o.content.ifBlank { " " }.lines()
                    val lh = pt.fontSpacing
                    val pad = px * 0.06f
                    val bw = (lines.maxOf { pt.measureText(it) } + 2 * pad).toInt().coerceIn(2, 2048)
                    val bh = (lh * lines.size + 2 * pad).toInt().coerceIn(2, 2048)
                    val b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    val cv = Canvas(b)
                    lines.forEachIndexed { i, l -> cv.drawText(l, (bw - pt.measureText(l)) / 2f, pad - pt.fontMetrics.ascent + i * lh, pt) }
                    Triple(b, null, false)
                }
                1 -> {
                    val it = com.dskmusic.vidgrid.data.ShapeLib.byId(ctx, o.content) ?: return null
                    val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                    val path = androidx.core.graphics.PathParser.createPathFromPathData(it.d)
                    val bounds = RectF(); path.computeBounds(bounds, true)
                    val pad = px * 0.08f
                    val sc = (px - 2 * pad) / max(bounds.width(), bounds.height()).coerceAtLeast(0.001f)
                    val mtx = android.graphics.Matrix().apply {
                        postTranslate(-bounds.centerX(), -bounds.centerY()); postScale(sc, sc); postTranslate(px / 2f, px / 2f)
                    }
                    path.transform(mtx)
                    val pt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = o.color
                        if (it.stroke > 0f) { style = Paint.Style.STROKE; strokeWidth = it.stroke * sc; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND } else style = Paint.Style.FILL
                    }
                    Canvas(b).drawPath(path, pt)
                    Triple(b, null, false)
                }
                else -> {
                    val f = File(dir, o.content)
                    if (f.extension.equals("gif", true)) {
                        val mv = android.graphics.Movie.decodeFile(f.path) ?: return null
                        val s = px.toFloat() / max(mv.width(), mv.height()).coerceAtLeast(1)
                        Triple(Bitmap.createBitmap(max(2, (mv.width() * s).toInt()), max(2, (mv.height() * s).toInt()), Bitmap.Config.ARGB_8888), mv, true)
                    } else {
                        val b0 = com.dskmusic.vidgrid.data.MediaUtil.loadBitmap(f, px) ?: return null
                        // Si la imagen es más pequeña que el tamaño pedido se amplía (suavizada) para que el elemento crezca de verdad.
                        val big = max(b0.width, b0.height)
                        val b = if (big in 1 until px) Bitmap.createScaledBitmap(b0, max(2, b0.width * px / big), max(2, b0.height * px / big), true) else b0
                        Triple(b, null, false)
                    }
                }
            }
            if (made == null) return null
            val (bmp, mv, animated) = made
            e = OvTex(newTex(bmp), bmp.width, bmp.height, mv, if (animated) bmp else null, -1, if (animated && mv != null) Bitmap.createBitmap(max(1, mv.width()), max(1, mv.height()), Bitmap.Config.ARGB_8888) else null)
            if (!animated) bmp.recycle()
            ovCache[key] = e
        }
        // GIF: se redibuja el fotograma que toca (cada ~40 ms) y se vuelve a subir a la textura.
        val mv = e.movie
        val fb = e.frame
        if (mv != null && fb != null) {
            val k = (tMs - o.startMs) / 40
            if (k != e.key) {
                e.key = k
                fb.eraseColor(0)
                mv.setTime(((tMs - o.startMs).coerceAtLeast(0) % max(1, mv.duration())).toInt())
                val nat = e.nat
                if (nat != null) {
                    nat.eraseColor(0)
                    mv.draw(Canvas(nat), 0f, 0f)
                    Canvas(fb).drawBitmap(nat, null, android.graphics.Rect(0, 0, fb.width, fb.height), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                }
                GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, e.id)
                GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, fb, 0)
            }
        }
        return e
    }

    private fun drawOverlays(p: Project, dir: File, tMs: Long, animate: Boolean, w: Float, h: Float) {
        if (p.overlays.isNotEmpty()) drawOverlayList(p.overlays, dir, tMs, animate, w, h, 0f, 0f, w, h, p.contentMs, null)
    }

    /**
     * Dibuja una lista de decoraciones dentro de la caja (ox, oy, ow, oh) en píxeles; con [clip] se recortan a ese rectángulo
     * (decoraciones de una celda). Las posiciones y tamaños de cada elemento son relativos a la caja.
     */
    private fun drawOverlayList(list: List<com.dskmusic.vidgrid.data.Overlay>, dir: File, tMs: Long, animate: Boolean, w: Float, h: Float, ox: Float, oy: Float, ow: Float, oh: Float, contentMs: Long, clip: RectF?) {
        for (o in list) {
            val end = if (o.endMs > 0) o.endMs else contentMs
            if (animate && (tMs < o.startMs || tMs >= end)) continue
            val px = (o.size * min(ow, oh)).toInt().coerceIn(24, 1024)
            val tex = try { ovTex(o, px, dir, tMs) } catch (_: Throwable) { null } ?: continue
            val st = Style(anim = o.animIn, animLoop = o.animLoop, animOut = o.animOut, animDur = 600, stagger = 0)
            val ps = CellAnim.pose(st, 0, 1, tMs - o.startMs, end - o.startMs, animate)
            if (ps.alpha <= 0.002f) continue
            val qw = tex.w * ps.sx
            val qh = tex.h * ps.sy
            val cx = ox + o.x * ow + ps.dx * ow
            val cy = oy + o.y * oh + ps.dy * oh
            GLES20.glUseProgram(flatProg)
            setRect(flatProg, cx - qw / 2, cy - qh / 2, cx + qw / 2, cy + qh / 2, w, h)
            val rot = -(Math.toRadians(o.rot.toDouble()).toFloat() + ps.rot)   // positivo = sentido horario, como el gesto
            GLES20.glUniform1f(u(flatProg, "uRot"), rot)
            GLES20.glUniform1f(u(flatProg, "uAspect"), w / h)
            GLES20.glUniform1f(u(flatProg, "uAlpha"), ps.alpha)
            // Recorte: el de la celda (si lo hay) y el de la revelación de la animación.
            var sl = clip?.left ?: 0f
            var st2 = clip?.top ?: 0f
            var sr = clip?.right ?: w
            var sb = clip?.bottom ?: h
            if (ps.rx < 1f || ps.ry < 1f) {
                sl = max(sl, cx - qw / 2); st2 = max(st2, cy - qh / 2)
                sr = min(sr, cx - qw / 2 + qw * ps.rx); sb = min(sb, cy - qh / 2 + qh * ps.ry)
            }
            val scissor = clip != null || ps.rx < 1f || ps.ry < 1f
            if (scissor) {
                GLES20.glEnable(GLES20.GL_SCISSOR_TEST)
                GLES20.glScissor(sl.toInt(), (h - sb).toInt(), max(0, (sr - sl).toInt() + 1), max(0, (sb - st2).toInt() + 1))
            }
            GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex.id)
            GLES20.glUniform1i(u(flatProg, "uMode"), 2)
            GLES20.glUniform2f(u(flatProg, "uCrop"), if (o.flip) -1f else 1f, 1f)
            GLES20.glUniform1i(u(flatProg, "uImg"), 1)
            strip(flatProg)
            GLES20.glDisable(GLES20.GL_SCISSOR_TEST)
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        }
        GLES20.glUseProgram(flatProg)
        GLES20.glUniform1f(u(flatProg, "uRot"), 0f)
    }
}

