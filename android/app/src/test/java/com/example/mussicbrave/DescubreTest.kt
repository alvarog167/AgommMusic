package com.example.mussicbrave

import com.example.mussicbrave.recommend.Taste
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** «Descubre deslizando»: qué canciones salen. */
class DescubreTest {
    @get:Rule val dir = TemporaryFolder()
    private fun s(i: Int) = Song("id$i", "Canción $i", "Artista $i", "")

    @Test fun sinRepetirNiLasQueYaTienes() = runBlocking {
        val file = dir.root.resolve("tasted.txt"); val asked = ArrayList<List<Song>>(); var n = 100
        val t = Tasting(Tasted(file), { it.id == "id3" }, Taste::trackKey) { liked, _ -> asked += liked; List(6) { s(n++) } + s(1) }
        t.add(listOf(s(1), s(2), s(3), s(2).copy(id = "otra")))
        assertEquals(listOf("id1", "id2"), t.songs.map { it.id })
        t.fill(0); assertTrue(t.songs.size > Tasting.AHEAD); assertEquals(t.songs.size, t.songs.distinctBy { it.id }.size); assertFalse(t.loading)
        val had = asked.size; t.fill(0); assertEquals("quedan de sobra: no se pide más", had, asked.size)
        t.like(s(2), true); t.like(s(1), true); t.like(s(1), false); t.fill(t.songs.lastIndex)
        assertEquals("manda lo que acaba de gustar", listOf("id2"), asked.last().map { it.id })
        t.seen(s(100)); val other = Tasting(Tasted(file), { false }, Taste::trackKey) { _, _ -> emptyList() }
        other.add(listOf(s(100), s(101))); assertEquals("otro día no vuelve a salir", listOf("id101"), other.songs.map { it.id })
    }

    @Test fun sinInternet() = runBlocking {
        var n = 0; val t = Tasting(Tasted(null), { false }, Taste::trackKey) { _, _ -> n++; emptyList() }
        t.fill(0); assertFalse(t.loading); assertTrue(t.songs.isEmpty()); assertTrue(n in 1..3)
    }

    @Test fun soloLasUltimas() {
        val file = dir.root.resolve("t2.txt"); file.writeText((0 until Tasted.MOST).joinToString("\n") { "a$it" })
        val t = Tasted(file); t.note("nueva"); assertFalse(t.has("a0")); assertTrue(t.has("a1") && Tasted(file).has("nueva"))
    }

    @Test fun hablando() {
        for (x in listOf("descubre deslizando", "quiero descubrir música nueva", "quiero descubrir música", "let's discover new music", "abre descubrir música deslizando")) assertEquals(x, Ask(Ask.Kind.OPEN, "tasting"), Voice.parse(x, false, true))
        assertNotEquals(Ask(Ask.Kind.OPEN, "tasting"), Voice.parse("pon música nueva", false, true))
    }
}
