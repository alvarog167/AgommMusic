@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Una playlist ordenada por lo más escuchado y por lo que hace tiempo que no suena, en PNG. Uso: OrdenLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    val songs = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "djV11Xbc914" to "Take On Me", "9jK-NcRmVcw" to "The Final Countdown", "PIb6AZdTr-A" to "Girls Just Want to Have Fun", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style", "fJ9rUzIMcZQ" to "Bohemian Rhapsody").map { (id, t) -> Song(id, t, "Artista de $t", "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
    val now = System.currentTimeMillis(); val times = listOf(4, 18, 1, 9, 30, 2, 0)
    File(AppDirs.data, "plays.jsonl").apply { parentFile.mkdirs() }.writeText(songs.flatMapIndexed { i, s -> (0 until times[i]).map { k -> s.toJson().put("at", now - ((k * k * .9 + i * i * 3 + .05) * 86_400_000).toLong()).put("ms", 180_000).put("dur", 180_000).toString() + "\n" } }.joinToString(""))
    var id = 0L
    ui { id = LibraryStore.createPlaylist("Clásicos"); LibraryStore.addManyToPlaylist(id, songs) }
    var bad = 0
    for ((name, mode, first) in listOf(Triple("pc-mas-escuchadas", SongList.MOST, "Despacito"), Triple("pc-olvidadas", SongList.RUSTY, "Bohemian Rhapsody"))) {
        Settings.changeListSort(LibraryStore.cloudId(id) ?: id.toString(), mode)
        ui { Nav.go(Screen.Home); Nav.go(Screen.PlaylistView(id)) }
        val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }
        repeat(60) { Snapshot.sendApplyNotifications(); ui { scene.render(it * 60_000_000L) }; Thread.sleep(40) }
        File(args[0], "$name.png").writeBytes(scene.render(4_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close()
        val sorted = SongList.sort(songs, mode, SongStory.tally(songs, heard(), Taste::trackKey))
        if (sorted[0].title != first) bad++; println(sorted.map { it.title })
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
