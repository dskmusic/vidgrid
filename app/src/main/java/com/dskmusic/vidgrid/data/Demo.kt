package com.dskmusic.vidgrid.data

import android.content.Context
import java.io.File
import kotlin.math.min
import kotlin.random.Random

/** Proyecto de demostración aleatorio: cada vez otro diseño, aspecto, clips, estilo y pantalla de inicio. */
object Demo {
    private val clips = listOf("demo_vid_02.mp4", "demo_vid_03.mp4", "demo_vid_04.mp4", "demo_vid_06.mp4")

    fun create(ctx: Context, store: ProjectStore): Project? {
        val r = Random
        val picked = clips.shuffled(r).take(3)
        val layout = Layouts.all.filter { !it.experimental && it.count == picked.size }.random(r)
        val aspect = Aspects.labels.indexOf("3:4")
        var p = store.create("Demo " + (100 + r.nextInt(900)), aspect, layout)
        val dir = store.mediaDir(p.id)
        val cells = picked.mapIndexed { i, name ->
            val f = File(dir, "demo_$i.mp4")
            ctx.assets.open("demo/$name").use { input -> f.outputStream().use { input.copyTo(it) } }
            val info = MediaUtil.videoInfo(f) ?: return null
            Cell(
                path = f.name, durationMs = info.durationMs, vw = info.w, vh = info.h,
                trimEndMs = min(info.durationMs, 4000L), filter = if (r.nextFloat() < 0.5f) listOf(1, 2, 3, 4, 5, 6, 7, 11, 12).random(r) else 0,
            )
        }
        val tpl = Cards.get("title_stack")          // dos líneas animadas: "VidGrid" y "by DSK"
        val out = Cards.get("outro_social")         // cierre típico de "sígueme"
        p = p.copy(
            cells = cells, style = randomStyle(Style(), r),
            intro = CardSpec(on = true, template = tpl.id, texts = listOf("VidGrid", "by DSK"), durationMs = tpl.durationMs),
            outro = CardSpec(on = true, template = out.id, durationMs = out.durationMs),
        )
        return store.save(p)
    }
}





