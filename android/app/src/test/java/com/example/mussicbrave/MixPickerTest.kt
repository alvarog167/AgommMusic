package com.example.mussicbrave

import com.example.mussicbrave.recommend.MixPicker
import org.junit.Assert.assertEquals
import org.junit.Test

/** Qué lista se elige con lo que YouTube Music ofreció de verdad el 28 de diciembre. */
class MixPickerTest {
    private fun offers(all: String, mine: Boolean) = all.split(" | ").map { MixPicker.Offer(it, it, mine) }
    private fun got(query: String, editors: String, people: String = "", style: Boolean = false): String? {
        val e = offers(editors, true); val p = if (people.isEmpty()) emptyList() else offers(people, false)
        val mine = MixPicker.pick(query, e); if (mine != null && MixPicker.sure(query, mine, style)) return mine.title
        val one = MixPicker.pick(query, p)
        return (listOfNotNull(mine?.let { it to MixPicker.score(query, it, e.indexOf(it)) }, one?.let { it to MixPicker.score(query, it, p.indexOf(it)) }).maxByOrNull { it.second }?.first ?: MixPicker.pick(query, e, whole = false))?.title
    }

    @Test fun loQueSePide() {
        assertEquals("Las Mejores Canciones Románticas", got("canciones de amor", "Baladas Románticas Clásicas | Las Mejores Canciones Románticas | Éxitos De Los '70s | Por las calles | Presentando a Juan Gabriel | Soca genial | Música Mexicana Hits 2023 | Cumbia Megamix"))
        assertEquals("Baladas Románticas Clásicas", got("baladas", "Baladas Románticas Clásicas | Romances de los 70s y 80s | Power Ballads Forever | Baladas rock | Bachata Romántica | Baladas de rock de los 80 | Puras Románticas | Baladas de divas del pop", style = true))
        assertEquals("Villancicos Navideños", got("villancicos", "Éxitos Navideños en Español | Feliz Navidad | Villancicos Navideños | Fiesta Navideña | Navidad Mexicana | Solo de piano para Navidad | Christmas Phonk | Rock and roll navideño", style = true))
        assertEquals("Conciliar el sueño", got("música para dormir", "Dulce Piano | Conciliar el sueño | Meditación de sueño profundo | A Solas | Sonidos de la lluvia | Música clásica para leer | Hora de dormir con canciones acústicas | Solo de piano para Navidad"))
        assertEquals("Rumba y flamenquito", got("flamenco", "Rumba y flamenquito | Navidad con jazz latino | Presenting Marco Antonio Solís | Éxitos Navideños en Español | Éxitos De Los '70s | Presenting Miles Davis | Las 20 tendencias en Marruecos | Guitarras españolas clásicas", style = true))
    }

    @Test fun niDeOtroPaisNiDeOtraEpoca() {
        val disney = "Canciones Disney en Castellano (Español de España) Para móvil | Canciones de Disney | Canciones Disney* (Castellano**) | Canciones Disney y Pixar (español-latino) | Canciones Disney - Español España | Canciones Disney Español Latino | CANCIONES DISNEY MOTIVADORAS | Canciones de Disney"
        assertEquals("Canciones de Disney", got("canciones de disney", "Gaming Hits | Hits para cantar en voz alta | Versiones acústicas de canciones de amor | Navidad acogedora | Paz acústica | Disney Songs Japan | Navidad clásica | Éxitos Navideños en Español", disney))
        assertEquals("Top Mejores Canciones Infantiles", got("canciones infantiles", "Gaming Hits | La banda sonora de las películas de animación | Halloween para niños | Feliz Navidad | Hora de dormir para los niños: sonidos instrumentales | Éxitos Navideños en Español | Fiesta Navideña | Navidad Mexicana",
            "La Vaca Lola Mix: Canciones Infantiles | familia telerin cucú cantaba la rana canciones infantiles | Canciones Infantiles Colombia | Top Mejores Canciones Infantiles | Toy Cantando"))
        assertEquals("Harry Potter Best Soundtracks", got("música harry potter", "Halloween para niños | Presenting Harry Belafonte", "Harry Potter Best Soundtracks | Harry Potter Soundtrack (the best from all movies) | Harry Potter and the philosopher's stone complete soundtrack | Harry Potter - Complete Soundtrack | MÚSICA PARA LEER LIBROS DE HARRY POTTER ⚡️"))
        assertEquals("Copla española", got("coplas", "Himnos Gruperos Para Cantar | Feliz Navidad", "Copla española | Lo mejor de la copla y cancion española | Coplas españolas | MP_WORLDMUSIC OCC: Copla Andaluza / Canción Española ok | Vidalas coplas y bagualas"))
    }

    /** Los vídeos llegan con el nombre del vídeo: lo que se ve es el de la canción. */
    @Test fun losNombres() {
        for ((title, artist, want) in listOf(
            Triple("Otra Como Tu (Un'Altra Te) (Official Video)", "Eros Ramazzotti", "Otra Como Tu (Un'Altra Te)"), Triple("Juanes - Es Por Ti (Official Video)", "Juanes", "Es Por Ti"),
            Triple("BbY WOW (Visualizer)", "KAROL G, rusowsky", "BbY WOW"), Triple("CANCIÓN BONITA (Video Oficial) | Carlos Vives", "Carlos Vives, Ricky Martin", "CANCIÓN BONITA"),
            Triple("So What - Miles Davis", "Miles Davis", "So What"), Triple("Dave Brubeck - Take Five", "buckinny", "Dave Brubeck - Take Five"), Triple("Thriller (Official 4K Live Video)", "Michael Jackson", "Thriller (Live)"),
            Triple("Dracula (Live from Pier 17) [Official Audio]", "Tame Impala", "Dracula (Live from Pier 17)"), Triple("Bohemian Rhapsody (Remastered 2011)", "Queen", "Bohemian Rhapsody (Remastered 2011)"),
            Triple("La Flaca (Live) (con Juanes)", "Santana", "La Flaca (Live) (con Juanes)"), Triple("Quevedo: Bzrp Music Sessions, Vol. 52/66", "Bizarrap, Quevedo", "Quevedo: Bzrp Music Sessions, Vol. 52/66"),
            Triple("Simon & Garfunkel - The Sound of Silence (Audio)", "Simon & Garfunkel", "The Sound of Silence"), Triple("Video Killed The Radio Star", "The Buggles", "Video Killed The Radio Star"), Triple("(Official Video)", "Nadie", "(Official Video)"),
            Triple("Rosalía - DESPECHÁ Official Video", "ROSALÍA", "DESPECHÁ"), Triple("Persiana Americana - Remasterizado 2007", "Soda Stereo", "Persiana Americana - Remasterizado 2007"), Triple("Columbia", "Quevedo", "Columbia")
        )) assertEquals(want, MixPicker.song(title, artist))
    }
}
