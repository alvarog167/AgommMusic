package com.example.mussicbrave

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** «Tu semana»: lo que se cuenta en el aviso de los lunes. Con poca música no se dice nada. */
object WeekNews {
    /** Menos no es una semana de música. */
    private const val LEAST = 30
    private const val DAY = 24 * 3600_000L

    /** El lunes de la semana en la que se está. */
    private fun monday(now: Long, zone: ZoneId) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Qué semana toca contar ahora (el lunes en que acabó), o null: solo de lunes a miércoles y nunca de madrugada. */
    fun due(now: Long, last: String?, zone: ZoneId = ZoneId.systemDefault()): String? {
        val t: LocalDateTime = Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime()
        if (t.dayOfWeek > DayOfWeek.WEDNESDAY || t.hour !in 9..21) return null
        return monday(now, zone).toString().takeIf { it != last }
    }

    /** Desde cuándo hay que leer las escuchas para contarla: la semana que acaba y la de antes. */
    fun since(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long = monday(now, zone).minusWeeks(2).atStartOfDay(zone).toInstant().toEpochMilli()

    /** Título y texto; null si se ha escuchado muy poco. [key]: lo que hace iguales a dos versiones de una canción. */
    fun tell(plays: List<SongStory.Play>, now: Long, key: (Song) -> String, zone: ZoneId = ZoneId.systemDefault()): Pair<String, String>? {
        val end = monday(now, zone); fun ms(weeks: Long) = end.minusWeeks(weeks).atStartOfDay(zone).toInstant().toEpochMilli()
        val week = plays.filter { it.at in ms(1) until ms(0) }; val minutes = (week.sumOf { it.ms } / 60_000).toInt()
        if (minutes < LEAST) return null
        val before = (plays.filter { it.at in ms(2) until ms(1) }.sumOf { it.ms } / 60_000).toInt()
        val change = if (before < LEAST) 0 else ((minutes - before) * 100L / before).toInt()
        val artist = week.groupBy { primaryArtist(it.song.artist).trim() }.filterKeys { it.isNotEmpty() }.maxByOrNull { (_, l) -> l.sumOf { it.ms } }?.key
        val top = week.groupBy { key(it.song) }.values.maxWithOrNull(compareBy({ it.size }, { l -> l.sumOf { it.ms } }))?.takeIf { it.size > 1 }
        val days = week.map { (it.at - ms(1)) / DAY }.distinct().size
        val text = listOfNotNull(
            if (change >= 5) tr("Un {0} % más que la anterior.", change) else if (change <= -5) tr("Un {0} % menos que la anterior.", -change) else null,
            top?.let { tr("La que más, «{0}»: {1} veces.", it[0].song.title, it.size) },
            artist?.let { tr("Tu artista, {0}.", it) },
            if (days == 7) tr("Y ni un día sin música.") else null
        ).joinToString(" ")
        return tr("Tu semana: {0} minutos de música", "%,d".format(Lang.locale, minutes)) to text
    }
}
