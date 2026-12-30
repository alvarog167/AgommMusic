package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** «Tus logros»: qué se cuenta y qué día cae cada nivel. */
class LogrosTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 3, d, h, m).atZone(zone).toInstant().toEpochMilli()
    private fun p(id: Int, at: Long, min: Int = 3, by: String = "A$id") = SongStory.Play(Song("s$id", "T$id", by, ""), at, min * 60_000L)
    private fun of(l: List<SongStory.Play>, now: Long = at(31, 12)) = Feats.of(l, { it.id }, { it.artist }, zone, now).associateBy { it.kind }
    private fun day(d: Int) = LocalDate.of(2026, 3, d)

    @Test fun rachas() {
        // 1, 2, 3 seguidos; se rompe; 10 y 11
        val f = of(listOf(1, 2, 2, 3, 10, 11).mapIndexed { i, d -> p(i, at(d, 12, i)) }.shuffled()).getValue(Feats.Kind.STREAK)
        assertEquals(3, f.value); assertEquals(listOf(day(3)), f.reached); assertEquals(7, f.next)
        assertTrue(f.isNew(day(9))); assertFalse(f.isNew(day(10)))
    }

    @Test fun bucleYFan() {
        val f = of((1..6).map { p(1, at(4, 10, it), by = "Queen") } + (1..5).map { p(1, at(5, 10, it), by = "Queen") } + (1..20).map { p(100 + it, at(6, 11, it), by = "Queen") })
        f.getValue(Feats.Kind.LOOP).let { assertEquals(6, it.value); assertEquals("T1", it.who); assertEquals(listOf(day(4)), it.reached) }
        f.getValue(Feats.Kind.FAN).let { assertEquals(31, it.value); assertEquals("Queen", it.who); assertEquals(listOf(day(6)), it.reached) }
        assertEquals(1, f.getValue(Feats.Kind.ARTISTS).value); assertEquals(21, f.getValue(Feats.Kind.SONGS).value); assertEquals(20, f.getValue(Feats.Kind.FRESH).value)
        assertEquals("dos niveles el mismo día", listOf(day(6), day(6)), f.getValue(Feats.Kind.FRESH).reached)
    }

    @Test fun horas() {
        val f = of(listOf(p(1, at(1, 0), 60), p(2, at(1, 4, 59), 60), p(3, at(1, 5), 60), p(4, at(1, 7, 59), 60), p(5, at(1, 8), 60), p(6, at(2, 23), 60)))
        assertEquals(2, f.getValue(Feats.Kind.NIGHT).value); assertEquals(2, f.getValue(Feats.Kind.EARLY).value)
        assertEquals(5, f.getValue(Feats.Kind.MARATHON).value); assertEquals(listOf(day(1), day(1)), f.getValue(Feats.Kind.MARATHON).reached); assertEquals(6, f.getValue(Feats.Kind.HOURS).value)
    }

    @Test fun hablando() { for (x in listOf("enséñame mis logros", "abre los logros", "show my achievements", "abre mi resumen")) assertEquals(x, Ask(Ask.Kind.OPEN, "stats"), Voice.parse(x, false, true)) }

    @Test fun vacioRaroYDelFuturo() {
        assertTrue(of(emptyList()).values.all { it.level == 0 && it.progress == 0f })
        assertTrue(of(listOf(p(1, 0), p(2, at(31, 13)), p(3, -5))).values.all { it.value == 0 })
        val many = of((1..6000).map { p(it, at(1, 9) + it * 60_000L, 1) }, at(31, 12)).getValue(Feats.Kind.SONGS)
        assertNull(many.next); assertEquals(1f, many.progress); assertEquals(many.levels, many.level); assertEquals(6000, many.value)
        assertTrue("los conseguidos, delante", Feats.of((1..30).map { p(it, at(1, 12, it)) }, { it.id }, { it.artist }, zone, at(31, 12)).map { it.level > 0 }.let { l -> l == l.sortedDescending() })
    }

    @Test fun rapido() {
        val l = (1..100_000).map { p(it % 9000, 1_700_000_000_000L + it * 200_000L) }; val t = System.nanoTime(); of(l, 1_800_000_000_000L)
        val ms = (System.nanoTime() - t) / 1_000_000; assertTrue("$ms ms", ms < 2500)
    }
}
