package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CapitulosTest {
    private val hour = 3_600_000L
    private fun titles(text: String, length: Long = 2 * hour) = Chapters.parse(text, length).map { it.title }

    @Test fun seLeenDeLaDescripcion() {
        val all = Chapters.parse("Escríbenos a las 12:30.\n00:00 Introducción\n02:15 - La infancia\n(15:40) El disco\n1:02:03 | Preguntas\nHasta el jueves a las 20:00", 2 * hour)
        assertEquals(listOf("Introducción", "La infancia", "El disco", "Preguntas"), all.map { it.title })
        assertEquals(3_723_000L, all[3].at)
        assertEquals(listOf("Uno", "Dos", "Tres"), titles("Uno 0:00\nDos (3:20)\nTres - 7:45"))
        assertEquals(listOf("Uno", "Dos", "Tres"), titles("00:00 - 03:10 Uno\n03:10 – 06:00 Dos\n06:00 - 09:00 Tres"))
    }

    @Test fun loQueNoLoEsSeDeja() {
        assertTrue(titles("0:00 Uno\n5:00 Dos").isEmpty())
        assertTrue(titles("Sin horas").isEmpty())
        assertEquals(3, titles("0:00 Uno\n5:00 Dos\n9:00 Tres\n59:00 Fuera", hour / 2).size)
    }

    @Test fun pararAlAcabarElCapitulo() {
        fun ask(t: String, en: Boolean = false) = Voice.orders(t, en)[0].ask.let { it.kind to it.what }
        listOf("para al acabar el capítulo", "para cuando termine este capítulo", "pon el temporizador al acabar el capítulo", "cuando acabe este capítulo para la música").forEach { assertEquals(it, Ask.Kind.TIMER to "chapter", ask(it)) }
        listOf("stop at the end of the chapter", "stop after this chapter").forEach { assertEquals(it, Ask.Kind.TIMER to "chapter", ask(it, true)) }
        assertEquals(Ask.Kind.TIMER to "end", ask("para al acabar la canción")); assertEquals(Ask.Kind.TIMER to "end", ask("para al acabar el episodio"))
    }

    @Test fun saltarDeUnoAOtro() {
        val all = listOf(Chapter(0, "a"), Chapter(60_000, "b"), Chapter(120_000, "c"))
        assertEquals(60_000L, Chapters.jump(all, 5_000, 1)); assertNull(Chapters.jump(all, 130_000, 1))
        assertEquals(60_000L, Chapters.jump(all, 90_000, -1)); assertEquals(0L, Chapters.jump(all, 61_000, -1))
        assertNull(Chapters.jump(emptyList(), 0, 1))
    }

    @Test fun porVoz() {
        fun ask(t: String) = Voice.orders(t, false)[0].ask
        for (t in listOf("siguiente capítulo", "pasa al siguiente capítulo", "salta este capítulo", "siguiente parte")) assertEquals(t, Ask(Ask.Kind.SEEK, "chapter", n = 1), ask(t))
        for (t in listOf("capítulo anterior", "vuelve al capítulo anterior")) assertEquals(t, Ask(Ask.Kind.SEEK, "chapter", n = -1), ask(t))
        assertEquals(Ask.Kind.NEXT, ask("siguiente episodio").kind); assertEquals(Ask.Kind.NEXT, ask("siguiente canción").kind)
        assertEquals(Ask(Ask.Kind.SEEK, "chapter", n = 1), Voice.orders("next chapter", true)[0].ask)
    }
}
