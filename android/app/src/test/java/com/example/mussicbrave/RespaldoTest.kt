package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

/** Cuando YouTube falla, cuál es la misma canción en otro sitio y cuál no. */
class RespaldoTest {
    private fun track(title: String, user: String, seconds: Int, plays: Long = 1, by: String = "") =
        SoundCloud.Track(Song("soundcloud-$title$user", title, user, ""), seconds, plays, by, "", emptyList(), "")
    private val columbia = Song("x", "Columbia", "Quevedo", "")
    private fun best(seconds: Int, vararg t: SoundCloud.Track) = Spare.best(columbia, seconds, t.toList())?.song?.title

    @Test fun laMisma() {
        assertEquals("Columbia", best(186, track("Columbia", "QUEVEDO", 186)))
        assertEquals("Quevedo - Columbia", best(186, track("Quevedo - Columbia", "Level Music", 184)))
        assertEquals("Columbia - Quevedo", best(186, track("Columbia - Quevedo", "alguien", 190)))
        assertEquals("Columbia (Official Audio)", best(0, track("Columbia (Official Audio)", "x", 186, by = "Quevedo")))
    }

    @Test fun lasQueNo() {
        listOf("Quevedo - Columbia (Fran Garro Remix)", "Quevedo - Columbia (slowed + reverb)", "Quevedo - Columbia (8D AUDIO)", "Quevedo - Columbia (en directo)", "Columbia cover Quevedo", "Quevedo - Columbia Karaoke", "Quevedo - Punto G")
            .forEach { assertNull(it, best(186, track(it, "alguien", 186))) }
        assertNull("otro artista", best(186, track("Columbia", "The Beta Band", 186)))
        assertNull("mucho más larga", best(186, track("Quevedo - Columbia", "alguien", 240)))
        assertNull("una mezcla de una hora", best(0, track("Quevedo - Columbia", "alguien", 3600)))
    }

    @Test fun laMasEscuchada() = assertEquals("Columbia", best(186, track("Quevedo - Columbia", "a", 186, 10), track("Columbia", "Quevedo", 186, 500)))

    @Test fun losIdentificadores() {
        assertTrue(SoundCloud.isOne("soundcloud-482248920"))
        assertFalse(SoundCloud.isOne("dQw4w9WgXcQ"))
        assertTrue("vale como nombre de archivo y para sincronizar", Regex("[A-Za-z0-9_-]{6,64}").matches("soundcloud-482248920"))
    }
}
