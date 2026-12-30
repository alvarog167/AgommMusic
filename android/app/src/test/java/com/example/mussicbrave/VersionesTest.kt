package com.example.mussicbrave

import com.example.mussicbrave.Versions.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Otras versiones»: cada una en su clase, y fuera las que solo se llaman parecido. */
class VersionesTest {
    private fun s(t: String, a: String) = Song("$t|$a", t, a, "")
    private val take = s("Take On Me (Official Video) [Remastered in 4K]", "a-ha")
    private fun k(seed: Song, t: String, a: String) = Versions.kind(seed, s(t, a))

    @Test fun clases() {
        assertEquals("Take On Me", Versions.base(take)); assertEquals("Bohemian Rhapsody", Versions.base(s("Queen – Bohemian Rhapsody - Remastered 2011", "Queen Official")))
        assertEquals(Kind.LIVE, k(take, "Take on Me (MTV Unplugged)", "a-ha")); assertEquals(Kind.LIVE, k(take, "Take On Me - Live at Vallhall", "a-ha"))
        assertEquals(Kind.ACOUSTIC, k(take, "Take On Me (Acoustic)", "a-ha")); assertEquals(Kind.REMIX, k(take, "Take on Me (Kygo Remix)", "a-ha, Kygo"))
        assertEquals(Kind.INSTRUMENTAL, k(take, "Take on Me (Karaoke Version) [Originally Performed by a-ha]", "Sing King")); assertEquals(Kind.TAKE, k(take, "Take On Me (1984 Version)", "a-ha"))
        assertEquals(Kind.OTHERS, k(take, "Take On Me", "Weezer")); assertEquals(Kind.OTHERS, k(take, "Take On Me (Acoustic)", "Aqualung"))
        assertEquals(null, k(take, "Take On Me (Album Version)", "a-ha")); assertEquals("la misma no", null, k(take, "Take On Me", "a-ha")); assertEquals(null, k(take, "Take On Me (2015 Remaster)", "a-ha")); assertEquals(null, k(take, "The Sun Always Shines on TV (Live)", "a-ha"))
    }

    @Test fun trampas() {
        assertEquals("un tributo no es Queen", Kind.OTHERS, k(s("Bohemian Rhapsody", "Queen"), "Bohemian Rhapsody (Live)", "Queen Machine")); assertEquals(null, k(take, "Take On Me (Originally Performed by a-ha)", "BT Band")); assertEquals(Kind.INSTRUMENTAL, k(take, "Take On Me", "Zoom Karaoke")); assertEquals(Kind.LIVE, k(s("Despacito", "Luis Fonsi"), "Despacito (Live)", "Daddy Yankee, Luis Fonsi"))
        val die = s("Live and Let Die", "Wings"); assertEquals(null, k(die, "Live and Let Die (Remastered)", "Wings")); assertEquals(Kind.LIVE, k(die, "Live and Let Die (Live)", "Wings")); assertEquals(Kind.OTHERS, k(die, "Live and Let Die", "Guns N' Roses"))
        val hello = s("Hello", "Adele"); assertEquals("una sola palabra: otra canción", null, k(hello, "Hello", "Lionel Richie")); assertEquals(Kind.OTHERS, k(hello, "Hello (Adele Cover)", "Leroy Sanchez")); assertEquals(null, k(hello, "Hello, I Love You", "The Doors"))
        val live = s("Creep (Live)", "Radiohead"); assertEquals(Kind.ORIGINAL, k(live, "Creep", "Radiohead"))
        assertEquals("comillas y acentos", Kind.LIVE, k(s("Knockin' on Heaven’s Door", "Guns N' Roses"), "Knockin’ On Heaven's Door (Live)", "Guns N’ Roses"))
    }

    @Test fun busquedas() {
        assertEquals(4, Versions.queries(take).size); assertEquals("Take On Me a-ha", Versions.queries(s("Take On Me (Live)", "a-ha")).last()); assertEquals(true, Versions.of(take, emptyList()).failed); assertEquals(false, Versions.of(take, listOf(take)).failed)
    }

    @Test fun juntas() {
        Lang.choose("es")
        val f = Versions.of(take, listOf(s("Take On Me", "Weezer"), s("Take On Me (Live)", "a-ha"), take, s("Take on me (live)", "A-ha"), s("Take On Me (Kygo Remix)", "a-ha")))
        assertEquals("1 en directo · 1 remix · 1 de otros artistas", f.line()); assertEquals(listOf(Kind.LIVE, Kind.REMIX, Kind.OTHERS), f.all.map { it.first }); assertEquals("", Versions.of(take, emptyList()).line())
    }

    @Test fun porVoz() {
        val bad = ArrayList<String>()
        fun say(by: String?, vararg said: String) { for (s in said) for (en in listOf(false, true)) Voice.parse(s, en, true).let { a -> val got = if (a.kind == Ask.Kind.SAME && a.what == "version") a.by else null; if (got != by) bad += "«$s» (en=$en) → $a" } }
        say("LIVE", "ponla en directo", "pon esta canción en directo", "pónmela en vivo", "una versión en directo de esta", "play it live", "play the live version of this song", "quiero la versión en directo")
        say("ACOUSTIC", "ponla en acústico", "pon la versión acústica", "play an acoustic version of this"); say("REMIX", "pon un remix de esta canción", "ponme el remix de esta")
        say("INSTRUMENTAL", "ponla sin voz", "pon la versión karaoke"); say("OTHERS", "una versión de otro artista", "pon esta canción de otros artistas")
        say("", "otras versiones", "pon otra versión", "otras versiones de esta canción", "play other versions of this song", "play another version")
        say(null, "pon acústico", "pon música en directo", "pon Live and Let Die", "pon la versión acústica de Creep", "pon karaoke", "pon esta canción en bucle", "ponla otra vez", "pon remix", "pon música acústica", "play live music", "play some acoustic")
        for (x in listOf("pon la letra en el escritorio", "put the lyrics on the desktop", "pon la letra flotante", "floating lyrics", "pon la letra encima de otras apps")) assertEquals(Ask(Ask.Kind.OPEN, "desk"), Voice.parse(x, false, true)); assertEquals(Ask(Ask.Kind.OPEN, "desk", "off"), Voice.parse("quita la letra del escritorio", false, true)); assertEquals(Ask(Ask.Kind.OPEN, "desk", "off"), Voice.parse("quita la letra flotante", false, true)); assertEquals(Ask(Ask.Kind.OPEN, "lyrics"), Voice.parse("pon la letra", false, true))
        assertEquals("", bad.joinToString("\n"))
    }
}
