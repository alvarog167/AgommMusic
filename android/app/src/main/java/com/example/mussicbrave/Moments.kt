package com.example.mussicbrave

import org.json.JSONObject

/** Los momentos que guardas de tus canciones: ese solo, ese estribillo. Van con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil. */
object Moments {
    data class Moment(val id: String, val song: Song, val ms: Long)

    /** Los que están más cerca que esto son el mismo. */
    private const val NEAR = 2_000L

    /** Todos, el último guardado el primero. */
    fun all(): List<Moment> { Extras.version; return Extras.of(Extras.MOMENT).mapNotNull(::read) }

    /** Los de una canción, en el orden en que suenan. */
    fun of(songId: String): List<Moment> = all().filter { it.song.id == songId }.sortedBy { it.ms }

    private val inLink = Regex("""[?&#](?:t|start)=(?:(\d{1,2})h)?(?:(\d{1,3})m)?(?:(\d{1,5})s?)?(?![A-Za-z0-9])""")

    /** El segundo por el que empieza un enlace nuestro o de YouTube (?t=83, &t=1m23s…), en milisegundos. 0: por el principio. */
    fun at(link: String?): Long {
        val m = link?.let(inLink::find)?.groupValues?.drop(1)?.map { it.toLongOrNull() ?: 0L } ?: return 0
        return (m[0] * 3600 + m[1] * 60 + m[2]) * 1000
    }

    /** Guarda uno. null: ya había uno ahí. */
    fun add(song: Song, ms: Long): Moment? {
        if (LocalMusic.isOne(song.id)) return null // se guardan en la cuenta, y ese archivo solo está aquí
        if (of(song.id).any { kotlin.math.abs(it.ms - ms) < NEAR }) return null
        val m = Moment("${song.id}@${ms / 1000}", song, ms)
        put(m)
        return m
    }

    /** Lo quita y devuelve cómo dejarlo como estaba. */
    fun remove(m: Moment): () -> Unit { Extras.remove(Extras.MOMENT, m.id); return { put(m) } }

    private fun put(m: Moment) = Extras.put(Extras.MOMENT, m.id, JSONObject().put("s", m.song.id).put("t", m.song.title).put("a", m.song.artist).put("c", m.song.thumbnailUrl).put("ms", m.ms))

    private fun read(x: Extras.Item): Moment? {
        val v = x.v ?: return null
        val id = v.optString("s"); val ms = v.optLong("ms", -1)
        if (id.isEmpty() || ms < 0) return null
        return Moment(x.id, Song(id, v.optString("t"), v.optString("a"), safeImage(v.optString("c")).orEmpty()), ms)
    }
}
