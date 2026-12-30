package com.example.mussicbrave

import android.media.MediaMetadataRetriever
import android.media.RingtoneManager
import android.provider.MediaStore
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.Ringtone
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** El tono de llamada, con una canción de verdad (necesita internet). Deja el tono del móvil como estaba. */
class TonoTest {
    @Test fun tono() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val was = RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE)
        val song = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "")
        for (part in listOf(60_000L..75_000L, null)) {
            val uri = Ringtone.build(c, song, part) ?: return@runBlocking fail("no se ha creado")
            try {
                val m = MediaMetadataRetriever().apply { setDataSource(c, uri) }
                val ms = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); m.release()
                c.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.IS_RINGTONE, MediaStore.Audio.Media.RELATIVE_PATH, MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)!!.use {
                    assertTrue(it.moveToFirst()); Log.w("TonoTest", "$part → $ms ms, tono=${it.getInt(0)}, ${it.getString(1)}${it.getString(2)}"); assertEquals(1, it.getInt(0))
                }
                if (part != null) assertTrue("dura $ms", ms in 14_500..15_500) else assertTrue("dura $ms", ms in 22_000..39_000)
                // Que se pueda tocar de verdad
                val r = RingtoneManager.getRingtone(c, uri); r.volume = 0f; r.play(); Thread.sleep(700); assertTrue(r.isPlaying); r.stop()
                Log.w("TonoTest", "permiso=" + Ringtone.use(c, uri) + " puesto=" + (RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE)?.lastPathSegment == uri.lastPathSegment))
            } finally { c.contentResolver.delete(uri, null, null); runCatching { RingtoneManager.setActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE, was) } }
        }
    }
}
