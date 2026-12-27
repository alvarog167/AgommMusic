package com.example.mussicbrave

import com.example.mussicbrave.playback.shuffledTurns
import com.example.mussicbrave.playback.turnsAfterAdding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColaTurnosTest {
    private val ids = ('a'..'j').map { it.toString() }

    @Test fun elAleatorioNoSeDejaNinguna() = repeat(200) {
        val t = shuffledTurns(ids, 4, emptySet())
        assertEquals(4, t.first())
        assertEquals(ids.indices.toSet(), t.toSet())
    }

    @Test fun loYaEscuchadoNoVuelve() {
        val t = shuffledTurns(ids, 3, setOf("a", "b", "d"))
        assertEquals(listOf(0, 1, 3), t.take(3))
        assertEquals(10, t.toSet().size)
    }

    @Test fun aContinuacionVaLaSiguiente() {
        val t = turnsAfterAdding(listOf(2, 0, 3, 1), now = 0, at = 1, count = 2, first = true, mixed = false)
        // La 2 pasa a ser la 4, la 3 la 5 y la 1 la 3
        assertEquals(listOf(4, 0, 1, 2, 5, 3), t)
    }

    @Test fun alFinalVaLaUltima() = assertEquals(listOf(2, 0, 3, 1, 4), turnsAfterAdding(listOf(2, 0, 3, 1), 3, 4, 1, first = false, mixed = false))

    @Test fun repartidasSoloEntreLasQueQuedan() = repeat(200) {
        val t = turnsAfterAdding(listOf(2, 0, 3, 1), 0, 4, 3, first = false, mixed = true)
        assertEquals(listOf(2, 0), t.take(2)); assertEquals(7, t.toSet().size)
        assertTrue(t.indexOf(3) < t.indexOf(1))
    }
}
