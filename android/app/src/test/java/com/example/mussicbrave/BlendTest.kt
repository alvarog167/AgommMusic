package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Test

/** La mezcla del Blend con listas grandes: antes cerraba la app («Comparison method violates its general contract!»). */
class BlendTest {
    private fun songs(tag: String, n: Int) = (0 until n).map { Song("$tag$it", "Canción $it", "Artista $tag${it % 40}", "") }
    private fun taste(tag: String) = Blend.Taste(songs(tag, 60).mapIndexed { i, s -> s to 60 - i }, songs(tag, 400))
    private val info = Blend.Info("abc", "Yo", "Amigo", taste("a"), taste("b"))

    @Test
    fun noFallaNingunDia() {
        for (day in 20_000L until 21_000L) {
            val m = Blend.mix(info, day = day)
            assertEquals(48, m.songs.size)
            assertEquals("sin repetidas", 48, m.songs.distinctBy { it.id }.size)
        }
    }

    @Test
    fun elMismoDiaSaleLaMisma() = assertEquals(Blend.mix(info, day = 20_500L), Blend.mix(info, day = 20_500L))
}
