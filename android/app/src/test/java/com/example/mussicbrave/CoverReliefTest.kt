package com.example.mussicbrave.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CoverReliefTest {
    private val n = CoverRelief.SMALL; private val m = CoverRelief.MESH + 1
    /** Un cuadrado rojo en el centro de un fondo azul. */
    private val simple = IntArray(n * n) { val x = it % n; val y = it / n; if (x in 20..43 && y in 20..50) 0xFFFF2020.toInt() else 0xFF2030A0.toInt() }
    private val noise = java.util.Random(3).let { r -> IntArray(n * n) { r.nextInt() or (0xFF shl 24) } }

    @Test
    fun loDelCentroVaDelante() {
        val r = CoverRelief.of(simple)
        assertTrue(r.depth[m * (m / 2) + m / 2] > 0.8f)
        assertTrue(r.depth[m * 2 + 2] < 0.2f)
    }

    @Test
    fun losBordesNoSeMuevenYNadaSeDobla() {
        val out = FloatArray(CoverRelief.POINTS)
        for (r in listOf(CoverRelief.of(simple), CoverRelief.of(noise), CoverRelief.of(IntArray(n * n)), CoverRelief.of(simple, listOf(Triple(0.3f, 0.3f, 0.2f))))) for (step in 0..600) {
            r.place(step * 0.1f, 1f, out)
            for (row in 0 until m) for (col in 0 until m) {
                val k = (row * m + col) * 2
                if (row == 0 || col == 0 || row == m - 1 || col == m - 1) { assertEquals(col / (m - 1f), out[k], 1e-4f); assertEquals(row / (m - 1f), out[k + 1], 1e-4f) }
                if (col > 0) assertTrue("se dobla", out[k] > out[k - 2])
                if (row > 0) assertTrue("se dobla", out[k + 1] > out[k + 1 - m * 2])
            }
        }
    }

    @Test
    fun seNotaYEmpiezaQuieta() {
        val r = CoverRelief.of(simple); val out = FloatArray(CoverRelief.POINTS); val k = (m * (m / 2 - 5) + m / 2) * 2
        r.place(0f, 1f, out); assertEquals(0.5f, out[k], 1e-4f)
        val xs = (15..150).map { r.place(it * 0.1f, 1f, out); out[k] }
        assertTrue("se mueve ${xs.max() - xs.min()}", abs(xs.max() - xs.min()) > 0.05f)
    }
}
