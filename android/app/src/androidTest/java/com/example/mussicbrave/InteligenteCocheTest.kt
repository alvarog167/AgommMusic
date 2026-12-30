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

/** Una playlist inteligente en el coche: sale entre las tuyas, suena la que tocas y también por voz. Con música ya escuchada. */
class InteligenteCocheTest {
    @Test fun suena() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        fun log(s: Any?) = Log.e("InteligenteCocheTest", "$s")
        val rule = Smart.new("Prueba del coche").copy(from = Smart.HEARD, most = 25); ui { Smart.save(rule) }
        try {
            val b = ui { MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
            fun inside(id: String): List<MediaItem> = ui { b.getChildren(id, 0, 200, null) }.get(40, TimeUnit.SECONDS).value.orEmpty()
            fun playing(): Boolean { repeat(100) { if (ui { b.isPlaying && b.currentPosition > 0 }) return true; Thread.sleep(200) }; return false }
            val folder = inside(AutoLibrary.PLAYLISTS).first { it.mediaMetadata.title.toString() == rule.name }
            assertTrue((c.contentResolver.openInputStream(folder.mediaMetadata.artworkUri!!)!!.use { it.readBytes() }).size > 2000)
            val all = inside(folder.mediaId); log("${all.size}: " + all.joinToString { "${it.mediaMetadata.title}" })
            val songs = all.filter { it.mediaMetadata.isPlayable == true && "|" in it.mediaId && "~" !in it.mediaId }; val one = songs[2]
            ui { b.setMediaItem(MediaItem.Builder().setMediaId(one.mediaId).build()); b.prepare(); b.play() }
            assertTrue("suena", playing()); assertEquals(one.mediaMetadata.title.toString(), ui { b.mediaMetadata.title }.toString()); assertEquals(songs.size, ui { b.mediaItemCount }); log("suena ${one.mediaMetadata.title}")
            ui { b.setMediaItem(MediaItem.Builder().setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery("mi playlist prueba del coche").build()).build()); b.prepare(); b.play() }
            Thread.sleep(3000); assertTrue("suena la pedida", playing()); log("por voz: ${ui { b.mediaMetadata.title }} de ${ui { b.mediaItemCount }}"); assertTrue(ui { b.mediaItemCount } >= songs.size)
            ui { b.pause(); b.release() }
        } finally { ui { Smart.remove(rule.id) }; Thread.sleep(1500) /* se guarda al segundo */ }
    }
}
