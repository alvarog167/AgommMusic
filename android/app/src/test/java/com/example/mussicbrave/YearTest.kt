package com.example.mussicbrave

import com.example.mussicbrave.recommend.TasteEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** «Tu año»: que el año salga solo por la fecha y que las cuentas cuadren (las mismas que en el PC). */
class YearTest {
    private val rnd = java.util.Random(7)
    private fun plays(year: Int, n: Int) = (0 until n).map { i ->
        val k = (Math.abs(rnd.nextGaussian()) * 6).toInt().coerceAtMost(19)
        PlayEvent(Song("cancion%04d".format(k), "Canción $k", "Artista ${k % 7}", "https://x/$k"),
            LocalDate.of(year, 1 + rnd.nextInt(12), 1 + rnd.nextInt(28)).atTime(rnd.nextInt(24), rnd.nextInt(60)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 150_000L + rnd.nextInt(90_000), 200_000L, false)
    }
    private val all = plays(2024, 300) + plays(2025, 1500) + plays(2026, 2600)
    private fun years(y: Int, m: Int, d: Int) = TasteEngine.years(all, LocalDate.of(y, m, d))

    @Test
    fun elAnoSaleSolo() {
        assertEquals(listOf(2026, 2025, 2024), years(2026, 12, 23))
        assertEquals("en enero aún manda el anterior", listOf(2026, 2025, 2024), years(2027, 1, 15))
        assertEquals("en febrero sale el nuevo y el viejo se sigue viendo", listOf(2027, 2026, 2025, 2024), years(2027, 2, 1))
        assertEquals(2031, years(2031, 6, 1).first())
        assertEquals("sin escuchas sale el que toca", listOf(2026), TasteEngine.years(emptyList(), LocalDate.of(2026, 5, 1)))
    }

    @Test
    fun lasCuentasCuadran() {
        val r = TasteEngine.yearRecap(2026, all)
        assertEquals(2600, r.stats.plays)
        assertEquals(all.size, listOf(2024, 2025, 2026).sumOf { TasteEngine.yearRecap(it, all).stats.plays })
        assertTrue(r.days.values.sum() in (r.stats.minutes - 366L)..r.stats.minutes.toLong())
        assertEquals(10, r.stats.topSongs.size); assertEquals(5, r.stats.topArtists.size)
        assertEquals(r.playlist.first().id, r.stats.topSongs.first().song.id)
        assertTrue(TasteEngine.yearRecap(2030, all).isEmpty)
    }
}
