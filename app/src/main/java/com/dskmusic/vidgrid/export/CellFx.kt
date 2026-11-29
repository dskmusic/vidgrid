package com.dskmusic.vidgrid.export

import com.dskmusic.vidgrid.data.Cell
import com.dskmusic.vidgrid.data.Fx
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Audio de una celda con efectos: tono (sin cambiar la duración), velocidad de audio (sin cambiar la del vídeo), EQ, reverb, etc.
 * Se renderiza entero (offline) y lo usan igual la vista previa (reproduce el WAV) y la exportación, así suenan igual.
 */
object CellFx {
    private const val RATE = AudioMix.RATE

    /** Clave de caché: cambia si cambia cualquier cosa que afecte al sonido. */
    fun key(src: String, c: Cell): String =
        MessageDigest.getInstance("MD5").digest("$src|${c.effStartMs}|${c.endMs}|${c.speed}|${c.kind}|${c.fx}|${c.echoRefs}".toByteArray()).joinToString("") { "%02x".format(it) }

    /** PCM estéreo 44.1 kHz que empieza en el inicio efectivo de la celda y dura exactamente [Cell.lenMs]; null si no hay audio. */
    fun render(file: File, c: Cell, cancelled: () -> Boolean): Pcm? {
        var src = AudioMix.decode(file.path, c.effStartMs * 1000, c.endMs * 1000, cancelled) ?: return null
        val fx = c.fx
        if (fx.aec && c.echoRefs.isNotEmpty()) src = EchoCancel.run(src, c, file.parentFile ?: File("."), cancelled)
        var x = toStereo(src, c.speed.toDouble())
        val r = 2.0.pow(fx.pitch / 12.0)
        val s = if (c.kind == 0) fx.aSpeed.toDouble() else 1.0
        if (r != 1.0 || s != 1.0) x = shift(x, r, s, cancelled)
        val n = (c.lenMs * RATE / 1000).toInt().coerceAtLeast(1)
        x = x.copyOf(n * 2)          // se acorta o se rellena con silencio hasta la duración de la celda
        chain(x, fx)
        val fi = min((fx.fadeIn.toLong() * RATE / 1000).toInt(), n)
        val fo = min((fx.fadeOut.toLong() * RATE / 1000).toInt(), n)
        for (k in 0 until fi) { val g = k.toFloat() / fi; x[2 * k] *= g; x[2 * k + 1] *= g }
        for (k in 0 until fo) { val g = k.toFloat() / fo; val i = n - 1 - k; x[2 * i] *= g; x[2 * i + 1] *= g }
        if (fx.norm) {
            var peak = 0f
            for (v in x) peak = max(peak, abs(v))
            if (peak > 1e-4f) { val g = min(0.89f / peak, 8f); for (k in x.indices) x[k] *= g }
        }
        return Pcm(ShortArray(x.size) { (x[it] * 32767f).coerceIn(-32768f, 32767f).toInt().toShort() }, RATE, 2)
    }

    /** Pasa a estéreo float 44.1 kHz leyendo a [speed]x (como el mezclador: el tono sube con la velocidad). */
    private fun toStereo(p: Pcm, speed: Double): FloatArray {
        val srcF = p.data.size / p.ch
        if (srcF < 2) return FloatArray(0)
        val ratio = p.rate.toDouble() / RATE * speed
        val outF = ((srcF - 1) / ratio).toInt().coerceAtLeast(1)
        val out = FloatArray(outF * 2)
        for (n in 0 until outF) {
            val sp = n * ratio
            val i0 = sp.toInt()
            val i1 = min(i0 + 1, srcF - 1)
            val fr = (sp - i0).toFloat()
            val l0 = p.data[i0 * p.ch].toFloat(); val l1 = p.data[i1 * p.ch].toFloat()
            val r0 = if (p.ch > 1) p.data[i0 * p.ch + 1].toFloat() else l0
            val r1 = if (p.ch > 1) p.data[i1 * p.ch + 1].toFloat() else l1
            out[2 * n] = (l0 + (l1 - l0) * fr) / 32768f
            out[2 * n + 1] = (r0 + (r1 - r0) * fr) / 32768f
        }
        return out
    }

    private fun resample(x: FloatArray, step: Double): FloatArray {
        val inF = x.size / 2
        if (inF < 2) return x
        val outF = ((inF - 1) / step).toInt().coerceAtLeast(1)
        val out = FloatArray(outF * 2)
        for (n in 0 until outF) {
            val sp = n * step
            val i0 = sp.toInt()
            val i1 = min(i0 + 1, inF - 1)
            val fr = (sp - i0).toFloat()
            out[2 * n] = x[2 * i0] + (x[2 * i1] - x[2 * i0]) * fr
            out[2 * n + 1] = x[2 * i0 + 1] + (x[2 * i1 + 1] - x[2 * i0 + 1]) * fr
        }
        return out
    }

