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

/** El historial por días y «Tu historia con esta canción» en PNG, con escuchas inventadas, y el temporizador por canciones. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 10) { if (f()) return true; Thread.sleep(100) }; return f() }
    val songs = listOf("yXQViqx6GMY" to "All I Want", "aAkMkVFwAoo" to "Columbia", "dQw4w9WgXcQ" to "Never Gonna", "kJQP7kiw5Fk" to "Despacito").map { (id, t) -> Song(id, t, "Artista de $t", "") }
    val now = System.currentTimeMillis()
    File(AppDirs.data, "plays.jsonl").apply { parentFile.mkdirs() }.writeText((0 until 200).joinToString("") { i ->
        val s = songs[(i * i + i / 3) % 4]; s.toJson().put("at", now - i.toLong() * i * 700_000 - 60_000).put("ms", 180_000).put("dur", 180_000).toString() + "\n" })
    ui { LibraryStore.toString(); songs.forEach { LibraryStore.recordPlay(it) } }
    println(LibraryStore.history.size)
    val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }
    fun shot(n: String) { repeat(14) { Snapshot.sendApplyNotifications(); scene.render(it * 60_000_000L); Thread.sleep(40) }; File(args[0], n).writeBytes(scene.render(2_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ui { Nav.go(Screen.History) }; shot("pc-historial.png")
    val story = SongStory.of(songs[0], heard(), Taste::trackKey)
    ok("historia", story != null && story.plays > 10 && story.months.size == 12, story?.plays ?: 0)
    ImageComposeScene(500, 760, Density(1f)) { Box { SongStoryView(songs[0], true, story, listOf("Coche", "Verano")) } }.let { sc -> sc.render(0); Thread.sleep(300); File(args[0], "pc-historia.png").writeBytes(sc.render(1_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ui { LibraryStore.clearHistory() }
    ok("borrarlo borra también los días", until(3) { LibraryStore.history.isEmpty() && heard(PlayLog.historySince).isEmpty() } && heard().size > 100)
    ui { SleepTimer.startSongs(3) }
    ok("tres canciones", SleepTimer.active && !SleepTimer.consumeEndOfSong() && SleepTimer.songsLeft == 2 && !SleepTimer.consumeEndOfSong() && SleepTimer.endOfSong && SleepTimer.consumeEndOfSong() && !SleepTimer.active)
    ui { SleepTimer.startSongs(5); SleepTimer.cancel() }; ok("se quita", !SleepTimer.active)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
