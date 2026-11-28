package com.dskmusic.vidgrid.render

import com.dskmusic.vidgrid.data.Style
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Pose de una celda en un instante: opacidad, escala por eje, desplazamiento (fracción del lienzo), giro (rad) y revelado. */
class CellPose(val alpha: Float, val sx: Float, val sy: Float, val dx: Float, val dy: Float, val rot: Float, val rx: Float, val ry: Float)

/**
 * Animaciones de celda: entrada, bucle (continua) y salida. La misma función la usan el render GL (vista previa y exportación)
 * y las vistas previas animadas del selector, así que lo que ves en la lista es lo que sale.
 * Los índices corresponden a los string-array `anim_in_names`, `anim_loop_names` y `anim_out_names`.
 */
object CellAnim {
    const val ENTRY_COUNT = 18
    const val LOOP_COUNT = 10
    const val OUT_COUNT = 13

    private val IDENT = CellPose(1f, 1f, 1f, 0f, 0f, 0f, 1f, 1f)

    private class Acc {
        var a = 1f; var sx = 1f; var sy = 1f; var dx = 0f; var dy = 0f; var rot = 0f; var rx = 1f; var ry = 1f
        fun scale(s: Float) { sx *= s; sy *= s }
    }

    private fun easeOut(p: Float) = 1f - (1f - p) * (1f - p) * (1f - p)
    private fun back(p: Float): Float { val b = 1.70158f; val q = p - 1f; return 1f + (b + 1f) * q * q * q + b * q * q }
    private fun bounce(p: Float): Float {
        val n = 7.5625f; val d = 2.75f
        return when {
            p < 1 / d -> n * p * p
            p < 2 / d -> { val q = p - 1.5f / d; n * q * q + 0.75f }
            p < 2.5 / d -> { val q = p - 2.25f / d; n * q * q + 0.9375f }
            else -> { val q = p - 2.625f / d; n * q * q + 0.984375f }
        }
    }
    private fun elastic(p: Float): Float = if (p <= 0f) 0f else if (p >= 1f) 1f else (2.0.pow(-10.0 * p) * sin((p * 10 - 0.75) * (2 * PI / 3)) + 1).toFloat()

    private fun entry(id: Int, p: Float, o: Acc) {
        val e = easeOut(p)
        when (id) {
            1 -> o.a = e
            2 -> { o.a = e; o.dy = (1 - e) * 0.25f }
            3 -> { o.a = e; o.scale(0.5f + 0.5f * e) }
            4 -> { o.a = e; o.dy = -(1 - e) * 0.25f }
            5 -> { o.a = e; o.dx = (1 - e) * 0.3f }
            6 -> { o.a = e; o.dx = -(1 - e) * 0.3f }
            7 -> { o.a = e; o.scale(1.6f - 0.6f * e) }
            8 -> { o.a = min(1f, p * 3f); o.scale(max(0.01f, back(p))) }
            9 -> { o.a = min(1f, p * 4f); o.dy = -(1 - bounce(p)) * 0.35f }
            10 -> { o.a = e; o.rot = (1 - e) * -PI.toFloat(); o.scale(0.3f + 0.7f * e) }
            11 -> { o.a = min(1f, p * 3f); o.sx = e }
            12 -> o.rx = p
            13 -> o.ry = p
            14 -> { o.a = min(1f, p * 5f); o.dy = -(1 - bounce(p)) * 0.6f }
            15 -> { o.a = e; o.rot = (1 - p) * (1 - p) * 0.6f * sin(p * 10f); o.scale(0.7f + 0.3f * e) }
            16 -> { o.a = min(1f, p * 4f); o.scale(max(0.01f, elastic(p))) }
            17 -> { o.a = min(1f, p * 5f); o.scale(2.2f - 1.2f * e) }
        }
    }

    private fun loop(id: Int, t: Float, o: Acc) {
        when (id) {
            1 -> o.scale(1f + 0.04f * sin(t / 300f))
            2 -> o.dy += sin(t / 500f) * 0.012f
            3 -> o.dx += sin(t / 90f) * 0.006f
            4 -> o.rot += sin(t / 500f) * 0.05f
            5 -> o.scale(1f + 0.07f * max(0f, sin(t / 170f)))
            6 -> o.rot += t / 4000f * (2 * PI).toFloat()
            7 -> { o.sx *= 1f + 0.06f * sin(t / 150f); o.sy *= 1f - 0.06f * sin(t / 150f) }
            8 -> o.dx += sin(t / 40f) * 0.01f
            9 -> o.dy += -abs(sin(t / 300f)) * 0.03f
        }
    }

    private fun exit(id: Int, p: Float, o: Acc) {
        when (id) {
            1 -> o.a *= 1 - p
            2 -> { o.a *= 1 - p; o.scale(1 - 0.5f * p) }
            3 -> { o.a *= 1 - p; o.scale(1 + 0.5f * p) }
            4 -> { o.a *= 1 - p; o.dy += p * 0.3f }
            5 -> { o.a *= 1 - p; o.dy -= p * 0.3f }
            6 -> { o.a *= 1 - p; o.dx -= p * 0.35f }
            7 -> { o.a *= 1 - p; o.dx += p * 0.35f }
            8 -> o.scale(max(0.001f, 1 - p))
            9 -> { o.rot += p * PI.toFloat(); o.scale(max(0.001f, 1 - p)) }
            10 -> o.sx *= max(0.001f, 1 - p)
            11 -> o.rx *= max(0.001f, 1 - p)
            12 -> { o.a *= 1 - p; o.dy += p * p * 0.8f }
        }
    }

    /**
     * @param i índice de la celda y [n] número de celdas (para escalonar entradas y salidas)
     * @param tMs instante en el mosaico (0 = inicio del mosaico) y [contentMs] duración del mosaico (la salida acaba ahí)
     */
    fun pose(s: Style, i: Int, n: Int, tMs: Long, contentMs: Long, animate: Boolean): CellPose {
        if (!animate) return IDENT
        val dur = max(100, s.animDur).toFloat()
        val o = Acc()
        if (s.anim != 0) entry(s.anim, ((tMs - i.toLong() * s.stagger) / dur).coerceIn(0f, 1f), o)
        if (s.animOut != 0) {
            val start = contentMs - dur - (n - 1 - i) * s.stagger * 0.5f
            val p = ((tMs - start) / dur).coerceIn(0f, 1f)
            if (p > 0f) exit(s.animOut, p, o)
        }
        if (s.animLoop != 0) loop(s.animLoop, tMs.toFloat(), o)
        return CellPose(o.a.coerceIn(0f, 1f), o.sx, o.sy, o.dx, o.dy, o.rot, o.rx.coerceIn(0f, 1f), o.ry.coerceIn(0f, 1f))
    }
}
