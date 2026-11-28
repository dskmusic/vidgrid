package com.dskmusic.vidgrid.data

import com.dskmusic.vidgrid.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Tipos de contenido online que se pueden poner en una celda. */
enum class OType { PHOTO, ILLUSTRATION, VECTOR, VIDEO, MEME }

/** [kind]: 0 vídeo, 1 imagen, 2 GIF (igual que Cell.kind). */
class OItem(val id: String, val provider: String, val title: String, val thumb: String, val download: String, val kind: Int, val preview: String = thumb)

/** Búsqueda y descarga de fotos, ilustraciones, vectores, vídeos y memes (Pexels, Unsplash, Pixabay, Wallhaven, Coverr, GIPHY, KLIPY). */
object OnlineApi {
    fun providersFor(t: OType): List<String> = when (t) {
        OType.PHOTO -> listOf("Pexels", "Unsplash", "Pixabay", "Wallhaven")
        OType.ILLUSTRATION, OType.VECTOR -> listOf("Pixabay")
        OType.VIDEO -> listOf("Pexels", "Pixabay", "Coverr")
        OType.MEME -> listOf("GIPHY", "KLIPY")
    }

    private fun key(provider: String) = com.dskmusic.vidgrid.settings.ApiKeys.get(provider)

    fun hasKey(provider: String) = key(provider).isNotBlank()

