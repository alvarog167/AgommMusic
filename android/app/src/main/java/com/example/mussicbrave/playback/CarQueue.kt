package com.example.mussicbrave.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.TasteEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * La cola tal y como va a sonar, para la app y el coche: con el aleatorio puesto, en el orden del aleatorio,
 * y moverla cambia de verdad lo que suena después. Todo en el hilo principal.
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

    /**
     * Mete canciones en la cola: [first] justo después de la que suena (si ya venía más adelante, se
     * adelanta en vez de repetirse), si no, al final. Con el aleatorio, Media3 les daría un turno al azar, que
     * hasta podría haber pasado ya: aquí van donde se ha pedido. [mixed]: repartidas entre las que quedan.
     */
    fun add(songs: List<Song>, first: Boolean = false, mixed: Boolean = false): Boolean {
        val p = player ?: return false
        if (p.mediaItemCount == 0 || songs.isEmpty()) return false
        if (first) {
            val ids = songs.mapTo(HashSet()) { it.id }
            next(p).filter { p.getMediaItemAt(it).mediaId in ids }.sortedDescending().forEach { p.removeMediaItem(it) }
        }
        val before = turns(p)
        val now = p.currentMediaItemIndex
        val at = if (first) now + 1 else p.mediaItemCount
        p.addMediaItems(at, songs.map { it.toMediaItem() })
        if (p.shuffleModeEnabled) order(p, turnsAfterAdding(before, now, at, songs.size, first, mixed))
        return true
    }

    /** Detrás de la que suena, solo canciones parecidas a ella. */
    suspend fun radio(context: Context, db: PlaylistDatabaseHelper): Boolean {
        val seed = current() ?: return false
        val songs = runCatching { withContext(Dispatchers.IO) { TasteEngine.radioFor(context, db, seed) } }.getOrNull().orEmpty().filter { it.id != seed.id }.distinctBy { it.id }
        val p = player ?: return false
        if (songs.isEmpty() || p.currentMediaItem?.mediaId != seed.id) return false
        val index = p.currentMediaItemIndex
        if (p.mediaItemCount > index + 1) p.removeMediaItems(index + 1, p.mediaItemCount)
        p.shuffleModeEnabled = false
        p.addMediaItems(songs.map { it.toMediaItem() })
        return true
    }

    /** Quita todo lo que venía detrás. Devuelve lo que había, en su orden. */
    fun clear(): List<Song> {
        val p = player ?: return emptyList()
        val next = next(p)
        val songs = next.map { p.getMediaItemAt(it).toSong() }
        next.sortedDescending().forEach { p.removeMediaItem(it) }
        return songs
    }

    /**
     * Baraja la cola. Lo que ya ha sonado ([heard]) queda detrás de la actual y todo lo demás, delante: si no,
     * Media3 le da a la que suena un turno al azar y las que caen antes no suenan nunca.
     */
    fun shuffle(heard: Set<String> = emptySet()) {
        val p = player ?: return
        if (!p.shuffleModeEnabled || p.mediaItemCount == 0) return
        val songs = (0 until p.mediaItemCount).map { p.getMediaItemAt(it).toSong() }
        order(p, shuffledTurns(songs.map { it.id }, p.currentMediaItemIndex, heard) { rest -> com.example.mussicbrave.Shuffle.mix(rest, { songs[it].id }, { songs[it].artist }, p.currentMediaItemIndex) })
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

/** Los turnos del aleatorio: lo ya escuchado, la que suena y el resto, barajado. */
internal fun shuffledTurns(ids: List<String>, now: Int, heard: Set<String>, mix: (List<Int>) -> List<Int> = { it.shuffled() }): List<Int> {
    val (past, rest) = ids.indices.filter { it != now }.partition { ids[it] in heard && ids[it] != ids.getOrNull(now) }
    return past + now + mix(rest)
}

/** Los turnos tras meter [count] canciones en la posición [at] de la lista ([turns], los de antes; [now], la que suena). */
internal fun turnsAfterAdding(turns: List<Int>, now: Int, at: Int, count: Int, first: Boolean, mixed: Boolean): List<Int> {
    val moved = turns.mapTo(ArrayList()) { if (it >= at) it + count else it }
    val new = (at until at + count).toList()
    val upcoming = moved.indexOf(if (now >= at) now + count else now) + 1
    when {
        first -> moved.addAll(upcoming, new)
        mixed -> new.forEach { moved.add(kotlin.random.Random.nextInt(upcoming, moved.size + 1), it) }
        else -> moved.addAll(new)
    }
    return moved
}
