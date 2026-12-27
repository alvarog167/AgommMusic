package com.example.mussicbrave.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Se salta el silencio del principio y del final de las canciones (los de los vídeos, sobre todo).
 * Los de en medio no se tocan: son parte de la canción. La posición sigue siendo la de la canción,
 * así que la letra y la barra van a su sitio.
 */
@OptIn(UnstableApi::class)
class EdgeSilence(private val player: ExoPlayer, private val scope: CoroutineScope) {
    var enabled = true
        set(value) { field = value; apply() }

    private var job: Job? = null
    private val listener = object : Player.Listener {
        // Antes de que llegue el primer sonido de la nueva
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { player.skipSilenceEnabled = enabled }
    }

    fun start() {
        player.addListener(listener)
        apply()
        job = scope.launch { while (isActive) { delay(500); if (player.isPlaying) apply() } }
    }

    fun release() { job?.cancel(); player.removeListener(listener) }

    private fun apply() {
        val on = enabled && atEdge(player.currentPosition, player.duration)
        if (player.skipSilenceEnabled != on) player.skipSilenceEnabled = on
    }

    companion object {
        private const val START_MS = 15_000L
        private const val END_MS = 25_000L

        /** ¿Está en el principio o en el final? Sin saber lo que dura, solo cuenta el principio. */
        fun atEdge(position: Long, duration: Long): Boolean =
            position < START_MS || (duration != C.TIME_UNSET && duration > 0 && duration - position < END_MS)

        /**
         * El que quita el silencio, de Media3. Ojo: lo que se conserva como mucho no puede ser menos que el
         * mínimo para saltarlo, o se para la canción con un error (SilencioTest lo comprueba).
         */
        fun skipper() = SilenceSkippingAudioProcessor(
            /* minimumSilenceDurationUs = */ 700_000,
            /* silenceRetentionRatio = */ 0.05f,
            /* maxSilenceToKeepDurationUs = */ 1_000_000,
            /* minVolumeToKeepPercentageWhenMuting = */ 10,
            /* silenceThresholdLevel = */ 100
        )

        /** Reproductores que saben saltarse solo los silencios de verdad: casi un segundo sin nada que se oiga. */
        fun renderers(context: Context) = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(enableFloatOutput)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .setAudioProcessorChain(
                        DefaultAudioSink.DefaultAudioProcessorChain(
                            arrayOf(),
                            skipper(),
                            SonicAudioProcessor()
                        )
                    )
                    .build()
        }
    }
}
