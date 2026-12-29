package com.agomm.music

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** "Tu año": todo lo escuchado en un año (PC + móvil + cuenta), como el Wrapped de Spotify. */
data class YearRecap(
    val year: Int,
    val minutes: Long,
    val plays: Int,
    val songsCount: Int,
    val artistsCount: Int,
    /** Nombre, minutos, portada (la de su canción más escuchada). */
    val topArtists: List<Triple<String, Long, String>>,
    /** Canción y veces que sonó. */
    val topSongs: List<Pair<Song, Int>>,
    /** Minutos por mes (12). */
    val months: List<Long>,
    /** Minutos por hora del día (24). */
    val hours: List<Long>,
    val bestDay: LocalDate?,
    val bestDayMinutes: Long,
    val firstSong: Song?,
    /** Minutos de cada día en el que sonó algo. */
    val days: Map<LocalDate, Long>,
    /** Las 50 más escuchadas, para la playlist «Tus canciones de <año>». */
    val playlist: List<Song>
) {
    val isEmpty get() = plays == 0

    /** Mañanas, tardes, noches o madrugadas. */
    val moment: Int get() {
        val part = parts.map { r -> r.sumOf { hours[it] } }
        return part.indices.maxBy { part[it] }
    }
    /** Portadas distintas de lo más escuchado, para pintar el número del año. */
    val covers: List<String> get() = playlist.map { it.thumbnailUrl }.distinct().take(20)

    companion object {
        val parts = listOf(6..11, 12..17, 18..23, 0..5)

        /** El año que se enseña solo: en enero, aún el anterior. Va por la fecha: no hay que tocar nada cada año. */
        fun current(d: LocalDate = LocalDate.now()) = if (d.monthValue == 1) d.year - 1 else d.year

        /** Los años que se pueden ver: el que toca y los anteriores con música de verdad (al menos una hora). */
        fun years(all: List<PlayLog.Entry>, d: LocalDate = LocalDate.now()): List<Int> {
            val zone = ZoneId.systemDefault()
            val ms = HashMap<Int, Long>()
            all.forEach { if (it.at > 0) ms.merge(Instant.ofEpochMilli(it.at).atZone(zone).year, it.listenedMs, Long::plus) }
            return (ms.filter { it.key < current(d) && it.value >= 3_600_000 }.keys + current(d)).sortedDescending()
        }

        private fun artistKey(a: String) = primaryArtist(a).split(" y ", " & ").first().lowercase().filter { it.isLetterOrDigit() }

        fun compute(year: Int, all: List<PlayLog.Entry>): YearRecap {
            val zone = ZoneId.systemDefault()
            val from = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            return of(year, all.filter { it.at in from until to })
        }

        /** Las cuentas de unas escuchas cualquiera («Tu resumen» usa también esto). */
        fun of(year: Int, some: List<PlayLog.Entry>): YearRecap {
            val zone = ZoneId.systemDefault()
            val list = some.sortedBy { it.at }
            val months = MutableList(12) { 0L }
            val hours = MutableList(24) { 0L }
            val days = HashMap<LocalDate, Long>()
            list.filter { it.at > 0 }.forEach { e ->
                val t = Instant.ofEpochMilli(e.at).atZone(zone)
                months[t.monthValue - 1] += e.listenedMs
                hours[t.hour] += e.listenedMs
                days.merge(t.toLocalDate(), e.listenedMs, Long::plus)
            }
            val best = days.maxByOrNull { it.value }
            val known = list.filter { it.song.artist.isNotBlank() && it.song.artist != "Desconocido" }
            val topArtists = known.groupBy { artistKey(it.song.artist) }.values.map { l ->
                val name = primaryArtist(l.last().song.artist).split(" y ", " & ").first()
                val cover = l.groupBy { it.song.id }.maxBy { it.value.size }.value.first().song.thumbnailUrl
                Triple(name, l.sumOf { it.listenedMs } / 60_000, cover)
            }.sortedByDescending { it.second }.take(5)
            val bySong = list.groupBy { it.song.id }.values.map { v -> Triple(v.last().song, v.size, v.sumOf { it.listenedMs }) }
                .sortedWith(compareByDescending<Triple<Song, Int, Long>> { it.second }.thenByDescending { it.third }).map { it.first to it.second }
            return YearRecap(
                year = year,
                minutes = list.sumOf { it.listenedMs } / 60_000,
                plays = list.size,
                songsCount = list.map { it.song.id }.distinct().size,
                artistsCount = known.map { artistKey(it.song.artist) }.distinct().size,
                topArtists = topArtists,
                topSongs = bySong.take(10),
                months = months.map { it / 60_000 },
                hours = hours.map { it / 60_000 },
                bestDay = best?.key,
                bestDayMinutes = (best?.value ?: 0L) / 60_000,
                firstSong = list.firstOrNull()?.song,
                days = days.mapValues { it.value / 60_000 },
                playlist = bySong.map { it.first }.distinctBy { it.title.lowercase().trim() to it.artist.substringBefore(",").lowercase().trim() }.take(50) // la misma subida dos veces, una sola
            )
        }
    }
}
