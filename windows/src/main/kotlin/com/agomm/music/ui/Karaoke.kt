package com.agomm.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.agomm.music.AudioSync
import com.agomm.music.Lyrics
import com.agomm.music.LyricsRepository
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.SongClock
import com.agomm.music.VideoStreams
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * La letra de [song]: se busca en cuanto cambia la canción, esperando como mucho 2 s a saber su
 * duración (para elegir la versión correcta), y a la vez se prepara la de la siguiente de la cola.
 * Nada más salir se ajusta oyendo la voz de la canción (medio segundo, una sola vez por canción).
 */
@Composable
fun rememberLyrics(song: Song?): State<Lyrics?> =
    produceState<Lyrics?>(null, song?.id, Player.clip) {
        value = null
        if (song == null) return@produceState
        Player.queue.getOrNull(Player.index + 1)?.let { LyricsRepository.prefetch(it) }
        val ofSong = if (Player.clip != null) VideoStreams.known(song.id)?.songSeconds ?: 0 else 0
        val durationMs = if (Player.clip != null) ofSong * 1000L else withTimeoutOrNull(2_000) {
            snapshotFlow { if (!Player.isLoading && Player.current?.id == song.id) Player.durationMs else 0L }.first { it > 0 }
        } ?: 0L
        val found = LyricsRepository.lyricsFor(song, durationMs / 1000f)
        if (found == null || !found.isSynced) { value = found; return@produceState }
        if (Player.clip == null) {
            value = found
            value = LyricsRepository.fit(song, found) { Player.voiceOf(song) }
            return@produceState
        }
        // Los tiempos son los de la canción: con el audio del videoclip se pasan a los suyos (y si no se puede, sin ellos)
        val exact = LyricsRepository.fit(song, found) { Player.voiceOf(song) }
        value = VideoStreams.known(song.id)?.let { AudioSync.align(exact, song, it) } ?: Lyrics(emptyList(), found.plain.ifBlank { found.synced.joinToString("\n") { it.text } })
    }

/**
 * El milisegundo que está sonando, seguido. Es una función para leerla solo al dibujar: así no se
 * rehace toda la letra en cada paso.
 */
@Composable
fun rememberSmoothPositionMs(ticker: State<Long>): () -> Long {
    val clock = remember { SongClock() }
    return remember(ticker) { { ticker.value; (clock.now() * 1000).toLong() } }
}
