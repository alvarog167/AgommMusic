package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

class CreditosTest {
    private fun says(x: String) = Voice.parse(x, false, true)

    @Test fun preguntas() {
        for (x in listOf("quién ha escrito esta canción", "quién la escribió", "quién compuso esto", "quién es el compositor de esta canción", "who wrote this song", "who wrote it")) assertEquals(x, Ask(Ask.Kind.WHAT, "writer"), says(x))
        for (x in listOf("quién la ha producido", "quién produjo esta canción", "quién es el productor", "who produced this")) assertEquals(x, Ask(Ask.Kind.WHAT, "producer"), says(x))
        assertEquals(Ask(Ask.Kind.WHAT, "who"), says("quién canta esto")); assertEquals(Ask(Ask.Kind.WHAT, "who"), says("who sings this"))
    }

    @Test fun creditos() {
        val s = Credits.of(listOf("Interpretada por" to "Queen", "Escrita por" to "Freddie Mercury", "Producida por" to "Queen\nRoy Thomas Baker\n", "Metadatos de música proporcionados por" to "Columbia"))
        assertEquals("Columbia", s.source); assertEquals(3, s.rows.size)
        val back = Credits.read(Credits.text(s))!!
        assertEquals(listOf("Freddie Mercury"), Credits.writers(back)); assertEquals(listOf("Queen", "Roy Thomas Baker"), Credits.producers(back))
        assertEquals(listOf("A"), Credits.writers(Credits.of(listOf("Written by" to "A")))); assertTrue(Credits.writers(null).isEmpty())
    }

    @Test fun biografia() {
        val b = Bio.of("Queen es una banda.\nOtra línea.\n\nFuente: Wikipedia (https://es.wikipedia.org/wiki/Queen), bajo la licencia CC", "https://es.wikipedia.org/wiki/Queen)")
        assertEquals("Queen es una banda.\nOtra línea.", b.text); assertEquals("https://es.wikipedia.org/wiki/Queen", b.url)
        assertEquals("https://en.wikipedia.org/wiki/Queen_(band)", Bio.of("x", "https://en.wikipedia.org/wiki/Queen_(band)").url)
        assertEquals("", Bio.of("", "").text); assertEquals("Soy de Vigo", Bio.read(Bio.text(Bio.of("Soy de Vigo", "")))!!.text)
    }
}
