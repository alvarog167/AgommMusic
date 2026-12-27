package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LibraryCleanerTest {
    private fun s(id: String, t: String, a: String) = Song(id, t, a, "")

    @Test
    fun mismaCancion() {
        val k = { t: String, a: String -> LibraryCleaner.key(s("x", t, a)) }
        assertEquals(k("Tarot", "Bad Bunny, Jhay Cortez"), k("Bad Bunny - Tarot (Official Video)", "Bad Bunny"))
        assertEquals(k("Despechá", "ROSALÍA"), k("DESPECHA [Letra]", "Rosalía - Topic"))
        assertNotEquals(k("Tarot", "Bad Bunny"), k("Tarot (Live)", "Bad Bunny"))
        assertNotEquals(k("Tarot", "Bad Bunny"), k("Tarot (Remix)", "Bad Bunny"))
        assertNotEquals(k("Intro", "Quevedo"), k("Intro", "Saiko"))
        assertNotEquals(k("Verano - Remix", "Saiko"), k("Verano", "Saiko"))
    }

    @Test
    fun repetidasDentroDeCadaLista() {
        val a = s("1", "Tarot", "Bad Bunny"); val b = s("2", "Tarot (Official Audio)", "Bad Bunny"); val c = s("3", "Otra", "Bad Bunny")
        val dos = LibraryCleaner.Shelf(1, "Dos", listOf(a, c, b)); val una = LibraryCleaner.Shelf(2, "Una", listOf(b, c))
        assertEquals(listOf("2"), LibraryCleaner.repeated(listOf(dos, una), { false }, { false }).map { it.extra.id })
        assertEquals(listOf("1"), LibraryCleaner.repeated(listOf(dos, una), { it == "2" }, { false }).map { it.extra.id })
        assertEquals("sin título no se comparan", 0, LibraryCleaner.repeated(listOf(LibraryCleaner.Shelf(1, "", listOf(s("1", "", ""), s("2", "", "")))), { false }, { false }).size)
    }

    @Test
    fun seCambiaEnSuSitio() {
        val l = listOf(s("1", "A", ""), s("2", "B", ""), s("3", "C", ""))
        assertEquals(listOf("1", "9", "3"), LibraryCleaner.swapped(l, "2", s("9", "B", "")).map { it.id })
        assertEquals(listOf("1", "3"), LibraryCleaner.swapped(l, "2", l[2]).map { it.id })
        assertEquals(listOf("1", "3"), LibraryCleaner.swapped(l, "2", null).map { it.id })
    }
}
