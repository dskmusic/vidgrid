package com.dskmusic.vidgrid.data

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

const val MAX_CELLS = 6

@Serializable
data class Cell(
    val path: String? = null,            // nombre de archivo dentro de la carpeta media del proyecto
    val durationMs: Long = 0,
    val vw: Int = 0,                     // tamaño del vídeo ya girado según metadatos
    val vh: Int = 0,
    val trimStartMs: Long = 0,
    val trimEndMs: Long = 0,             // 0 = hasta el final
    val speed: Float = 1f,               // 0.5 / 1 / 2
    val volume: Float = 1f,
    val muted: Boolean = false,
    val zoom: Float = 1f,                // >= 1
    val panX: Float = 0f,                // -1..1 (fracción del recorrido posible)
    val panY: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val rot: Int = 0,                    // cuartos de vuelta 0..3
    val filter: Int = 0,
    val brightness: Float = 0f,          // -0.5..0.5
    val contrast: Float = 1f,            // 0.5..1.5
    val saturation: Float = 1f,          // 0..2
    val sharpness: Float = 0f,           // 0..1
    val syncOffsetMs: Int = 0,           // se salta este tramo del inicio (latencia BT)
    val borderOverride: Boolean = false,
    val borderW: Float = 0f,
    val borderColor: Int = 0xFFFFFFFF.toInt(),
) {
    val hasMedia get() = path != null
    val endMs get() = if (trimEndMs <= 0) durationMs else min(trimEndMs, durationMs)
    val effStartMs get() = min(trimStartMs + syncOffsetMs, max(endMs - 100, 0))
    /** Duración en el mosaico (ya con la velocidad aplicada). */
    val lenMs get() = if (!hasMedia) 0L else max(100L, ((endMs - effStartMs) / speed).toLong())
}

@Serializable
data class Style(
    val bgType: Int = 1,                 // 0 sólido, 1 degradado, 2 imagen
    val bg1: Int = 0xFF1B1B3A.toInt(),
    val bg2: Int = 0xFF693668.toInt(),
    val bg3: Int = 0xFFA74482.toInt(),
    val bg3On: Boolean = false,
    val bgAngle: Float = 45f,
    val bgImage: String? = null,
    val gap: Float = 12f,                // milésimas del ancho
    val margin: Float = 12f,
    val border: Float = 0f,
    val borderColor: Int = 0xFFFFFFFF.toInt(),
    val radius: Float = 20f,
    val shadow: Int = 0,                 // 0 nada, 1 sombra, 2 glow
    val glowColor: Int = 0xFF00E5FF.toInt(),
    val anim: Int = 0,                   // 0 nada, 1 fade, 2 slide, 3 zoom
    val stagger: Int = 150,              // ms entre celdas
)

@Serializable
data class Project(
    val id: String,
    val name: String,
    val aspect: Int = 0,
    val layout: String = "g4",
    val cells: List<Cell> = emptyList(),
    val style: Style = Style(),
    val musicPath: String? = null,
    val musicVol: Float = 0.6f,
    val title: String = "",
    val titleColor: Int = 0xFFFFFFFF.toInt(),
    val titleSize: Float = 6f,           // % del alto
    val titleX: Float = 0.5f,
    val titleY: Float = 0.08f,
    val titleFont: Int = 0,
    val intro: CardSpec = CardSpec(template = "title_clean"),
    val outro: CardSpec = CardSpec(template = "outro_thanks"),
    val created: Long = 0,
    val modified: Long = 0,
) {
    val ratio get() = Aspects.ratio(aspect)
    /** Duración del mosaico (celda más larga). */
    val contentMs get() = max(1000L, cells.maxOfOrNull { it.lenMs } ?: 0L)
    val introMs get() = if (intro.on) intro.durationMs.toLong() else 0L
    val outroMs get() = if (outro.on) outro.durationMs.toLong() else 0L
    /** Duración total: intro + mosaico + salida. */
    val durationMs get() = introMs + contentMs + outroMs
    val hasAnyMedia get() = cells.any { it.hasMedia }
    fun withCell(i: Int, f: (Cell) -> Cell) = copy(cells = cells.mapIndexed { j, c -> if (j == i) f(c) else c })
}