    private fun get(url: String, headers: Map<String, String> = emptyMap()): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 25000
        c.setRequestProperty("User-Agent", "VidGrid")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        return try { c.inputStream.use { it.readBytes() } } finally { c.disconnect() }
    }

    private fun json(url: String, headers: Map<String, String> = emptyMap()) = JSONObject(String(get(url, headers)))
    private fun q(s: String) = URLEncoder.encode(s.take(100), "UTF-8")
    private fun JSONObject.str(k: String) = optString(k, "")
    private inline fun <T> JSONArray?.mapObj(f: (JSONObject) -> T?): List<T> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { i -> try { f(getJSONObject(i)) } catch (_: Exception) { null } }

    fun search(provider: String, type: OType, query: String, lang: String): List<OItem> {
        val k = key(provider)
        val text = query.trim()
        return when (provider) {
            "Pexels" -> if (type == OType.VIDEO) {
                val u = if (text.isEmpty()) "https://api.pexels.com/videos/popular?per_page=30" else "https://api.pexels.com/videos/search?per_page=30&query=${q(text)}"
                json(u, mapOf("Authorization" to k)).optJSONArray("videos").mapObj { v ->
                    val files = v.getJSONArray("video_files").mapObj { f -> f.takeIf { it.str("file_type") == "video/mp4" } }
                    val sorted = files.sortedBy { minOf(it.optInt("width"), it.optInt("height")) }
                    val best = sorted.lastOrNull { minOf(it.optInt("width"), it.optInt("height")) <= 720 } ?: sorted.firstOrNull() ?: return@mapObj null
                    OItem(v.str("id"), provider, "", v.str("image"), best.str("link"), 0)
                }
            } else {
                val u = if (text.isEmpty()) "https://api.pexels.com/v1/curated?per_page=30" else "https://api.pexels.com/v1/search?per_page=30&query=${q(text)}&locale=${if (lang == "es") "es-ES" else "en-US"}"
                json(u, mapOf("Authorization" to k)).optJSONArray("photos").mapObj { p ->
                    val s = p.getJSONObject("src")
                    OItem(p.str("id"), provider, p.str("alt"), s.str("medium"), s.optString("large2x", s.str("original")), 1, s.optString("large", s.str("medium")))
                }
            }
            "Unsplash" -> json("https://api.unsplash.com/search/photos?per_page=30&query=${q(text.ifEmpty { "nature" })}", mapOf("Authorization" to "Client-ID $k", "Accept-Version" to "v1"))
                .optJSONArray("results").mapObj { p ->
                    val u = p.getJSONObject("urls")
                    OItem(p.str("id"), provider, p.str("alt_description"), u.str("small"), u.optString("regular", u.str("full")), 1, u.optString("regular", u.str("small")))
                }
            "Pixabay" -> if (type == OType.VIDEO) {
                json("https://pixabay.com/api/videos/?key=$k&per_page=30&safesearch=true&order=popular" + (if (text.isEmpty()) "" else "&q=${q(text)}"))
                    .optJSONArray("hits").mapObj { h ->
                        val v = h.getJSONObject("videos")
                        val best = v.optJSONObject("medium")?.takeIf { it.str("url").isNotEmpty() } ?: v.optJSONObject("small") ?: return@mapObj null
                        val small = v.optJSONObject("small") ?: best
                        OItem(h.str("id"), provider, h.str("tags"), small.optString("thumbnail", best.str("thumbnail")), best.str("url"), 0)
                    }
            } else {
                val it = when (type) { OType.ILLUSTRATION -> "illustration"; OType.VECTOR -> "vector"; else -> "photo" }
                json("https://pixabay.com/api/?key=$k&per_page=30&safesearch=true&order=popular&image_type=$it&lang=$lang" + (if (text.isEmpty()) "" else "&q=${q(text)}"))
                    .optJSONArray("hits").mapObj { h ->
                        OItem(h.str("id"), provider, h.str("tags"), h.optString("webformatURL", h.str("previewURL")), h.str("largeImageURL"), 1)
                    }
            }
            "Wallhaven" -> json("https://wallhaven.cc/api/v1/search?apikey=$k&categories=111&purity=100&sorting=${if (text.isEmpty()) "toplist" else "relevance"}" + (if (text.isEmpty()) "" else "&q=${q(text)}"))
                .optJSONArray("data").mapObj { w ->
                    val t = w.getJSONObject("thumbs")
                    OItem(w.str("id"), provider, w.str("resolution"), t.optString("large", t.str("small")), w.str("path"), 1, t.optString("original", t.optString("large", w.str("path"))))
                }
            "Coverr" -> json("https://api.coverr.co/videos?api_key=$k&page=0&page_size=20&urls=true&sort=popular" + (if (text.isEmpty()) "" else "&query=${q(text)}"))
                .optJSONArray("hits").mapObj { v ->
                    val u = v.getJSONObject("urls")
                    val mp4 = u.optString("mp4", u.str("mp4_download"))
                    if (mp4.isEmpty()) null else OItem(v.str("id"), provider, v.str("title"), v.optString("thumbnail", v.str("poster")), mp4, 0)
                }
            "GIPHY" -> {
                val kind = if (text.isEmpty()) "trending" else "search"
                val u = "https://api.giphy.com/v1/gifs/$kind?api_key=$k&limit=30&rating=pg-13" + (if (text.isEmpty()) "" else "&q=${q("$text")}&lang=$lang")
                val items = json(u).optJSONArray("data").mapObj { g ->
                    val im = g.getJSONObject("images")
                    val big = im.optJSONObject("downsized_medium") ?: im.getJSONObject("original")
                    val small = im.optJSONObject("fixed_width_small") ?: im.optJSONObject("fixed_width") ?: big
                    OItem(g.str("id"), provider, g.str("title"), small.str("url"), big.str("url"), 2, big.str("url"))
                }
                items
            }
            else -> {
                val kind = if (text.isEmpty()) "trending" else "search"
                val u = "https://api.klipy.com/api/v1/$k/gifs/$kind?page=1&per_page=24&customer_id=vidgrid-user&locale=${if (lang == "es") "es" else "us"}&content_filter=high" + (if (text.isEmpty()) "" else "&q=${q(text)}")
                json(u).optJSONObject("data")?.optJSONArray("data").mapObj { g ->
                    val f = g.getJSONObject("file")
                    val big = (f.optJSONObject("md") ?: f.optJSONObject("hd") ?: f.getJSONObject("sm")).getJSONObject("gif")
                    val small = (f.optJSONObject("sm") ?: f.optJSONObject("md") ?: f.getJSONObject("hd")).getJSONObject("gif")
                    OItem(g.optString("slug", g.str("id")), provider, g.str("title"), small.str("url"), big.str("url"), 2, big.str("url"))
                }
            }
        }
    }

    /** Descarga el contenido a [dest]. Devuelve false si falla. */
    fun download(url: String, dest: File): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 60000
        c.setRequestProperty("User-Agent", "VidGrid")
        try { c.inputStream.use { i -> dest.outputStream().use { o -> i.copyTo(o) } } } finally { c.disconnect() }
        dest.length() > 0
    } catch (_: Exception) {
        dest.delete(); false
    }
}

