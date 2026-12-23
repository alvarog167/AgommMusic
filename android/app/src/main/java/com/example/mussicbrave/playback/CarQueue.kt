package com.example.mussicbrave.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.example.mussicbrave.Song

/**
 * La cola tal y como va a sonar, para el coche: con el aleatorio puesto, en el orden del aleatorio, y
 * moverla cambia de verdad lo que suena después. Todo en el hilo principal.
 */
@OptIn(UnstableApi::class)
object CarQueue {
    private val player: ExoPlayer? get() = PlaybackService.live

    /** Las posiciones de la lista en el orden en que suenan. */
    private fun turns(p: ExoPlayer): List<Int> {
        if (!p.shuffleModeEnabled) return (0 until p.mediaItemCount).toList()
        val t = p.currentTimeline
        return generateSequence(t.getFirstWindowIndex(true)) { t.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
            .takeWhile { it != C.INDEX_UNSET }.toList()
    }

    private fun order(p: ExoPlayer, turns: List<Int>) {
        if (turns.size == p.mediaItemCount) p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(turns.toIntArray(), System.nanoTime()))
    }

    private fun next(p: ExoPlayer) = turns(p).let { it.drop(it.indexOf(p.currentMediaItemIndex) + 1) }

    fun current(): Song? = player?.currentMediaItem?.toSong()

    /** Toda la cola, en el orden de la lista. */
    fun all(): List<Song> = player?.let { p -> (0 until p.mediaItemCount).map { p.getMediaItemAt(it).toSong() } }.orEmpty()

    /** Lo que viene después de la que suena. */
    fun upcoming(): List<Song> = player?.let { p -> next(p).map { p.getMediaItemAt(it).toSong() } }.orEmpty()

    /** Mueve una canción; [from] y [to] son sitios dentro de [upcoming]. */
    fun move(from: Int, to: Int): Boolean {
        val p = player ?: return false
        val next = next(p)
        if (from == to || from !in next.indices || to !in next.indices) return false
        if (p.shuffleModeEnabled) {
            val all = turns(p).toMutableList()
            val base = all.size - next.size
            all.add(base + to, all.removeAt(base + from))
            order(p, all)
        } else p.moveMediaItem(next[from], next[to])
        return true
    }

    fun remove(at: Int): Boolean {
        val p = player ?: return false
        p.removeMediaItem(next(p).getOrNull(at) ?: return false)
        return true
    }

    fun jump(at: Int) {
        val p = player ?: return
        p.seekToDefaultPosition(next(p).getOrNull(at) ?: return)
        p.prepare()
        p.play()
    }
}
