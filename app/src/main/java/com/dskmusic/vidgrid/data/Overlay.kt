package com.dskmusic.vidgrid.data

import android.content.Context
import com.dskmusic.vidgrid.BuildConfig
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Elemento decorativo sobre el mosaico: emoji (0), forma vectorial (1) o sticker/GIF (2). Posición y tamaño relativos al lienzo. */
@Serializable
data class Overlay(
    val id: String,
    val kind: Int,
    val content: String,                  // emoji, id de forma o nombre del archivo del sticker
    val x: Float = 0.5f, val y: Float = 0.5f,
    val size: Float = 0.3f,               // fracción del lado menor
    val rot: Float = 0f,                  // grados
    val color: Int = 0xFFFFFFFF.toInt(),  // formas
    val flip: Boolean = false,
    val startMs: Long = 0, val endMs: Long = 0,   // 0 = hasta el final del mosaico
    val animIn: Int = 0, val animLoop: Int = 0, val animOut: Int = 0,   // índices de CellAnim
    val aspect: Float = 1f,               // ancho/alto del sticker
)

/** Biblioteca de formas (la de Vixa: Phosphor, Tabler, Lucide y Material Symbols). */
object ShapeLib {
    class Item(val id: String, val cat: String, val d: String, val stroke: Float, private val tokens: String) {
        fun matches(q: String) = tokens.contains(q)
    }

    private var cache: List<Item>? = null

    @Synchronized
    fun all(ctx: Context): List<Item> = cache ?: try {
        val arr = JSONArray(ctx.assets.open("wordart/shapes.json").bufferedReader().use { it.readText() })
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            Item(o.getString("i"), o.optString("k"), o.getString("d"), o.optDouble("w", 0.0).toFloat(), (o.optString("n") + " " + o.optString("e") + " " + o.optString("s")).lowercase())
        }
    } catch (_: Exception) {
        emptyList()
    }.also { cache = it }

    fun byId(ctx: Context, id: String) = all(ctx).firstOrNull { it.id == id }

    val categories = listOf("shapes", "symbols", "emoji", "people", "animals", "nature", "food", "music", "sport", "transport", "objects")
}

class StickerItem(val id: String, val title: String, val thumbUrl: String, val url: String, val aspect: Float)

/** Búsqueda de stickers animados en GIPHY y KLIPY (claves en local.properties → BuildConfig). */
object StickerApi {
    val providers = listOf("GIPHY", "KLIPY")

    fun hasKey(provider: String) = com.dskmusic.vidgrid.settings.ApiKeys.get(provider).isNotBlank()

