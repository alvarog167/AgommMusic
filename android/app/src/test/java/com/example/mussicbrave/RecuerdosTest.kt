package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** «Hace un año»: de qué días sale, en qué orden y qué se dice hablando. */
class RecuerdosTest {
    private val zone = ZoneId.of("Europe/Madrid"); private val today = LocalDate.of(2026, 12, 30)
    private fun p(id: Int, d: LocalDate, by: Int = id) = SongStory.Play(Song("cancion%04d".format(id), "T$id", "A$by", ""), d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli() + id, 180_000)
    private fun of(l: List<SongStory.Play>, day: LocalDate = today, allowed: (Song) -> Boolean = { true }) = Memories.of(l, { it.title }, allowed, day, zone)
    private fun around(d: LocalDate, ids: IntRange) = ids.map { p(it, d.plusDays((it % 15 - 7).toLong())) }

    @Test fun haceUnAno() {
        val y = LocalDate.of(2025, 12, 30)
        val m = of(around(y, 1..10) + listOf(p(5, y), p(5, y), p(7, y)) + p(50, y.minusDays(8)) + p(51, y.plusDays(8)) + around(today.minusMonths(6), 60..80))!!
        assertEquals(12, m.months); assertEquals("Hace un año", m.title); assertEquals(10, m.songs.size); assertEquals(listOf("T5", "T7"), m.songs.take(2).map { it.title })
        assertEquals(LocalDate.of(2025, 12, 23), m.from); assertEquals(LocalDate.of(2026, 1, 6), m.to)
        assertTrue(m.songs.none { it.title in listOf("T50", "T51", "T60") })
        assertNull("con las que no interesan fuera, no llega", of(around(y, 1..10)) { it.title !in listOf("T1", "T2", "T3") })
    }

    @Test fun conMenosTiempo() {
        assertNull(of(emptyList())); assertNull("pocas", of(around(today.minusYears(1), 1..5)))
        assertEquals(6, of(around(today.minusMonths(6), 1..9) + around(today.minusMonths(3), 1..9))!!.months)
        assertEquals("Hace 3 meses", of(around(today.minusMonths(3), 1..9))!!.title)
        assertNull("lo de este mes no es un recuerdo", of(around(today.minusDays(9), 1..30)))
    }

    @Test fun variosAnosSeTurnan() {
        val l = (1..3).flatMap { around(today.minusYears(it.toLong()), 1..9) } + (1..3).flatMap { around(today.plusDays(2).minusYears(it.toLong()), 1..9) }
        assertEquals(setOf(12, 24, 36), (0L..2L).map { of(l, today.plusDays(it))!!.months }.toSet())
        assertEquals("29 de febrero", 12, of(around(LocalDate.of(2027, 2, 28), 1..9), LocalDate.of(2028, 2, 29))!!.months)
    }

    @Test fun hablando() {
        for (x in listOf("pon lo que escuchaba hace un año", "pon la música que escuchaba hace seis meses", "pon lo que más sonaba por estas fechas", "ponme lo que oía por estas fechas hace un año", "play what i was listening to a year ago", "pon música de hace un año", "play what i listened to last year"))
            assertEquals(x, Ask(Ask.Kind.REWIND, "memory"), Voice.parse(x, false, true))
        for (x in listOf("pon hace un año de amaral", "pon last christmas", "pon música", "pon lo que estaba escuchando", "pon canciones de los ochenta")) assertNotEquals(x, "memory", Voice.parse(x, false, true)?.what)
    }
}
