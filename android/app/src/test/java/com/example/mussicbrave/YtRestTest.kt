package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

/** El respiro que pide YouTube: 1, 3, 10 y 30 minutos, y a cero en cuanto contesta bien. */
class YtRestTest {
    @Test fun cadaVezMasLargo() {
        YtRest.fine(); var t = 1_000_000_000L
        assertFalse(YtRest.resting(t)); assertNull(YtRest.why(t))
        for (min in listOf(1, 3, 10, 30, 30)) {
            repeat(5) { YtRest.refused(t + it) } // varias a la vez cuentan como una
            assertTrue(YtRest.resting(t + min * 60_000L - 1)); assertFalse(YtRest.resting(t + min * 60_000L))
            assertTrue(YtRest.why(t)!!.contains(if (min == 1) "un minuto" else "$min minutos"))
            t += min * 60_000L
        }
        YtRest.fine(); YtRest.refused(t); assertFalse(YtRest.resting(t + 60_000)); YtRest.fine()
    }
}
