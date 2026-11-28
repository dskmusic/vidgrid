package com.dskmusic.vidgrid.render

import com.dskmusic.vidgrid.data.CardLayer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Estado de animación de una capa en un instante (lo usan la GL y las vistas previas animadas del selector). */
class Pose(
    val alpha: Float, val scale: Float, val dx: Float, val dy: Float,
    val rx: Float, val ry: Float, val centerX: Boolean, val centerY: Boolean,
)

object CardAnim {
    /**
     * Pose de la capa [l] en el instante [tc] (ms desde el inicio de la tarjeta). [qw]/[qh] son las medidas de la capa (para
     * los desplazamientos tipo marquesina y créditos). Con [animate] = false devuelve el estado final.
     */
    fun pose(l: CardLayer, tc: Long, animate: Boolean, w: Float, h: Float, total: Float, qw: Float, qh: Float): Pose? {
        if (!animate) return Pose(1f, 1f, 0f, 0f, 1f, 1f, false, false)
        if (tc < l.delay) return null
        val inA = l.inA
        val pr = if (inA == null) 1f else ((tc - l.delay) / max(1, inA.ms).toFloat()).coerceIn(0f, 1f)
        val e = 1f - (1f - pr) * (1f - pr) * (1f - pr)
        var alpha = 1f
        var scale = 1f
        var dx = 0f
        var dy = 0f
        var rx = 1f
        var ry = 1f
        var cx = false
        var cy = false
        if (inA != null) {
            when (inA.id) {
                "slide_up", "letter_rise", "rise", "back_up" -> { alpha = e; dy = (1f - e) * 0.08f * h }
                "slide_down", "drop", "letter_drop" -> { alpha = e; dy = -(1f - e) * 0.08f * h }
                "slide_left", "back_left" -> { alpha = e; dx = (1f - e) * 0.15f * w }
                "slide_right", "back_right" -> { alpha = e; dx = -(1f - e) * 0.15f * w }
                "zoom_in", "soft_zoom", "zoom_blur", "letter_zoom" -> { alpha = e; scale = 1.4f - 0.4f * e }
                "zoom_out", "spin", "letter_spin", "swing" -> { alpha = e; scale = 0.6f + 0.4f * e }
                "slam" -> { alpha = min(1f, pr * 4f); scale = 2f - e }
                "pop", "bounce", "elastic", "jelly", "stretch", "letter_pop", "letter_bounce", "tada" -> {
                    alpha = min(1f, pr * 3f); val b = 1.70158f; val q = pr - 1f; scale = 0.2f + 0.8f * (1f + (b + 1f) * q * q * q + b * q * q)
                }
                "blur" -> { alpha = e; scale = 1.12f - 0.12f * e }
                "letter_fade", "letter_random" -> { alpha = e; dy = (1f - e) * 0.03f * h }
                "typewriter", "wipe_right", "letter_scramble" -> rx = pr
                "curtain" -> { rx = pr; cx = true }
                "curtain_v" -> { ry = pr; cy = true }
                "wipe_down" -> ry = pr
                "flicker", "neon_flicker", "glitch_in" -> alpha = if (pr < 1f && ((tc / 70) % 2L == 0L)) 0.25f * e else e
                else -> alpha = e
            }
        }
        when (l.loop?.id) {
            "pulse", "breathe", "breathe_zoom" -> scale *= 1f + 0.03f * Math.sin(tc / 400.0).toFloat()
            "heartbeat", "beat", "tada", "jelly_loop", "letter_pulse" -> scale *= 1f + 0.06f * max(0f, Math.sin(tc / 160.0).toFloat())
            "hop" -> dy -= abs(Math.sin(tc / 250.0).toFloat()) * 0.02f * h
            "float", "drift", "sway", "wave", "letter_sway" -> dy += Math.sin(tc / 500.0).toFloat() * 0.012f * h
            "wobble", "jitter", "shake", "glitch_loop" -> dx += Math.sin(tc / 45.0).toFloat() * 0.006f * w
            "blink" -> alpha *= if ((tc / 450) % 2L == 0L) 1f else 0.15f
            "marquee" -> dx += (1f - 2f * (tc / total).coerceIn(0f, 1f)) * (w / 2f + qw / 2f)
            "credits" -> dy += (h / 2f + qh / 2f) * (1f - 2f * (tc / total).coerceIn(0f, 1f))
        }
        // Salida: desvanecer al final salvo que la capa no tenga animación de salida.
        val outA = l.outA
        if (outA != null) alpha *= ((total - tc) / max(200, outA.ms).toFloat()).coerceIn(0f, 1f)
        if (alpha <= 0.002f) return null
        return Pose(alpha, scale, dx, dy, rx, ry, cx, cy)
    }
}
