package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Test

/** El minuto de un enlace, y que el nuestro se siga leyendo con él. */
class EnlaceMinutoTest {
    @Test fun minuto() {
        fun at(s: String) = Moments.at(s)
        assertEquals(83_000L, at("https://music.gomezcloud.es/s/dQw4w9WgXcQ?t=83"))
        assertEquals(83_000L, at("agomm://s/dQw4w9WgXcQ?t=83"))
        assertEquals(83_000L, at("https://youtu.be/dQw4w9WgXcQ?si=ab12&t=83"))
        assertEquals(83_000L, at("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1m23s"))
        assertEquals(3_723_000L, at("https://youtu.be/dQw4w9WgXcQ?t=1h2m3s"))
        assertEquals(0L, at("https://music.gomezcloud.es/s/dQw4w9WgXcQ")); assertEquals(0L, at("https://youtu.be/dQw4w9WgXcQ?t=abc")); assertEquals(0L, at("https://x.es/?list=5&t="))
        assertEquals(0L, Moments.at(null))
    }

    @Test fun ida() {
        val s = Song("dQw4w9WgXcQ", "A", "B", "")
        assertEquals("https://music.gomezcloud.es/s/dQw4w9WgXcQ?t=83", SongLink.of(s, 83_400)); assertEquals("https://music.gomezcloud.es/s/dQw4w9WgXcQ", SongLink.of(s, 400))
        assertEquals(s.id, SongLink.parse(SongLink.of(s, 83_400))); assertEquals(83_000L, Moments.at(SongLink.of(s, 83_400)))
    }
}
