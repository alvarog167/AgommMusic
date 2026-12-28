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
    fun eligeLaAltaParaLlenarLaPantalla() {
        val master = "#EXTM3U\n" + line("avc1.64001f", 1500, "830x1106", "a") + line("avc1.640028", 2600, "1078x1438", "b") + line("avc1.640028", 3900, "1078x1438", "c") +
            line("avc1.640028", 9900, "1080x1440", "d") + line("avc1.640020", 1000, "1080x1080", "e")
        assertEquals("b", CoverMotion.pick(master, 1080, tall = true))
        assertEquals("e", CoverMotion.pick(master, 1080))
        val html = """{"videoArtwork":{"dictionary":{"motionDetailSquare":{"previewFrame":{"url":"https://x/{w}x{h}bb.{f}","width":3840},"video":"https://x/1.m3u8"}}},"tallVideoArtwork":{"dictionary":{"motionDetailTall":{"previewFrame":{"width":2048},"video":"https://x/2.m3u8"}}}}"""
        assertEquals("https://x/1.m3u8", CoverMotion.master(html, "Square"))
        assertEquals("https://x/2.m3u8", CoverMotion.master(html, "Tall"))
        assertNull(CoverMotion.master("<html></html>", "Tall"))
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
