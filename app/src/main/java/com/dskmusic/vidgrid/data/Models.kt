package com.dskmusic.vidgrid.data

import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

const val MAX_CELLS = 6

/** Efectos de audio de una celda. [aSpeed] = velocidad solo del audio (el vídeo no cambia de duración); [pitch] en semitonos. */
@Serializable
data class Fx(
    val pitch: Int = 0,
    val aSpeed: Float = 1f,
    val reverb: Float = 0f,
    val chorus: Float = 0f,
    val echo: Float = 0f,
    val robot: Float = 0f,
    val bass: Float = 0f,                // dB
    val treble: Float = 0f,              // dB
    val denoise: Boolean = false,        // filtro paso alto (quita ruido grave)
    val norm: Boolean = false,           // normalizar volumen
    val fadeIn: Int = 0,                 // ms
    val fadeOut: Int = 0,
    val aec: Boolean = false,            // quitar el eco de las guías que sonaban al grabar (usa Cell.echoRefs)
) {
    val on get() = this != Fx()
}

/** Una guía que sonaba por el altavoz al grabar una celda: sirve de referencia para quitar su eco. */
@Serializable
data class EchoRef(
    val file: String, val startMs: Long, val endMs: Long, val speed: Float, val vol: Float,
    /** > 0: la referencia es el metrónomo (no un archivo): [startMs] es la fase del compás al empezar a grabar. */
    val metroBpm: Int = 0, val metroPulses: Int = 0,
)

