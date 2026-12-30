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
        val news = all.first { it.mediaId == AutoLibrary.TOPIC_PREFIX + "news" }; val inNews = inside(news.mediaId); log("noticias: ${inNews.size} · ${inNews.take(6).map { it.mediaMetadata.title }}"); assertTrue(inNews.size > 5 && inNews.all { it.mediaMetadata.isPlayable == true })
        assertTrue(all.size > 10); assertEquals("cada apartado, seguido", groups.distinct().size, groups.zipWithNext().count { it.first != it.second } + 1)
        val one = all[all.size - 5]; val t = System.currentTimeMillis()
        ui { b.setMediaItem(MediaItem.Builder().setMediaId(one.mediaId).build()); b.prepare(); b.play() }
        assertTrue("suena la tocada", playing()); log("suena ${ui { b.mediaMetadata.title }} a los ${System.currentTimeMillis() - t} ms, de ${ui { b.mediaItemCount }}")
        assertTrue(Stations.known(ui { b.currentMediaItem!!.mediaId })?.name == one.mediaMetadata.title.toString())
        ui { b.setMediaItem(MediaItem.Builder().setMediaId(inNews[1].mediaId).build()); b.prepare(); b.play() }
        Thread.sleep(1500); assertTrue("suena la de noticias", playing()); assertEquals(inNews[1].mediaMetadata.title.toString(), ui { b.mediaMetadata.title }.toString()); assertEquals(inNews.size, ui { b.mediaItemCount })
        val home = inside(AutoLibrary.FOR_YOU).filter { it.mediaId.startsWith(AutoLibrary.RADIO) }; log("en la portada: ${home.map { it.mediaMetadata.title }}"); assertTrue(home.size >= 2)
        ui { b.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("la radio los 40").build()).build()); b.prepare(); b.play() }
        Thread.sleep(3000); assertTrue("suena la pedida", playing()); val said = ui { Stations.known(b.currentMediaItem!!.mediaId)?.name }; log("por voz: $said"); assertTrue(Voice.plain(said.orEmpty()).replace(" ", "").startsWith("los40"))
        for ((n, u) in listOf("nombre" to CarArt.station("Cadena SER Madrid"), "sola" to CarArt.station(), "larga" to CarArt.station("SomaFM Groove Salad Classic"))) {
            val bytes = c.contentResolver.openInputStream(u)!!.use { it.readBytes() }; log("portada $n: ${bytes.size}"); assertTrue(bytes.size > 3000)
            java.io.File(c.filesDir, "radio-$n.jpg").writeBytes(bytes)
        }
        // La burbuja del asistente, en la portada mientras escucha
        val before = ui { b.mediaMetadata.artworkUri }
        for (m in listOf("listens", "thinks", "talks")) c.contentResolver.openInputStream(CarArt.bubble(m))!!.use { it.readBytes() }.let { assertTrue(it.size > 5000); java.io.File(c.filesDir, "burbuja-$m.jpg").writeBytes(it) }
        log("portada de antes: $before")
        ui { b.pause(); b.release() }
    }
}

/** Lo que recibe el coche mientras se habla con el asistente: el texto y, de portada, la burbuja ya pintada. */
class BurbujaCocheTest {
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    @Test fun saleYSeVa() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        val exo = ui { androidx.media3.exoplayer.ExoPlayer.Builder(c).build() }; val shown = ui { com.example.mussicbrave.playback.CarPlayer(exo) }
        val session = ui { androidx.media3.session.MediaSession.Builder(c, shown).setId("burbuja").build() }
        ui { exo.setMediaItem(MediaItem.Builder().setMediaId("x").setUri("asset:///nada.mp3").setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle("Una canción").setArtist("Alguien").setArtworkUri(CarArt.liked()).build()).build()) }
        val car = ui { android.media.session.MediaController(c, session.platformToken) }
        fun title() = ui { car.metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE) }
        fun art() = ui { car.metadata?.let { m -> listOf(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, android.media.MediaMetadata.METADATA_KEY_ART, android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON).firstNotNullOfOrNull { m.getBitmap(it) } } }
        fun link() = ui { car.metadata?.let { m -> listOf(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART_URI, android.media.MediaMetadata.METADATA_KEY_ART_URI, android.media.MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI).firstNotNullOfOrNull { m.getString(it) } } }
        fun middle(b: android.graphics.Bitmap) = b.getPixel(b.width / 2, b.height * 11 / 100)
        fun wait(what: String, ok: () -> Boolean): Long { val t = System.currentTimeMillis(); while (!ok()) { assertTrue(what, System.currentTimeMillis() - t < 8000); Thread.sleep(20) }; return System.currentTimeMillis() - t }
        wait("la canción") { title() == "Una canción" && art() != null }; val cover = middle(art()!!)
        for (mood in listOf("listens", "thinks", "talks")) {
            ui { shown.note("Te escucho…", "Pide música", CarArt.bubble(mood)) }
            val ms = wait("la burbuja $mood") { title() == "Te escucho…" && link()?.contains(mood) == true && art()?.let { middle(it) != cover } == true }
            Log.e("RadioCocheTest", "burbuja $mood en $ms ms, ${art()!!.width} px")
        }
        ui { shown.note(null) }; Log.e("RadioCocheTest", "vuelve la canción en ${wait("vuelve") { title() == "Una canción" && art()?.let { middle(it) == cover } == true }} ms")
        ui { session.release(); exo.release() }
    }
}
