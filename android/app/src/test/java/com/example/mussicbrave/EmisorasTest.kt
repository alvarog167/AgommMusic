package com.example.mussicbrave

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmisorasTest {
    private fun id(n: Int) = "00000000-0000-0000-0000-" + n.toString().padStart(12, '0')
    private fun one(n: Int, name: String, url: String = "https://a.example/$n", codec: String = "MP3") =
        JSONObject().put("stationuuid", id(n)).put("name", name).put("url_resolved", url).put("codec", codec).put("countrycode", "ES")
    private fun read(vararg all: JSONObject) = Stations.stations(JSONArray(all.toList()))
    private fun said(raw: String?, station: String = "Radio Prueba") = Stations.song(station, raw, 0)?.let { it.artist to it.title }

    @Test fun soloLasQueSePuedenOirYConElNombreLimpio() {
        assertEquals(listOf("SomaFM Groove Salad", "Dos"), read(one(1, "SomaFM Groove Salad (128k MP3)"), one(2, "Dos 64 kbps"), one(3, "Sin candado", "http://a.example/3")).map { it.name })
        assertEquals(1, read(one(1, "La misma"), one(2, "La misma")).size)
        assertEquals("https://x.rtve.es/a", Stations.safe("http://x.rtve.es/a"))
        assertNull(Stations.safe("http://malartve.es/a")); assertNull(Stations.safe("http://x.rtve.es:8000/a")); assertNull(Stations.safe("file:///a"))
    }

    @Test fun lasCancionesYNoLosAnuncios() {
        assertEquals("Queen" to "Radio Ga Ga", said("QUEEN - RADIO GA GA"))
        assertEquals("AC/DC" to "T.N.T.", said("AC/DC - T.N.T."))
        listOf(null, "", "Las mañanas con Ana", "Publicidad - Bloque 1", "Radio Prueba - En directo", "Oferta - www.tienda.es", "Artista - 12").forEach { assertNull(it, said(it)) }
    }

    @Test fun quitarUnaDeLasOidas() {
        val f = java.io.File.createTempFile("radio", ".json"); Stations.init(f); Stations.clear()
        val all = read(one(1, "Uno"), one(2, "Dos")); Stations.know(all); all.forEach { Stations.started(it.song.id) }
        Stations.forget(all[0].song.id); assertEquals(listOf("Dos"), Stations.recent.map { it.name })
        Stations.init(f); assertEquals(listOf("Dos"), Stations.recent.map { it.name })
        Stations.clear(); f.delete()
    }

    @Test fun primeroLaQueSeLlamaAsi() {
        val all = read(one(1, "La otra Dial"), one(2, "Dial Norte"), one(3, "Dial"))
        assertEquals(listOf("Dial", "Dial Norte", "La otra Dial"), Stations.rank(all, "dial").map { it.name })
        assertTrue(Stations.isOne(all[0].song.id))
    }
}

class SeguirPodcastTest {
    private val show = Podcast("MPSPseguir", "Seguir", "", ""); private val list = (1..3).map { Episode(Song("seguiraaaa$it", "Episodio $it", "Seguir", ""), 3600, "") }

    @Test fun elQueIbasOyendoAunqueSeaMuyAntiguo() {
        assertEquals(list[0], Podcasts.pending(show, list))
        val old = Episode(Song("seguiraaaa9", "El primero", "Seguir", ""), 3600, "")
        Podcasts.know(listOf(old), show); Podcasts.tell(old.song.id, 600_000, 3_600_000)
        assertEquals(old.song.id, Podcasts.pending(show, list)!!.song.id)
        assertEquals("sin conexión, también", old.song.id, Podcasts.pending(show, emptyList())!!.song.id)
        assertEquals("el de otro pódcast, no", list[0], Podcasts.pending(show.copy(id = "MPSPotro"), list))
        assertEquals(listOf(old), episodesFrom(list, old)); assertEquals(listOf(list[1], list[0]), episodesFrom(list, list[1]))
        Podcasts.mark(old.song.id, true)
    }

