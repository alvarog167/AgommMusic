package com.example.mussicbrave.playback

import android.media.audiofx.DynamicsProcessing
import android.os.Build
import android.util.Log

/**
 * "Igualar volumen" (como la normalización de Spotify): que todas las canciones suenen a un nivel
 * parecido, sin tener que subir y bajar el volumen entre una canción antigua y una actual.
 *
 * Usa el procesador de dinámica de Android (Android 9+) sobre la sesión de audio del reproductor:
 * un compresor suave baja lo que suena muy fuerte, una ganancia sube el conjunto y un limitador
 * evita que nada sature. Funciona en tiempo real y no gasta datos ni batería apreciable.
 */
class VolumeLeveler {

    private val effects = HashMap<String, DynamicsProcessing>()

    var enabled: Boolean = false
        set(value) {
            field = value
            effects.values.forEach { runCatching { it.enabled = value } }
        }

    /** Aplica el igualado a la sesión de audio de un reproductor ("main" o "secondary" del fundido). */
    fun attach(slot: String, audioSessionId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || audioSessionId <= 0) return
        effects.remove(slot)?.let { runCatching { it.release() } }
        try {
            val channels = 2
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                channels,
                /* preEqInUse = */ false, 0,
                /* mbcInUse = */ true, 1,
                /* postEqInUse = */ false, 0,
                /* limiterInUse = */ true
            ).build()
            for (ch in 0 until channels) {
                config.getMbcBandByChannelIndex(ch, 0).apply {
                    isEnabled = true
                    cutoffFrequency = 20_000f
                    attackTime = 30f      // ms
                    releaseTime = 450f    // ms: lento, para que no "bombee"
                    ratio = 2.5f
                    threshold = -24f      // dB: solo actúa en lo que suena fuerte
                    kneeWidth = 8f
                    noiseGateThreshold = -90f
                    expanderRatio = 1f
                    preGain = 0f
                    postGain = 7f         // dB: recupera volumen tras comprimir
                }
                config.setLimiterByChannelIndex(
                    ch,
                    DynamicsProcessing.Limiter(true, true, 0, 1f, 80f, 10f, -1.5f, 0f)
                )
            }
            val effect = DynamicsProcessing(0, audioSessionId, config)
            effect.enabled = enabled
            effects[slot] = effect
        } catch (e: Throwable) {
            Log.w("VolumeLeveler", "No disponible en este móvil", e)
        }
    }

    fun detach(slot: String) {
        effects.remove(slot)?.let { runCatching { it.release() } }
    }

    fun release() {
        effects.values.forEach { runCatching { it.release() } }
        effects.clear()
    }
}
