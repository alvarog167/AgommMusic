package com.example.mussicbrave

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** «Tú y Queen»: lo que tienes de un artista y lo que lo has escuchado. El mismo archivo en el PC y en el móvil. */
object Fan {
    class With(
        val name: String,
        /** Las que tienes suyas o has puesto más de una vez; primero las que más suenan. */
        val songs: List<Song>,
        val plays: Int, val seconds: Int,
        val first: LocalDate?,
        /** Su puesto entre los artistas que escuchas, desde el 1. */
        val place: Int,
        /** Cuántas son suyas de verdad: con me gusta, en una playlist o descargadas. */
        val owned: Int
    ) {
        /** Una escucha suelta no da para enseñar nada. */
        val worth: Boolean get() = owned > 0 || plays > 1

        /** «12 canciones · 43 escuchas · 2 h 10 min» */
        fun line(): String = listOfNotNull(
            songsLabel(songs.size),
            if (plays == 0) null else if (plays == 1) tr("1 escucha") else tr("{0} escuchas", plays),
            seconds.takeIf { it >= 60 }?.let(::spanLabel)
        ).joinToString(" · ")

        /** «Tu artista n.º 3 · desde el 14 de marzo» */
        fun more(today: LocalDate = LocalDate.now()): String? = listOfNotNull(
            place.takeIf { plays >= 5 && it <= 50 }?.let { tr("Tu artista n.º {0}", it) },
            first?.takeIf { plays >= 2 && it != today }?.let { tr("desde el {0}", SongStory.date(it, today)) }
        ).joinToString(" · ").ifEmpty { null }?.replaceFirstChar { it.uppercase() }
    }

    private val channel = Regex("(?i)(?: - topic| official(?: channel)?| oficial|(?<=\\p{L})vevo)$")
    /** «Queen Official» y «QueenVEVO» son el canal: el artista es «Queen». */
    fun clean(name: String): String = name.trim().replace(channel, "").trim().ifEmpty { name.trim() }

    /** ¿Es de [name]? «Queen», «Queen & David Bowie», «Bad Bunny feat. Queen»; no «Queen Latifah». */
    fun isBy(artist: String, name: String): Boolean = SongList.plain(name).let { n -> n.isNotEmpty() && (SongList.plain(artist) == n || names(artist).any { it == n }) }

    // «Simon & Garfunkel» es uno solo: también cuenta el nombre hasta cada coma
    private fun names(artist: String): Set<String> = (splitArtists(artist) + artist.split(',')).mapTo(LinkedHashSet()) { SongList.plain(clean(it)) }

    /** null: ni tienes nada suyo ni lo has escuchado. */
    fun of(channel: String, all: List<SongStory.Play>, mine: List<Song>, key: (Song) -> String, zone: ZoneId = ZoneId.systemDefault()): With? {
        val name = clean(channel); val by = HashMap<String, Set<String>>(); val me = SongList.plain(name)
        if (me.isEmpty()) return null
        fun who(a: String) = by.getOrPut(a) { names(a) + SongList.plain(a) }
        val own = all.filter { me in who(it.song.artist) }
        val counts = HashMap<String, Int>()
        all.forEach { p -> who(p.song.artist).forEach { counts.merge(it, 1, Int::plus) } }
        val keys = HashMap<String, String>()
        fun k(s: Song) = keys.getOrPut(s.id) { key(s) }
        val times = own.groupingBy { k(it.song) }.eachCount()
        val songs = (mine.filter { me in who(it.artist) } + own.map { it.song }.filter { (times[k(it)] ?: 0) > 1 })
            .ifEmpty { own.map { it.song } }.filter { !Podcasts.isEpisode(it.id) }.distinctBy(::k).sortedByDescending { times[k(it)] ?: 0 }
        if (songs.isEmpty()) return null
        val yours = mine.mapTo(HashSet()) { it.id }
        return With(
            name, songs, own.size, (own.sumOf { it.ms } / 1000).toInt(),
            own.minOfOrNull { it.at }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() },
            1 + counts.values.count { it > own.size }, songs.count { it.id in yours }
        )
    }

    /** «¿Cuánto he escuchado a Queen?», dicho por el asistente. */
    fun told(said: String, all: List<SongStory.Play>, key: (Song) -> String): String {
        val w = Voice.sound(said)
        val name = all.firstNotNullOfOrNull { p -> splitArtists(p.song.artist).firstOrNull { Voice.sound(it) == w } } ?: Voice.written(said, said).replaceFirstChar { it.uppercase() }
        val f = of(name, all, emptyList(), key)
        if (f == null || f.plays == 0) return tr("Todavía no me consta que hayas escuchado a {0}", name)
        return (if (f.plays == 1) tr("Has escuchado a {0} una vez", name) else tr("Has escuchado a {0} {1} veces", name, f.plays)) +
            (if (f.seconds >= 60) ", " + spanLabel(f.seconds) else "") + (if (f.plays >= 5 && f.place <= 20) ". " + tr("Es tu artista número {0}", f.place) else "")
    }
}
