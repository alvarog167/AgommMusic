package com.example.mussicbrave

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Tus logros: lo que has ido alcanzando escuchando música, con el día en que cayó cada nivel. Sale de las escuchas. El mismo archivo en el PC y en el móvil. */
object Feats {
    enum class Kind(internal val levels: List<Int>) {
        SONGS(listOf(25, 100, 500, 1000, 2500, 5000)),
        ARTISTS(listOf(10, 50, 100, 250, 500, 1000)),
        HOURS(listOf(10, 50, 100, 500, 1000, 2500)),
        STREAK(listOf(3, 7, 30, 100, 365)),
        FAN(listOf(25, 100, 250, 500, 1000)),
        LOOP(listOf(5, 10, 20, 50)),
        MARATHON(listOf(2, 4, 8, 12)),
        FRESH(listOf(5, 15, 30, 60)),
        NIGHT(listOf(5, 25, 100, 500)),
        EARLY(listOf(5, 25, 100, 500));
    }

    /** [value]: por dónde vas. [reached]: el día en que cayó cada nivel. [who]: de quién o de qué canción es la marca. */
    class Feat(val kind: Kind, val value: Int, val reached: List<LocalDate>, val who: String) {
        val level get() = reached.size
        val levels get() = kind.levels.size
        /** Lo que pide el siguiente nivel; null: ya no hay más. */
        val next: Int? get() = kind.levels.getOrNull(level)
        val progress: Float get() = next?.let { (value.toFloat() / it).coerceIn(0f, 1f) } ?: 1f
        /** El último nivel es de esta semana. */
        fun isNew(today: LocalDate) = reached.lastOrNull()?.isAfter(today.minusDays(7)) == true
    }

    /** [track] y [artist] dicen qué canciones son la misma y de quién son. Los que ya tienen algún nivel, delante. */
    fun of(all: List<SongStory.Play>, track: (Song) -> String, artist: (Song) -> String, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): List<Feat> {
        val best = IntArray(Kind.entries.size); val who = Array(best.size) { "" }; val reached = Array(best.size) { ArrayList<LocalDate>() }
        fun mark(k: Kind, value: Int, day: LocalDate, name: String = "") {
            val i = k.ordinal; if (value <= best[i]) return
            best[i] = value; who[i] = name
            while (reached[i].size < k.levels.size && value >= k.levels[reached[i].size]) reached[i] += day
        }
        val tracks = HashMap<String, String>(); val artists = HashMap<String, String>() // las claves cuestan: una vez por canción
        val songs = HashSet<String>(); val people = HashMap<String, Int>()
        var total = 0L; var night = 0; var early = 0
        var day: LocalDate? = null; var streak = 0; var dayMs = 0L; var fresh = 0; val today = HashMap<String, Int>()
        for (p in all.filter { it.at in 1..now }.sortedBy { it.at }) {
            val t = Instant.ofEpochMilli(p.at).atZone(zone); val d = t.toLocalDate()
            if (d != day) { streak = if (day != null && day.plusDays(1) == d) streak + 1 else 1; day = d; dayMs = 0; fresh = 0; today.clear(); mark(Kind.STREAK, streak, d) }
            val song = tracks.getOrPut(p.song.id) { track(p.song) }; val by = artists.getOrPut(p.song.id) { artist(p.song) }
            val ms = p.ms.coerceAtLeast(0)
            total += ms; dayMs += ms
            mark(Kind.HOURS, (total / 3_600_000).toInt(), d); mark(Kind.MARATHON, (dayMs / 3_600_000).toInt(), d)
            if (songs.add(song)) { mark(Kind.SONGS, songs.size, d); mark(Kind.FRESH, ++fresh, d) }
            mark(Kind.LOOP, today.merge(song, 1, Int::plus)!!, d, p.song.title)
            if (by.isNotEmpty()) { mark(Kind.FAN, people.merge(by, 1, Int::plus)!!, d, p.song.artist); mark(Kind.ARTISTS, people.size, d) }
            when (t.hour) { in 0..4 -> mark(Kind.NIGHT, ++night, d); in 5..7 -> mark(Kind.EARLY, ++early, d) }
        }
        return Kind.entries.map { k -> Feat(k, best[k.ordinal], reached[k.ordinal], who[k.ordinal]) }.sortedByDescending { it.level > 0 }
    }

    fun title(k: Kind): String = when (k) {
        Kind.SONGS -> tr("Oído curioso")
        Kind.ARTISTS -> tr("De todo un poco")
        Kind.HOURS -> tr("Horas de vuelo")
        Kind.STREAK -> tr("Ni un día sin música")
        Kind.FAN -> tr("Fan de verdad")
        Kind.LOOP -> tr("En bucle")
        Kind.MARATHON -> tr("Maratón")
        Kind.FRESH -> tr("Día de estrenos")
        Kind.NIGHT -> tr("De madrugada")
        Kind.EARLY -> tr("A quien madruga")
    }

    /** Qué se cuenta, para ponerlo detrás de «25 de 100». */
    fun what(k: Kind): String = when (k) {
        Kind.SONGS -> tr("canciones distintas")
        Kind.ARTISTS -> tr("artistas distintos")
        Kind.HOURS -> tr("horas de música")
        Kind.STREAK -> tr("días seguidos con música")
        Kind.FAN -> tr("escuchas al mismo artista")
        Kind.LOOP -> tr("veces la misma canción en un día")
        Kind.MARATHON -> tr("horas de música en un día")
        Kind.FRESH -> tr("canciones nuevas para ti en un día")
        Kind.NIGHT -> tr("canciones entre las 12 y las 5 de la noche")
        Kind.EARLY -> tr("canciones entre las 5 y las 8 de la mañana")
    }

    /** «340 de 500 canciones distintas», o «5.200 canciones distintas» si ya no hay más niveles. */
    fun line(f: Feat): String = f.next?.let { tr("{0} de {1} {2}", dots(f.value), dots(it), what(f.kind)) } ?: "${dots(f.value)} ${what(f.kind)}"
    private fun dots(n: Int) = "%,d".format(Lang.locale, n)
}
