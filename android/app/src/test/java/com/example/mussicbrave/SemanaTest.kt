package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** «Tu semana»: cuándo se avisa y qué se cuenta. */
class SemanaTest {
    private val z = ZoneId.of("Europe/Madrid")
    private fun at(d: Int, h: Int, month: Int = 12) = LocalDateTime.of(2026, month, d, h, 0).atZone(z).toInstant().toEpochMilli()
    private fun play(title: String, by: String, t: Long, min: Int = 4) = SongStory.Play(Song(title, title, by, ""), t, min * 60_000L)

    @Test fun cuando() { // el 28 de diciembre de 2026 es lunes
        assertEquals("2026-12-28", WeekNews.due(at(28, 10), null, z)); assertEquals("2026-12-28", WeekNews.due(at(30, 20), "2026-12-21", z))
        assertNull(WeekNews.due(at(28, 3), null, z)); assertNull(WeekNews.due(at(29, 10), "2026-12-28", z)); assertNull(WeekNews.due(at(31, 10), null, z)); assertNull(WeekNews.due(at(27, 10), null, z))
        assertEquals(at(14, 0), WeekNews.since(at(28, 10), z))
    }

    @Test fun queCuenta() {
        val now = at(28, 10)
        val before = (0 until 10).map { play("Vieja", "Alguien", at(15 + it % 6, 12)) } // 40 min
        val week = (0 until 7).map { play("Numb", "Linkin Park", at(21 + it, 20)) } + (0 until 5).map { play("Creep $it", "Radiohead, Otro", at(22, 10 + it)) } + play("De hoy", "Nadie", at(28, 8), 100)
        val (title, text) = WeekNews.tell(before + week, now, { it.title }, z)!!
        assertTrue(title, "48" in title); assertTrue(text, "20 %" in text || "20%" in text); assertTrue(text, "Numb" in text && "7" in text && "Linkin Park" in text && "Nadie" !in text)
        assertTrue(text, "ni un día" in text || "not one day" in text)
        assertNull(WeekNews.tell(before, now, { it.title }, z)); assertNull(WeekNews.tell(emptyList(), now, { it.title }, z))
        assertTrue("más que" !in WeekNews.tell(week, now, { it.title }, z)!!.second) // sin semana de antes no se compara
    }

    /** La semana del cambio de hora dura una hora más, y no se pierde nada. */
    @Test fun cambioDeHora() {
        val now = at(26, 10, 10); val l = (0 until 12).map { play("A", "B", at(25, 22, 10)) }
        assertTrue("48" in WeekNews.tell(l, now, { it.title }, z)!!.first)
    }
}
