package com.example.mussicbrave

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.ui.StatsSheet
import com.example.mussicbrave.ui.YearStory
import com.example.mussicbrave.ui.theme.SpotifyTheme
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** Fotos de «Tu resumen» y «Tu año» con datos inventados, en una base de datos aparte (solo emulador). -e que s,0,1… */
@RunWith(AndroidJUnit4::class)
class AnoTest {
    private fun sh(cmd: String) = ParcelFileDescriptor.AutoCloseInputStream(InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(cmd)).use { it.readBytes() }

    /** El mismo contexto, pero con la base de datos en otro archivo. */
    private class Apart(c: Context) : ContextWrapper(c) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = super.getDatabasePath("prueba_$name")!!
        override fun openOrCreateDatabase(name: String, mode: Int, f: SQLiteDatabase.CursorFactory?) = super.openOrCreateDatabase("prueba_$name", mode, f)!!
        override fun openOrCreateDatabase(name: String, mode: Int, f: SQLiteDatabase.CursorFactory?, e: DatabaseErrorHandler?) = super.openOrCreateDatabase("prueba_$name", mode, f, e)!!
    }

    @Test
    fun fotos() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase("prueba_mussicbrave_v2.db")
        fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
        val songs = listOf(s("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd"), s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee"), s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), s("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"),
            s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson, Bruno Mars"), s("hT_nvWreIhg", "Counting Stars", "OneRepublic"), s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), s("09R8_2nJtjg", "Sugar", "Maroon 5"),
            s("RgKAFK5djSk", "See You Again", "Wiz Khalifa"), s("CevxZvSJLk8", "Roar", "Katy Perry"), s("YQHsXMglC9A", "Hello", "Adele"), s("60ItHLz5WEA", "Faded", "Alan Walker"))
        val rnd = java.util.Random(7); val now = System.currentTimeMillis(); val y = TasteEngine.currentYear()
        val plays = listOf(y - 2 to 300, y - 1 to 1500, y to 2600).flatMap { (year, n) -> (0 until n).map {
            PlayEvent(songs[(Math.abs(rnd.nextGaussian()) * 4).toInt().coerceAtMost(11)], LocalDate.of(year, if (rnd.nextInt(4) == 0) 11 else 1 + rnd.nextInt(12), 1 + rnd.nextInt(28))
                .atTime(if (rnd.nextInt(3) > 0) 18 + rnd.nextInt(6) else rnd.nextInt(24), rnd.nextInt(60)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 150_000L + rnd.nextInt(90_000), 0L, false)
        } }.filter { it.timestamp < now }
        val db = PlaylistDatabaseHelper(Apart(context)); db.addPcPlays(plays)
        check(db.getPlayEvents(0L, 100_000).size > 3000)
        val recap = TasteEngine.yearRecap(y, plays)
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            (InstrumentationRegistry.getArguments().getString("que") ?: "s,0,1,2,3,4,5,6,7,8").split(",").forEach { p ->
                sc.onActivity { a -> a.setContent { SpotifyTheme { key(p) { if (p.startsWith("s")) StatsSheet(db, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, onDismiss = {}) else YearStory(recap, plays, p.toInt(), { _, _, _ -> }, {}) } } } }
                Thread.sleep(if (p.startsWith("s")) 7000 else 3800)
                if (p == "sb") { repeat(3) { sh("input swipe 500 1500 500 500 250"); Thread.sleep(500) }; Thread.sleep(700) }
                sh("screencap -p /data/local/tmp/f/ano-${InstrumentationRegistry.getArguments().getString("n") ?: ""}$p.png")
            }
        }
        db.close(); context.deleteDatabase("prueba_mussicbrave_v2.db")
    }
}
