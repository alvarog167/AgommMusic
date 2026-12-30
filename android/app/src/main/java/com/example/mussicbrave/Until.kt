package com.example.mussicbrave

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** «Hasta las doce y media»: el temporizador por la hora, en vez de por los minutos. El mismo archivo en el PC y en el móvil. */
object Until {
    /** Las próximas medias horas, sin la que está al caer. */
    fun choices(count: Int = 3, now: ZonedDateTime = ZonedDateTime.now()): List<Long> {
        var t = now.truncatedTo(ChronoUnit.HOURS)
        while (t.isBefore(now.plusMinutes(10))) t = t.plusMinutes(30)
        return List(count) { t.plusMinutes(30L * it).toInstant().toEpochMilli() }
    }

    /** La próxima vez que sean esas horas ([minute], desde medianoche). Si no se sabe si es de la mañana o de la tarde ([sure]), la que llegue antes. */
    fun next(minute: Int, sure: Boolean, now: ZonedDateTime = ZonedDateTime.now()): Long =
        (if (sure || minute >= 13 * 60) listOf(minute) else listOf(minute, (minute + 12 * 60) % (24 * 60))).minOf { m ->
            fun on(days: Long) = now.toLocalDate().plusDays(days).atTime(m / 60, m % 60).atZone(now.zone)
            (on(0).takeIf { it.isAfter(now) } ?: on(1)).toInstant().toEpochMilli()
        }

    fun label(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String = Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("H:mm"))

    fun told(ms: Long): String = label(ms).let { if (it.startsWith("1:")) tr("La música se para a la {0}", it) else tr("La música se para a las {0}", it) }
}
