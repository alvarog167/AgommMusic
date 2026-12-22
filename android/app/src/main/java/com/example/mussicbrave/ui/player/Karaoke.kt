package com.example.mussicbrave.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.AudioSync
import com.example.mussicbrave.playback.SongSound
import com.example.mussicbrave.playback.VideoFinder
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Estado de la letra. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data class Loaded(val lyrics: Lyrics) : LyricsState
}

/**
 * La letra de [song]: se busca en cuanto cambia la canción, esperando como mucho 2 s a saber su
 * duración (para elegir la versión correcta), y a la vez se prepara la de la siguiente de la cola.
 * Nada más salir se ajusta oyendo la voz de la canción, una sola vez por canción.
 */
@Composable
fun rememberLyrics(song: Song, controller: PlayerController): State<LyricsState> =
    produceState<LyricsState>(LyricsState.Loading, song.id, controller.clip) {
        value = LyricsState.Loading
        controller.nextSong?.let { LyricsRepository.prefetch(it) }
        val clip = controller.clip
        val seconds = if (clip != null) VideoFinder.known(song.id)?.songSeconds?.toFloat() ?: 0f
            else withTimeoutOrNull(2_000) { snapshotFlow { controller.duration }.first { it > 0f } } ?: 0f
        val found = LyricsRepository.lyricsFor(song, seconds)
        if (found == null) { value = LyricsState.NotFound; return@produceState }
        if (!found.isSynced) { value = LyricsState.Loaded(found); return@produceState }
        val voice = suspend { calm(controller); SongSound.voice(song.id) }
        if (clip == null) {
            value = LyricsState.Loaded(found)
            value = LyricsState.Loaded(LyricsRepository.fit(song, found, voice))
            return@produceState
        }
        // Los tiempos son los de la canción: con el audio del videoclip se pasan a los suyos (y si no se puede, sin ellos)
        val exact = LyricsRepository.fit(song, found, voice)
        value = LyricsState.Loaded(
            VideoFinder.known(song.id)?.let { AudioSync.align(exact, song, it) } ?: Lyrics(emptyList(), found.plain.ifBlank { found.synced.joinToString("\n") { it.text } })
        )
    }

/** Espera a que la canción ya esté sonando: lo primero es que arranque. */
private suspend fun calm(controller: PlayerController) {
    withTimeoutOrNull(8_000) { snapshotFlow { controller.isBuffering || controller.duration <= 0f }.first { !it } }
    delay(700)
}

/** Reloj para lo que se mueve: milisegundos. Léelo al dibujar, no al componer. Se para solo con la app fuera de la vista. */
@Composable
fun rememberTicker(active: Boolean, fps: Int): State<Long> =
    produceState(System.nanoTime() / 1_000_000, active, fps) {
        value = System.nanoTime() / 1_000_000
        while (active) {
            if (fps < 50) delay(1000L / fps)
            withFrameNanos { }
            value = System.nanoTime() / 1_000_000
        }
    }

/** El reloj de la canción, seguido: el del reproductor llega a saltitos. */
class SongClock(private val controller: PlayerController) {
    private var value = 0.0; private var at = 0L

    fun now(): Long {
        val t = System.nanoTime(); val real = controller.currentPositionMs.toDouble()
        val passed = (t - at) / 1e6
        val mine = value + if (controller.isPlaying && !controller.isBuffering) passed else 0.0
        val off = real - mine
        // Las diferencias pequeñas se corrigen poco a poco
        value = if (abs(off) > 120) real else mine + off * (passed / 300).coerceIn(0.0, 1.0)
        at = t
        return value.toLong()
    }
}

/**
 * El milisegundo que está sonando. Es una función para leerla solo al dibujar: así no se rehace toda
 * la letra en cada paso.
 */
@Composable
fun rememberSmoothPositionMs(controller: PlayerController, ticker: State<Long>): () -> Long {
    val clock = remember(controller) { SongClock(controller) }
    return remember(ticker, clock) { { ticker.value; clock.now() } }
}
