@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Practicar una canción y los momentos guardados, con música de verdad (sin volumen) y sus ventanas en PNG. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    fun listen(ms: Long): Pair<Long, Int> {
        var max = 0L; var back = 0; var last = Player.positionMs; val t = System.currentTimeMillis()
        while (System.currentTimeMillis() - t < ms) { val p = Player.positionMs; if (p < last - 700) back++; last = p; max = maxOf(max, p); Thread.sleep(15) }
        return max to back
    }
    val songs = listOf(Triple("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), Triple("kJQP7kiw5Fk", "Despacito", "Luis Fonsi"), Triple("9bZkp7q19f0", "Gangnam Style", "PSY")).map { (id, t, a) -> Song(id, t, a, "") }
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Settings.changePrivate(true); Player.play(songs) }
    ok("suena", until(30) { Player.isPlaying && !Player.isLoading && Player.durationMs > 0 && Player.positionMs > 500 }, Player.durationMs)
    val id = songs[0].id
    ui { Practice.speed(id, 0.8f); Practice.loop(id, 20_000, 23_000) }
    ok("va al trozo", until(5) { Player.positionMs in 19_900..23_100 }); Thread.sleep(600)
    listen(9_000).let { (max, back) -> ok("se repite sin pasarse", max in 22_500..23_300 && back in 2..3, "$max, $back veces") }
    val a = Player.positionMs; val t0 = System.currentTimeMillis(); ui { Practice.unloop(id) }; Thread.sleep(4_000)
    ((Player.positionMs - a).toFloat() / (System.currentTimeMillis() - t0)).let { ok("más lenta", it in 0.72f..0.88f, it) }
    ui { Practice.speed(id, 1f); Practice.loop(id, Player.durationMs - 4_000, Player.durationMs) }
    ok("va al final", until(8) { Player.positionMs > Player.durationMs - 4_100 })
    listen(9_000).let { (_, back) -> ok("el final también se repite", back >= 1 && Player.current?.id == id, back) }

    // Momentos
    ui { keepMoment(songs[0], 61_000); keepMoment(songs[1], 95_500); keepMoment(songs[0], 61_500) }
    ok("momentos", Moments.all().size == 2 && Moments.of(id).size == 1, Moments.all().map { it.ms })
    fun png(n: String, w: Int, h: Int, c: @androidx.compose.runtime.Composable () -> Unit) = ImageComposeScene(w, h, Density(1f)) { c() }.let { sc ->
        repeat(12) { Snapshot.sendApplyNotifications(); sc.render(it * 60_000_000L); Thread.sleep(40) }
        File(args[0], n).writeBytes(sc.render(2_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); sc.close() }
    ui { Practice.speed(id, 0.8f); Practice.loop(id, 20_000, 43_000) }
    // Con los versos de la letra
    val lines = kotlinx.coroutines.runBlocking { LyricsRepository.lyricsFor(songs[0], Player.durationMs / 1000f) }?.synced.orEmpty().filter { it.text.any(Char::isLetter) }
    val starts = lines.map { it.timeMs }; ok("hay letra", lines.size > 20, lines.size)
    if (lines.size > 20) {
        ui { Practice.clear(); listOf(4, 6).forEach { Practice.verse(id, starts, lines.map { it.endMs }, Player.durationMs, it) } }
        val s = Practice.state.value!!; println("  " + lines.slice(4..6).map { it.text } + " " + s); ok("tres versos", Practice.verses(s, starts) == 4..6 && s.from in starts[3]..starts[4] && s.to in lines[6].timeMs..starts[7])
        ok("suenan esos", until(6) { Player.positionMs in s.from - 100..s.to + 100 }, Player.positionMs)
    }
    png("pc-practicar.png", 600, 760) { Box { PracticeView {} } }
    png("pc-momentos.png", 560, 300) { Box { MomentsView {} } }
    png("pc-app-practica.png", 1280, 860) { App() }
    ui { Nav.nowPlaying = true }; png("pc-grande-practica.png", 1280, 860) { App() }; ui { Nav.nowPlaying = false }

    ui { Player.next() }
    ok("con la siguiente se quita", until(25) { Player.current?.id == songs[1].id && Player.isPlaying && !Player.isLoading && Practice.state.value == null })
    val m = Moments.all().first { it.song.id == id }
    ui { Player.play(listOf(m.song), startMs = m.ms) }
    ok("suena desde el momento", until(25) { Player.current?.id == id && !Player.isLoading && Player.positionMs in 60_900..66_000 }, Player.positionMs)
    var undo: (() -> Unit)? = null; ui { undo = Moments.remove(m) }; ok("quitar", Moments.of(id).isEmpty()); ui { undo?.invoke() }; ok("deshacer", Moments.of(id).size == 1)
    ui { Player.toggle() }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
