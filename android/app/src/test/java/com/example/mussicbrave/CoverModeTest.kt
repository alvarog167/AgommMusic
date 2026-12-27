package com.example.mussicbrave

import com.example.mussicbrave.ui.player.CoverMode
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverModeTest {
    @Test fun keepsTheOldSwitch() {
        assertEquals(CoverMode.CANVAS, CoverMode.of(null, before = true))
        assertEquals(CoverMode.OFF, CoverMode.of(null, before = false))
    }

    @Test fun whatYouChooseWins() {
        CoverMode.entries.forEach { assertEquals(it, CoverMode.of(it.name, before = false)) }
        assertEquals(CoverMode.CANVAS, CoverMode.of("otra", before = true))
    }
}
