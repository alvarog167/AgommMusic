package com.example.mussicbrave

import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * El aleatorio que apetece: al azar, pero lo que acabas de oír estos días sale más tarde y no se juntan dos del mismo artista
 * si se puede evitar. El mismo archivo en el PC y en el móvil.
 */
object Shuffle {
    private const val HOUR = 3_600_000L
    /** Hasta cuándo cuenta haberla oído. */
    const val MEMORY = 7 * 24 * HOUR
    /** Cuántas se miran por delante para no repetir artista. */
    private const val LOOK = 12

    private val last = ConcurrentHashMap<String, Long>()

    fun learn(plays: Map<String, Long>) = plays.forEach { (id, at) -> last.merge(id, at, ::maxOf) }
    fun heard(id: String, at: Long = System.currentTimeMillis()) { last.merge(id, at, ::maxOf) }
    internal fun forget() = last.clear()

    /**
     * Cuánto se retrasa, en partes de la lista: lo de hace un rato va a la segunda mitad; lo de hace varios días, solo un poco.
     * Con todo recién oído queda como un aleatorio de los de siempre.
     */
    internal fun late(id: String, now: Long): Double {
        val ago = now - (last[id] ?: return 0.0)
        return if (ago < 12 * HOUR) 1.0 else if (ago < MEMORY) 0.6 * (1 - ago.toDouble() / MEMORY) else 0.0
    }

    fun <T> mix(list: List<T>, id: (T) -> String, artist: (T) -> String, before: T? = null, now: Long = System.currentTimeMillis(), random: Random = Random): List<T> {
        if (list.size < 2) return list
        val left = ArrayList(list.map { it to random.nextDouble() + late(id(it), now) }.sortedBy { it.second }.map { it.first })
        val who = HashMap<String, String>()
        fun key(x: T) = artist(x).let { a -> who.getOrPut(a) { SongList.plain(primaryArtist(a)) } }
        val out = ArrayList<T>(list.size); var prev = before?.let(::key)
        while (left.isNotEmpty()) {
            // La primera que no sea de quien acaba de sonar; si todas lo son, la que toque
            val at = (0 until minOf(LOOK, left.size)).firstOrNull { key(left[it]) != prev } ?: 0
            left.removeAt(at).let { out += it; prev = key(it) }
        }
        return out
    }

    /** Por cuál empezar: cualquiera, mejor si no la acabas de oír. */
    fun start(list: List<Song>): Int = if (list.size < 2) 0 else list.indexOf(songs(list).first())

    fun songs(list: List<Song>, before: Song? = null): List<Song> = mix(list, { it.id }, { it.artist }, before)
}
