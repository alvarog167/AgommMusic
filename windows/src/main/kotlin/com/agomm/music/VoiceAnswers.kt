package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Lo que se le pregunta al asistente de tu biblioteca y de lo que has escuchado, con las mismas respuestas que en el móvil. */
object VoiceAnswers {
    private val SONG = setOf("album", "year", "liked", "kept", "where")

    /** null: no lo sabe. Con «», no suena nada y hacía falta. */
    suspend fun to(a: Ask, song: Song?): String? {
        if (song == null && (a.what in SONG || a.what in listOf("times", "first", "last") && a.by.isEmpty())) return ""
        return when (a.what) {
            "likes" -> LibraryStore.liked.size.let { n -> if (n == 0) tr("Todavía no tienes canciones en Tus me gusta") else if (n == 1) tr("Tienes una canción en Tus me gusta") else tr("Tienes {0} canciones en Tus me gusta", n) }
            "downloads" -> Downloads.music.size.let { n -> if (n == 0) tr("No tienes canciones descargadas") else if (n == 1) tr("Tienes una canción descargada") else tr("Tienes {0} canciones descargadas", n) }
            "lists" -> LibraryStore.playlists.map { quoted(it.name) }.let { l -> if (l.isEmpty()) tr("No tienes ninguna playlist") else if (l.size == 1) tr("Tienes una playlist: {0}", l[0]) else if (l.size <= 5) tr("Tienes {0} playlists: {1}", l.size, both(l)) else tr("Tienes {0} playlists, entre ellas {1}", l.size, both(l.take(4))) }
            "count" -> VoiceFinder.playlist(a.by)?.let { p -> if (p.songs.isEmpty()) tr("«{0}» está vacía", p.name) else if (p.songs.size == 1) tr("«{0}» tiene una canción", p.name) else tr("«{0}» tiene {1} canciones", p.name, p.songs.size) + Lengths.told(p.songs) } ?: tr("No tienes ninguna playlist que se llame «{0}»", Voice.written(a.by, a.by))
            "queue" -> (Player.queue.size - Player.index - 1).coerceAtLeast(0).let { n -> if (n == 0) tr("No hay nada más en la cola") else if (n == 1) tr("Queda una canción en la cola") else tr("Quedan {0} canciones en la cola", n) + (if (Player.repeat == Player.Repeat.OFF) Lengths.told(Player.queue.drop(Player.index + 1), (Player.durationMs - Player.positionMs).coerceAtLeast(0)) else "") }
            "prev" -> LibraryStore.history.firstOrNull { it.id != song?.id }?.let { tr("Antes ha sonado «{0}», de {1}", title(it), it.artist) } ?: tr("No me consta que haya sonado nada antes")
            "topsong", "topartist", "minutes" -> listened(a.what, a.by)
            "times" -> times(a.by, song)
            "fan" -> withContext(Dispatchers.IO) { Fan.told(a.by, com.agomm.music.ui.heard(), Taste::trackKey) }
            "first", "last" -> song?.let { since(it, a.what == "last") }
            "liked" -> if (LibraryStore.isLiked(song!!.id)) tr("Sí, está en Tus me gusta") else tr("No, no está en Tus me gusta")
            "kept" -> if ((song!!.id in Downloads.ids)) tr("Sí, la tienes descargada") else tr("No, no la tienes descargada")
            "where" -> LibraryStore.playlists.filter { p -> p.songs.any { it.id == song!!.id } }.map { quoted(it.name) }.let { l -> if (l.isEmpty()) tr("No está en ninguna playlist") else tr("Está en {0}", both(l.take(5))) }
            "album" -> withContext(Dispatchers.IO) { runCatching { YouTubeMusic.about(song!!) }.getOrNull() }.let { r ->
                val name = r?.album.orEmpty()
                if (name.isEmpty()) tr("No sé de qué disco es") else if (Voice.plain(name) == Voice.plain(title(song!!))) (r?.year?.let { tr("Es un sencillo de {0}", it) } ?: tr("Es un sencillo"))
                else r?.year?.let { tr("Es del disco «{0}», de {1}", name, it) } ?: tr("Es del disco «{0}»", name)
            }
            "writer" -> Credits.writers(if (Podcasts.isEpisode(song!!.id) || SoundCloud.isOne(song.id)) null else YouTubeMusic.credits(song)).let { n -> if (n.isEmpty()) tr("No sé quién la escribió") else if (n.size == 1) tr("La escribió {0}", n[0]) else tr("La escribieron {0}", both(n)) }
            "producer" -> Credits.producers(if (Podcasts.isEpisode(song!!.id) || SoundCloud.isOne(song.id)) null else YouTubeMusic.credits(song)).let { n -> if (n.isEmpty()) tr("No sé quién la produjo") else if (n.size == 1) tr("La produjo {0}", n[0]) else tr("La produjeron {0}", both(n)) }
            "year" -> withContext(Dispatchers.IO) { runCatching { YouTubeMusic.about(song!!) }.getOrNull() }?.year?.let { tr("Es de {0}", it) } ?: tr("No sé de qué año es")
            else -> null
        }
    }

