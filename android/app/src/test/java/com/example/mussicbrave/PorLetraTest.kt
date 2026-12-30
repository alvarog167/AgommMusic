package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

/** Encontrar una canción por un trozo de su letra. */
class PorLetraTest {
    private val t = LyricFind.text(Lyrics(listOf(10_000L to "Sí, sabes que ya llevo un rato mirándote", 14_000L to "Tengo que bailar contigo hoy (DY)", 18_000L to "", 19_000L to "Vi que tu mirada ya estaba llamándome", 24_000L to "Don't stop").map { LyricLine(it.first, it.second) }, ""))

    @Test fun encuentra() {
        assertEquals(10_000L, LyricFind.at(t, "sabes que ya llevo")?.first); assertEquals("Vi que tu mirada ya estaba llamándome", LyricFind.at(t, "TU MIRADA ya")?.second)
        assertEquals("sin tildes y a medio escribir", 10_000L, LyricFind.at(t, "un rato mirand")?.first)
        assertEquals("de un verso al siguiente", 14_000L, LyricFind.at(t, "contigo hoy dy vi que")?.first); assertEquals(24_000L, LyricFind.at(t, "dont stop")?.first)
        for (q in listOf("abes que ya", "rato bailar", "otra cosa distinta")) assertNull(q, LyricFind.at(t, q))
    }

    @Test fun cuantoHaceFalta() {
        for (q in listOf("sabes", "yo no", "a b c", "  ", "despacito")) assertFalse(q, LyricFind.enough(q)); for (q in listOf("sabes que", "que ya llevo")) assertTrue(q, LyricFind.enough(q))
        val plain = LyricFind.text(Lyrics(emptyList(), "Primera línea\n\nSegunda línea aquí")); assertEquals(-1L to "Segunda línea aquí", LyricFind.at(plain, "segunda linea"))
        assertNull(LyricFind.at(LyricFind.text(Lyrics(emptyList(), "")), "nada de nada"))
    }
}
