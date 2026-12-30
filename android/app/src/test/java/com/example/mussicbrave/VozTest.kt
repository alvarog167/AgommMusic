package com.example.mussicbrave

import com.example.mussicbrave.Ask.Kind.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Entender lo que se pide hablando. */
class VozTest {
    private fun es(said: String, want: Ask) = assertEquals(said, want, Voice.parse(said))
    private fun en(said: String, want: Ask) = assertEquals(said, want, Voice.parse(said, true))

    @Test fun meGusta() {
        for (s in listOf(
            "Pon en AgommMusic la playlist de me gusta.", "Abre AgomMusic y pon música de la playlist de me gustas.", "me gusta", "Pon mis me gusta", "Ponme mis favoritas", "Reproduce las canciones que me gustan",
            "pon tus me gusta en A Go Music", "Pon la lista de me gusta por favor", "Oye, pon mi música favorita"
        )) es(s, Ask(LIKED))
        es("Pon mis me gusta en aleatorio", Ask(LIKED, mixed = true))
        es("Pon la canción Me gusta de Anitta", Ask(SONG, "me gusta de anitta"))
        en("Play my liked songs", Ask(LIKED)); en("shuffle my likes", Ask(LIKED, mixed = true)); en("play my favorites", Ask(LIKED))
    }

    @Test fun playlists() {
        es("Pon la playlist Tecno Gym", Ask(PLAYLIST, "tecno gym"))
        es("Reproduce mi lista de reproducción del coche", Ask(PLAYLIST, "coche"))
        es("quiero escuchar la lista que se llama Verano 2025", Ask(PLAYLIST, "verano 2025"))
        es("Pon música de mi playlist Tecno Gym en aleatorio", Ask(PLAYLIST, "tecno gym", mixed = true))
        es("Tecno Gym", Ask(FREE, "tecno gym"))
        en("play my gym playlist", Ask(PLAYLIST, "gym")); en("put on the playlist called road trip", Ask(PLAYLIST, "road trip"))
    }

    @Test fun lasTuyas() {
        es("pon mis descargas", Ask(DOWNLOADS)); es("pon lo que tengo descargado", Ask(DOWNLOADS)); es("pon la música sin conexión", Ask(DOWNLOADS))
        es("pon la música del móvil", Ask(FILES)); es("pon la música de este móvil", Ask(FILES)); es("pon la música que tengo en el móvil", Ask(FILES)); es("reproduce mis mp3", Ask(FILES)); es("pon mis archivos", Ask(FILES))
        en("play the music on my phone", Ask(FILES)); en("play my files", Ask(FILES))
        es("pon el descubrimiento semanal", Ask(DISCOVER)); es("pon el radar de novedades", Ask(RADAR)); es("pon la cápsula del tiempo", Ask(REWIND))
        es("pon lo que más escucho", Ask(REPEAT)); es("pon el historial", Ask(RECENT))
        es("Pon el Daily Mix 2", Ask(MIX, "2")); es("pon mi mix diario tres", Ask(MIX, "3")); en("play daily mix one", Ask(MIX, "1"))
        es("pon música", Ask(ANYTHING)); es("pon algo", Ask(ANYTHING)); es("ponme una canción", Ask(ANYTHING)); es("abre agommmusic", Ask(ANYTHING)); es("pon lo que quieras", Ask(ANYTHING))
        es("pon música en aleatorio", Ask(ANYTHING, mixed = true))
    }

    @Test fun artistasYDiscos() {
        es("pon a Quevedo", Ask(FREE, "quevedo")); es("pon al Alfa", Ask(FREE, "el alfa"))
        es("pon música de Quevedo", Ask(FROM, "quevedo")); es("Pon lo mejor de La Oreja de Van Gogh", Ask(FROM, "la oreja de van gogh")); es("canciones de los 80", Ask(MOOD, "los 80"))
        es("pon todas las canciones de Estopa", Ask(FROM, "estopa")); es("algo de rock", Ask(MOOD, "rock"))
        es("pon lo último de Bad Bunny", Ask(ARTIST, "bad bunny", last = true)); es("pon la última canción de Aitana", Ask(ARTIST, "aitana", last = true))
        es("pon el disco Un verano sin ti de Bad Bunny", Ask(ALBUM, "un verano sin ti de bad bunny", "bad bunny"))
        es("pon el álbum Motomami", Ask(ALBUM, "motomami")); es("pon el último disco de Rosalía", Ask(ALBUM, by = "rosalia", last = true)); es("pon canciones del disco Motomami", Ask(ALBUM, "motomami"))
        en("play the album Utopia by Travis Scott", Ask(ALBUM, "utopia by travis scott", "travis scott")); en("play some music by Dua Lipa", Ask(FROM, "dua lipa"))
        es("música para estudiar", Ask(MOOD, "para estudiar")); es("pon algo tranquilo", Ask(MOOD, "tranquilo")); en("play relaxing music", Ask(MOOD, "relaxing"))
    }

    @Test fun cancionesYPodcasts() {
        es("Pon Columbia de Quevedo", Ask(FREE, "columbia de quevedo")); es("¿Puedes poner Tití me preguntó?", Ask(FREE, "titi me pregunto"))
        es("Hey Google, pon Columbia en AgommMusic", Ask(FREE, "columbia")); es("reproduce la canción Columbia", Ask(SONG, "columbia"))
        es("Random Access Memories", Ask(FREE, "random access memories")); es("ok computer", Ask(FREE, "ok computer")); es("Y nos dieron las diez", Ask(FREE, "y nos dieron las diez"))
        es("pon el pódcast La Ruina", Ask(PODCAST, "la ruina")); es("pon el último episodio de Nadie sabe nada", Ask(PODCAST, "nadie sabe nada", last = true)); es("pon un episodio del pódcast La Ruina", Ask(PODCAST, "la ruina"))
        en("play Blinding Lights by The Weeknd", Ask(FREE, "blinding lights by the weeknd")); en("play the latest episode of The Daily", Ask(PODCAST, "daily", last = true))
    }

    @Test fun mandos() {
        es("para la música", Ask(PAUSE)); es("Pausa", Ask(PAUSE)); es("siguiente", Ask(NEXT)); es("pon la siguiente", Ask(NEXT)); es("pon la anterior", Ask(PREVIOUS)); es("sigue", Ask(RESUME)); en("play", Ask(RESUME)); en("skip this song", Ask(NEXT))
    }

    @Test fun ordenOBusqueda() {
        for (s in listOf("pon Quevedo", "reproduce mis descargas", "quiero escuchar rock", "oye pon Columbia")) assertTrue(s, Voice.isOrder(s))
        for (s in listOf("Quevedo Columbia", "pon", "Play Hard", "Escucha mi canción", "me gusta", "poncho")) assertFalse(s, Voice.isOrder(s))
        assertTrue(Voice.isOrder("play Quevedo", true)); assertFalse(Voice.isOrder("play", true))
    }

    @Test fun seParecen() {
        assertTrue(Voice.alike("tecno gym", "tecno gim") > .85f); assertTrue(Voice.alike("tecnogym", "tecno gym") == 1f); assertTrue(Voice.alike("tecno gym", "columbia") < .5f)
        assertEquals("canto del loco", Voice.bare(Voice.plain("El Canto del Loco")))
    }
}
