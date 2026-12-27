package com.example.mussicbrave

import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.AudioCache
import com.example.mussicbrave.playback.OfflineDownloads
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Una canción de SoundCloud se puede descargar entera (solo emulador, con internet). */
@RunWith(AndroidJUnit4::class)
class DescargaNubeTest {
    @Test
    fun seDescarga() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AudioCache.cloudDir = java.io.File(context.cacheDir, "soundcloud")
        val t = SoundCloud.find("lofi hip hop remix").first()
        OfflineDownloads.init(context)
        try {
            OfflineDownloads.enqueue(listOf(t.song))
            val end = System.currentTimeMillis() + 60_000
            while (!OfflineDownloads.isDownloaded(t.song.id) && System.currentTimeMillis() < end) Thread.sleep(200)
            assertTrue("descargada", OfflineDownloads.isDownloaded(t.song.id))
            val d = AudioCache.playbackFactory(context).createDataSource()
            val size = d.open(androidx.media3.datasource.DataSpec.Builder().setUri("yt:${t.song.id}").build())
            val out = java.io.File(context.cacheDir, "prueba.m4a"); out.outputStream().use { o -> val b = ByteArray(65536); while (true) { val n = d.read(b, 0, b.size); if (n < 0) break; o.write(b, 0, n) } }; d.close()
            val ms = MediaMetadataRetriever().run { setDataSource(out.path); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() }
            android.util.Log.e("DescargaNube", "${t.song.title}: $size bytes, ${ms / 1000} s de ${t.seconds}")
            out.delete()
            assertTrue("entera", kotlin.math.abs(ms / 1000 - t.seconds) <= 2)
        } finally { OfflineDownloads.remove(listOf(t.song)) }
    }
}
