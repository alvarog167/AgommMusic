package com.example.mussicbrave

import com.example.mussicbrave.Ask.Kind.TIMER
import com.example.mussicbrave.playback.SleepTimer
import com.example.mussicbrave.recommend.Taste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** «Tu historia con esta canción», el historial por días y el temporizador por canciones. */
class HistoriaTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private val today = LocalDate.of(2026, 12, 29)
    private fun at(d: LocalDate, h: Int, m: Int = 0) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
    private fun song(id: String, t: String = id, a: String = "Quevedo") = Song(id, t, a, "")
    private val columbia = song("a", "Columbia")
    private fun play(s: Song, d: LocalDate, h: Int = 12, m: Int = 0) = SongStory.Play(s, at(d, h, m), 180_000)

    @Test fun historia() {
        val july = LocalDate.of(2026, 7, 10)
        val all = listOf(play(columbia, LocalDate.of(2025, 3, 14)), play(columbia, july), play(columbia, july.plusDays(1)), play(song("b", "Columbia (Official Video)"), july.plusDays(2)), play(columbia, today)) +
            List(9) { play(song("z", "Otra"), today.minusDays(it.toLong())) }
        val s = SongStory.of(columbia, all, Taste::trackKey, zone, today)!!
        assertEquals(5, s.plays); assertEquals(15L, s.minutes); assertEquals(2, s.place) // la subida dos veces cuenta como la misma
        assertEquals(LocalDate.of(2025, 3, 14), s.first); assertEquals(today, s.last)
        assertEquals(YearMonth.of(2026, 7), s.best); assertEquals(3, s.bestPlays)
        assertEquals(12, s.months.size); assertEquals(YearMonth.of(2026, 1), s.months[0].first); assertEquals(3, s.months[6].second); assertEquals(1, s.months[11].second)
        assertNull(SongStory.of(song("x", "Nueva"), all, Taste::trackKey, zone, today))
        assertNull(SongStory.of(columbia, listOf(play(columbia, today)), Taste::trackKey, zone, today)!!.best) // un solo mes no destaca
    }

    @Test fun dias() {
        val b = song("b")
        val days = SongStory.days(listOf(play(columbia, today, 9), play(b, today, 10), play(columbia, today, 23, 59), play(b, today.minusDays(1), 0, 1), play(b, today.minusDays(1), 23)), zone = zone)
        assertEquals(listOf(today, today.minusDays(1)), days.map { it.date })
        assertEquals(listOf("a", "b"), days[0].songs.map { it.id }); assertEquals(2, days[0].times["a"]!!.second); assertEquals(23, days[0].times["a"]!!.first.hour)
        assertEquals(2, days[1].times["b"]!!.second)
        assertEquals(3, SongStory.days(List(10) { play(song("s$it"), today) }, limit = 3, zone = zone).sumOf { it.songs.size })
        assertEquals(emptyList<SongStory.Day>(), SongStory.days(emptyList()))
    }

    @Test fun ordenes() {
        val b = song("b"); val c = song("c"); val twin = columbia.copy(id = "a2") // la misma, subida otra vez
        val all = listOf(play(columbia, today.minusDays(90)), play(twin, today.minusDays(60)), play(b, today, 9))
        val t = SongStory.tally(listOf(c, b, columbia), all, Taste::trackKey)
        assertEquals(2, t["a"]!!.plays); assertEquals(1, t["b"]!!.plays); assertNull(t["c"])
        assertEquals(listOf("a", "b", "c"), SongList.sort(listOf(c, b, columbia), SongList.MOST, t).map { it.id }); assertEquals(listOf("c", "a", "b"), SongList.sort(listOf(b, c, columbia), SongList.RUSTY, t).map { it.id })
        Lang.choose("es"); assertEquals("2 veces", SongStory.note(t["a"], SongList.MOST, zone, today)); assertEquals("Hoy", SongStory.note(t["b"], SongList.RUSTY, zone, today)); assertEquals("Sin escuchar", SongStory.note(null, SongList.RUSTY, zone, today)); assertNull(SongStory.note(t["a"], SongList.TITLE, zone, today))
    }

    @Test fun fechas() {
        Lang.choose("es")
        assertEquals("Hoy", SongStory.name(today, today)); assertEquals("Ayer", SongStory.name(today.minusDays(1), today))
        assertEquals("Lunes, 14 de diciembre", SongStory.name(LocalDate.of(2026, 12, 14), today)); assertEquals("14 de marzo de 2025", SongStory.date(LocalDate.of(2025, 3, 14), today))
        assertEquals("Julio", SongStory.month(YearMonth.of(2026, 7), today)); assertEquals("Julio de 2025", SongStory.month(YearMonth.of(2025, 7), today))
        assertEquals("Hace 3 días", SongStory.ago(today.minusDays(3), today)); assertEquals("Hace un mes", SongStory.ago(today.minusDays(35), today)); assertEquals("Hace un año", SongStory.ago(today.minusDays(400), today))
    }

    @Test fun temporizador() {
        SleepTimer.setSongs(3); assertEquals(SleepTimer.State.Songs(3), SleepTimer.state.value)
        SleepTimer.songEnded(); assertEquals(SleepTimer.State.Songs(2), SleepTimer.state.value)
        SleepTimer.songEnded(); assertEquals(SleepTimer.State.EndOfSong, SleepTimer.state.value)
        SleepTimer.songEnded(); assertEquals(SleepTimer.State.EndOfSong, SleepTimer.state.value)
        SleepTimer.setMinutes(5); val before = SleepTimer.state.value; SleepTimer.songEnded(); assertEquals(before, SleepTimer.state.value)
        SleepTimer.cancel()
    }

    @Test fun porVoz() {
        for (t in listOf("para la música dentro de tres canciones", "apágate en 3 canciones", "para cuando acaben tres canciones", "pon el temporizador a tres canciones", "stop after three songs", "stop the music in 3 songs", "sleep timer 3 songs"))
            assertEquals(t, Ask(TIMER, "songs", n = 3), Voice.parse(t, false, true))
        assertEquals(Ask(TIMER, "end"), Voice.parse("para al acabar la canción", false, true))
        assertEquals(Ask(TIMER, n = 1800), Voice.parse("para la música en 30 minutos", false, true))
    }
}
