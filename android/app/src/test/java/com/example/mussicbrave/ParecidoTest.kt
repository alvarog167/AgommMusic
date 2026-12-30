package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Test

/** «Algo parecido a estas»: las elegidas, repartidas entre las nuevas, sin perder ni repetir ninguna. */
class ParecidoTest {
    private fun l(p: String, n: Int) = List(n) { Song("$p$it", "$p$it", "", "") }
    @Test fun reparte() {
        assertEquals("a0 b0 b1 a1 b2 b3 a2 b4", SongList.weave(l("a", 3), l("b", 5)).joinToString(" ") { it.id })
        assertEquals("a0 b0 a1 a2", SongList.weave(l("a", 3), l("b", 1)).joinToString(" ") { it.id })
        assertEquals(l("b", 4), SongList.weave(emptyList(), l("b", 4))); assertEquals(l("a", 2), SongList.weave(l("a", 2), emptyList()))
        for (n in 1..20) for (m in listOf(0, 7, 40)) assertEquals(n + m, SongList.weave(l("a", n), l("b", m)).distinct().size)
    }
    @Test fun nombre() { Lang.choose("es"); assertEquals("Parecido a a0", SongList.like(l("a", 1))); assertEquals("Parecido a a0 y 3 más", SongList.like(l("a", 4))) }
}