object Aspects {
    val labels = listOf("9:16", "1:1", "16:9", "4:5")
    private val ratios = floatArrayOf(9f / 16f, 1f, 16f / 9f, 4f / 5f)
    fun ratio(i: Int) = ratios[i.coerceIn(0, 3)]
}

class LayoutDef(val id: String, val label: String, val rects: List<FloatArray>, val experimental: Boolean = false) {
    val count get() = rects.size
}

object Layouts {
    private fun r(l: Float, t: Float, rr: Float, b: Float) = floatArrayOf(l, t, rr, b)
    val all = listOf(
        LayoutDef("h2", "1×2", listOf(r(0f, 0f, .5f, 1f), r(.5f, 0f, 1f, 1f))),
        LayoutDef("v2", "2×1", listOf(r(0f, 0f, 1f, .5f), r(0f, .5f, 1f, 1f))),
        LayoutDef("g4", "2×2", listOf(r(0f, 0f, .5f, .5f), r(.5f, 0f, 1f, .5f), r(0f, .5f, .5f, 1f), r(.5f, .5f, 1f, 1f))),
        LayoutDef("h3", "1×3", listOf(r(0f, 0f, 1f / 3, 1f), r(1f / 3, 0f, 2f / 3, 1f), r(2f / 3, 0f, 1f, 1f))),
        LayoutDef("v3", "3×1", listOf(r(0f, 0f, 1f, 1f / 3), r(0f, 1f / 3, 1f, 2f / 3), r(0f, 2f / 3, 1f, 1f))),
        LayoutDef("t12", "1+2", listOf(r(0f, 0f, 1f, .5f), r(0f, .5f, .5f, 1f), r(.5f, .5f, 1f, 1f))),
        LayoutDef("b21", "2+1", listOf(r(0f, 0f, .5f, .5f), r(.5f, 0f, 1f, .5f), r(0f, .5f, 1f, 1f))),
        LayoutDef("l12", "1|2", listOf(r(0f, 0f, .5f, 1f), r(.5f, 0f, 1f, .5f), r(.5f, .5f, 1f, 1f))),
        LayoutDef("r21", "2|1", listOf(r(0f, 0f, .5f, .5f), r(0f, .5f, .5f, 1f), r(.5f, 0f, 1f, 1f))),
        LayoutDef("t13", "1+3", listOf(r(0f, 0f, 1f, .6f), r(0f, .6f, 1f / 3, 1f), r(1f / 3, .6f, 2f / 3, 1f), r(2f / 3, .6f, 1f, 1f))),
        LayoutDef(
            "g6", "2×3",
            listOf(
                r(0f, 0f, .5f, 1f / 3), r(.5f, 0f, 1f, 1f / 3), r(0f, 1f / 3, .5f, 2f / 3),
                r(.5f, 1f / 3, 1f, 2f / 3), r(0f, 2f / 3, .5f, 1f), r(.5f, 2f / 3, 1f, 1f),
            ), experimental = true,
        ),
        LayoutDef(
            "g6w", "3×2",
            listOf(
                r(0f, 0f, 1f / 3, .5f), r(1f / 3, 0f, 2f / 3, .5f), r(2f / 3, 0f, 1f, .5f),
                r(0f, .5f, 1f / 3, 1f), r(1f / 3, .5f, 2f / 3, 1f), r(2f / 3, .5f, 1f, 1f),
            ), experimental = true,
        ),
    )

    /** Layout interno de una sola celda (editor de celda). No aparece en el selector. */
    val single = LayoutDef("one", "1", listOf(r(0f, 0f, 1f, 1f)))

    fun byId(id: String) = if (id == "one") single else all.firstOrNull { it.id == id } ?: all[2]
}

/** Nombres en el string-array `filter_names` (13 entradas, mismo orden que el shader). */
const val FILTER_COUNT = 13



