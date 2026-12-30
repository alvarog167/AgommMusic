package com.example.mussicbrave.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Fundido entre canciones (el "crossfade" de Spotify): los últimos segundos de una canción
 * se mezclan con el principio de la siguiente.
 *
 * Cómo funciona: al acercarse el final, un segundo reproductor ([buildPlayer]) empieza la siguiente
 * canción en silencio y las dos se cruzan (una baja y la otra sube, con curva de igual potencia para
 * que el volumen total no "baje" a mitad). Cuando la primera termina, el reproductor principal pasa
 * a la siguiente y salta exactamente al punto por el que va el secundario; en cuanto está listo,
 * toma el relevo y el secundario se apaga. Así la cola, la notificación y Android Auto siguen
 * funcionando igual que siempre.
 */
@OptIn(UnstableApi::class)
class Crossfade(
    private val main: ExoPlayer,
    private val scope: CoroutineScope,
    private val buildPlayer: () -> ExoPlayer
) {
    /** Duración del fundido en ms (0 = desactivado). */
    @Volatile var durationMs: Long = 0L
        set(v) { field = v; changes.again() }

    private val changes = PlayerChanges(main)

    private var secondary: ExoPlayer? = null
    private var nextId: String? = null
    private var fadeStart = 0L
    private var handoff = false
    private var job: Job? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (secondary == null) return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && mediaItem?.mediaId == nextId) {
                // Terminó la primera: el principal salta a donde va la segunda (sin oírse hasta el relevo)
                handoff = true
                main.volume = 0f
                secondary?.let { main.seekTo(it.currentPosition) }
            } else {
                cancel() // el usuario cambió de canción a mitad del fundido
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            // Saltar al final de una canción recortada no lo corta: es que ha acabado
            if (secondary != null && !handoff && reason == Player.DISCONTINUITY_REASON_SEEK && newPosition.positionMs < main.duration - 100) cancel()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Pausa / reanudar también el que está entrando
            secondary?.playWhenReady = playWhenReady
        }
    }

    fun start() {
        main.addListener(listener)
        job = scope.launch {
            while (isActive) {
                if (secondary != null) delay(50) else changes.await(untilFade())
                runCatching { tick() }
            }
        }
    }

    fun release() {
        job?.cancel()
        main.removeListener(listener)
        changes.release()
        cancel()
    }

    /** Lo que falta para que empiece el fundido. null: no lo hay. */
    private fun untilFade(): Long? = if (span <= 0) null else if (main.duration == C.TIME_UNSET) 1_000 else (end() - main.currentPosition - span + 20).coerceAtLeast(250)

    /** Dónde acaba la que suena: si está recortada, donde se cortó. */
    private fun end(): Long = cut(main.currentMediaItem)?.to?.takeIf { it in 1 until main.duration && main.currentPosition < it + com.example.mussicbrave.Cuts.PAST } ?: main.duration
    private fun cut(item: MediaItem?) = item?.takeIf { it.clip == null && com.example.mussicbrave.Jam.room == null }?.cut(if (item === main.currentMediaItem) main.duration.coerceAtLeast(0) else 0)
    /** Lo que dura el fundido de la que suena: con «Solo los estribillos» siempre hay un poco. */
    private val span: Long get() {
        val item = main.currentMediaItem
        val ms = if (item?.best == true) maxOf(durationMs, com.example.mussicbrave.Best.FADE) else durationMs
        return if (ms <= 0 || main.duration == C.TIME_UNSET) ms else cut(item)?.let { com.example.mussicbrave.Cuts.fade(ms, it.from, end()) } ?: ms
    }

    private fun tick() {
        val sec = secondary
        if (sec == null) {
            maybeBegin()
            return
        }
        if (handoff) {
            finishHandoff(sec)
            return
        }
        val progress = ((SystemClock.elapsedRealtime() - fadeStart).toFloat() / span.coerceAtLeast(1)).coerceIn(0f, 1f)
        main.volume = cos(progress * PI / 2).toFloat()
        sec.volume = sin(progress * PI / 2).toFloat()
    }

    private fun maybeBegin() {
        val fade = span
        if (fade <= 0 || Casting.active || !main.isPlaying || main.repeatMode == Player.REPEAT_MODE_ONE) return
        if (com.example.mussicbrave.Practice.looping) return // se está repitiendo un trozo
        if (main.pauseAtEndOfMediaItems) return // el temporizador para aquí: la siguiente no tiene que oírse
        val duration = main.duration
        if (duration == C.TIME_UNSET || duration < fade * 2 + 10_000) return // canciones muy cortas: sin fundido
        val remaining = end() - main.currentPosition
        if (remaining > fade || remaining < 500) return
        val nextIndex = main.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) return
        val next = main.getMediaItemAt(nextIndex)

        val sec = buildPlayer()
        sec.volume = 0f
        sec.setMediaItem(next, cut(next)?.from ?: 0)
        sec.prepare()
        sec.play()
        secondary = sec
        nextId = next.mediaId
        // El fundido dura lo que le queda a la canción (por si empezamos un poco tarde)
        fadeStart = SystemClock.elapsedRealtime() - (fade - remaining).coerceAtLeast(0)
        handoff = false
        android.util.Log.d("Crossfade", "empieza fundido hacia " + next.mediaId + " (quedan " + remaining + " ms)")
    }

    private fun finishHandoff(sec: ExoPlayer) {
        if (main.playbackState != Player.STATE_READY) return
        val drift = main.currentPosition - sec.currentPosition
        if (abs(drift) > 120) {
            // Aún desacompasados (lo que tardó en cargar): volvemos a alinear y esperamos otra vez
            main.seekTo(sec.currentPosition + 60)
            return
        }
        android.util.Log.d("Crossfade", "relevo hecho, desfase " + drift + " ms")
        main.volume = 1f
        releaseSecondary()
    }

    /** Corta el fundido y deja todo como estaba. */
    fun cancel() {
        releaseSecondary()
        main.volume = 1f
    }

    private fun releaseSecondary() {
        secondary?.let { runCatching { it.stop(); it.release() } }
        secondary = null
        nextId = null
        handoff = false
    }
}