    /** Tono ×[r] y tempo ×[s] a la vez: estira por r/s sin cambiar el tono y luego remuestrea por r. */
    private fun shift(x: FloatArray, r: Double, s: Double, cancelled: () -> Boolean): FloatArray {
        var y = x
        if (abs(r / s - 1.0) > 1e-6) y = stretch(y, r / s, cancelled)
        if (abs(r - 1.0) > 1e-6) y = resample(y, r)
        return y
    }

    /** Estiramiento temporal WSOLA (el tono no cambia): la salida dura [ratio] veces la entrada. */
    private fun stretch(x: FloatArray, ratio: Double, cancelled: () -> Boolean): FloatArray {
        val inF = x.size / 2
        if (inF < 4096) return x
        val outF = (inF * ratio).toInt().coerceAtLeast(1)
        val nWin = 2048
        val hop = nWin / 2
        val tol = 384
        val mono = FloatArray(inF) { (x[2 * it] + x[2 * it + 1]) * 0.5f }
        fun m(i: Int): Float = if (i < 0 || i >= inF) 0f else mono[i]
        val win = FloatArray(nWin) { (0.5 - 0.5 * cos(2 * PI * it / nWin)).toFloat() }
        val out = FloatArray(outF * 2)
        val ha = hop / ratio
        val frames = outF / hop + 2
        var prev = 0
        for (k in 0 until frames) {
            if (k and 15 == 0 && cancelled()) throw ExportCancelled()
            val nominal = (k * ha).toInt()
            var best = nominal
            if (k > 0) {
                val ref = prev + hop
                var bc = -Float.MAX_VALUE
                var d = -tol
                while (d <= tol) {
                    val cand = nominal + d
                    var sum = 0f
                    var j = 0
                    while (j < nWin) { sum += m(cand + j) * m(ref + j); j += 16 }
                    if (sum > bc) { bc = sum; best = cand }
                    d += 4
                }
            }
            val o = k * hop
            for (j in 0 until nWin) {
                val oi = o + j
                if (oi >= outF) break
                val ii = best + j
                if (ii < 0 || ii >= inF) continue
                val w = if (k == 0 && j < hop) 1f else win[j]
                out[2 * oi] += x[2 * ii] * w
                out[2 * oi + 1] += x[2 * ii + 1] * w
            }
            prev = best
        }
        return out
    }

    // ---------------- efectos ----------------

    private class Bq(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double) {
        private val c0 = b0 / a0; private val c1 = b1 / a0; private val c2 = b2 / a0; private val d1 = a1 / a0; private val d2 = a2 / a0
        private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
        fun p(x: Double): Double {
            val y = c0 * x + c1 * x1 + c2 * x2 - d1 * y1 - d2 * y2
            x2 = x1; x1 = x; y2 = y1; y1 = y
            return y
        }
    }

