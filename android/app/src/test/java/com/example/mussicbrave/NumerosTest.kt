package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** «Esta lista en números»: cuentas de escuchas, artistas y las que faltan por estrenar. */
class NumerosTest {
    private fun s(id: String, t: String, a: String) = Song(id, t, a, "")
    private val key: (Song) -> String = { it.artist.lowercase() + "|" + it.title.lowercase() }
    private val list = listOf(s("1", "Bohemian Rhapsody", "Queen"), s("2", "Don't Stop Me Now", "Queen Official"), s("3", "Creep", "Radiohead"), s("4", "Hello", "Adele"), s("4", "Hello", "Adele"))
    private fun play(song: Song, ms: Long = 180_000) = SongStory.Play(song, 1L, ms)

    @Test fun cuentas() {
        val d = ListNumbers.of(list, listOf(play(list[2]), play(list[2]), play(s("99", "Creep", "Radiohead")), play(list[0]), play(s("77", "Otra", "Otro"))), key)!!
        assertEquals("la repetida cuenta una vez", 4, d.songs); assertEquals("también la subida dos veces", 4, d.plays); assertEquals(12L, d.minutes)
        assertEquals("«Queen Official» es Queen", listOf("Queen" to 2, "Radiohead" to 1, "Adele" to 1), d.artists); assertEquals(3, d.allArtists)
        assertEquals(listOf("3" to 3, "1" to 1), d.top.map { it.first.id to it.second }); assertEquals(listOf("2", "4"), d.never.map { it.id })
    }

    @Test fun vacia() {
        assertNull(ListNumbers.of(emptyList(), listOf(play(list[0])), key))
        ListNumbers.of(list, emptyList(), key)!!.let { assertEquals(0, it.plays); assertEquals(4, it.never.size); assertEquals(0, it.top.size) }
    }
}
