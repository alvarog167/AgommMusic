package com.example.mussicbrave.playback

import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * «Seguir al volver a conectar»: si la música se paró porque se desconectaron los cascos o el coche, sigue sola cuando vuelve
 * ese mismo aparato. Solo un rato: pasados unos minutos Android ya no deja que una app en pausa se ponga a sonar por su cuenta.
 */
class BackOn(private val player: Player, private val clock: () -> Long = System::currentTimeMillis, private val wanted: () -> Boolean) : Player.Listener {
    private var device: AudioOutput? = null
    private var lost: AudioOutput? = null
    private var since = 0L
    private var coming: Job? = null

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Cualquier otra pausa o arranque es cosa de quien escucha: ya no hay nada que retomar
        lost = if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) device else null
        since = clock(); coming?.cancel()
    }

    fun watch(outputs: Flow<AudioOutput>, scope: CoroutineScope) = scope.launch {
        outputs.collect { o ->
            coming?.cancel()
            if (o == AudioOutput.SPEAKER) return@collect
            device = o
            if (o != lost || clock() - since > WINDOW || !wanted()) return@collect
            // El aparato tarda un poco en estar listo; sin esperar, el principio sonaría por el altavoz
            coming = launch { delay(SETTLE); if (lost == o && !player.playWhenReady && player.mediaItemCount > 0) { lost = null; player.play() } }
        }
    }

    companion object {
        const val WINDOW = 9 * 60_000L
        const val SETTLE = 1_500L
    }
}
