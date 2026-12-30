package com.example.mussicbrave

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/**
 * Las canciones recortadas: suenan siempre desde donde quieres y hasta donde quieres (sin la intro hablada del videoclip, sin
 * el final eterno). El archivo no se toca. Van con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil.
 */
object Cuts {
    /** [to] 0: hasta el final. */
    data class Cut(val from: Long, val to: Long)

    /** Lo que se quita tiene que notarse; y lo que queda, también. */
    private const val LEAST = 700L
    const val SHORTEST = 10_000L
    /** Más allá del final de su trozo solo se llega adrede (buscando en la barra, por un verso o un momento): entonces sigue sonando. */
    const val PAST = 2_000L

    /** El fundido de una que suena de [from] a [end]: si el trozo es corto, más corto también, para que se oiga. */
    fun fade(ms: Long, from: Long, end: Long): Long = minOf(ms, ((end - from) / 3).coerceAtLeast(0))

    private var version = -1L
    private var all = emptyMap<String, Cut>()
    private val _changed = MutableStateFlow(0)
    /** Cambia al recortar o al quitar un recorte aquí: por si es la que está sonando. */
    val changed: StateFlow<Int> = _changed

    /** El recorte de una canción. Se pregunta mucho: solo se lee cuando ha cambiado algo. */
    @Synchronized
    fun of(songId: String?): Cut? {
        val v = Extras.version
        if (v != version) {
            all = Extras.of(Extras.CUT).mapNotNull { x -> x.v?.let { o -> Cut(o.optLong("f").coerceAtLeast(0), o.optLong("t").coerceAtLeast(0)) }?.takeIf { it.from > 0 || it.to > 0 }?.let { x.id to it } }.toMap()
            version = v
        }
        return all[songId]
    }

    /** ¿Se puede recortar así una canción que dura [total]? */
    fun fits(from: Long, to: Long, total: Long): Boolean = to - from >= minOf(SHORTEST, total / 2) && clean(from, to, total) != null

    /** La recorta y devuelve cómo dejarla como estaba. */
    fun set(songId: String, from: Long, to: Long, total: Long): () -> Unit {
        val was = of(songId)
        put(songId, clean(from, to, total))
        return { put(songId, was) }
    }

    fun remove(songId: String): () -> Unit { val was = of(songId); put(songId, null); return { put(songId, was) } }

    private fun clean(from: Long, to: Long, total: Long): Cut? =
        Cut(if (from < LEAST) 0 else from, if (to > total - LEAST) 0 else to).takeIf { it.from > 0 || it.to > 0 }

    private fun put(songId: String, c: Cut?) {
        if (c == null) Extras.remove(Extras.CUT, songId) else Extras.put(Extras.CUT, songId, JSONObject().put("f", c.from).put("t", c.to))
        _changed.value++
    }
}
