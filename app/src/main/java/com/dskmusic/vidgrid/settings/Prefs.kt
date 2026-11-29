package com.dskmusic.vidgrid.settings

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import com.dskmusic.vidgrid.data.AppJson
import com.dskmusic.vidgrid.data.Style
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Ajustes de la app (SharedPreferences) con estado de Compose para que la UI reaccione. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("vidgrid", Context.MODE_PRIVATE)

    private val _lang = mutableIntStateOf(sp.getInt("lang", 0))             // 0 automático (idioma del sistema), 1 español, 2 inglés
    private val _theme = mutableIntStateOf(sp.getInt("theme", 0))            // 0 auto, 1 claro, 2 oscuro, 3 OLED
    private val _accent = mutableIntStateOf(sp.getInt("accent", 0xFF00B0FF.toInt()))
    private val _countdown = mutableIntStateOf(sp.getInt("countdown", 3))
    private val _syncOffset = mutableIntStateOf(sp.getInt("syncOffset", 0))
    private val _echoCancel = mutableStateOf(sp.getBoolean("echoCancel", true))
    private val _micAec = mutableStateOf(sp.getBoolean("micAec", true))
    private val _metroOn = mutableStateOf(sp.getBoolean("metroOn", false))
    private val _metroBpm = mutableIntStateOf(sp.getInt("metroBpm", 100))
    private val _metroSig = mutableIntStateOf(sp.getInt("metroSig", 2))        // índice en Metronome.SIGS (2 = 4/4)
    private val _metroSound = mutableStateOf(sp.getBoolean("metroSound", false))
    private val _tutorial =mutableStateOf(sp.getBoolean("tutorialDone", false))
    private val _exportRes = mutableIntStateOf(sp.getInt("exportRes", 720))
    private val _bitrate = mutableIntStateOf(sp.getInt("bitrate", 8))          // Mbps
    private val _recents = mutableStateOf(sp.getString("recents", "")!!.split(',').mapNotNull { it.toLongOrNull()?.toInt() })

    var lang: Int get() = _lang.intValue; set(v) { _lang.intValue = v; sp.edit().putInt("lang", v).apply() }
    var theme: Int get() = _theme.intValue; set(v) { _theme.intValue = v; sp.edit().putInt("theme", v).apply() }
    var accent: Int get() = _accent.intValue; set(v) { _accent.intValue = v; sp.edit().putInt("accent", v).apply() }
    var countdown: Int get() = _countdown.intValue; set(v) { _countdown.intValue = v; sp.edit().putInt("countdown", v).apply() }
    var syncOffset: Int get() = _syncOffset.intValue; set(v) { _syncOffset.intValue = v; sp.edit().putInt("syncOffset", v).apply() }
    /** Al grabar sin auriculares, guarda las guías que sonaban para poder quitar su eco después. */
    var echoCancel: Boolean get() = _echoCancel.value; set(v) { _echoCancel.value = v; sp.edit().putBoolean("echoCancel", v).apply() }
    /** Grabando solo audio, usa la fuente de micrófono con cancelación de eco del sistema. */
    var micAec: Boolean get() = _micAec.value; set(v) { _micAec.value = v; sp.edit().putBoolean("micAec", v).apply() }
    var metroOn: Boolean get() = _metroOn.value; set(v) { _metroOn.value = v; sp.edit().putBoolean("metroOn", v).apply() }
    var metroBpm: Int get() = _metroBpm.intValue; set(v) { _metroBpm.intValue = v.coerceIn(40, 240); sp.edit().putInt("metroBpm", _metroBpm.intValue).apply() }
    var metroSig: Int get() = _metroSig.intValue; set(v) { _metroSig.intValue = v; sp.edit().putInt("metroSig", v).apply() }
    /** Metrónomo con sonido aunque no haya auriculares (con auriculares siempre suena; sin ellos, por defecto solo se ve). */
    var metroSound: Boolean get() = _metroSound.value; set(v) { _metroSound.value = v; sp.edit().putBoolean("metroSound", v).apply() }
    var tutorialDone: Boolean get() = _tutorial.value; set(v) { _tutorial.value = v; sp.edit().putBoolean("tutorialDone", v).apply() }
    var exportRes: Int get() = _exportRes.intValue; set(v) { _exportRes.intValue = v; sp.edit().putInt("exportRes", v).apply() }
    var bitrate: Int get() = _bitrate.intValue; set(v) { _bitrate.intValue = v; sp.edit().putInt("bitrate", v).apply() }
    private val _apiVer = mutableIntStateOf(0)
    /** Cambia cada vez que se edita una clave de API (para refrescar la pantalla de Ajustes). */
    val apiVersion: Int get() = _apiVer.intValue
    /** Clave de API puesta por el usuario ("" = usar la de compilación, si la hay). */
    fun apiKey(name: String): String = sp.getString("api_" + name.lowercase(), "") ?: ""
    fun setApiKey(name: String, v: String) { sp.edit().putString("api_" + name.lowercase(), v.trim()).apply(); _apiVer.intValue++ }
    val recents: List<Int> get() = _recents.value

    fun addRecent(c: Int) {
        val l = (listOf(c) + _recents.value.filter { it != c }).take(12)
        _recents.value = l
        sp.edit().putString("recents", l.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString() }).apply()
    }
}

