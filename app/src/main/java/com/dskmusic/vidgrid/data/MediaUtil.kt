package com.dskmusic.vidgrid.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import com.dskmusic.vidgrid.render.Geometry
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

class VideoInfo(val durationMs: Long, val w: Int, val h: Int)

object MediaUtil {
    /** 0 vídeo, 1 imagen fija, 2 GIF animado (según la extensión del archivo guardado). */
    fun kindOf(f: File): Int = when (f.extension.lowercase()) {
        "gif" -> 2
        "jpg", "jpeg", "png", "webp", "bmp", "heic", "heif" -> 1
        else -> 0
    }

    /** Decodifica una imagen (aplicando su orientación EXIF) con el lado mayor limitado a [maxSide]. */
    fun loadBitmap(f: File, maxSide: Int): Bitmap? = try {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(f)) { d, info, _ ->
                val sz = max(info.size.width, info.size.height)
                if (sz > maxSide) { val k = maxSide / sz.toFloat(); d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) }
                d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
        } else {
            val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(f.path, o)
            var ss = 1
            while (max(o.outWidth, o.outHeight) / ss > maxSide) ss *= 2
            android.graphics.BitmapFactory.decodeFile(f.path, android.graphics.BitmapFactory.Options().apply { inSampleSize = ss })
        }
    } catch (_: Throwable) {
        null
    }

    /** Duración y tamaño de cualquier medio de celda: vídeo, imagen (5 s por defecto) o GIF (su duración). */
    fun anyInfo(f: File): VideoInfo? = when (kindOf(f)) {
        0 -> videoInfo(f)
        2 -> android.graphics.Movie.decodeFile(f.path)?.let { VideoInfo(it.duration().toLong().takeIf { d -> d > 0 } ?: 3000L, it.width(), it.height()) }
        else -> loadBitmap(f, 2048)?.let { VideoInfo(5000L, it.width, it.height).also { _ -> it.recycle() } }
    }

    fun audioDuration(f: File): Long {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L } catch (_: Exception) { 0L } finally { r.release() }
    }

    /** Duración y tamaño (ya girado) de un vídeo, o null si no es un vídeo válido. */
    fun videoInfo(f: File): VideoInfo? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.path)
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == null) return null
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return null
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return null
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
            if (d <= 0) null else VideoInfo(d, w, h)
        } catch (_: Exception) {
            null
        } finally {
            r.release()
        }
    }

    fun frame(f: File, atMs: Long, maxSide: Int): Bitmap? {
        if (kindOf(f) != 0) return loadBitmap(f, maxSide)
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(f.path)
            val b = r.getFrameAtTime(atMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val s = maxSide.toFloat() / max(b.width, b.height)
            if (s < 1f) Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true) else b
        } catch (_: Exception) {
            null
        } finally {
            r.release()
        }
    }

    /** Luminancia media (0..255) de un bitmap, muestreada. */
    fun meanLuma(b: Bitmap): Float {
        val s = Bitmap.createScaledBitmap(b, 24, 24, true)
        var sum = 0f
        for (y in 0 until 24) for (x in 0 until 24) {
            val c = s.getPixel(x, y)
            sum += 0.299f * (c shr 16 and 255) + 0.587f * (c shr 8 and 255) + 0.114f * (c and 255)
        }
        if (s !== b) s.recycle()
        return sum / 576f
    }

    /** Fotograma con imagen del vídeo: prueba varios instantes y devuelve el primero que no sea oscuro (o el más claro). */
    fun bestFrame(f: File, fromMs: Long, toMs: Long, maxSide: Int): Bitmap? {
        var best: Bitmap? = null
        var bestL = -1f
        for (k in doubleArrayOf(0.0, 0.15, 0.3, 0.5, 0.7, 0.9)) {
            val b = frame(f, fromMs + ((toMs - fromMs) * k).toLong(), maxSide) ?: continue
            val l = meanLuma(b)
            if (l > bestL) { best = b; bestL = l }
            if (l > 35f) break
        }
        return best
    }

    /** n miniaturas repartidas por el vídeo (para la tira del editor). Bloqueante. */
    fun filmstrip(f: File, durMs: Long, n: Int, maxSide: Int): List<Bitmap> {
        if (kindOf(f) != 0) return loadBitmap(f, maxSide)?.let { b -> List(n) { b } } ?: emptyList()
        val r = MediaMetadataRetriever()
        val out = ArrayList<Bitmap>()
        try {
            r.setDataSource(f.path)
            for (i in 0 until n) {
                val t = durMs * (2 * i + 1) / (2 * n)
                val b = r.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: continue
                val s = maxSide.toFloat() / max(b.width, b.height)
                out.add(Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true))
            }
        } catch (_: Exception) {
        } finally {
            r.release()
        }
        return out
    }

    /** Miniatura del proyecto: fondo + primer fotograma de cada celda con su esquina redondeada. */
    fun makeThumb(p: Project, dir: File, out: File) {
        val w = 360f
        val h = w / p.ratio
        val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val s = p.style
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        paint.shader = if (s.bgType == 1) LinearGradient(0f, 0f, w, h, s.bg1, s.bg2, Shader.TileMode.CLAMP) else null
        paint.color = s.bg1
        cv.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val rects = Geometry.cellRects(p, w, h)
        Geometry.order(p).forEach { i ->
            val r = rects.getOrNull(i) ?: return@forEach
            val c = p.cells.getOrNull(i)
            val fr = c?.path?.let { bestFrame(File(dir, it), c.effStartMs, c.endMs, 240) }
            val rad = s.radius * w / 1000f
            cv.save()
            cv.clipPath(Path().apply { addRoundRect(r, rad, rad, Path.Direction.CW) })
            if (fr == null) {
                paint.color = 0xFF222228.toInt(); cv.drawRect(r, paint)
            } else {
                // cover
                val sc = max(r.width() / fr.width, r.height() / fr.height)
                val sw = fr.width * sc
                val sh = fr.height * sc
                val dst = RectF(r.centerX() - sw / 2, r.centerY() - sh / 2, r.centerX() + sw / 2, r.centerY() + sh / 2)
                cv.drawBitmap(fr, null, dst, paint)
            }
            cv.restore()
        }
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
    }
}



