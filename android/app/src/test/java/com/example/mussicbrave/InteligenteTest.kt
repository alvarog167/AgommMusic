package com.example.mussicbrave

import com.example.mussicbrave.Smart.By
import com.example.mussicbrave.Smart.Time
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Las playlists que se llenan solas: qué entra con cada regla y en qué orden. */
class InteligenteTest {
    private val day = 86_400_000L
    private val now = 20_000 * day + 3_600_000
    private fun s(id: String, artist: String = "Alguien") = Song(id, "Canción $id", artist, "")
    private val a = s("a", "Quevedo"); private val b = s("b", "Rosalía"); private val c = s("c", "Bizarrap, Quevedo"); private val d = s("d", "Beyoncé"); private val e = s("e", "Nadie")
    private fun heard(vararg all: Triple<Song, Int, Int>) = all.flatMap { (s, days, times) -> List(times) { SongStory.Play(s, now - days * day - it * 1000L, 180_000) } }
    private val stock = Smart.Stock(listOf(a, b, d), mapOf("x" to listOf(c, a), "y" to listOf(e)), heard(Triple(a, 2, 3), Triple(b, 40, 9), Triple(c, 5, 5), Triple(d, 300, 1)))
    private fun of(r: Smart.Rule, at: Long = now) = Smart.songs(r, stock, { it.id }, at).joinToString("") { it.id }
    private val r = Smart.Rule("r", "Prueba")

    @Test fun deDondeSalen() {
        assertEquals("bcade", of(r)); assertEquals("bad", of(r.copy(from = Smart.LIKED))); assertEquals("cae", of(r.copy(from = Smart.LISTS)))
        assertEquals("bcad", of(r.copy(from = Smart.HEARD))); assertEquals("e", of(r.copy(from = "y"))); assertEquals("", of(r.copy(from = "ya no está")))
    }

    @Test fun quienCanta() {
        assertEquals("ca", of(r.copy(artist = "quevedo"))); assertEquals("bcad", of(r.copy(artist = "Quevedo, beyonce ; rosalia"))); assertEquals("", of(r.copy(artist = "Otro")))
    }

    @Test fun cuandoSonaron() {
        assertEquals("ca", of(r.copy(time = Time.WEEK))); assertEquals("ca", of(r.copy(time = Time.MONTH))); assertEquals("bcad", of(r.copy(time = Time.YEAR)))
        assertEquals("e", of(r.copy(time = Time.NEVER))); assertEquals("bde", of(r.copy(time = Time.NOT_MONTH))); assertEquals("de", of(r.copy(time = Time.NOT_HALF)))
    }

    @Test fun enQueOrdenYCuantas() {
        assertEquals("acbd", of(r.copy(by = By.LAST, from = Smart.HEARD))); assertEquals("edbca", of(r.copy(by = By.RUSTY))); assertEquals("edacb", of(r.copy(by = By.LEAST)))
        assertEquals("abcde", of(r.copy(by = By.TITLE))); assertEquals("bc", of(r.copy(most = 2)))
        // El tope se aplica después de ordenar: las más puestas del mes, no las de siempre
        assertEquals("c", of(r.copy(time = Time.MONTH, most = 1)))
    }

    @Test fun alAzarPeroIgualTodoElDia() {
        val many = Smart.Stock((1..40).map { s("m$it") }, emptyMap(), emptyList()); val x = r.copy(by = By.RANDOM, most = 25)
        fun at(ms: Long) = Smart.songs(x, many, { it.id }, ms).map { it.id }
        assertEquals(25, at(now).size); assertEquals(at(now), at(now + 3 * 3_600_000)); assertNotEquals(at(now), at(now + day))
        assertTrue(Smart.songs(r, Smart.Stock(emptyList(), emptyMap(), emptyList()), { it.id }).isEmpty())
    }

    @Test fun loQueDura() {
        val many = Smart.Stock((1..200).map { s("x$it") }, emptyMap(), emptyList()); val r = Smart.new("a").copy(from = Smart.LIKED, minutes = 60)
        fun all(long: (String) -> Int?) = Smart.songs(r, many, { it.id }, now, long)
        assertEquals(17, all { null }.size) // sin saberlo, tres minutos y medio cada una
        val some = { id: String -> 120 + id.drop(1).toInt() * 37 % 240 }; val got = all(some)
        assertTrue("${got.sumOf { some(it.id) }}", got.sumOf { some(it.id) } in 3540..3630)
        assertEquals("una larga no la llena sola", listOf("x2"), Smart.songs(r.copy(minutes = 30), many, { it.id }, now) { if (it == "x2") 1800 else 7200 }.map { it.id })
        assertEquals(60, Smart.new("b").copy(minutes = 60).minutes)
    }

    @Test fun laMismaSubidaDosVeces() {
        val twice = Smart.Stock(listOf(a, s("a2", "Quevedo")), emptyMap(), heard(Triple(s("a2", "Quevedo"), 1, 2)))
        assertEquals(1, Smart.songs(r, twice, { it.artist }).size)
    }
}
