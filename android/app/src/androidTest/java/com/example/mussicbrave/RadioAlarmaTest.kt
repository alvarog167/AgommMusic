package com.example.mussicbrave

import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.MusicAlarm
import com.example.mussicbrave.playback.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Despertarse con una emisora: suena ella y, si está rota, tus me gusta. Con internet de verdad; en el emulador, sin sonido. */
class RadioAlarmaTest {
    @Test fun despierta() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext
        fun <T> ui(f: () -> T): T { var r: Result<T>? = null; i.runOnMainSync { r = runCatching(f) }; return r!!.getOrThrow() }
        fun log(s: Any?) = Log.e("RadioAlarmaTest", "$s")
        fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 5) { if (ui(f)) return true; Thread.sleep(200) }; return false }
        i.uiAutomation.executeShellCommand("appops set com.example.mussicbrave SCHEDULE_EXACT_ALARM allow").close()
        ui { Stations.init(java.io.File(c.filesDir, "radio.json")) }
        val good = Station("11111111-1111-1111-1111-111111111111", "SomaFM de prueba", "https://ice1.somafm.com/groovesalad-128-mp3", "", "", "", false)
        val bad = good.copy(id = "22222222-2222-2222-2222-222222222222", name = "Emisora rota", url = "https://ice1.somafm.com/esta-no-existe-128-mp3")
        ui { Stations.know(listOf(good, bad)) }
        val db = PlaylistDatabaseHelper(c); val had = db.isSongLiked("dQw4w9WgXcQ"); if (!had) db.setLiked(Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"), true)
        for (s in listOf(good, bad)) {
            val a = MusicAlarm.upsert(c, MusicAlarm.Alarm(hour = 3, minute = 33, kind = "songs", title = s.name, songs = listOf(s.song), vibrate = false, rampSeconds = 0))
            try {
                val saved = MusicAlarm.get(c, a.id)!!; assertEquals(s.song.id, saved.songs.single().id)
                MusicAlarm.testIn(c, a.id, 2)
                assertTrue("suena la alarma", until(30) { PlaybackService.alarmRinging.value })
                assertTrue("se oye algo", until(45) { PlaybackService.live?.let { it.isPlaying && it.currentPosition > 0 && (s === good || !Stations.isOne(it.currentMediaItem?.mediaId)) } == true })
                val id = ui { PlaybackService.live!!.currentMediaItem!!.mediaId }; log("${s.name}: suena $id, detrás ${ui { PlaybackService.live!!.mediaItemCount - 1 }}")
                assertEquals(s === good, id == good.song.id)
            } finally { ui { PlaybackService.stopAlarmNow?.invoke(false) }; until(10) { !PlaybackService.alarmRinging.value }; MusicAlarm.cancelRingingNotification(c); MusicAlarm.delete(c, a.id) }
        }
        if (!had) db.setLiked(Song("dQw4w9WgXcQ", "", "", ""), false)
    }
}
