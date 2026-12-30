package com.example.mussicbrave

import com.example.mussicbrave.Ask.Kind.*
import com.example.mussicbrave.recommend.Taste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Practicar una canción, y lo que se dice para eso, para los momentos guardados y para tu historia con ella. */
class MomentosTest {
    private fun all(want: Ask, vararg said: String) = said.forEach { assertEquals(it, want, Voice.parse(it, false, true)) }

    @Test fun momentos() {
        all(Ask(MOMENT, "save"), "guarda este momento", "guárdame este momento", "marca este segundo", "guarda el momento", "apunta por dónde va", "save this moment", "bookmark this spot")
        all(Ask(MOMENT, "play"), "pon el último momento", "pon mi momento guardado", "play my last moment", "vuelve al último momento".replace("al", "a el"))
        all(Ask(MOMENT, "play", "columbia"), "pon mi momento de Columbia", "pon el momento de la canción Columbia")
        all(Ask(OPEN, "moments"), "enséñame mis momentos", "abre mis momentos", "mis momentos guardados", "show my saved moments"); all(Ask(OPEN, "history"), "abre el historial", "enséñame mi historial")
    }

    @Test fun trozos() {
        all(Ask(LOOP, "piece", n = 15), "repite este trozo", "repite esta parte", "pon en bucle este trozo", "loop this part", "repite este trozo sin parar")
        all(Ask(LOOP, "piece", n = 20), "repite los últimos 20 segundos", "repite los últimos veinte segundos", "repeat the last 20 seconds"); all(Ask(LOOP, "piece", n = 60), "repite el último minuto")
        // Lo de siempre sigue igual
        all(Ask(LOOP, "one"), "repite esta canción", "ponla en bucle"); all(Ask(LOOP, "all"), "repite la playlist"); all(Ask(LOOP, "off"), "deja de repetir")
        all(Ask(WHAT, "again"), "repite lo último")
        all(Ask(SPEED, "-", n = 25), "más lenta", "ponla más lenta", "un poco más lento", "ponla un poco más lenta", "slow this song down"); all(Ask(SPEED, "+", n = 25), "ponla más rápida", "acelera esta canción")
    }

    @Test fun historia() {
        all(Ask(WHAT, "first"), "¿cuándo la escuché por primera vez?", "¿cuándo fue la primera vez que escuché esta canción?", "¿desde cuándo escucho esta canción?", "¿cuándo la descubrí?", "when did I first hear this song", "when did i discover this")
        all(Ask(WHAT, "last"), "¿cuándo la escuché por última vez?", "¿cuándo fue la última vez que la oí?", "¿cuánto hace que no la escucho?", "when did i last hear this")
        all(Ask(WHAT, "year"), "¿de cuándo es esta canción?", "¿cuándo salió?")
        Lang.choose("es"); val t = LocalDate.of(2026, 12, 29)
        fun s(first: LocalDate, last: LocalDate) = SongStory.Story(2, 6, first, last, null, 0, emptyList(), 1)
        assertEquals("La escuchaste por primera vez el 14 de marzo de 2025", SongStory.since(s(LocalDate.of(2025, 3, 14), t), false, t)); assertEquals("La has escuchado hoy por primera vez", SongStory.since(s(t, t), false, t))
        assertEquals("La última vez fue el 3 de diciembre", SongStory.since(s(t, LocalDate.of(2026, 12, 3)), true, t)); assertEquals("La escuchaste ayer", SongStory.since(s(t, t.minusDays(1)), true, t)); assertEquals("Es la primera vez que la escuchas", SongStory.since(null, true, t))
    }

    @Test fun practicar() {
        Practice.clear(); assertEquals(1f, Practice.speedOf("a"))
        Practice.speed("a", .8f); assertEquals(.8f, Practice.speedOf("a")); assertEquals(1f, Practice.speedOf("b")); assertFalse(Practice.looping)
        Practice.loop("a", -5_000, 300); assertEquals(Practice.State("a", .8f, 0, Practice.SHORTEST), Practice.state.value); assertTrue(Practice.looping)
        Practice.speed("a", 1f); assertTrue(Practice.looping); Practice.unloop("a"); assertNull(Practice.state.value) // como siempre: no queda nada
        Practice.speed("a", .1f); assertEquals(.4f, Practice.speedOf("a")); Practice.loop("b", 10_000, 20_000); assertEquals(1f, Practice.speedOf("a"))
        Practice.playing("b"); assertTrue(Practice.looping); Practice.playing("c"); assertNull(Practice.state.value)
    }

    @Test fun versos() {
        val a = listOf(10_000L, 14_000, 18_000, 40_000); val e = listOf(13_000L, 17_500, 21_000, 44_000); val total = 60_000L
        fun now() = Practice.state.value?.let { it.from to it.to }
        fun tap(i: Int) = Practice.verse("a", a, e, total, i)
        Practice.clear(); tap(1); assertEquals(13_850L to 17_850L, now()); assertEquals(1..1, Practice.verses(Practice.state.value, a))
        tap(2); assertEquals(13_850L to 22_500L, now()); assertEquals(1..2, Practice.verses(Practice.state.value, a)) // detrás solo hay música
        tap(0); assertEquals(0..2, Practice.verses(Practice.state.value, a)); tap(1); assertEquals(1..1, Practice.verses(Practice.state.value, a)); tap(1); assertNull(Practice.state.value)
        tap(3); assertEquals(39_850L to 45_500L, now()); assertEquals(3..3, Practice.verses(Practice.state.value, a)); tap(0); assertEquals(0..3, Practice.verses(Practice.state.value, a))
        Practice.loop("a", 22_600, 39_000); assertNull(Practice.verses(Practice.state.value, a)); tap(3); assertEquals(3..3, Practice.verses(Practice.state.value, a)); Practice.clear()
    }

    @Test fun versionesDeDj() {
        for (t in listOf("[126] BON JOVI - LIVIN ON A PRAYER - (INTRO - CLEAN) - DJ LOCO", "Titi Me Pregunto (Clean Intro)", "Gasolina 96 BPM", "Pepas (Dirty Edit)")) assertTrue(t, Taste.forDjs(t))
        for (t in listOf("Dirty Diana", "Intro", "Symphony", "Rather Be (feat. Jess Glynne) [Clean Bandit]", "Intro (End of the World)", "99 Luftballons", "1999", "[1996] Remaster")) assertFalse(t, Taste.forDjs(t))
    }
}
