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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** La música que ya está en el móvil: en el coche, y que no se cuela en lo que va a tus otros aparatos. Hacen falta dos o más archivos. */
class ArchivosCocheTest {
    @Test fun suena() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        fun log(s: Any?) = Log.e("ArchivosCocheTest", "$s")
        val mine = LocalMusic.load(c); log("${mine.size}: ${mine.joinToString { "${it.title} (${it.artist})" }}"); assumeTrue(mine.size > 1)
        assertTrue(mine.none { it.thumbnailUrl.isEmpty() })
        val b = ui { MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
        fun inside(id: String): List<MediaItem> = ui { b.getChildren(id, 0, 200, null) }.get(40, TimeUnit.SECONDS).value.orEmpty()
        val db = PlaylistDatabaseHelper(c); val heard = db.getPlayEvents().size
        val folder = inside(AutoLibrary.PLAYLISTS).first { it.mediaId == AutoLibrary.FILES }
        val songs = inside(folder.mediaId).filter { "~" !in it.mediaId }; assertEquals(mine.size, songs.size)
        ui { b.setMediaItem(MediaItem.Builder().setMediaId(songs[1].mediaId).build()); b.prepare(); b.play() }
        val t = System.currentTimeMillis(); while (!ui { b.isPlaying && b.currentPosition > 0 }) { assertTrue("suena", System.currentTimeMillis() - t < 10_000); Thread.sleep(50) }
        log("suena ${ui { b.mediaMetadata.title }} a los ${System.currentTimeMillis() - t} ms, dura ${ui { b.duration }}"); assertEquals(mine[1].title, ui { b.mediaMetadata.title }.toString())
        Thread.sleep(4000); ui { b.seekToNextMediaItem() }; Thread.sleep(1500); assertTrue("la siguiente", ui { b.isPlaying || !b.hasNextMediaItem() })
        // Nada de esto va a la cuenta
        assertEquals(heard, db.getPlayEvents().size); assertFalse(db.toggleLikeSong(mine[0])); assertFalse(db.isSongLiked(mine[0].id)); assertTrue(db.getRecentHistory(50).none { LocalMusic.isOne(it.id) })
        val list = db.getAllPlaylists().first().id; val n = db.getSongsForPlaylist(list).size; db.addSongsToPlaylist(list, mine); db.addSongToPlaylist(list, mine[0]); assertEquals(n, db.getSongsForPlaylist(list).size)
        ui { b.pause(); b.release() }
    }
}