    fun bytes(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 20000
        c.setRequestProperty("User-Agent", "VidGrid")
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    private fun ratio(w: Double, h: Double): Float {
        val r = (w / h).toFloat()
        return if (r.isFinite() && r in 0.1f..10f) r else 1f
    }

    /** Miniatura = GIF pequeño animado; sticker = GIF de tamaño medio (ligero, para no saturar el vídeo). */
    fun search(provider: String, query: String, lang: String): List<StickerItem> {
        val q = URLEncoder.encode(query.take(50), "UTF-8")
        return if (provider == "GIPHY") {
            val u = "https://api.giphy.com/v1/stickers/" + (if (query.isBlank()) "trending" else "search") +
                "?api_key=${com.dskmusic.vidgrid.settings.ApiKeys.get("GIPHY")}&limit=30&rating=g" + (if (query.isBlank()) "" else "&q=$q&lang=$lang")
            val data = JSONObject(String(bytes(u))).optJSONArray("data") ?: return emptyList()
            (0 until data.length()).mapNotNull { i ->
                try {
                    val g = data.getJSONObject(i)
                    val im = g.getJSONObject("images")
                    val mid = im.optJSONObject("fixed_height") ?: im.getJSONObject("original")
                    val small = im.optJSONObject("fixed_width_small") ?: im.optJSONObject("fixed_width") ?: mid
                    StickerItem(g.getString("id"), g.optString("title"), small.getString("url"), mid.getString("url"),
                        ratio(mid.optString("width", "1").toDoubleOrNull() ?: 1.0, mid.optString("height", "1").toDoubleOrNull() ?: 1.0))
                } catch (_: Exception) { null }
            }
        } else {
            val u = "https://api.klipy.com/api/v1/${com.dskmusic.vidgrid.settings.ApiKeys.get("KLIPY")}/stickers/" + (if (query.isBlank()) "trending" else "search") +
                "?page=1&per_page=30&customer_id=vidgrid-user&locale=${if (lang == "es") "es" else "us"}&content_filter=high" + (if (query.isBlank()) "" else "&q=$q")
            val data = JSONObject(String(bytes(u))).optJSONObject("data")?.optJSONArray("data") ?: return emptyList()
            (0 until data.length()).mapNotNull { i ->
                try {
                    val g = data.getJSONObject(i)
                    val file = g.getJSONObject("file")
                    val mid = (file.optJSONObject("md") ?: file.optJSONObject("hd") ?: file.getJSONObject("sm")).getJSONObject("gif")
                    val small = (file.optJSONObject("sm") ?: file.optJSONObject("md") ?: file.getJSONObject("hd")).getJSONObject("gif")
                    StickerItem(g.optString("slug", g.optString("id")), g.optString("title"), small.getString("url"), mid.getString("url"),
                        ratio(mid.optDouble("width", 1.0), mid.optDouble("height", 1.0)))
                } catch (_: Exception) { null }
            }
        }
    }
}
/** Emojis populares con palabras clave en español e inglés para la búsqueda rápida. */
object EmojiSearch {
    private val data = listOf(
        "😀" to "feliz sonrisa smile happy", "😂" to "risa lol laugh jaja", "🤣" to "risa suelo rofl", "😍" to "amor corazones love heart eyes", "🥰" to "amor cariño love",
        "😘" to "beso kiss", "😎" to "gafas cool sol", "🤩" to "estrellas wow star", "🥳" to "fiesta party", "😢" to "llorar triste cry sad", "😭" to "llorar cry",
        "😡" to "enfado angry", "😱" to "susto shock", "🤔" to "pensar think", "🙄" to "ojos eyeroll", "😴" to "dormir sleep", "🤗" to "abrazo hug", "😇" to "angel",
        "😈" to "diablo devil", "💀" to "calavera skull", "👻" to "fantasma ghost", "🤖" to "robot", "👽" to "alien extraterrestre", "💩" to "caca poop",
        "👍" to "like me gusta thumbs up", "👎" to "dislike", "👏" to "aplauso clap", "🙌" to "manos celebrar hands", "🙏" to "gracias rezar pray please", "💪" to "fuerza muscle",
        "👀" to "ojos eyes mirar", "👋" to "hola adios wave hi", "✌️" to "paz victoria peace", "🤞" to "suerte luck", "👌" to "ok perfecto", "🤙" to "llamame call me",
        "❤️" to "corazon amor love heart", "💔" to "roto corazon broken", "💕" to "corazones love", "💖" to "brillo corazon", "💙" to "azul corazon", "💚" to "verde corazon", "💜" to "morado corazon",
        "🔥" to "fuego fire hot", "✨" to "brillo sparkles magia", "⭐" to "estrella star", "🌟" to "estrella brillante", "💥" to "explosion boom", "💯" to "cien perfect", "💫" to "mareo estrellas",
        "🎉" to "fiesta confeti party", "🎂" to "cumple tarta birthday cake", "🎈" to "globo balloon", "🎁" to "regalo gift", "🏆" to "trofeo trophy", "🥇" to "medalla oro gold",
        "🎵" to "musica nota music", "🎶" to "musica notas", "🎤" to "micro cantar mic", "🎧" to "auriculares headphones", "🎸" to "guitarra guitar", "🥁" to "bateria drum",
        "📷" to "camara foto camera", "🎬" to "cine clapper movie", "📱" to "movil phone", "💻" to "ordenador laptop", "🎮" to "juego game", "📺" to "tele tv",
        "🐶" to "perro dog", "🐱" to "gato cat", "🐭" to "raton mouse", "🐰" to "conejo rabbit", "🦊" to "zorro fox", "🐻" to "oso bear", "🐼" to "panda", "🦁" to "leon lion", "🐯" to "tigre tiger",
        "🐸" to "rana frog", "🐵" to "mono monkey", "🦄" to "unicornio unicorn", "🐢" to "tortuga turtle", "🦋" to "mariposa butterfly", "🐝" to "abeja bee", "🐙" to "pulpo octopus", "🐳" to "ballena whale",
        "🌈" to "arcoiris rainbow", "☀️" to "sol sun", "🌙" to "luna moon", "⚡" to "rayo lightning", "❄️" to "nieve snow", "🌸" to "flor flower", "🌹" to "rosa rose", "🌴" to "palmera palm", "🍀" to "trebol clover",
        "🍕" to "pizza", "🍔" to "hamburguesa burger", "🍟" to "patatas fries", "🌮" to "taco", "🍩" to "donut", "🍦" to "helado ice cream", "🍺" to "cerveza beer", "🍷" to "vino wine", "☕" to "cafe coffee",
        "⚽" to "futbol soccer", "🏀" to "baloncesto basket", "🏈" to "rugby", "🎾" to "tenis", "🏊" to "nadar swim", "🚴" to "bici bike", "🏋️" to "pesas gym",
        "🚗" to "coche car", "✈️" to "avion plane", "🚀" to "cohete rocket", "🚲" to "bici bicycle", "⛵" to "barco boat", "🏠" to "casa home",
        "✅" to "ok check", "❌" to "no cruz", "❗" to "exclamacion", "❓" to "pregunta question", "➡️" to "flecha arrow", "⬆️" to "arriba up", "🔔" to "campana bell", "🔗" to "enlace link", "📍" to "lugar pin location",
        "💡" to "idea bombilla light bulb", "💰" to "dinero money", "💎" to "diamante diamond", "👑" to "corona crown", "🎓" to "graduacion", "🕶️" to "gafas sol", "🧢" to "gorra cap", "👗" to "vestido dress",
    )

    fun search(q: String): List<String> {
        val t = q.trim().lowercase()
        return if (t.isEmpty()) emptyList() else data.filter { (e, k) -> k.contains(t) || e == t }.map { it.first }
    }
}