    /** Las escuchas de verdad: las mismas que cuentan en «Tu historia con esta canción». */
    private suspend fun plays() = withContext(Dispatchers.IO) { PlayLog.entries().filter { it.at > 0 && !Podcasts.isEpisode(it.song.id) } }

    private suspend fun times(what: String, song: Song?): String {
        val heard = plays().map { it.song }
        if (what.isEmpty()) {
            val key = Taste.trackKey(song!!)
            return count(title(song), heard.count { it.id == song.id || Taste.trackKey(it) == key })
        }
        val w = Voice.sound(what)
        val artist = heard.firstNotNullOfOrNull { s -> s.artist.split(", ").firstOrNull { Voice.sound(it) == w } }
        if (artist != null) return heard.count { s -> s.artist.split(", ").any { Voice.sound(it) == w } }.let { n -> if (n == 1) tr("Has escuchado una canción de {0}", artist) else tr("Has escuchado canciones de {0} {1} veces", artist, n) }
        val same = heard.filter { Voice.sound(title(it)) == w }
        return if (same.isEmpty()) tr("Todavía no has escuchado «{0}»", what.replaceFirstChar { it.uppercase() }) else count(title(same[0]), same.size)
    }
    private fun count(name: String, n: Int) = if (n == 0) tr("Es la primera vez que la escuchas") else if (n == 1) tr("Has escuchado «{0}» una vez", name) else tr("Has escuchado «{0}» {1} veces", name, n)

    /** Cuándo la oíste por primera vez o, sin contar ahora, por última. */
    private suspend fun since(song: Song, last: Boolean): String {
        val now = System.currentTimeMillis() - Player.positionMs - 60_000
        return SongStory.since(SongStory.of(song, plays().filter { it.at < now }.map { SongStory.Play(it.song, it.at, it.listenedMs) }, Taste::trackKey), last)
    }

    private suspend fun listened(which: String, period: String): String {
        val today = LocalDate.now()
        val (since, name) = when (period) {
            "day" -> today to tr("hoy"); "yesterday" -> today.minusDays(1) to tr("ayer"); "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to tr("esta semana")
            "month" -> today.withDayOfMonth(1) to tr("este mes"); "year" -> today.withDayOfYear(1) to tr("este año"); else -> null to ""
        }
        fun ms(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val until = if (period == "yesterday") ms(today) else Long.MAX_VALUE
        val all = plays().filter { it.at >= (since?.let(::ms) ?: 0) && it.at < until }
        if (all.isEmpty()) return if (name.isEmpty()) tr("Todavía no has escuchado nada") else tr("No has escuchado nada {0}", name)
        return when (which) {
            "topsong" -> all.groupBy { Taste.trackKey(it.song) }.values.maxBy { it.size }[0].song.let { tr("La canción que más has escuchado {0} es «{1}», de {2}", name, title(it), both(it.artist.split(", "))) }
            "topartist" -> tr("A quien más has escuchado {0} es a {1}", name, all.groupBy { Taste.artistKey(it.song.artist) }.values.maxBy { it.size }[0].song.artist.split(", ")[0])
            else -> tr("Has escuchado {0} de música {1}", spanLabel((all.sumOf { it.listenedMs } / 60_000).coerceAtLeast(1).toInt() * 60), name.ifEmpty { tr("en total") })
        }.replace("  ", " ")
    }

    private fun quoted(s: String) = if (Lang.en) "“$s”" else "«$s»"
    private fun both(l: List<String>) = if (l.size < 2) l.joinToString() else l.dropLast(1).joinToString(", ") + (if (Lang.en) " and " else " y ") + l.last()
    /** Sin «(Official Video)» y parecidos. */
    private fun title(s: Song) = s.title.replace(Regex("""\s*[(\[][^)\]]*(?:official|oficial|video|lyric|letra|audio)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
}
