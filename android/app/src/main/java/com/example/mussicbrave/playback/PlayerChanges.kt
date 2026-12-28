package com.example.mussicbrave.playback

import androidx.media3.common.Player
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Para esperar a que le toque algo a la canción sin ir preguntando cada poco: avisa cuando cambia algo del reproductor (pausa,
 * salto, canción, velocidad…) o cuando pasa el rato que se le pida. En pausa no gasta nada.
 */
class PlayerChanges(private val player: Player) : Player.Listener {
    private val changed = Channel<Unit>(Channel.CONFLATED)
    init { player.addListener(this) }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED
            )) again()
    }

    fun again() { changed.trySend(Unit) }

    /** Espera [ms] de canción, o menos si cambia algo. Con null, o sin sonar, solo a que cambie algo. */
    suspend fun await(ms: Long?) {
        if (ms == null || !player.isPlaying) changed.receive()
        else withTimeoutOrNull((ms / player.playbackParameters.speed).toLong().coerceIn(100, 10_000)) { changed.receive() }
    }

    fun release() = player.removeListener(this)
}
