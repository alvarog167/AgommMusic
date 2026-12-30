package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** Las letras que llegan partidas por las tildes. */
class TildesTest {
    private fun line(vararg t: String) = LyricLine(0, t.joinToString("").trim(), t.mapIndexed { i, s -> LyricWord(i * 100L, i * 100L + 90, s) })
    private fun fix(vararg t: String, known: String = "") = LyricsMend.mend(line(*t), LyricsMend.words(known)).text

    @Test fun junta() {
        assertEquals("Muéstrame el camino", fix("Mu", "é ", "strame ", "el ", "camino"))
        assertEquals("Oh tú eres el i'mán y yo", fix("Oh ", "t", "ú ", "eres ", "el ", "i'm", "á ", "n ", "y ", "yo"))
        assertEquals("Ya me estás gustando más de", fix("Ya ", "me ", "est", "á ", "s ", "gustando ", "m", "á ", "s ", "de"))
        assertEquals("Sí sabes que ya llevo un rato mirándote", fix("S", "í ", "sabes ", "que ", "ya ", "llevo ", "un ", "rato ", "mir", "á ", "ndote"))
        assertEquals("Sólo con música", fix("S", "ó ", "lo ", "con ", "m", "ú ", "sica")); assertEquals("mañana", fix("ma", "ñ ", "ana")); assertEquals("corazón roto", fix("coraz", "ó ", "n ", "roto"))
        assertEquals("difícil", fix("dif", "í ", "cil", known = "Es muy difícil")); assertEquals("você não", fix("voc", "ê ", "n", "ã ", "o", known = "você não me"))
    }

    @Test fun silabasSueltas() {
        assertEquals("Que le enseñes a mi boca", fix("Que ", "le ", "enseñ ", "es ", "a ", "mi ", "boca"))
        assertEquals("Despacito", fix("Des ", "pa ", "cito", known = "Despacito, quiero respirar tu cuello despacito"))
        // Escrita así a propósito en las dos, o sin otra con la que comparar: se queda
        assertEquals("Des pa cito", fix("Des ", "pa ", "cito", known = "Des-pa-cito. Despacito")); assertEquals("Des pa cito", fix("Des ", "pa ", "cito"))
        assertEquals("con migo no", fix("con ", "migo ", "no", known = "con amor conmigo")); assertEquals("Yo sin ti", fix("Yo ", "sin ", "ti", known = "Yo sin ti"))
        assertEquals("a  b", fix("a ", " ", "b", known = "ab"))
    }

    @Test fun loDemasIgual() {
        assertEquals("Assim você me mata", fix("Assim ", "voc", "ê ", "me ", "mata")); assertEquals("Assim você me mata", fix("Assim ", "voc", "ê ", "me ", "mata", known = "Assim você me mata"))
        assertEquals("bébés à faire", fix("bébés ", "à ", "faire")); assertEquals("está aquí", fix("est", "á ", "aqu", "í")); assertEquals("tú me gustas", fix("t", "ú ", "me ", "gustas")); assertEquals("pasó la noche", fix("pas", "ó ", "la ", "noche"))
        val good = line("Yo ", "sí ", "te ", "quiero ", "más"); assertSame(good, LyricsMend.mend(good)); assertEquals(line("mir", "á ", "ndote").words.map { it.timeMs }, LyricsMend.mend(line("mir", "á ", "ndote")).words.map { it.timeMs })
    }
}
