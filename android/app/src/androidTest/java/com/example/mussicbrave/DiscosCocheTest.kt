package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AutoLibrary
import com.example.mussicbrave.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Los álbumes guardados en el coche: salen con su portada y suenan, los hayas guardado en el móvil (OLAK…) o en el PC (MPRE…). */
class DiscosCocheTest {
    @Test fun suenan() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        fun log(s: Any?) = Log.e("DiscosCocheTest", "$s")
        val cover = "https://i.ytimg.com/vi/5g2hT4GmAGU/hqdefault.jpg"
        val two = listOf(Discs.Disc("OLAK5uy_l10dy9J2aG58Uq2IwlW86QwUy2JorlcQc", "Prueba del móvil", "ROSALÍA", cover), Discs.Disc("MPREb_YeI8d1Vpryw", "Prueba del PC", "Quevedo", cover))
        ui { two.forEach(Discs::save) }
        try {
            val b = ui { MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
            fun inside(id: String): List<MediaItem> = ui { b.getChildren(id, 0, 200, null) }.get(40, TimeUnit.SECONDS).value.orEmpty()
            fun playing(): Boolean { repeat(100) { if (ui { b.isPlaying && b.currentPosition > 0 }) return true; Thread.sleep(200) }; return false }
            two.forEach { d ->
                val folder = inside(AutoLibrary.PLAYLISTS).first { it.mediaMetadata.title.toString() == d.name }
                assertTrue((c.contentResolver.openInputStream(folder.mediaMetadata.artworkUri!!)!!.use { it.readBytes() }).size > 2000)
                val songs = inside(folder.mediaId).filter { it.mediaMetadata.isPlayable == true && "|" in it.mediaId && "~" !in it.mediaId }; log("${d.name}: ${songs.size}"); val one = songs.first()
                ui { b.setMediaItem(MediaItem.Builder().setMediaId(one.mediaId).build()); b.prepare(); b.play() }; Thread.sleep(1500)
                assertTrue("suena", playing()); assertEquals(one.mediaMetadata.title.toString(), ui { b.mediaMetadata.title }.toString()); assertTrue(ui { b.mediaItemCount } >= songs.size); log("suena ${one.mediaMetadata.title}")
            }
            ui { b.pause(); b.release() }
        } finally { ui { two.forEach(Discs::remove) }; Thread.sleep(1500) /* se guarda al segundo */ }
    }
}
