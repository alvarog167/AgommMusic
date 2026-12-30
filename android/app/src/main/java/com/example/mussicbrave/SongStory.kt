package com.example.mussicbrave

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** Tu historia con una canción y tu historial día a día, sacados de las escuchas. El mismo archivo en el PC y en el móvil. */
object SongStory {
    /** Una escucha: qué, cuándo y cuántos milisegundos. */
    class Play(val song: Song, val at: Long, val ms: Long)

    class Story(
        val plays: Int, val minutes: Long, val first: LocalDate, val last: LocalDate,
        /** El mes que más sonó y cuántas veces (null si no hay uno que destaque). */
        val best: YearMonth?, val bestPlays: Int,
        /** Las veces de cada uno de los últimos 12 meses, el de ahora al final. */
        val months: List<Pair<YearMonth, Int>>,
        /** Su puesto entre todo lo que escuchas, desde el 1. */
        val place: Int
    )

    /** La misma canción aunque esté subida dos veces: [key] dice cuáles son la misma. null: aún no la has escuchado. */
    fun of(song: Song, all: List<Play>, key: (Song) -> String, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): Story? {
        val mine = key(song)
        val keys = HashMap<String, String>() // la clave cuesta: una vez por canción
        val counts = HashMap<String, Int>()
        val own = ArrayList<Play>()
        all.forEach { p ->
            val k = if (p.song.id == song.id) mine else keys.getOrPut(p.song.id) { key(p.song) }
            counts.merge(k, 1, Int::plus)
            if (k == mine) own += p
        }
        if (own.isEmpty()) return null
        val days = own.map { day(it.at, zone) }
        val by = days.groupingBy { YearMonth.from(it) }.eachCount()
        val top = by.maxWith(compareBy<Map.Entry<YearMonth, Int>> { it.value }.thenBy { it.key })
        val now = YearMonth.from(today)
        return Story(
            own.size, own.sumOf { it.ms } / 60_000, days.min(), days.max(),
            top.key.takeIf { top.value > 1 && by.size > 1 }, top.value,
            (11 downTo 0).map { back -> now.minusMonths(back.toLong()).let { it to (by[it] ?: 0) } },
            1 + counts.values.count { it > own.size }
        )
    }

    /** Las escuchas de una canción: cuántas y cuándo fue la última. */
    class Tally(val plays: Int, val last: Long)

    /** Las cuentas de [songs], por su id; la misma canción cuenta aunque esté subida dos veces. */
    fun tally(songs: List<Song>, all: List<Play>, key: (Song) -> String): Map<String, Tally> {
        val keys = HashMap<String, String>()
        val plays = HashMap<String, Int>(); val last = HashMap<String, Long>()
        all.forEach { p -> val k = keys.getOrPut(p.song.id) { key(p.song) }; plays.merge(k, 1, Int::plus); last.merge(k, p.at, ::maxOf) }
        return songs.mapNotNull { s -> val k = keys.getOrPut(s.id) { key(s) }; plays[k]?.let { s.id to Tally(it, last.getValue(k)) } }.toMap()
    }

    /** Lo que se pone junto a la canción al ordenar así: «12 veces» o «Hace 3 meses». */
    fun note(t: Tally?, mode: Int, zone: ZoneId = ZoneId.systemDefault(), today: LocalDate = LocalDate.now(zone)): String? = when (mode) {
        SongList.MOST -> if (t == null) null else if (t.plays == 1) tr("1 vez") else tr("{0} veces", t.plays)
        SongList.RUSTY -> if (t == null) tr("Sin escuchar") else ago(day(t.last, zone), today)
        else -> null
    }

    /** Un día del historial, con cada canción una vez: a qué hora sonó la última y cuántas veces. */
    class Day(val date: LocalDate, val songs: List<Song>, val times: Map<String, Pair<LocalTime, Int>>)

    /** Lo escuchado, de hoy hacia atrás, hasta [limit] canciones. */
    fun days(all: List<Play>, limit: Int = 1500, zone: ZoneId = ZoneId.systemDefault()): List<Day> {
        val out = ArrayList<Day>()
        var left = limit
        all.sortedByDescending { it.at }.groupBy { day(it.at, zone) }.forEach { (date, plays) ->
            if (left <= 0) return out
            val times = HashMap<String, Pair<LocalTime, Int>>()
            val songs = ArrayList<Song>()
            plays.forEach { p ->
                val was = times[p.song.id]
                if (was == null) songs += p.song
                times[p.song.id] = was?.copy(second = was.second + 1) ?: (Instant.ofEpochMilli(p.at).atZone(zone).toLocalTime() to 1)
            }
            out += Day(date, songs.take(left), times)
            left -= songs.size
        }
        return out
    }

    private fun day(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    /** «Hoy», «Ayer», «Lunes, 14 de diciembre» y, si es de otro año, también el año. */
    fun name(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (ChronoUnit.DAYS.between(d, today)) {
        0L -> tr("Hoy")
        1L -> tr("Ayer")
        else -> write(d, "EEEE, " + if (Lang.en) "MMMM d" else "d 'de' MMMM", today)
    }

    /** «La escuchaste por primera vez el 14 de marzo», dicho por el asistente. Sin [s], aún no la ha escuchado. */
    fun since(s: Story?, last: Boolean, today: LocalDate = LocalDate.now()): String = when {
        s == null -> tr("Es la primera vez que la escuchas")
        last -> if (s.last == today) tr("La has escuchado hoy") else if (s.last == today.minusDays(1)) tr("La escuchaste ayer") else tr("La última vez fue el {0}", date(s.last, today))
        s.first == today -> tr("La has escuchado hoy por primera vez")
        else -> tr("La escuchaste por primera vez el {0}", date(s.first, today))
    }

    /** «14 de marzo», con el año si no es el de ahora. */
    fun date(d: LocalDate, today: LocalDate = LocalDate.now()): String = write(d, if (Lang.en) "MMMM d" else "d 'de' MMMM", today)

    /** «Julio», con el año si no es el de ahora. */
    fun month(m: YearMonth, today: LocalDate = LocalDate.now()): String =
        m.format(DateTimeFormatter.ofPattern(if (m.year == today.year) "MMMM" else if (Lang.en) "MMMM yyyy" else "MMMM 'de' yyyy", Lang.locale)).replaceFirstChar { it.uppercase() }

    /** La inicial del mes, para el pie de cada barra. */
    fun initial(m: YearMonth): String = m.format(DateTimeFormatter.ofPattern("MMM", Lang.locale)).take(1).uppercase()

    private fun write(d: LocalDate, pattern: String, today: LocalDate) =
        d.format(DateTimeFormatter.ofPattern(pattern + if (d.year == today.year) "" else if (Lang.en) ", yyyy" else " 'de' yyyy", Lang.locale)).replaceFirstChar { it.uppercase() }

    /** «Hace 3 días», «hace 2 meses»… */
    fun ago(d: LocalDate, today: LocalDate = LocalDate.now()): String {
        val days = ChronoUnit.DAYS.between(d, today); val months = ChronoUnit.MONTHS.between(d, today); val years = ChronoUnit.YEARS.between(d, today)
        return when {
            days <= 0 -> tr("Hoy")
            days == 1L -> tr("Ayer")
            months < 1 -> tr("Hace {0} días", days)
            months == 1L -> tr("Hace un mes")
            years < 1 -> tr("Hace {0} meses", months)
            years == 1L -> tr("Hace un año")
            else -> tr("Hace {0} años", years)
        }
    }
}