    /** type 0 paso alto, 1 estante de graves, 2 estante de agudos. */
    private fun bq(type: Int, f0: Double, gainDb: Double): Bq {
        val w = 2 * PI * f0 / RATE
        val cs = cos(w)
        val sn = sin(w)
        if (type == 0) {
            val al = sn / (2 * 0.707)
            return Bq((1 + cs) / 2, -(1 + cs), (1 + cs) / 2, 1 + al, -2 * cs, 1 - al)
        }
        val a = 10.0.pow(gainDb / 40)
        val al = sn / 2 * sqrt(2.0)
        val t = 2 * sqrt(a) * al
        return if (type == 1) Bq(
            a * ((a + 1) - (a - 1) * cs + t), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - t),
            (a + 1) + (a - 1) * cs + t, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - t,
        ) else Bq(
            a * ((a + 1) + (a - 1) * cs + t), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - t),
            (a + 1) - (a - 1) * cs + t, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - t,
        )
    }

    private fun filt(x: FloatArray, mk: () -> Bq) {
        val l = mk(); val r = mk()
        for (n in 0 until x.size / 2) {
            x[2 * n] = l.p(x[2 * n].toDouble()).toFloat()
            x[2 * n + 1] = r.p(x[2 * n + 1].toDouble()).toFloat()
        }
    }

    private fun chain(x: FloatArray, fx: Fx) {
        if (fx.denoise) filt(x) { bq(0, 120.0, 0.0) }
        if (fx.bass != 0f) filt(x) { bq(1, 120.0, fx.bass.toDouble()) }
        if (fx.treble != 0f) filt(x) { bq(2, 6000.0, fx.treble.toDouble()) }
        if (fx.robot > 0f) robot(x, fx.robot)
        if (fx.chorus > 0f) chorus(x, fx.chorus)
        if (fx.echo > 0f) echo(x, fx.echo)
        if (fx.reverb > 0f) reverb(x, fx.reverb)
    }

    private fun robot(x: FloatArray, a: Float) {
        for (i in 0 until x.size / 2) {
            val m = sin(2 * PI * 55.0 * i / RATE).toFloat()
            x[2 * i] = x[2 * i] * (1 - a) + x[2 * i] * m * a
            x[2 * i + 1] = x[2 * i + 1] * (1 - a) + x[2 * i + 1] * m * a
        }
    }

    private fun chorus(x: FloatArray, a: Float) {
        val size = 4096
        val mask = size - 1
        val buf = Array(2) { FloatArray(size) }
        for (i in 0 until x.size / 2) for (ch in 0..1) {
            val v = x[2 * i + ch]
            buf[ch][i and mask] = v
            val lfo = sin(2 * PI * 0.8 * i / RATE + ch * PI / 2)
            val pos = i - (0.018 + 0.005 * lfo) * RATE
            val i0 = floor(pos).toInt()
            val fr = (pos - i0).toFloat()
            val s0 = buf[ch][i0 and mask]
            val s1 = buf[ch][(i0 + 1) and mask]
            x[2 * i + ch] = v * (1 - 0.4f * a) + (s0 + (s1 - s0) * fr) * 0.7f * a
        }
    }

    private fun echo(x: FloatArray, a: Float) {
        val d = (0.35 * RATE).toInt()
        val mask = 32767
        val buf = Array(2) { FloatArray(mask + 1) }
        for (i in 0 until x.size / 2) for (ch in 0..1) {
            val v = x[2 * i + ch]
            val del = buf[ch][(i - d) and mask]
            x[2 * i + ch] = v + del * 0.7f * a
            buf[ch][i and mask] = v + del * 0.4f
        }
    }

    /** Reverb tipo Freeverb (8 peines + 4 pasa-todo por canal). */
    private fun reverb(x: FloatArray, a: Float) {
        val ct = intArrayOf(1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617)
        val at = intArrayOf(556, 441, 341, 225)
        for (ch in 0..1) {
            val sp = if (ch == 1) 23 else 0
            val cb = Array(8) { FloatArray(ct[it] + sp) }
            val ci = IntArray(8)
            val cf = FloatArray(8)
            val ab = Array(4) { FloatArray(at[it] + sp) }
            val ai = IntArray(4)
            for (i in 0 until x.size / 2) {
                val inp = x[2 * i + ch] * 0.015f
                var o = 0f
                for (k in 0 until 8) {
                    val b = cb[k]
                    val y = b[ci[k]]
                    cf[k] = y * 0.8f + cf[k] * 0.2f
                    b[ci[k]] = inp + cf[k] * 0.84f
                    if (++ci[k] >= b.size) ci[k] = 0
                    o += y
                }
                for (k in 0 until 4) {
                    val b = ab[k]
                    val bo = b[ai[k]]
                    val y = -o + bo
                    b[ai[k]] = o + bo * 0.5f
                    if (++ai[k] >= b.size) ai[k] = 0
                    o = y
                }
                x[2 * i + ch] = x[2 * i + ch] * (1 - 0.3f * a) + o * 3f * a
            }
        }
    }

    // ---------------- utilidades ----------------

    fun writeWav(f: File, pcm: Pcm) {
        val bytes = pcm.data.size * 2
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16).put("data".toByteArray()).putInt(bytes)
        val body = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        body.asShortBuffer().put(pcm.data)
        f.outputStream().buffered().use { it.write(h.array()); it.write(body.array()) }
    }

    /** [n] picos (0..1) de la forma de onda de todo el audio del archivo, o null si no hay audio o es demasiado largo. */
    fun peaks(path: String, durMs: Long, n: Int): FloatArray? {
        if (durMs > 300_000) return null
        val pcm = AudioMix.decode(path, 0, durMs * 1000 + 1_000_000, { false }) ?: return null
        val frames = pcm.data.size / pcm.ch
        if (frames < n) return null
        val out = FloatArray(n)
        for (b in 0 until n) {
            val s = (b.toLong() * frames / n).toInt()
            val e = ((b + 1L) * frames / n).toInt()
            var m = 0
            var f = s
            while (f < e) { m = max(m, abs(pcm.data[f * pcm.ch].toInt())); f += 4 }
            out[b] = m / 32768f
        }
        val mx = out.maxOrNull() ?: 0f
        if (mx <= 0f) return null
        for (b in 0 until n) out[b] = sqrt(out[b] / mx)
        return out
    }
}
