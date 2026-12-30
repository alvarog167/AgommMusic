package com.example.mussicbrave

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** «Solo los estribillos»: qué trozo suena. */
class EstribillosTest {
    private val verse = (0 until 8).map { 12_000L + it * 5_000 to "Una frase distinta número $it" }
    private val chorus = listOf("Este es el estribillo", "Que se repite siempre", "Y todos lo cantan", "Otra vez desde el principio", "Hasta que se acaba", "Y vuelta a empezar aquí", "La la la la la la la")
    private fun sung(at: Long) = chorus.mapIndexed { i, t -> at + i * 5_000 to t }
    private val lines = verse + sung(60_000) + listOf(100_000L to "Un puente que solo sale una vez") + sung(130_000)

    @Test fun elTrozo() {
        val c = Best.spot(lines)
        assertEquals(59_300, c.from); assertTrue("$c", c.to in c.from + 24_000..c.from + 38_000); assertTrue("acaba donde acaba una frase", lines.any { it.first == c.to + 150 })
        assertEquals(Cuts.Cut(45_000, 75_000), Best.spot(emptyList()))
    }

    @Test fun queQuepa() {
        val c = Cuts.Cut(45_000, 75_000)
        assertEquals(c, Best.fit(c, 0)); assertEquals(c, Best.fit(c, 200_000)); assertEquals("hasta el final", 0, Best.fit(c, 75_300).to)
        Best.fit(c, 60_000).let { assertEquals(30_000, it.from); assertEquals(0, it.to) }; assertEquals("tan corta que va entera", Cuts.Cut(0, 0), Best.fit(c, 33_000))
        for (t in 36_000L..400_000L step 7_000) Best.fit(Cuts.Cut(150_000, 180_000), t).let { assertTrue("$t $it", it.from in 0 until t && (it.to == 0L || it.to in it.from + 1..t)) }
    }

    @Test fun soloEsaCola() = runBlocking {
        val s = Song("id000000001", "Una", "Uno", ""); assertNull(Best.cut(s.id, 0))
        Best.start(listOf(s)); assertTrue(Best.has(s.id)); assertFalse(Best.has("id000000002")); assertNull("aún no se sabe", Best.cut(s.id, 0))
        Best.stop(); assertFalse(Best.on); assertNull(Best.cut(s.id, 0))
    }
}

/** Cómo se piden hablando. */
class EstribillosVozTest {
    private fun ask(t: String) = Voice.parse(t, false, true)
    @Test fun lista() {
        for ((t, by) in listOf("pon solo los estribillos" to "", "solo los estribillos" to "", "pon los estribillos de verano" to "verano", "pon solo los estribillos de la playlist verano" to "verano", "quiero oír los estribillos de mis me gusta" to "@likes", "los estribillos de la cola" to "", "play only the choruses" to "", "play just the choruses of summer hits" to "summer hits"))
            assertEquals(t, Ask(Ask.Kind.LOOP, "chorus", by = by), ask(t))
    }
    @Test fun una() {
        for (t in listOf("ve al estribillo", "salta al estribillo", "pon el estribillo", "vuelve al estribillo", "llévame al estribillo", "ve directo al estribillo", "go to the chorus", "skip to the chorus", "play the chorus")) assertEquals(t, Ask(Ask.Kind.LOOP, "hook"), ask(t))
        for (t in listOf("que suenen enteras", "ponlas enteras", "quita los estribillos", "play them in full")) assertEquals(t, Ask(Ask.Kind.LOOP, "whole"), ask(t))
        for (t in listOf("pon Despacito", "pon la canción Chorus", "repite este trozo", "quita el aleatorio")) assertFalse(t, ask(t)?.let { it.kind == Ask.Kind.LOOP && it.what in setOf("chorus", "hook", "whole") } == true)
    }
}
