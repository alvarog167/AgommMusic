package com.example.mussicbrave

import com.example.mussicbrave.recommend.Taste
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

/** Las preguntas de «Adivina la canción» y cómo se pide hablando. */
class AdivinaTest {
    private fun song(n: Int, artist: String = "Artista ${n % 5}") = Song("id%09d".format(n), "Canción número $n", artist, "")
    private fun heard(s: Song, times: Int) = List(times) { SongStory.Play(s, 1_000L * it, 200_000) }

    @Test fun preguntas() {
        val songs = (1..30).map(::song)
        repeat(50) { seed ->
            val r = Quiz.rounds(songs.flatMap { heard(it, 3) }, emptyList(), random = Random(seed), key = Taste::trackKey)
            assertEquals(12, r.size); assertEquals(12, r.map { it.song.id }.toSet().size)
            r.forEach { q -> assertEquals(4, q.options.map { it.title }.toSet().size); assertEquals(1, q.options.count { it.id == q.song.id }); assertTrue("una del mismo artista", q.options.count { it.artist == q.song.artist } >= 2) }
        }
        assertTrue("la buena no sale siempre en el mismo sitio", (0..40).map { Quiz.rounds(emptyList(), songs, random = Random(it), key = Taste::trackKey)[0].let { q -> q.options.indexOf(q.song) } }.toSet().size == 4)
    }

    @Test fun lasQueNoValen() {
        val few = (1..7).map(::song)
        assertTrue(Quiz.rounds(few.flatMap { heard(it, 9) }, emptyList(), key = Taste::trackKey).isEmpty())
        // Un episodio, una sesión, una sin artista y la misma subida dos veces no cuentan
        val bad = listOf(Song("soundcloud-123", "De SoundCloud", "Uno", ""), song(50).copy(title = "Techno Mix 2024 | 2 hours"), song(51, ""), song(1).copy(id = "otra0000001"))
        assertTrue(Quiz.rounds(emptyList(), few + bad, key = Taste::trackKey).isEmpty()); assertEquals(8, Quiz.rounds(emptyList(), few + bad + song(8), key = Taste::trackKey).size)
    }

    @Test fun lasDeAntesDespues() {
        val songs = (1..40).map(::song); val last = songs.take(8).map { it.id }.toSet()
        repeat(30) { assertTrue(Quiz.rounds(emptyList(), songs, last, Random(it), Taste::trackKey).none { q -> q.song.id in last }) }
        assertEquals(8, Quiz.rounds(emptyList(), songs.take(8), last, key = Taste::trackKey).size) // si no hay otras, repiten
        // Las que más escuchas salen más
        val times = songs.flatMapIndexed { i, s -> heard(s, if (i < 10) 60 else 1) }
        val top = songs.take(10).map { it.id }.toSet(); val n = (0..200).sumOf { r -> Quiz.rounds(times, emptyList(), random = Random(r), key = Taste::trackKey).take(8).count { it.song.id in top } }
        assertTrue("$n", n > 201 * 8 * 0.45)
    }

    @Test fun puntos() { assertEquals(1000, Quiz.points(1f)); assertEquals(500, Quiz.points(0f)); assertEquals(750, Quiz.points(.5f)); assertEquals("Despacito", Quiz.title(song(1).copy(title = "Despacito (feat. Daddy Yankee)"))) }

    @Test fun hablando() {
        for (t in listOf("vamos a jugar", "quiero jugar", "juguemos", "vamos a jugar a adivinar canciones".replace("canciones", "la canción"), "adivina la canción", "jugar a adivinar la canción", "abre el juego", "abre el juego de adivinar", "let's play a game", "guess the song", "play guess the song", "play a music quiz"))
            assertEquals(t, Ask(Ask.Kind.OPEN, "quiz"), Voice.parse(t, false, true))
        for (t in listOf("pon música", "pon Juego de Tronos", "play Guess", "pon la canción Jugar")) assertNotEquals(t, "quiz", Voice.parse(t, false, true)?.what)
    }

    /** El azar se sacaba en cada comparación al ordenar: con muchas canciones, Java se niega y la app se cerraba. */
    @Test fun conMuchasCancionesNoSeCierra() {
        val many = (1..2_000).map { Song("id$it", "Canción número $it", "Artista ${it % 90}", "") }
        repeat(200) { n -> org.junit.Assert.assertEquals(12, Quiz.rounds(emptyList(), many, random = kotlin.random.Random(n)) { it.id }.map { it.song.id }.toSet().size) }
    }
}
