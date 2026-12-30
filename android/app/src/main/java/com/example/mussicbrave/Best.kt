package com.example.mussicbrave

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * «Solo los estribillos»: de cada canción de la lista suena lo mejor, medio minuto. Para repasar una lista deprisa o conocer
 * música nueva. Se acaba al poner otra cosa. El mismo archivo en el PC y en el móvil.
 */
object Best {
    const val SPAN = 30_000L
    /** Lo que se mezcla una con otra, aunque no haya fundido puesto: cortar en seco cada medio minuto cansa. */
    const val FADE = 2_000L
    /** Sin letra no se sabe dónde está el estribillo: por aquí suele haber empezado ya. */
    private const val BLIND = 45_000L

    private val spots = ConcurrentHashMap<String, Cuts.Cut>()
    @Volatile private var ids: Set<String> = emptySet()
    private val _changed = MutableStateFlow(0)
    /** Cambia al empezar, al acabar y al saber por dónde va una canción. */
    val changed: StateFlow<Int> = _changed

    val on: Boolean get() = ids.isNotEmpty()
    fun has(id: String?) = id != null && id in ids

    fun start(songs: List<Song>) { ids = songs.mapNotNullTo(HashSet()) { s -> s.id.takeIf { !Podcasts.isEpisode(it) } }; _changed.value++ }
    fun stop() { if (on) { ids = emptySet(); _changed.value++ } }

    /** El trozo de una canción que dura [total] (0: aún no se sabe). null: suena entera, o todavía no se ha buscado. */
    fun cut(id: String?, total: Long): Cuts.Cut? = if (!has(id)) null else spots[id]?.let { fit(it, total) }

    /** Busca el trozo de [song]. Sin respuesta en unos segundos, a ojo. */
    suspend fun find(song: Song) {
        if (has(song.id) || !on) look(song)
    }

    /** Dónde empieza el estribillo de una canción que dura [total]. */
    suspend fun where(song: Song, total: Long): Long { look(song); return spots[song.id]?.let { fit(it, total).from } ?: 0 }

    private suspend fun look(song: Song) {
        if (spots.containsKey(song.id) || Podcasts.isEpisode(song.id)) return
        val lines = withTimeoutOrNull(6_000) { runCatching { LyricsRepository.timed(song) }.getOrNull() }.orEmpty().map { it.timeMs to it.text }
        spots[song.id] = spot(lines)
        _changed.value++
    }

    /** El estribillo y lo que lo sigue, hasta acabar una frase. */
    internal fun spot(lines: List<Pair<Long, String>>): Cuts.Cut {
        val from = if (lines.size < 6) BLIND else YearTale.hook(lines, lines.last().first + 15_000)
        val end = lines.map { it.first }.filter { it in from + 24_000..from + 38_000 }.minByOrNull { abs(it - from - SPAN) }
        return Cuts.Cut(from, end?.minus(150) ?: (from + SPAN))
    }

    /** Que quepa en la canción: si es más corta de lo que se creía, antes. */
    internal fun fit(c: Cuts.Cut, total: Long): Cuts.Cut {
        if (total <= 0) return c
        val span = c.to - c.from
        if (total <= span + 5_000) return Cuts.Cut(0, 0)
        val from = c.from.coerceAtMost(minOf(total - span, total * 3 / 4)).coerceAtLeast(0)
        return Cuts.Cut(from, (from + span).takeIf { it < total - 700 } ?: 0)
    }
}
