package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

/** Los recortes de canciones: lo que se guarda y lo que no merece la pena. */
class RecortesTest {
    @Test fun recortes() {
        val total = 200_000L
        assertNull(Cuts.of("r1")); assertNull(Cuts.of(null))
        val undo = Cuts.set("r1", 20_000, 150_000, total); assertEquals(Cuts.Cut(20_000, 150_000), Cuts.of("r1")); assertNull(Cuts.of("r2"))
        undo(); assertNull(Cuts.of("r1"))
        Cuts.set("r1", 300, 150_000, total); assertEquals(Cuts.Cut(0, 150_000), Cuts.of("r1"))
        val back = Cuts.set("r1", 20_000, 199_800, total); assertEquals(Cuts.Cut(20_000, 0), Cuts.of("r1")); back(); assertEquals(Cuts.Cut(0, 150_000), Cuts.of("r1"))
        val again = Cuts.remove("r1"); assertNull(Cuts.of("r1")); again(); assertEquals(Cuts.Cut(0, 150_000), Cuts.of("r1")); Cuts.remove("r1")
        assertTrue(Cuts.fits(20_000, 150_000, total)); assertFalse("entera", Cuts.fits(100, 199_900, total)); assertFalse("casi nada", Cuts.fits(20_000, 24_000, total)); assertTrue("una cortita", Cuts.fits(2_000, 8_500, 12_000))
    }

    @Test fun fundido() {
        org.junit.Assert.assertEquals("entera, el de siempre", 12_000L, Cuts.fade(12_000, 0, 200_000)); org.junit.Assert.assertEquals("diez segundos no se pasan fundiendo", 3_333L, Cuts.fade(12_000, 60_000, 70_000)); org.junit.Assert.assertEquals(0L, Cuts.fade(5_000, 9_000, 8_000)); org.junit.Assert.assertEquals(0L, Cuts.fade(0, 0, 200_000))
    }
}
