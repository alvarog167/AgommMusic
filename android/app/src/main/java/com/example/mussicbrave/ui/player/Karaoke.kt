package com.example.mussicbrave.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.example.mussicbrave.Lyrics
import com.example.mussicbrave.LyricsRepository
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.AudioSync
import com.example.mussicbrave.playback.SongSound
import com.example.mussicbrave.playback.VideoFinder
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Estado de la letra. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data class Loaded(val lyrics: Lyrics) : LyricsState
}

/**
 * La letra de [song]: se busca en cuanto cambia la canción, esperando como mucho 2 s a saber su
 * duración (para elegir la versión correcta), y a la vez se prepara la de la siguiente de la cola.
 * La primera vez que se ve ([seen]) se ajusta oyendo la voz de la canción. Antes no: oírla entera gasta tanto como ponerla.
 */
@Composable
fun rememberLyrics(song: Song, controller: PlayerController, seen: Boolean = true): State<LyricsState> {
    val looking = rememberUpdatedState(seen)
    val version by LyricsRepository.changed.collectAsState()
    val shown = remember { arrayOfNulls<String>(1) }
    return produceState<LyricsState>(LyricsState.Loading, song.id, controller.clip, version) {
        if (shown[0] != song.id) value = LyricsState.Loading // si solo se ha corregido, sin parpadeos
        shown[0] = song.id
        controller.nextSong?.let { LyricsRepository.prefetch(it) }
        val clip = controller.clip
        val seconds = if (clip != null) VideoFinder.known(song.id)?.songSeconds?.toFloat() ?: 0f
            else withTimeoutOrNull(2_000) { snapshotFlow { controller.duration }.first { it > 0f } } ?: 0f
        val found = LyricsRepository.lyricsFor(song, seconds)
        if (found == null) { value = LyricsState.NotFound; return@produceState }
        if (!found.isSynced) { value = LyricsState.Loaded(found); return@produceState }
        val voice = suspend { calm(controller) { looking.value || clip != null }; SongSound.voice(song.id) }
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
}

/** Espera a que la letra se vea y a que la canción ya esté sonando: lo primero es que arranque. */
private suspend fun calm(controller: PlayerController, seen: () -> Boolean) {
    // En el hilo principal: si no, lo que dependa del reproductor en pantalla se recalcularía en otro y la app se cerraría
    withContext(Dispatchers.Main) {
        snapshotFlow(seen).first { it }
        withTimeoutOrNull(8_000) { snapshotFlow { controller.isBuffering || controller.duration <= 0f }.first { !it } }
    }
    delay(700)
}

/**
 * Reloj para lo que se mueve: milisegundos. Léelo al dibujar, no al componer. Parado ([active]) se queda donde está y luego
 * sigue, sin saltos ni gasto; con la app fuera de la vista se para solo.
 */
@Composable
fun rememberTicker(active: Boolean, fps: Int): State<Long> {
    val ms = remember { mutableLongStateOf(System.nanoTime() / 1_000_000 % 1_000_000) }
    LaunchedEffect(active, fps) {
        if (!active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) { val t = nextFrame(fps, last); ms.longValue += (t - last) / 1_000_000; last = t }
    }
    return ms
}

/**
 * Espera al dibujo que toca después del de [last], a [fps] por segundo (60, 30, 20, 15, 10…). Muchas pantallas van a 120:
 * dibujar en todas gasta batería y no se nota. Los de todos caen en los mismos, y entre uno y otro la pantalla descansa.
 */
suspend fun nextFrame(fps: Int, last: Long): Long {
    val every = 16_666_666L * (60 / fps); val edge = (last / every + 1) * every
    ((edge - System.nanoTime()) / 1_000_000 - 3).let { if (it > 0) delay(it) }
    while (true) { val t = withFrameNanos { it }; if (t >= edge) return t }
}

/** El reloj de la canción, seguido: el del reproductor llega a saltitos. */
class SongClock(private val controller: PlayerController) {
    private var value = 0.0; private var at = 0L

    /** El milisegundo que suena en el instante [t], que puede ser de hace un momento. */
    fun now(t: Long = System.nanoTime()): Long {
        val playing = controller.isPlaying && !controller.isBuffering
        val real = controller.currentPositionMs - if (playing) (System.nanoTime() - t) / 1e6 else 0.0
        val passed = ((t - at) / 1e6).coerceAtLeast(0.0)
        val mine = value + if (playing) passed else 0.0
        val off = real - mine
        // El reproductor da la posición a escalones (en algunos móviles, de un cuarto de segundo): se sigue su
        // media, sin tirones. Solo se salta de golpe cuando de verdad han movido la canción
        value = if (abs(off) > 500) real else mine + off * (1 - kotlin.math.exp(-passed / 600))
        at = t
        return value.toLong()
    }
}

/** El compás de la letra: el de la pantalla. */
class LyricsClock(private val controller: PlayerController) {
    private val song = SongClock(controller)
    val playing: Boolean get() = controller.isPlaying

    /** El milisegundo de la canción en el instante [nanos]. */
    fun at(nanos: Long): Long = song.now(nanos)

    /** Espera al siguiente dibujo y lo prepara con [step]. Con [last], el anterior, a 60 por segundo como mucho. */
    suspend fun frame(last: Long, step: (Long) -> Unit) { if (last > 0 && System.nanoTime() - last < 9_000_000) delay(6); withFrameNanos(step) }

    /** Con la app fuera de la vista no sigue: no gasta batería. */
    suspend fun calm() = withFrameNanos { }
}
