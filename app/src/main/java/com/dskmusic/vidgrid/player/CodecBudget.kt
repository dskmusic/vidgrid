package com.dskmusic.vidgrid.player

import android.media.MediaCodecList
import kotlin.math.max
import kotlin.math.min

/** Decodificadores H.264 de hardware que el dispositivo admite a la vez (según MediaCodecList). */
object CodecBudget {
    val maxInstances: Int by lazy {
        try {
            var m = 0
            for (ci in MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos) {
                if (ci.isEncoder || ci.name.startsWith("OMX.google") || ci.name.startsWith("c2.android")) continue
                if (ci.supportedTypes.none { it.equals("video/avc", true) }) continue
                m = max(m, ci.getCapabilitiesForType("video/avc").maxSupportedInstances)
            }
            if (m > 0) min(m, 16) else 4
        } catch (_: Exception) {
            4
        }
    }

    /** Reproductores de vídeo simultáneos en la vista previa (deja uno libre para el resto del sistema). */
    fun previewPlayers() = max(2, maxInstances - 1)

    /** Guías simultáneas al grabar (la cámara y su codificador ya ocupan instancias). */
    fun recordGuides() = max(1, maxInstances - 3)
}
