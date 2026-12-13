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
    /** Las 50 más escuchadas, para la playlist "Tus canciones de 2026". */
    val playlist: List<Song>
) {
    val isEmpty get() = plays == 0

    /** Mañanas, tardes, noches o madrugadas. */
    val moment: Int get() {
        val part = listOf(6..11, 12..17, 18..23, 0..5).map { r -> r.sumOf { hours[it] } }
        return part.indices.maxBy { part[it] }
    }

    companion object {
        private fun artistKey(a: String) = primaryArtist(a).split(" y ", " & ").first().lowercase().filter { it.isLetterOrDigit() }

        fun compute(year: Int, all: List<PlayLog.Entry>): YearRecap {
            val zone = ZoneId.systemDefault()
            val from = LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            val to = LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()
            val list = all.filter { it.at in from until to }.sortedBy { it.at }
            val months = MutableList(12) { 0L }
            val hours = MutableList(24) { 0L }
            val days = HashMap<LocalDate, Long>()
            list.forEach { e ->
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
            val bySong = list.groupBy { it.song.id }.map { (_, v) -> v.last().song to v.size }
                .sortedWith(compareByDescending<Pair<Song, Int>> { it.second }.thenByDescending { p -> list.filter { it.song.id == p.first.id }.sumOf { it.listenedMs } })
            return YearRecap(
                year = year,
                minutes = list.sumOf { it.listenedMs } / 60_000,
                plays = list.size,
                songsCount = list.map { it.song.id }.distinct().size,
                artistsCount = known.map { artistKey(it.song.artist) }.distinct().size,
                topArtists = topArtists,
                topSongs = bySong.take(5),
                months = months.map { it / 60_000 },
                hours = hours.map { it / 60_000 },
                bestDay = best?.key,
                bestDayMinutes = (best?.value ?: 0L) / 60_000,
                firstSong = list.firstOrNull()?.song,
                playlist = bySong.take(50).map { it.first }
            )
        }
    }
}
