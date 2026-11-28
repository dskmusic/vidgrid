package com.dskmusic.vidgrid.settings

import com.dskmusic.vidgrid.BuildConfig
import com.dskmusic.vidgrid.VidGridApp

/**
 * Claves de API de los servicios de contenido online. La clave efectiva es la que pone el usuario en Ajustes o, si no hay,
 * la de compilación (local.properties → BuildConfig; en la release de GitHub va vacía).
 */
object ApiKeys {
    val providers = listOf("Pexels", "Unsplash", "Pixabay", "Wallhaven", "Coverr", "GIPHY", "KLIPY")

    fun builtIn(p: String): String = when (p) {
        "Pexels" -> BuildConfig.KEY_PEXELS
        "Unsplash" -> BuildConfig.KEY_UNSPLASH
        "Pixabay" -> BuildConfig.KEY_PIXABAY
        "Wallhaven" -> BuildConfig.KEY_WALLHAVEN
        "Coverr" -> BuildConfig.KEY_COVERR
        "GIPHY" -> BuildConfig.KEY_GIPHY
        else -> BuildConfig.KEY_KLIPY
    }

    fun get(p: String): String = VidGridApp.prefs.apiKey(p).ifBlank { builtIn(p) }
    fun isCustom(p: String) = VidGridApp.prefs.apiKey(p).isNotBlank()

    /** (web del servicio, página donde se consigue la clave). */
    fun links(p: String): Pair<String, String> = when (p) {
        "Pexels" -> "https://www.pexels.com" to "https://www.pexels.com/api/"
        "Unsplash" -> "https://unsplash.com" to "https://unsplash.com/developers"
        "Pixabay" -> "https://pixabay.com" to "https://pixabay.com/api/docs/"
        "Wallhaven" -> "https://wallhaven.cc" to "https://wallhaven.cc/settings/account"
        "Coverr" -> "https://coverr.co" to "https://api.coverr.co/docs/"
        "GIPHY" -> "https://giphy.com" to "https://developers.giphy.com/"
        else -> "https://klipy.com" to "https://klipy.com/developers"
    }
}
