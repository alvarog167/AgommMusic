package com.example.mussicbrave

import android.app.NotificationManager
import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.WeekNotice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** El aviso de «Tu semana» sale una vez, con las escuchas inventadas del emulador. */
class SemanaAvisoTest {
    @Test fun sale() {
        val i = InstrumentationRegistry.getInstrumentation(); val c = i.targetContext; val nm = c.getSystemService(NotificationManager::class.java)
        i.uiAutomation.grantRuntimePermission(c.packageName, "android.permission.POST_NOTIFICATIONS"); nm.cancel(4732)
        val monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)); val zone = ZoneId.systemDefault()
        // Media hora larga la semana pasada, y se quita al acabar
        val db = PlaylistDatabaseHelper(c).writableDatabase; val at = monday.minusDays(3).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val had = db.rawQuery("SELECT COUNT(*) FROM play_events", null).use { it.moveToFirst(); it.getInt(0) }
        val s = PlaylistDatabaseHelper(c).getPlayEvents(0L, 1)[0].song
        repeat(12) { n -> db.execSQL("INSERT INTO play_events (song_id,title,artist,thumbnail_url,timestamp,listened_ms,duration_ms,skipped) SELECT song_id,title,artist,thumbnail_url,?,187655,duration_ms,0 FROM play_events WHERE song_id=? LIMIT 1", arrayOf<Any>(at + n * 200_000L, s.id)) }
        try {
            c.getSharedPreferences("week_news", Context.MODE_PRIVATE).edit().clear().commit()
            val now = monday.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
            WeekNotice.check(c, now); Thread.sleep(800)
            val n = nm.activeNotifications.firstOrNull { it.id == 4732 }; assertNotNull(n)
            Log.e("SemanaAvisoTest", "${n!!.notification.extras.getString("android.title")} · ${n.notification.extras.getCharSequence("android.bigText")}")
            nm.cancel(4732); Thread.sleep(300); WeekNotice.check(c, now); Thread.sleep(500)
            assertEquals(0, nm.activeNotifications.count { it.id == 4732 }) // una vez por semana
            c.getSharedPreferences("week_news", Context.MODE_PRIVATE).edit().clear().commit(); WeekNotice.check(c, now); Thread.sleep(InstrumentationRegistry.getArguments().getString("espera", "300").toLong())
        } finally { db.delete("play_events", "listened_ms=187655", null); assertEquals(had, db.rawQuery("SELECT COUNT(*) FROM play_events", null).use { it.moveToFirst(); it.getInt(0) }) }
    }
}
