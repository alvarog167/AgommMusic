package com.example.mussicbrave

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Practicar una canción: más lenta o más rápida, sin cambiarle el tono, y repitiendo un trozo. Vale solo para ella: con la
 * siguiente se quita. Lo elige la pantalla y lo cumple el reproductor. El mismo archivo en el PC y en el móvil.
 */
object Practice {
    /** [to] 0: no se repite ningún trozo. */
    data class State(val songId: String, val speed: Float = 1f, val from: Long = 0, val to: Long = 0, /** Con la voz bajada, para cantarla tú. */ val quiet: Boolean = false, /** Semitonos por encima o por debajo del suyo (solo en el móvil). */ val tone: Int = 0) { val loops get() = to > 0 }

    /** Un trozo más corto no se puede seguir. */
    const val SHORTEST = 1_500L
    val speeds = listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.1f, 1.25f)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    val looping: Boolean get() = _state.value?.loops == true

    fun speedOf(songId: String?): Float = _state.value?.takeIf { it.songId == songId }?.speed ?: 1f

    fun speed(songId: String, v: Float) = change(songId) { it.copy(speed = v.coerceIn(0.4f, 3f)) }
    /** Repite de [from] a [to] sin parar. */
    fun loop(songId: String, from: Long, to: Long) = from.coerceAtLeast(0).let { a -> change(songId) { it.copy(from = a, to = maxOf(to, a + SHORTEST)) } }
    fun unloop(songId: String) = change(songId) { it.copy(from = 0, to = 0) }
    const val TONES = 6
    fun tone(songId: String, v: Int) = change(songId) { it.copy(tone = v.coerceIn(-TONES, TONES)) }
    /** Por cuánto se multiplica el tono: doce semitonos son el doble. */
    fun pitchOf(songId: String?): Float = _state.value?.takeIf { it.songId == songId && it.tone != 0 }?.let { Math.pow(2.0, it.tone / 12.0).toFloat() } ?: 1f
    fun quiet(songId: String, on: Boolean) = change(songId) { it.copy(quiet = on) }
    fun clear() { _state.value = null }

    /** Un poco antes de que empiece el verso, para que no entre cortado. */
    private const val LEAD = 150L

    /** De los versos que empiezan en [starts], los que se están repitiendo. */
    fun verses(s: State?, starts: List<Long>): IntRange? {
        if (s == null || !s.loops) return null
        val a = starts.indexOfFirst { it >= s.from }; val b = starts.indexOfLast { it < s.to - LEAD }
        return if (a < 0 || b < a) null else a..b
    }

    /**
     * Tocan el verso [i]: se repite ese. Con otro ya elegido, desde el uno hasta el otro; el mismo otra vez lo quita, y uno de
     * dentro de varios deja solo ese. [ends]: cuándo se acaba de cantar cada uno.
     */
    fun verse(songId: String, starts: List<Long>, ends: List<Long>, total: Long, i: Int) {
        val was = verses(_state.value?.takeIf { it.songId == songId }, starts)
        if (was != null && was.first == i && was.last == i) return unloop(songId)
        val pick = if (was == null || i in was) i..i else minOf(was.first, i)..maxOf(was.last, i)
        // Hasta el siguiente verso; si entre medias solo hay música, hasta poco después de cantarlo
        val end = minOf(starts.getOrNull(pick.last + 1)?.minus(LEAD) ?: total, ends[pick.last] + 1_500, total)
        loop(songId, starts[pick.first] - LEAD, end)
    }

    /** Suena [songId]: lo de otra canción ya no vale. */
    fun playing(songId: String?) { if (_state.value?.songId != songId) clear() }

    private fun change(songId: String, f: (State) -> State) {
        val s = f(_state.value?.takeIf { it.songId == songId } ?: State(songId))
        _state.value = s.takeIf { it.speed != 1f || it.loops || it.quiet || it.tone != 0 }
    }
}
