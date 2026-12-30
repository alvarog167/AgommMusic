package com.agomm.music.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import com.agomm.music.tr
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.agomm.music.AudioSync
import com.agomm.music.Lyrics
import com.agomm.music.LyricsRepository
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.SongClock
import com.agomm.music.VideoStreams
import com.agomm.music.windowShown
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * La letra de [song]: se busca en cuanto cambia la canción, esperando como mucho 2 s a saber su
 * duración (para elegir la versión correcta), y a la vez se prepara la de la siguiente de la cola.
 * Nada más salir se ajusta oyendo la voz de la canción (medio segundo, una sola vez por canción).
 */
@Composable
fun rememberLyrics(song: Song?): State<Lyrics?> {
    val found = rememberOriginal(song)
    val l = found.value; val on = com.agomm.music.LyricsTranslator.active; val sound = com.agomm.music.LyricsSound.on
    return produceState(l, l, on, sound) {
        fun said(x: Lyrics) = if (sound && com.agomm.music.LyricsSound.offered(l)) com.agomm.music.LyricsSound.add(x) else x
        value = l?.let(::said)
        if (l != null && on && song != null) value = com.agomm.music.LyricsTranslator.add(song.id, l)?.let(::said) ?: said(l).also { Nav.toast(tr("No se ha podido traducir la letra")) }
    }
}

/** El botón de «Cómo se pronuncia»: solo sale si la letra no usa nuestro alfabeto. */
@Composable
fun SoundIcon(lyrics: Lyrics?, on: androidx.compose.ui.graphics.Color) {
    if (!androidx.compose.runtime.remember(lyrics) { com.agomm.music.LyricsSound.offered(lyrics) }) return
    val sound = com.agomm.music.LyricsSound.on
    HoverIcon(Ico.Pronounce, if (sound) tr("Quitar la pronunciación") else tr("Cómo se pronuncia"), tint = if (sound) on else on.copy(alpha = 0.6f), size = androidx.compose.ui.unit.Dp(20f)) { com.agomm.music.LyricsSound.turn(!sound) }
}

@Composable
private fun rememberOriginal(song: Song?): State<Lyrics?> {
    val version by LyricsRepository.changed.collectAsState()
    val shown = remember { arrayOfNulls<String>(1) }
    return produceState<Lyrics?>(null, song?.id, Player.clip, version) {
        if (shown[0] != song?.id) value = null // si solo se ha corregido, sin parpadeos
        shown[0] = song?.id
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
}

/**
 * El compás de la letra: unas 60 veces por segundo y siempre a la misma distancia (cada 4 pasadas en una
 * pantalla de 240 Hz, cada 2 en una de 144), también con otra ventana delante o con un videoclip.
 */
class LyricsClock {
    private val song = SongClock()
    private var due = 0L

    /** Hay algo que seguir, y se ve. */
    val playing: Boolean get() = Player.isPlaying && windowShown

    /** El milisegundo de la canción en el instante [nanos]. */
    fun at(nanos: Long): Long = (song.now(nanos) * 1000).toLong()

    /** Espera al siguiente dibujo y lo prepara con [step]. */
    suspend fun frame(step: (Long) -> Unit) {
        val wait = due - System.nanoTime()
        if (wait > 1_000_000) delay(wait / 1_000_000)
        withFrameNanos { t ->
            // Mientras llegue a su hora, los pasos son iguales
            val at = if (pace > 0 && abs(t - due) < pace / 2) due else t
            due = at + pace
            step(at)
            LyricsBeat.ring()
        }
    }

    suspend fun calm() {}

    private companion object {
        /** De un dibujo al siguiente (0: en cada pasada de la pantalla). */
        val pace: Long by lazy {
            val hz = runCatching { java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate }.getOrDefault(0)
            if (hz in 1..119) 0 else if (hz <= 0) 16_666_667 else 1_000_000_000L * (hz / 60) / hz
        }
    }
}