@Serializable
data class Cell(
    val path: String? = null,            // nombre de archivo dentro de la carpeta media del proyecto
    val kind: Int = 0,                   // 0 vídeo, 1 imagen fija, 2 GIF animado
    val audio: String? = null,           // celda de solo audio: archivo de audio; [path] es entonces la imagen de fondo (kind 1)
    val fx: Fx = Fx(),
    val echoRefs: List<EchoRef> = emptyList(),
    val rect: List<Float>? = null,       // posición libre (izq, arriba, der, abajo) en fracciones del lienzo; null = la del diseño
    val z: Int = 0,                      // orden de capas: mayor = por encima
    val overlays: List<Overlay> = emptyList(),   // emojis, formas y stickers dentro de esta celda
    val name: String = "",               // nombre visible del vídeo (el del archivo importado o "Grabación hh:mm")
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
    val startMs: Long = 0,               // inicio dentro del mosaico (solo en el modo "inicios propios")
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
    val anim: Int = 0,                   // animación de entrada (índice de CellAnim: 0 ninguna)
    val animLoop: Int = 0,               // animación en bucle
    val animOut: Int = 0,                // animación de salida
    val animDur: Int = 600,              // duración de la entrada y de la salida (ms)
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
    val musicMode: Int = 0,              // 0 una pista general, 1 pistas independientes (intro / mosaico / final)
    val music: Music = Music(),
    val musicIntro: Music = Music(),
    val musicMain: Music = Music(),
    val musicOutro: Music = Music(),
    val cellsVol: Float = 1f,            // volumen general del audio de las celdas
    val overlays: List<Overlay> = emptyList(),   // emojis, formas y stickers sobre el mosaico
    val title: String = "",
    val titleColor: Int = 0xFFFFFFFF.toInt(),
    val titleSize: Float = 6f,           // % del alto
    val titleX: Float = 0.5f,
    val titleY: Float = 0.08f,
    val titleFont: Int = 0,
    val intro: CardSpec = CardSpec(template = "title_clean"),
    val outro: CardSpec = CardSpec(template = "outro_thanks"),
    // ---- Escena actual (los campos layout/cells/style/overlays/intro/outro de arriba y estos son los de la escena que se edita) ----
    val playMode: Int = 0,               // 0 todas las celdas a la vez, 1 inicio propio por celda, 2 una tras otra
    val waitHidden: Boolean = false,     // celdas que aún no han empezado: ocultas (si no, se ve su primer fotograma)
    val endHide: Boolean = false,        // al terminar una celda se oculta (si no, se queda en su último fotograma)
    val holdMs: Long = 0,                // tiempo extra manteniendo el último fotograma al final del mosaico
    val transition: Int = 0,             // paso a la escena siguiente: 0 corte, 1 fundido
    val transMs: Int = 600,
    val sceneMusic: Music = Music(),     // pista opcional que solo suena en esta escena
    /** Resto de escenas (la de la posición [cur] aquí está desactualizada: manda la que está en los campos de arriba). Vacío = una sola escena. */
    val scenes: List<Scene> = emptyList(),
    val cur: Int = 0,
    val created: Long = 0,
    val modified: Long = 0,
) {
    val ratio get() = Aspects.ratio(aspect)
    /** Inicio de la celda [i] dentro del mosaico (ms, sin contar la pantalla inicial). */
    fun cellStart(i: Int): Long = when (playMode) {
        1 -> cells.getOrNull(i)?.startMs ?: 0L
        2 -> cells.take(i).sumOf { it.lenMs }
        else -> 0L
    }
    /** Duración del mosaico: hasta que acaba la última celda, más el tiempo de mantener el último fotograma. */
    val contentMs get() = max(1000L, (cells.indices.maxOfOrNull { cellStart(it) + cells[it].lenMs } ?: 0L) + holdMs)
    val introMs get() = if (intro.on) intro.durationMs.toLong() else 0L
    val outroMs get() = if (outro.on) outro.durationMs.toLong() else 0L
    /** Duración de esta escena: intro + mosaico + salida. */
    val durationMs get() = introMs + contentMs + outroMs
    /** Hay algún vídeo/imagen en cualquier escena. */
    val hasAnyMedia get() = allScenes.any { s -> s.cells.any { it.hasMedia } }

    // ---- Escenas ----
    fun toScene() = Scene(layout, cells, style, overlays, intro, outro, playMode, waitHidden, endHide, holdMs, transition, transMs, sceneMusic)
    fun withScene(s: Scene) = copy(
        layout = s.layout, cells = s.cells, style = s.style, overlays = s.overlays, intro = s.intro, outro = s.outro,
        playMode = s.playMode, waitHidden = s.waitHidden, endHide = s.endHide, holdMs = s.holdMs, transition = s.transition,
        transMs = s.transMs, sceneMusic = s.sceneMusic,
    )
    /** Todas las escenas, con la actual al día. */
    val allScenes: List<Scene> get() = if (scenes.size <= 1) listOf(toScene()) else scenes.mapIndexed { i, s -> if (i == cur) toScene() else s }
    val sceneCount get() = allScenes.size
    /** Cada escena como un proyecto independiente (para exportar). */
    fun sceneProjects(): List<Project> = allScenes.map { withScene(it).copy(scenes = emptyList(), cur = 0) }
    /** Duración de todo el vídeo: suma de todas las escenas. */
    val totalMs get() = if (scenes.size <= 1) durationMs else sceneProjects().sumOf { it.durationMs }
    /** Máximo de celdas con vídeo a la vez en cualquier escena (para decidir la resolución máxima). */
    val maxCells get() = allScenes.maxOf { it.cells.size }
    /** Cambia a la escena [i] (la actual se guarda en la lista). */
    fun select(i: Int): Project {
        val all = allScenes
        val k = i.coerceIn(0, all.size - 1)
        return withScene(all[k]).copy(scenes = if (all.size > 1) all else emptyList(), cur = k)
    }
    /** Forma comparable para saber si hay cambios sin guardar: cambiar de escena no cuenta. */
    fun canon(): Project = if (scenes.size <= 1) copy(scenes = emptyList(), cur = 0, modified = 0) else withScene(Scene()).copy(scenes = allScenes, cur = 0, modified = 0)
    /** Pistas de música activas con su sección de la línea de tiempo (de esta escena). */
    fun musicTracks(): List<MusicTrack> {
        val multi = scenes.size > 1
        if (musicMode == 0 || multi) return buildList {
            if (music.on) add(MusicTrack(0, music, 0, durationMs))
            if (multi && sceneMusic.on) add(MusicTrack(2, sceneMusic, 0, durationMs))
        }
        val a = introMs
        val b = introMs + contentMs
        return buildList {
            if (intro.on && musicIntro.on) add(MusicTrack(1, musicIntro, 0, a))
            if (musicMain.on) add(MusicTrack(2, musicMain, a, b))
            if (outro.on && musicOutro.on) add(MusicTrack(3, musicOutro, b, durationMs))
        }
    }

    fun withCell(i: Int, f: (Cell) -> Cell) = copy(cells = cells.mapIndexed { j, c -> if (j == i) f(c) else c })
}

