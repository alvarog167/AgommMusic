package com.example.mussicbrave.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CoverMotionTest {
    private fun line(codec: String, rate: Int, size: String, uri: String) = "#EXT-X-STREAM-INF:AVERAGE-BANDWIDTH=$rate,BANDWIDTH=9,VIDEO-RANGE=SDR,CODECS=\"$codec\",RESOLUTION=$size\n$uri\n"

    @Test
    fun eligeLaCuadradaQueCabe() {
        val master = "#EXTM3U\n#EXT-X-I-FRAME-STREAM-INF:CODECS=\"avc1\",RESOLUTION=768x768,URI=\"no\"\n" + line("avc1.64001f", 300, "360x360", "a") + line("avc1.64001f", 2000, "768x768", "b") +
            line("avc1.64001f", 1500, "768x768", "c") + line("hvc1.2", 900, "768x768", "d") + line("avc1.640020", 4000, "1080x1080", "e") + line("avc1.64001f", 10, "664x886", "f")
        assertEquals("c", CoverMotion.pick(master))
        assertNull(CoverMotion.pick("#EXTM3U"))
    }

    @Test
    fun comparaNombresDeDisco() {
        assertEquals(CoverMotion.plain("Nadie Sabe Lo Que Va a Pasar Mañana"), CoverMotion.plain("nadie sabe lo que va a pasar mañana"))
        assertEquals(CoverMotion.plain("DÁKITI"), CoverMotion.plain("Dakiti - Single"))
    }

    private fun box(name: String, body: ByteArray) = java.nio.ByteBuffer.allocate(8 + body.size).putInt(8 + body.size).put(name.toByteArray()).put(body).array()
    private fun piece(time: Long) = box("moof", box("mfhd", ByteArray(8)) + box("traf", box("tfdt", java.nio.ByteBuffer.allocate(12).putInt(1 shl 24).putLong(time).array()))) + box("mdat", ByteArray(5))

    @Test
    fun elVideoEmpiezaEnCero() {
        val head = box("ftyp", ByteArray(4))
        val data = head + piece(24_000) + piece(31_200)
        CoverMotion.fromZero(data)
        org.junit.Assert.assertArrayEquals(head + piece(0) + piece(7_200), data)
    }
}