    @Test fun seLePideDeVivaVoz() {
        fun ask(t: String, en: Boolean = false) = Voice.orders(t, en)[0].ask.let { it.kind to it.last }
        listOf("pon el episodio nuevo", "pon los episodios nuevos", "pon los últimos episodios de mis podcasts").forEach { assertEquals(it, Ask.Kind.PODCAST to true, ask(it)) }
        assertEquals(Ask.Kind.PODCAST to true, ask("play the new episodes", true)); assertEquals(Ask.Kind.PODCAST to false, ask("sigue por donde iba el podcast"))
        assertEquals(Ask.Kind.STATION to false, ask("pon mis emisoras")); assertEquals(Ask.Kind.STATION to false, ask("play my stations", true))
    }
}

class BorrarOidosTest {
    @Test fun soloLosQueSeAcabanDespuesDePedirlo() {
        fun e(n: Int) = Episode(Song("borraraaaa$n", "Episodio $n", "Borrar", ""), 3600, "")
        fun over(playing: String? = null) = Podcasts.over(playing).map { it.id }.filter { it.startsWith("borrar") }
        (1..4).forEach { Podcasts.keep(e(it), null) }; Thread.sleep(5)
        Podcasts.tell(e(1).song.id, 0, 3_600_000, ended = true); Thread.sleep(5)
        assertTrue("sin pedirlo, ninguno", over().isEmpty())
        Podcasts.dropHeard(true); Thread.sleep(5)
        assertTrue("los de antes se quedan", over().isEmpty())
        Podcasts.tell(e(2).song.id, 1_800_000, 3_600_000); Podcasts.tell(e(3).song.id, 3_590_000, 3_600_000)
        assertEquals(listOf(e(3).song.id), over()); assertTrue("el que suena, no", over(e(3).song.id).isEmpty())
        Thread.sleep(5); Podcasts.keep(e(3), null); assertTrue("bajado otra vez, se queda", over().isEmpty())
        Podcasts.dropHeard(false)
    }
}

class IntroTest {
    private fun episode(id: String, show: String, seconds: Int) = Episode(Song(id, "Episodio $id", show, ""), seconds, "")

    @Test fun seSaltaSoloEnSuPodcastYSoloAlEmpezar() {
        Podcasts.know(listOf(episode("introaaaaa1", "Con intro", 3600), episode("introaaaaa2", "Otro", 3600), episode("introaaaaa3", "Con intro", 100)), null)
        Podcasts.skipIntro("Con intro ", 45)
        assertEquals(45_000L, Podcasts.resumeAt("introaaaaa1"))
        assertEquals(0L, Podcasts.resumeAt("introaaaaa2"))
        assertEquals("uno muy corto no se salta", 0L, Podcasts.resumeAt("introaaaaa3"))
        assertEquals(0L, Podcasts.resumeAt("desconocido"))
        Podcasts.tell("introaaaaa1", 600_000, 3_600_000)
        assertEquals("a medias, por donde iba", 597_000L, Podcasts.resumeAt("introaaaaa1"))
        Podcasts.mark("introaaaaa1", true)
        assertEquals("al repetirlo, también", 45_000L, Podcasts.resumeAt("introaaaaa1"))
        Podcasts.skipIntro("Con intro", 0); assertEquals(0L, Podcasts.resumeAt("introaaaaa1"))
    }

    @Test fun signosDeWeb() {
        fun t(raw: String) = Stations.song("x", raw, 0)!!.let { it.artist to it.title }
        org.junit.Assert.assertEquals("Ana Mena, Lola Índigo" to "Pa ti toa <3", t("Ana Mena, Lola Índigo - Pa ti toa &lt;3"))
        org.junit.Assert.assertEquals("Simon & Garfunkel" to "Mrs. Robinson", t("Simon &amp;amp; Garfunkel - Mrs. Robinson"))
        org.junit.Assert.assertEquals("Ed Sheeran" to "Don't", t("Ed Sheeran - Don&#39;t")); org.junit.Assert.assertEquals("R&B" to "A & B", t("R&B - A & B"))
    }
}