/** Velo negro (0..1) del fundido entre escenas: sube al final de una escena y baja al principio de la siguiente. */
fun dipAlpha(localMs: Long, durMs: Long, outTrans: Int, outMs: Int, inTrans: Int, inMs: Int, hasNext: Boolean): Float {
    var a = 0f
    if (outTrans == 1 && hasNext) { val half = outMs / 2f; val rem = durMs - localMs; if (rem < half) a = max(a, 1f - rem / half) }
    if (inTrans == 1) { val half = inMs / 2f; if (localMs < half) a = max(a, 1f - localMs / half) }
    return a.coerceIn(0f, 1f)
}

/** Una escena: un mosaico completo con su diseño, celdas, estilo, decoraciones, pantallas inicial/final y modo de reproducción. */
@Serializable
data class Scene(
    val layout: String = "g4",
    val cells: List<Cell> = emptyList(),
    val style: Style = Style(),
    val overlays: List<Overlay> = emptyList(),
    val intro: CardSpec = CardSpec(),
    val outro: CardSpec = CardSpec(),
    val playMode: Int = 0,
    val waitHidden: Boolean = false,
    val endHide: Boolean = false,
    val holdMs: Long = 0,
    val transition: Int = 0,
    val transMs: Int = 600,
    val sceneMusic: Music = Music(),
)

/** Una pista de música: archivo, volumen, recorte (inicio/fin) y fundidos. */
@Serializable
data class Music(
    val path: String? = null, val name: String = "", val vol: Float = 0.7f,
    val startMs: Long = 0, val endMs: Long = 0, val durationMs: Long = 0,
    val fadeAuto: Boolean = true, val fadeInMs: Int = 800, val fadeOutMs: Int = 1200,
) {
    val on get() = path != null
    val clipEnd get() = if (endMs <= 0) durationMs else min(endMs, durationMs)
    val clipLen get() = max(500L, clipEnd - startMs)
}

/** Pista colocada en la línea de tiempo: [slot] 0 general, 1 intro, 2 mosaico, 3 final; suena entre [from] y [to] (ms). */
class MusicTrack(val slot: Int, val music: Music, val from: Long, val to: Long) {
    /** Factor de volumen (0..1) en la posición global [pos] por los fundidos de entrada y salida de su sección. */
    fun fade(pos: Long): Float {
        val len = max(1L, to - from)
        val fin = if (music.fadeAuto) min(1000L, len / 5) else music.fadeInMs.toLong()
        val fout = if (music.fadeAuto) min(1500L, len / 4) else music.fadeOutMs.toLong()
        val l = pos - from
        var f = 1f
        if (fin > 0 && l < fin) f = min(f, l.toFloat() / fin)
        if (fout > 0 && len - l < fout) f = min(f, (len - l).toFloat() / fout)
        return f.coerceIn(0f, 1f)
    }
}

object Aspects {
    val labels = listOf("9:16", "1:1", "16:9", "21:9", "3:4")
    private val ratios = floatArrayOf(9f / 16f, 1f, 16f / 9f, 21f / 9f, 3f / 4f)
    fun ratio(i: Int) = ratios[i.coerceIn(0, 4)]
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











