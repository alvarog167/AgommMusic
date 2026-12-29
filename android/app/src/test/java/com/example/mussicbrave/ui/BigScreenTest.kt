package com.example.mussicbrave.ui

import org.junit.Assert.*
import org.junit.Test

class BigScreenTest {
    @Test fun moviles() {
        assertFalse(isBig(411, 914)); assertFalse("un móvil tumbado", isBig(914, 411)); assertFalse(isBig(320, 640))
        assertEquals(3, columnsFor(411, 914, 3, 160)); assertEquals(1, columnsFor(914, 411, 1, 340))
    }

    @Test fun tabletsYPlegables() {
        assertTrue(isBig(800, 1280)); assertTrue(isBig(1280, 800)); assertTrue("plegable abierto", isBig(673, 841))
        assertEquals(2, columnsFor(1280, 800, 1, 340).coerceAtMost(2)); assertEquals(7, columnsFor(1280, 800, 3, 160))
        assertEquals("nunca menos que en el móvil", 3, columnsFor(600, 960, 3, 160)); assertEquals(1, columnsFor(673, 841, 1, 340))
    }
}
