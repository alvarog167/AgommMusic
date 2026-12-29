package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AudioCache
import com.example.mussicbrave.playback.StreamResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Al cambiar de calidad (de Wi-Fi a datos), lo que ya tiene un trozo guardado sigue con el mismo audio; lo demás, con la nueva. */
@RunWith(AndroidJUnit4::class)
class CalidadMovilTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun noMezclaDosAudios() {
        val old = StreamResolver.quality; val id = "JGwWNGJdvx8"; val other = "OPf0YbXqDm0"
        AudioCache.streaming(c); AudioCache.forget(id); AudioCache.forget(other)
        fun size(v: String): Long { StreamResolver.resolveAudioUrl(v); return StreamResolver.sizeOf(v).toLong() }
        try {
            StreamResolver.quality = 2
            val high = size(id); val otherHigh = size(other)
            AudioCache.preload(c, id)
            val end = System.currentTimeMillis() + 20_000
            while (!AudioCache.hasSome(id) && System.currentTimeMillis() < end) Thread.sleep(100)
            assertEquals("se apunta con cuál se ha empezado", high, AudioCache.keptSize(id))
            StreamResolver.quality = 0
            assertEquals("la empezada sigue con el mismo audio", high, size(id))
            assertTrue("la otra, en baja", size(other) < otherHigh / 2)
            AudioCache.cancelPreload(); Thread.sleep(500); AudioCache.forget(id); StreamResolver.quality = 1; StreamResolver.quality = 0
            val low = size(id)
            assertTrue("sin nada guardado, también en baja", low < high / 2)
            // Oída un trozo en baja y de vuelta en casa (con otra en medio: dos veces seguidas la misma no se precarga)
            AudioCache.preload(c, other); AudioCache.preload(c, id)
            val until = System.currentTimeMillis() + 20_000
            while (!AudioCache.hasSome(id) && System.currentTimeMillis() < until) Thread.sleep(100)
            AudioCache.cancelPreload(); Thread.sleep(500)
            assertEquals(low, AudioCache.keptSize(id))
            StreamResolver.quality = 2
            AudioCache.dropBelow(2, setOf(id)); assertEquals("la que suena no se toca", low, AudioCache.keptSize(id)); assertEquals(low, size(id))
            AudioCache.dropBelow(2, emptySet()); assertEquals("las demás se olvidan", 0L, AudioCache.keptSize(id)); assertEquals("y vuelven en alta", high, size(id))
        } finally { StreamResolver.quality = old; AudioCache.forget(id); AudioCache.forget(other) }
    }

    /** Con el servicio en marcha: al quitar el Wi-Fi pasa a la de los datos, y al volver, a la de siempre. */
    @Test fun cambiaAlSalirDeCasa() {
        val inst = InstrumentationRegistry.getInstrumentation()
        fun wifi(on: Boolean) = inst.uiAutomation.executeShellCommand("svc wifi " + if (on) "enable" else "disable").close()
        fun wait(what: String, q: Int) { val end = System.currentTimeMillis() + 20_000; while (StreamResolver.quality != q && System.currentTimeMillis() < end) Thread.sleep(100); assertEquals(what, q, StreamResolver.quality) }
        val p = c.getSharedPreferences(com.example.mussicbrave.playback.PlaybackService.SETTINGS_PREFS, android.content.Context.MODE_PRIVATE)
        val always = p.getInt("audio_quality", 2); val had = p.getInt("audio_quality_mobile", -1)
        p.edit().putInt("audio_quality", 2).putInt("audio_quality_mobile", 0).commit()
        val token = androidx.media3.session.SessionToken(c, android.content.ComponentName(c, com.example.mussicbrave.playback.PlaybackService::class.java))
        val player = androidx.media3.session.MediaController.Builder(c, token).buildAsync().get(20, java.util.concurrent.TimeUnit.SECONDS)
        try {
            wait("con Wi-Fi", 2)
            wifi(false); wait("con datos", 0)
            p.edit().putInt("audio_quality_mobile", 1).commit(); wait("cambiada estando con datos", 1)
            p.edit().putInt("audio_quality_mobile", -1).commit(); wait("la misma", 2)
            p.edit().putInt("audio_quality_mobile", 0).commit(); wait("otra vez en baja", 0)
            wifi(true); wait("de vuelta al Wi-Fi", 2)
        } finally {
            wifi(true); p.edit().putInt("audio_quality", always).putInt("audio_quality_mobile", had).commit()
            inst.runOnMainSync { player.release() }
        }
    }
}
