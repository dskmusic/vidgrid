package com.dskmusic.vidgrid.export

import com.dskmusic.vidgrid.camera.Metronome
import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.EchoRef
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Quita de una grabación el sonido de las guías que sonaban por el altavoz mientras se grababa.
 * La app conoce esas guías (la referencia), así que se estima el retraso y la "huella" de la habitación con un filtro
 * adaptativo (NLMS) a 11 kHz y se resta el eco estimado. Reduce el eco bastante, pero no lo borra por completo.
 */
object EchoCancel {
    private const val R = AudioMix.RATE
    private const val DEC = 4                 // NLMS a 11025 Hz
    private const val TAPS = 768              // ~70 ms de respuesta de la habitación
    private const val MU = 0.2f

    /** Devuelve [mic] sin el eco de las guías de [c.echoRefs] (mono, 44.1 kHz), o [mic] sin tocar si no se detecta eco. */
    fun run(mic: Pcm, c: Cell, dir: File, cancelled: () -> Boolean): Pcm {
        val d = mono44(mic)
        val n = d.size
        if (n < R) return mic
        // Referencia: lo que sonaba por el altavoz, en la misma escala de tiempo que la grabación (las guías arrancan con ella).
        val x = FloatArray(n)
        var any = false
        for (r in c.echoRefs) {
            if (r.metroBpm > 0) { addMetro(x, r, c.effStartMs); any = true; continue }
            val g = AudioMix.decode(File(dir, r.file).path, r.startMs * 1000, r.endMs * 1000, cancelled) ?: continue
            addRef(x, g, r.speed.toDouble(), r.vol, c.effStartMs)
            any = true
        }
        if (!any) return mic

        val m = n / DEC
        val dd = decimate(d, m, DEC)
        val xd = decimate(x, m, DEC)

        // Retraso entre referencia y micrófono: correlación a 2756 Hz, de -0,3 s a +0,4 s.
        val dd2 = decimate(dd, m / 4, 4)
        val xd2 = decimate(xd, m / 4, 4)
        val m2 = min(dd2.size, 30 * R / DEC / 4)
        val lagMin = -(0.3 * R / DEC / 4).toInt()
        val lagMax = (0.4 * R / DEC / 4).toInt()
        var bestLag = 0
        var best = 0.0
        var ed = 0.0
        var ex = 0.0
        for (i in 0 until m2) { ed += dd2[i] * dd2[i]; ex += xd2[i] * xd2[i] }
        if (ed < 1e-6 || ex < 1e-6) return mic
        for (lag in lagMin..lagMax) {
            if (lag and 63 == 0 && cancelled()) throw ExportCancelled()
            var s = 0.0
            val from = maxOf(0, lag)
            val to = min(m2, m2 + lag)
            for (i in from until to) s += dd2[i] * xd2[i - lag]
            if (abs(s) > best) { best = abs(s); bestLag = lag }
        }
        if (best / sqrt(ed * ex) < 0.03) return mic     // no hay eco apreciable de las guías
        val delay = bestLag * 4

        // x alineada (con relleno de TAPS ceros delante para no comprobar límites).
        val xp = FloatArray(m + TAPS)
        for (i in 0 until m) { val s = i - delay; if (s in 0 until m) xp[TAPS + i] = xd[s] }

        val w = FloatArray(TAPS)
        adapt(dd, xp, w, 0, min(m, 15 * R / DEC), null, cancelled)       // entrena con los primeros segundos
        val echo = FloatArray(m)
        adapt(dd, xp, w, 0, m, echo, cancelled)

        // Resta a la velocidad original (el eco estimado se interpola).
        val out = ShortArray(n)
        var eIn = 0.0
        var eOut = 0.0
        for (i in 0 until n) {
            val p = i.toFloat() / DEC
            val i0 = min(p.toInt(), m - 1)
            val i1 = min(i0 + 1, m - 1)
            val e = echo[i0] + (echo[i1] - echo[i0]) * (p - i0)
            val r = d[i] - e
            eIn += d[i] * d[i]; eOut += r * r
            out[i] = (r * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
        }
        if (eOut >= eIn) return mic                    // el filtro no ha ayudado: se deja como estaba
        return Pcm(out, R, 1)
    }

    /** NLMS sobre [start, end): w se actualiza; si [echo] no es null guarda el eco estimado de cada muestra. */
    private fun adapt(dd: FloatArray, xp: FloatArray, w: FloatArray, start: Int, end: Int, echo: FloatArray?, cancelled: () -> Boolean) {
        var base = TAPS + start
        var energy = 0f
        for (j in 0 until TAPS) { val v = xp[base - j]; energy += v * v }
        for (i in start until end) {
            if (i and 8191 == 0 && cancelled()) throw ExportCancelled()
            var y = 0f
            for (j in 0 until TAPS) y += w[j] * xp[base - j]
            val e = dd[i] - y
            echo?.set(i, y)
            val g = MU * e / (energy + 1e-3f)
            for (j in 0 until TAPS) w[j] += g * xp[base - j]
            if (i + 1 < end) {
                val nb = base + 1
                val a = xp[nb]
                val b = xp[nb - TAPS]
                energy += a * a - b * b
                if (energy < 0f) energy = 0f
                base = nb
            }
        }
    }

    private fun mono44(p: Pcm): FloatArray {
        val frames = p.data.size / p.ch
        if (frames < 2) return FloatArray(0)
        val ratio = p.rate.toDouble() / R
        val n = ((frames - 1) / ratio).toInt()
        return FloatArray(n) { k ->
            val sp = k * ratio
            val i0 = sp.toInt()
            val i1 = min(i0 + 1, frames - 1)
            val fr = (sp - i0).toFloat()
            var a = 0f
            var b = 0f
            for (ch in 0 until p.ch) { a += p.data[i0 * p.ch + ch]; b += p.data[i1 * p.ch + ch] }
            (a + (b - a) * fr) / p.ch / 32768f
        }
    }

    /** Suma a [x] (mono, 44.1 kHz, que empieza en [fromMs] del tiempo de grabación) el audio [g] de una guía ya con su velocidad y volumen. */
    private fun addRef(x: FloatArray, g: Pcm, speed: Double, vol: Float, fromMs: Long) {
        val frames = g.data.size / g.ch
        if (frames < 2) return
        for (i in x.indices) {
            val pos = (fromMs / 1000.0 + i.toDouble() / R) * speed * g.rate
            val i0 = pos.toInt()
            if (i0 >= frames - 1) break
            val fr = (pos - i0).toFloat()
            var a = 0f
            var b = 0f
            for (ch in 0 until g.ch) { a += g.data[i0 * g.ch + ch]; b += g.data[(i0 + 1) * g.ch + ch] }
            x[i] += (a + (b - a) * fr) / g.ch / 32768f * vol
        }
    }

    /** Suma el clic del metrónomo (mismo compás que sonó, desplazado por la fase al empezar a grabar). */
    private fun addMetro(x: FloatArray, r: EchoRef, fromMs: Long) {
        val bar = Metronome.bar(r.metroBpm, r.metroPulses)
        val shift = (fromMs + r.startMs) * R / 1000
        for (i in x.indices) x[i] += bar[((i + shift) % bar.size).toInt()] / 32768f
    }

    private fun decimate(x: FloatArray, outLen: Int, k: Int): FloatArray =
        FloatArray(outLen.coerceAtLeast(0)) { i ->
            var s = 0f
            for (j in 0 until k) { val idx = i * k + j; if (idx < x.size) s += x[idx] }
            s / k
        }
}
