package com.example.mussicbrave

import android.content.ComponentName
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AutoLibrary
import com.example.mussicbrave.playback.PlaybackService
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Android Auto enseña «Hace un año» entre lo tuyo y dentro están sus canciones. Con las escuchas inventadas del emulador. */
class CocheRecuerdoTest {
    @Test fun sale() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        val b = ui { MediaBrowser.Builder(c, SessionToken(c, ComponentName(c, PlaybackService::class.java))).buildAsync() }.get(20, TimeUnit.SECONDS)
        fun inside(id: String): List<MediaItem> = ui { b.getChildren(id, 0, 200, null) }.get(40, TimeUnit.SECONDS).value.orEmpty()
        val root = ui { b.getLibraryRoot(null) }.get(20, TimeUnit.SECONDS).value!!.mediaId
        val tabs = inside(root); val all = tabs.flatMap { inside(it.mediaId) }
        Log.e("CocheRecuerdoTest", "pestañas ${tabs.map { it.mediaMetadata.title }} · " + all.joinToString { "${it.mediaId}=${it.mediaMetadata.title}" }.take(900))
        val it = all.first { m -> m.mediaId == AutoLibrary.MEMORY }; val songs = inside(it.mediaId)
        Log.e("CocheRecuerdoTest", "${it.mediaMetadata.title} · ${it.mediaMetadata.subtitle ?: it.mediaMetadata.artist} · ${songs.size}")
        assertTrue(songs.size >= 9) // barajar y sus ocho canciones
        ui { b.release() }
    }
}
