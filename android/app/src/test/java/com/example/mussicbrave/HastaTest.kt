package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** El temporizador por la hora. */
class HastaTest {
    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(h: Int, m: Int, d: Int = 30) = ZonedDateTime.of(2026, 12, d, h, m, 0, 0, zone)
    private fun hm(ms: Long) = Until.label(ms, zone)

    @Test fun opciones() {
        assertEquals(listOf("23:30", "0:00", "0:30"), Until.choices(3, at(23, 5)).map(::hm)); assertEquals("la que está al caer, no", listOf("0:00", "0:30", "1:00"), Until.choices(3, at(23, 25)).map(::hm))
        assertEquals("23:30", hm(Until.choices(3, at(23, 20)).first())); assertTrue(Until.choices(3, at(23, 25)).all { it > at(23, 25).toInstant().toEpochMilli() })
    }

    @Test fun laQueLlegueAntes() {
        assertEquals("23:30", hm(Until.next(11 * 60 + 30, false, at(22, 0)))); assertEquals("0:00", hm(Until.next(12 * 60, false, at(22, 0)))); assertEquals("1:00", hm(Until.next(60, false, at(23, 0))))
        assertEquals(at(8, 0, 31).toInstant().toEpochMilli(), Until.next(8 * 60, true, at(22, 0))); assertEquals("18:00", hm(Until.next(18 * 60, true, at(17, 0))))
    }

    @Test fun hablando() {
        fun ask(t: String) = Voice.parse(t, false, true)
        fun a(n: Int, sure: Boolean = false) = Ask(Ask.Kind.TIMER, "at", n = n, last = sure)
        for ((t, w) in listOf("para la música a las once y media" to a(690), "apaga la música a las 12" to a(720), "apágate a la una" to a(60), "pon el temporizador a las once de la noche" to a(1380, true), "temporizador hasta las 12 y media" to a(750), "deja la música hasta las once" to a(660),
            "pon música hasta la una" to a(60), "apágate a medianoche" to a(0, true), "stop the music at eleven" to a(660), "keep playing until midnight" to a(0, true), "que suene hasta las 10" to a(600))) assertEquals(t, w, ask(t))
        for (t in listOf("para la música en 30 minutos", "para a las tres canciones", "pon la alarma a las ocho", "despiértame a las siete", "pon Hasta que me olvides", "pon hasta la raíz")) assertNotEquals(t, "at", ask(t)?.takeIf { it.kind == Ask.Kind.TIMER }?.what)
    }
}
