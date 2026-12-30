package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AutoLibrary
import com.example.mussicbrave.playback.CarArt
import com.example.mussicbrave.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** La radio en Android Auto: la carpeta, sus apartados, una emisora tocada y otra pedida por voz. Con internet de verdad. */
class RadioCocheTest {
    @Test fun suena() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        fun log(s: Any?) = Log.e("RadioCocheTest", "$s")
        val b = ui { MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
        fun inside(id: String): List<MediaItem> = ui { b.getChildren(id, 0, 200, null) }.get(40, TimeUnit.SECONDS).value.orEmpty()
        fun playing(s: Int = 20): Boolean { repeat(s * 5) { if (ui { b.isPlaying && b.currentPosition > 0 }) return true; Thread.sleep(200) }; return false }
        val folder = inside(AutoLibrary.PLAYLISTS).last(); assertEquals(AutoLibrary.RADIO, folder.mediaId)
        val all = inside(folder.mediaId); val groups = all.map { it.mediaMetadata.extras?.getString("android.media.browse.CONTENT_STYLE_GROUP_TITLE_HINT") }
        log("${all.size} emisoras · ${groups.distinct()} · " + all.take(8).joinToString { "${it.mediaMetadata.title} (${it.mediaMetadata.subtitle})" })
        assertTrue(all.size > 10 && all.all { it.mediaMetadata.isPlayable == true }); assertEquals("cada apartado, seguido", groups.distinct().size, groups.zipWithNext().count { it.first != it.second } + 1)
        val one = all[all.size - 5]; val t = System.currentTimeMillis()
        ui { b.setMediaItem(MediaItem.Builder().setMediaId(one.mediaId).build()); b.prepare(); b.play() }
        assertTrue("suena la tocada", playing()); log("suena ${ui { b.mediaMetadata.title }} a los ${System.currentTimeMillis() - t} ms, de ${ui { b.mediaItemCount }}")
        assertTrue(Stations.known(ui { b.currentMediaItem!!.mediaId })?.name == one.mediaMetadata.title.toString())
        val home = inside(AutoLibrary.FOR_YOU).filter { it.mediaId.startsWith(AutoLibrary.RADIO) }; log("en la portada: ${home.map { it.mediaMetadata.title }}"); assertTrue(home.size >= 2)
        ui { b.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("la radio los 40").build()).build()); b.prepare(); b.play() }
        Thread.sleep(3000); assertTrue("suena la pedida", playing()); val said = ui { Stations.known(b.currentMediaItem!!.mediaId)?.name }; log("por voz: $said"); assertTrue(Voice.plain(said.orEmpty()).replace(" ", "").startsWith("los40"))
        for ((n, u) in listOf("nombre" to CarArt.station("Cadena SER Madrid"), "sola" to CarArt.station(), "larga" to CarArt.station("SomaFM Groove Salad Classic"))) {
            val bytes = c.contentResolver.openInputStream(u)!!.use { it.readBytes() }; log("portada $n: ${bytes.size}"); assertTrue(bytes.size > 3000)
            java.io.File(c.filesDir, "radio-$n.jpg").writeBytes(bytes)
        }
        ui { b.pause(); b.release() }
    }
}
