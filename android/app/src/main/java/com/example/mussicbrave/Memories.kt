package com.example.mussicbrave

import java.time.LocalDate
import java.time.ZoneId

/** «Hace un año»: lo que más sonaba por estas fechas, otro año. Sale de las escuchas. El mismo archivo en el PC y en el móvil. */
object Memories {
    /** [months]: cuánto hace. [from] y [to]: los días de los que sale. */
    class Memory(val months: Int, val from: LocalDate, val to: LocalDate, val songs: List<Song>) {
        val title: String get() = if (months == 12) tr("Hace un año") else if (months > 12) tr("Hace {0} años", months / 12) else tr("Hace {0} meses", months)
        val text: String get() = tr("Lo que más sonaba por estas fechas: del {0} al {1}.", SongStory.date(from), SongStory.date(to))
    }

    /** Días a cada lado de la fecha. */
    private const val AROUND = 7L
    /** Con menos canciones distintas no hay para una lista. */
    private const val LEAST = 8
    private const val MOST = 40

    /**
     * Si hay varios años, cada día toca uno. Sin ninguno, vale hace seis o hace tres meses. null: aún no hay de dónde.
     * [key] dice qué canciones son la misma; [allowed], cuáles no se quieren oír.
     */
    fun of(all: List<SongStory.Play>, key: (Song) -> String, allowed: (Song) -> Boolean, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): Memory? {
        val years = (1..10).mapNotNull { at(all, it * 12, key, allowed, today, zone) }
        return if (years.isNotEmpty()) years[Math.floorMod(today.toEpochDay(), years.size.toLong()).toInt()]
        else listOf(6, 3).firstNotNullOfOrNull { at(all, it, key, allowed, today, zone) }
    }

    private fun at(all: List<SongStory.Play>, months: Int, key: (Song) -> String, allowed: (Song) -> Boolean, today: LocalDate, zone: ZoneId): Memory? {
        val mid = today.minusMonths(months.toLong()); val from = mid.minusDays(AROUND); val to = mid.plusDays(AROUND)
        val start = from.atStartOfDay(zone).toInstant().toEpochMilli(); val end = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val songs = all.filter { it.at in start until end && !Podcasts.isEpisode(it.song.id) }.groupBy { key(it.song) }.values
            .sortedWith(compareByDescending<List<SongStory.Play>> { it.size }.thenByDescending { l -> l.sumOf { it.ms } })
            .map { l -> l.maxBy { it.at }.song }.filter(allowed).take(MOST)
        return if (songs.size < LEAST) null else Memory(months, from, to, songs)
    }
}
