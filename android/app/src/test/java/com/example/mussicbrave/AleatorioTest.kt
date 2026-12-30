package com.example.mussicbrave

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** El aleatorio: están todas, no se juntan artistas, y lo recién oído sale más tarde sin dejar de ser al azar. */
class AleatorioTest {
    private val hour = 3_600_000L; private val now = 1_000_000 * hour
    private fun song(i: Int, artist: String) = Song("s$i", "t$i", artist, "")
    private fun mix(l: List<Song>, seed: Int, before: Song? = null) = Shuffle.mix(l, { it.id }, { it.artist }, before, now, Random(seed))
    @After fun end() = Shuffle.forget()

    @Test fun estanTodas() {
        val l = List(200) { song(it, "a${it % 7}") }
        for (s in 0..20) assertEquals(l.toSet(), mix(l, s).also { assertEquals(200, it.size) }.toSet())
        assertEquals(emptyList<Song>(), mix(emptyList(), 1)); assertEquals(l.take(1), mix(l.take(1), 1))
        assertTrue("cada vez distinto", (0..5).map { mix(l, it) }.distinct().size == 6)
    }

    @Test fun artistas() {
        val l = List(60) { song(it, listOf("Queen", "Queen & David Bowie", "Nirvana", "a-ha", "Europe")[it % 5]) }
        // En la última docena puede no quedar otra
        for (s in 0..50) mix(l, s, song(99, "Queen")).also { assertTrue(it[0].artist != "Queen") }.dropLast(14).zipWithNext { a, b -> assertTrue("$s: ${a.artist} y ${b.artist}", a.artist != b.artist) }
        val one = List(9) { song(it, "Queen") }; assertEquals("si solo hay uno, todas", 9, mix(one, 3).size)
    }

    @Test fun loRecienOido() {
        val l = List(100) { song(it, "a$it") }
        Shuffle.learn((0 until 30).associate { "s$it" to now - 2 * hour }); Shuffle.learn((30 until 50).associate { "s$it" to now - 48 * hour }); Shuffle.learn((50 until 60).associate { "s$it" to now - 24 * 30 * hour })
        val at = HashMap<Int, Double>(); repeat(200) { s -> mix(l, s).forEachIndexed { i, x -> at.merge(x.id.drop(1).toInt(), i / 200.0, Double::plus) } }
        fun mean(r: IntRange) = r.map { at.getValue(it) }.average()
        val today = mean(0..29); val days = mean(30..49); val old = mean(50..59); val never = mean(60..99)
        assertTrue("$never < $days < $today", never + 8 < days && days + 8 < today); assertEquals("hace un mes, como si nada", never, old, 4.0)
        assertTrue("pero no todas al final", (0..50).any { s -> mix(l, s).take(70).any { it.id.drop(1).toInt() < 30 } })
        Shuffle.forget(); Shuffle.learn(l.associate { it.id to now - hour }); assertEquals(100, mix(l, 1).toSet().size)
    }

    @Test fun dondeEmpieza() {
        val l = List(40) { song(it, "a$it") }; val t = System.currentTimeMillis()
        Shuffle.learn((0 until 20).associate { "s$it" to t - hour }); assertTrue((0..100).count { Shuffle.start(l) < 20 } == 0); assertEquals(0, Shuffle.start(l.take(1)))
    }
}
