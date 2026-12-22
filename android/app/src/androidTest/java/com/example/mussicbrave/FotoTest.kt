package com.example.mussicbrave

import android.content.ComponentName
import android.content.ContentValues
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.ui.MussicApp
import com.example.mussicbrave.ui.theme.SpotifyTheme
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/** Recorre la app de verdad en el emulador, con datos inventados, y saca fotos de cada pantalla. */
@RunWith(AndroidJUnit4::class)
class FotoTest {
    private val auto = InstrumentationRegistry.getInstrumentation().uiAutomation
    private fun sh(cmd: String): String = ParcelFileDescriptor.AutoCloseInputStream(auto.executeShellCommand(cmd)).use { it.readBytes().decodeToString() }
    private fun log(s: String) = Log.e("FotoTest", s)

    private fun find(n: AccessibilityNodeInfo?, text: String): AccessibilityNodeInfo? {
        n ?: return null
        if ((n.text?.toString().equals(text, true) || n.contentDescription?.toString().equals(text, true)) && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) find(n.getChild(i), text)?.let { return it }
        return null
    }

    // Sin esperar a que la pantalla esté quieta: con música sonando no lo está nunca
    private fun ui(block: () -> Unit) { android.os.Handler(android.os.Looper.getMainLooper()).post(block) }

    private fun all(n: AccessibilityNodeInfo?): List<String> {
        n ?: return emptyList()
        return listOfNotNull(n.text?.toString(), n.contentDescription?.toString()) + (0 until n.childCount).flatMap { all(n.getChild(it)) }
    }

    private fun seed(db: PlaylistDatabaseHelper) {
        if (db.getPlayEvents().size > 100) return
        val w = db.writableDatabase; w.beginTransaction()
        sh("cat /data/local/tmp/escuchas.jsonl").lineSequence().filter { it.isNotBlank() }.forEach { l ->
            val o = JSONObject(l); val ms = o.optLong("ms")
            w.insert("play_events", null, ContentValues().apply {
                put("song_id", o.getString("id")); put("title", o.getString("t")); put("artist", o.getString("a")); put("thumbnail_url", o.optString("th"))
                put("timestamp", o.getLong("at")); put("listened_ms", ms); put("duration_ms", maxOf(ms, 190_000L)); put("skipped", if (ms < 30_000) 1 else 0); put("source", "prueba")
            })
        }
        w.setTransactionSuccessful(); w.endTransaction()
        val songs = db.getPlayEvents().groupBy { it.song.id }.values.sortedByDescending { it.size }.map { it.first().song }
        songs.take(24).forEachIndexed { i, s -> db.setLiked(s, true, System.currentTimeMillis() - i * 3_600_000L) }
        songs.drop(3).take(12).reversed().forEach { db.addToHistory(it) }
        listOf("Para el coche" to songs.take(9), "Verano" to songs.drop(9).take(14), "Rock de siempre" to songs.drop(20).take(11)).forEach { (n, l) -> db.addSongsToPlaylist(db.createPlaylist(n), l) }
    }

    @Test
    fun foto() {
        val args = InstrumentationRegistry.getArguments()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(CloudAccount.email == null) { "Con una cuenta abierta no se meten datos inventados" }
        seed(PlaylistDatabaseHelper(context))
        sh("pm grant com.example.mussicbrave android.permission.POST_NOTIFICATIONS")
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            context.getSharedPreferences("settings", 0).edit().putInt("whats_new", if (args.getString("nuevo") != null) 0 else 99).putBoolean("spotify_offer_shown", true).commit(); val player = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync().get()
            scenario.onActivity { it.setContent { SpotifyTheme { MussicApp(player) } } }
            Thread.sleep(3500)
            val m = context.resources.displayMetrics; val w = m.widthPixels; val h = m.heightPixels
            (args.getString("pasos") ?: "foto=inicio").split("_").filter { it.isNotBlank() }.forEach { step ->
                val k = step.substringBefore('='); val v = step.substringAfter('=', "").replace('+', ' ')
                when (k) {
                    "foto" -> sh("screencap -p /data/local/tmp/f/$v.png")
                    "espera" -> Thread.sleep((v.toFloat() * 1000).toLong())
                    "toca", "larga" -> {
                        val r = Rect(); val at = if (Regex("[0-9.]+,[0-9.]+").matches(v)) v.split(",").map { it.toFloat() }.let { (it[0] * w).toInt() to (it[1] * h).toInt() } else {
                            var n: AccessibilityNodeInfo? = null; val t = System.currentTimeMillis()
                            while (n == null && System.currentTimeMillis() - t < 6000) { n = find(auto.rootInActiveWindow, v); if (n == null) Thread.sleep(150) }
                            n?.getBoundsInScreen(r); if (n == null) null else r.centerX() to r.centerY()
                        }
                        if (at == null) log("no encuentro «$v»") else sh(if (k == "toca") "input tap ${at.first} ${at.second}" else "input swipe ${at.first} ${at.second} ${at.first} ${at.second} 700")
                        Thread.sleep(900)
                    }
                    // Fracciones de la pantalla: x,y,x,y
                    "arrastra" -> { val p = v.split(",").map { it.toFloat() }; sh("input swipe ${(p[0] * w).toInt()} ${(p[1] * h).toInt()} ${(p[2] * w).toInt()} ${(p[3] * h).toInt()} 260"); Thread.sleep(1100) }
                    "escribe" -> { sh("input text " + v.replace(" ", "%s")); Thread.sleep(2500) }
                    "atras" -> { sh("input keyevent 4"); Thread.sleep(900) }
                    "gira" -> { sh("settings put system accelerometer_rotation 0"); sh("settings put system user_rotation $v"); Thread.sleep(2000)
                        // Al girar se rehace la pantalla, y sin cuenta saldría la de entrar
                        ui { androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                            .filterIsInstance<MainActivity>().forEach { it.setContent { SpotifyTheme { MussicApp(player) } } } }
                        Thread.sleep(2500)
                    }
                    "seg" -> { ui { player.seekTo((v.toFloat() * 1000).toLong()) }; Thread.sleep(700) }
                    // Como si hubiera un PC vinculado: solo para ver sus botones, no se guarda ni se conecta a nada
                    "pc" -> { ui { PcLink::class.java.declaredMethods.first { it.name == "setLinkedName" }.apply { isAccessible = true }.invoke(PcLink, "PC de prueba") }; Thread.sleep(600) }
                    "textos" -> log(all(auto.rootInActiveWindow).joinToString(" | "))
                }
            }
            ui { player.pause(); player.release() }; Thread.sleep(400)
        }
    }
}
