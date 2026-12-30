@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Los estrenos con artistas de verdad: se finge que sus dos últimos discos no se habían visto. En PNG, Inicio y Ajustes. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    ui { Player.init(); Player.changeVolume(0f) }
    val who = runBlocking { listOf("Quevedo", "Dua Lipa").mapNotNull { YouTubeMusic.searchArtists(it).firstOrNull() } }
    ui { who.forEach { LibraryStore.follow(it, true) } }; ui {}
    val f = File(AppDirs.data, "discs.json")
    val seen = runBlocking { who.associate { a -> a.channelId to YouTubeMusic.artistReleases(a.channelId)!!.let { it.singles + it.albums }.also { l -> println(a.name + ": " + l.take(5).joinToString { "${it.title} (${it.year})" }) } } }
    val newest = seen.mapValues { (_, l) -> l.sortedByDescending { it.year ?: 0 }.take(1).map { it.browseId } }
    f.writeText(org.json.JSONObject().put("seen", org.json.JSONObject().also { o -> seen.forEach { (k, l) -> o.put(k, org.json.JSONArray(l.map { it.browseId } - newest.getValue(k).toSet())) } }).toString())
    NewDiscs.init(f)
    val new = runBlocking { NewDiscs.check(Followed.artists.map { it.channelId to it.name }, pause = 0) { id -> YouTubeMusic.artistReleases(id)?.let { it.singles + it.albums } } }
    println("aviso: " + NewDiscs.label(new)); println(if (new.size == 2) "ok" else "MAL ${new.size}")
    lateinit var scene: ImageComposeScene
    fun shot(n: String, ms: Long) { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime()); Thread.sleep(40) }; File(args[0], n).writeBytes(scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    ui { Nav.go(Screen.Home); notifyDiscs(new) }
    scene = ImageComposeScene(1280, 1300, Density(1f)) { App() }; shot("pc-estrenos.png", 7000)
    ui { Nav.go(Screen.Settings) }; shot("pc-ajustes-estrenos.png", 2500)
    System.exit(0)
}
