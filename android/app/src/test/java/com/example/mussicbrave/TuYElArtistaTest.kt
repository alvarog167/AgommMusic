package com.example.mussicbrave

import com.example.mussicbrave.recommend.Taste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** «Tú y Queen»: qué cuenta como suyo, las cuentas y lo que se dice hablando. */
class TuYElArtistaTest {
    private val day = 86_400_000L
    private val start = LocalDate.of(2026, 3, 14).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    private fun s(id: String, title: String, artist: String) = Song(id, title, artist, "")
    private val rhapsody = s("a", "Bohemian Rhapsody", "Queen"); private val again = s("a2", "Bohemian Rhapsody", "Queen")
    private val pressure = s("b", "Under Pressure", "Queen & David Bowie"); private val latifah = s("c", "U.N.I.T.Y.", "Queen Latifah")
    private val radio = s("d", "Radio Ga Ga", "Queen"); private val monaco = s("e", "MONACO", "Bad Bunny")
    private fun plays(vararg l: Pair<Song, Int>) = l.flatMap { (s, n) -> List(n) { SongStory.Play(s, start + it * day, 200_000) } }
    private fun of(name: String, all: List<SongStory.Play>, mine: List<Song> = emptyList()) = Fan.of(name, all, mine, Taste::trackKey, ZoneOffset.UTC)

    @Before fun start() { Lang.choose("es") }

    @Test fun deQuienEs() {
        assertTrue(Fan.isBy("Queen & David Bowie", "queen")); assertTrue(Fan.isBy("Bad Bunny feat. Queen", "Queen")); assertTrue(Fan.isBy("Simon & Garfunkel", "Simon & Garfunkel"))
        assertTrue(Fan.isBy("Rosalía, Travis Scott", "ROSALIA")); assertFalse(Fan.isBy("Queen Latifah", "Queen")); assertFalse(Fan.isBy("Queen", "")); assertTrue(Fan.isBy("Tyler, The Creator", "Tyler, The Creator"))
    }

    @Test fun cuentas() {
        val f = of("Queen", plays(rhapsody to 4, again to 3, pressure to 2, latifah to 9, monaco to 20), listOf(radio, again))!!
        assertEquals(9, f.plays); assertEquals(1800, f.seconds); assertEquals(3, f.songs.size); assertEquals("la que más suena, delante", "Bohemian Rhapsody", f.songs[0].title); assertTrue(radio in f.songs); assertFalse(latifah in f.songs)
        assertEquals("solo Bad Bunny por delante", 2, f.place)
        assertEquals("3 canciones · 9 escuchas · 30 min", f.line()); assertEquals("Tu artista n.º 2 · desde el 14 de marzo", f.more(LocalDate.of(2026, 12, 30))); assertTrue(f.worth)
    }

    @Test fun canal() {
        for (n in listOf("Queen Official", "Queen - Topic", "QueenVEVO", "Queen")) of(n, plays(rhapsody to 2, s("z", "Radio", "Queen Official") to 1))!!.let { assertEquals(n, "Queen", it.name); assertEquals(n, 3, it.plays) }
        assertEquals("Official", Fan.clean("Official"))
    }

    @Test fun poco() {
        assertNull(of("Queen", plays(monaco to 3))); assertNull(of("", plays(monaco to 3)))
        val one = of("Queen", plays(rhapsody to 1))!!; assertFalse(one.worth); assertEquals(1, one.songs.size)
        val own = of("Queen", emptyList(), listOf(radio))!!; assertTrue(own.worth); assertEquals("1 canción", own.line()); assertNull(own.more())
    }

    @Test fun hablando() {
        val all = plays(rhapsody to 7, monaco to 1)
        assertEquals("Has escuchado a Queen 7 veces, 23 min. Es tu artista número 1", Fan.told("queen", all, Taste::trackKey))
        assertEquals("Has escuchado a Bad Bunny una vez, 3 min", Fan.told("bad bunny", all, Taste::trackKey))
        assertEquals("Todavía no me consta que hayas escuchado a Shakira", Fan.told("shakira", all, Taste::trackKey))
        for (t in listOf("cuánto he escuchado a Queen", "cuánto tiempo he escuchado a queen", "cuánto llevo escuchando a Queen", "how long have i listened to queen", "how much do i listen to queen"))
            assertEquals(t, "WHAT fan queen", Voice.parse(t, false, true).let { "${it.kind} ${it.what} ${it.by}" })
        assertEquals("times", Voice.parse("cuántas veces he escuchado a Queen", false, true).what)
    }
}
