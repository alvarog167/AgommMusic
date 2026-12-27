package com.example.mussicbrave

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * Lo que cuenta «Tu año», aparte de los minutos y los más escuchados.
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

/** Una escucha: qué, cuándo y cuánto rato. */
class Heard(val song: Song, val at: Long, val ms: Long)

class YearTale(
    val year: Int, val minutes: Long, val plays: Int, val songsCount: Int, val artistsCount: Int,
    val topArtists: List<Star>, val topSongs: List<Pair<Song, Int>>,
    val months: List<Long>, val hours: List<Long>, val moment: Int, val momentHours: IntRange,
    val bestDay: LocalDate?, val bestDayMinutes: Long, val days: Map<LocalDate, Long>, val playlist: List<Song>,
    all: List<Heard>
) {
    /** Un artista con sus minutos y la canción suya que más ha sonado. */
    class Star(val name: String, val minutes: Long, val song: Song)
    class Streak(val days: Int, val from: LocalDate, val to: LocalDate)
    class Found(val star: Star, val since: LocalDate)
    class Loop(val song: Song, val day: LocalDate, val times: Int)
    /** Con el artista del año: qué parte de todos los minutos, cuántas canciones suyas y cuántas escuchas. */
    class Bond(val percent: Int, val songs: Int, val plays: Int)
    enum class Kind { LOYAL, LOOP, EXPLORER, MARATHON, OWL, ALL }

    val covers: List<String> get() = playlist.map { it.thumbnailUrl }.distinct().take(20)

    private val zone = ZoneId.systemDefault()
    private fun Heard.day() = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    private val log = all.filter { it.at > 0 }.sortedBy { it.at }.map { it to it.day() }
    private val mine = log.filter { it.second.year == year }
    private val named = mine.filter { it.first.song.artist.isNotBlank() && it.first.song.artist != "Desconocido" }
    private fun ms(l: List<Pair<Heard, LocalDate>>) = l.sumOf { it.first.ms }
    private fun top(l: List<Pair<Heard, LocalDate>>): Song? = l.groupBy { it.first.song.id }.values.maxByOrNull { v -> v.size * 1_000_000_000L + ms(v) / 1000 }?.last()?.first?.song
    private fun star(l: List<Pair<Heard, LocalDate>>) = Star(primaryArtist(l.last().first.song.artist).split(" y ", " & ").first(), ms(l) / 60_000, top(l)!!)

    val first: Pair<Song, LocalDate>? = mine.firstOrNull()?.let { it.first.song to it.second }

    /** Más o menos minutos que el año anterior, en % (null: no hay con qué comparar). Si el año no ha acabado, hasta el mismo día. */
    val change: Int? = run {
        val began = log.firstOrNull()?.second ?: return@run null
        if (began > LocalDate.of(year - 1, 1, 31)) return@run null
        val today = LocalDate.now(); val until = if (today.year == year) today.dayOfYear else 366
        val before = ms(log.filter { it.second.year == year - 1 && it.second.dayOfYear <= until })
        if (before < 3_600_000) null else ((ms(mine) - before) * 100 / before).toInt()
    }

    /** Días seguidos con música: la racha más larga. */
    val streak: Streak? = run {
        var best: Streak? = null; var from: LocalDate? = null; var last: LocalDate? = null
        for (d in mine.map { it.second }.distinct()) {
            if (last == null || last.plusDays(1) != d) from = d
            last = d
            val n = ChronoUnit.DAYS.between(from, d).toInt() + 1
            if (n > (best?.days ?: 0)) best = Streak(n, from!!, d)
        }
        best
    }
    /** Días del año que ya han pasado (o todos). */
    val passed: Int = LocalDate.now().let { if (it.year == year) it.dayOfYear else LocalDate.of(year, 12, 31).dayOfYear }

    /** El día de la semana con más música: 1, lunes… 7, domingo. */
    val weekday: Int = mine.groupBy { it.second.dayOfWeek.value }.maxByOrNull { ms(it.value) }?.key ?: 1

    /** El artista de cada mes (null: sin música). */
    val monthly: List<Star?> = (1..12).map { m -> named.filter { it.second.monthValue == m }.groupBy { key(it.first.song.artist) }.values.maxByOrNull(::ms)?.let(::star) }

    /** El primer mes no se cuenta: ahí todo sería nuevo. */
    private val fresh: List<List<Pair<Heard, LocalDate>>> = run {
        val began = log.firstOrNull()?.second?.plusDays(30) ?: return@run emptyList()
        val known = HashMap<String, LocalDate>()
        log.forEach { known.putIfAbsent(key(it.first.song.artist), it.second) }
        named.groupBy { key(it.first.song.artist) }.filter { known.getValue(it.key).let { d -> d.year == year && d > began } }.values.toList()
    }
    val newArtists: Int get() = fresh.size
    /** El artista nuevo que más ha sonado. */
    val found: Found? = fresh.maxByOrNull(::ms)?.takeIf { ms(it) >= 10 * 60_000 }?.let { Found(star(it), it.first().second) }

    /** La canción más repetida en un solo día. */
    val loop: Loop? = mine.groupBy { it.first.song.id to it.second }.values.maxByOrNull { it.size }?.takeIf { it.size >= 4 }?.let { Loop(it.last().first.song, it.first().second, it.size) }

    val bond: Bond? = topArtists.firstOrNull()?.let { a ->
        val l = named.filter { key(it.first.song.artist) == key(a.name) }
        if (l.isEmpty()) null else Bond((ms(l) * 100 / ms(mine).coerceAtLeast(1)).toInt(), l.map { it.first.song.id }.distinct().size, l.size)
    }

    /** Cómo se escucha: lo que más se sale de lo normal; si nada lo hace, de todo un poco. */
    val kind: Kind = run {
        val total = ms(mine).coerceAtLeast(1).toFloat()
        listOf(
            Kind.LOYAL to (bond?.percent ?: 0) / 25f,
            Kind.LOOP to plays / songsCount.coerceAtLeast(1) / 8f,
            Kind.EXPLORER to newArtists / artistsCount.coerceAtLeast(1).toFloat() / 0.4f * if (newArtists >= 15) 1f else 0f,
            Kind.MARATHON to minutes / days.size.coerceAtLeast(1) / 150f,
            Kind.OWL to hours.take(6).sum() * 60_000 / total / 0.25f
        ).maxBy { it.second }.takeIf { it.second >= 1f }?.first ?: Kind.ALL
    }

    // ------------------------------------------------------------------ Música

    /** Lo que suena con cada cosa. La del año se guarda para el final: antes no se oye. */
    private val top1 = topSongs.firstOrNull()?.first
    private fun spare(s: Song?): Song? = if (s?.id != top1?.id) s else null
    private fun at(i: Int) = topSongs.getOrNull(i)?.first ?: playlist.getOrNull(i)

    val introSong: Song? = at(2) ?: at(1)
    val rhythmSong: Song? = at(5) ?: at(3)
    val monthsSong: Song? = spare(monthly[months.indices.maxBy { months[it] }]?.song) ?: at(6) ?: at(1)
    /** Del artista del año, otra que no sea la del año si la hay. */
    val artistSong: Song? = topArtists.firstOrNull()?.let { a -> top(named.filter { key(it.first.song.artist) == key(a.name) && it.first.song.id != top1?.id }) ?: a.song }
    val artistsSong: Song? = topArtists.drop(1).firstNotNullOfOrNull { spare(it.song) } ?: at(1)
    val daySong: Song? = bestDay?.let { d -> top(mine.filter { it.second == d }) } ?: top1
    val momentSong: Song? = top(mine.filter { Instant.ofEpochMilli(it.first.at).atZone(zone).hour in momentHours }.let { l -> l.filter { it.first.song.id != top1?.id }.ifEmpty { l } })
    val youSong: Song? = at(7) ?: at(4) ?: at(1)

    /** Las cuatro entre las que adivinar la del año, barajadas siempre igual. */
    val guess: List<Song> = topSongs.map { it.first }.distinctBy { it.title.lowercase() }.take(4).takeIf { it.size == 4 }?.shuffled(java.util.Random(year * 31L + plays)).orEmpty()

    companion object {
        internal fun key(a: String) = primaryArtist(a).split(" y ", " & ").first().lowercase().filter { it.isLetterOrDigit() }

        /**
         * Por dónde empezar una canción para que se reconozca: el estribillo, que es lo que más se repite de la letra
         * ([lines]: milisegundo y texto). Sin letra, pasado un tercio.
         */
        fun hook(lines: List<Pair<Long, String>>, durationMs: Long): Long {
            val plain = if (durationMs > 0) durationMs * 35 / 100 else 45_000L
            val l = lines.map { it.first to it.second.lowercase().filter(Char::isLetterOrDigit) }.filter { it.second.length > 5 }
            val limit = if (durationMs > 0) durationMs * 3 / 4 else Long.MAX_VALUE
            // Dos líneas seguidas que se repiten juntas; si no hay, una sola
            fun best(pairs: List<Pair<Long, String>>) = pairs.groupBy { it.second }.values.filter { it.size > 1 && it[0].first in 5_000..limit }
                .sortedWith(compareByDescending<List<Pair<Long, String>>> { it.size }.thenBy { it[0].first }).firstOrNull()?.get(0)?.first
            val at = best(l.zipWithNext { a, b -> a.first to a.second + "|" + b.second }) ?: best(l) ?: return plain
            return (at - 700).coerceAtLeast(0)
        }
    }
}
