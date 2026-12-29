package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Buscar, ordenar y elegir varias en una lista. */
class ListasTest {
    private fun s(id: String, title: String, artist: String) = Song(id, title, artist, "")
    private val list = listOf(s("1", "Zapatillas", "El Canto del Loco"), s("2", "Tití Me Preguntó", "Bad Bunny"), s("3", "¿Quién Eres?", "Ángela Torres"), s("4", "Águila", "Zoé"), s("5", "Beso", "ROSALÍA"))
    private fun ids(l: List<Song>) = l.joinToString("") { it.id }

    @Test fun buscaSinTildes() {
        assertEquals("2", ids(SongList.search(list, "titi")))
        assertEquals("2", ids(SongList.search(list, " bunny  TITÍ ")))
        assertEquals("5", ids(SongList.search(list, "rosalia")))
        assertEquals("", ids(SongList.search(list, "bunny beso")))
        assertEquals(list, SongList.search(list, "  "))
        assertTrue(SongList.matches("espana", "Viva España"))
    }

    @Test fun reconoceLaMismaLista() {
        assertTrue(SongList.sameList(listOf("a", "b", "c"), listOf("b", "c", "d", "e")))
        assertTrue(!SongList.sameList(listOf("a", "b", "c"), listOf("c", "d", "e")))
        assertTrue(!SongList.sameList(emptyList(), listOf("c")))
    }

    @Test fun ordenaSinTildes() {
        assertEquals("45321", ids(SongList.sort(list, SongList.TITLE)))
        assertEquals("32154", ids(SongList.sort(list, SongList.ARTIST)))
        assertEquals("54321", ids(SongList.sort(list, SongList.REVERSED)))
        assertEquals(list, SongList.sort(list, SongList.OWN))
    }

    @Test fun eligeVarias() {
        val shown = list.map { it.id }
        val p = SongPick()
        p.toggle("a", "2"); p.reach("a", "4", shown)
        assertEquals(setOf("2", "3", "4"), p.ids)
        p.reach("a", "1", shown) // hacia atrás, desde la última que se tocó
        assertEquals(setOf("1", "2", "3", "4"), p.ids)
        p.toggle("b", "5") // otra lista empieza de cero
        assertEquals(setOf("5"), p.ids)
        p.toggle("b", "5")
        assertNull(p.list)
        p.reach("b", "3", shown)
        assertEquals(setOf("3"), p.ids)
        p.all("b", shown); assertEquals(5, p.ids.size)
        p.clear(); assertFalse(p.list == "b"); assertTrue(p.ids.isEmpty())
    }
}