@Serializable
data class NamedStyle(val name: String, val style: Style)

/** Presets de estilo: los incluidos + los que guarda el usuario en presets.json. */
class PresetStore(ctx: Context) {
    private val file = File(ctx.filesDir, "presets.json")

    val builtIn = listOf(
        NamedStyle("none", Style(bgType = 0, bg1 = 0xFF101018.toInt(), gap = 8f, margin = 8f, border = 0f, radius = 0f, shadow = 0, anim = 0)),
        NamedStyle("Neon", Style(bgType = 1, bg1 = 0xFF0B0B1E.toInt(), bg2 = 0xFF3A0CA3.toInt(), bg3On = false, bgAngle = 60f, gap = 14f, margin = 14f, border = 5f, borderColor = 0xFF00F5FF.toInt(), radius = 28f, shadow = 2, glowColor = 0xFFFF00E5.toInt(), anim = 3)),
        NamedStyle("Retro", Style(bgType = 0, bg1 = 0xFFF2E3C6.toInt(), gap = 16f, margin = 22f, border = 8f, borderColor = 0xFF3B2A1A.toInt(), radius = 6f, shadow = 1, anim = 1)),
        NamedStyle("Minimal", Style(bgType = 0, bg1 = 0xFFFFFFFF.toInt(), gap = 8f, margin = 8f, border = 0f, radius = 0f, shadow = 0, anim = 0)),
        NamedStyle("Sunset", Style(bgType = 1, bg1 = 0xFFFF512F.toInt(), bg2 = 0xFFDD2476.toInt(), bg3On = false, bgAngle = 135f, gap = 12f, margin = 18f, radius = 40f, shadow = 1, anim = 2)),
        NamedStyle("Cyber", Style(bgType = 1, bg1 = 0xFF000000.toInt(), bg2 = 0xFF2D0A4E.toInt(), bg3On = false, bgAngle = 90f, gap = 8f, margin = 8f, border = 4f, borderColor = 0xFF39FF14.toInt(), radius = 8f, shadow = 2, glowColor = 0xFF39FF14.toInt(), anim = 2)),
        NamedStyle("Pastel", Style(bgType = 1, bg1 = 0xFFFFC8DD.toInt(), bg2 = 0xFFBDE0FE.toInt(), bg3 = 0xFFCDB4DB.toInt(), bg3On = true, bgAngle = 120f, gap = 14f, margin = 18f, border = 6f, borderColor = 0xFFFFFFFF.toInt(), radius = 70f, shadow = 1, anim = 3)),
        NamedStyle("Mint", Style(bgType = 1, bg1 = 0xFF00C9A7.toInt(), bg2 = 0xFF845EC2.toInt(), bg3On = false, bgAngle = 20f, gap = 10f, margin = 10f, border = 3f, borderColor = 0xFFFFFFFF.toInt(), radius = 16f, anim = 1)),
    )

    fun user(): List<NamedStyle> = try {
        AppJson.decodeFromString(ListSerializer(NamedStyle.serializer()), file.readText())
    } catch (_: Exception) {
        emptyList()
    }

    private fun write(l: List<NamedStyle>) = file.writeText(AppJson.encodeToString(ListSerializer(NamedStyle.serializer()), l))

    fun save(name: String, s: Style) = write(user().filter { it.name != name } + NamedStyle(name, s))
    fun delete(name: String) = write(user().filter { it.name != name })
}





