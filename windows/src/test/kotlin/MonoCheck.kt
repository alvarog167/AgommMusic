@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.util.prefs.Preferences
import kotlin.random.Random

/**
 * Toques al azar por toda la ventana, a ver si algo la cierra. Sin pantalla (headless), sin sonido y sin salir de la app: ni Ajustes
 * (toca Windows), ni «Tu año», ni Compartir, ni la barra de abajo. args: semilla y segundos.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && java.awt.GraphicsEnvironment.isHeadless() && System.getenv("AGOMM_TEST") != null) { "solo aislada y sin pantalla" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    val seen = LinkedHashMap<String, Pair<Int, Throwable>>()
    fun note(e: Throwable) {
        val root = generateSequence(e) { it.cause.takeIf { c -> c !== it } }.last()
        if (root is java.awt.HeadlessException || "headless" in root.message.orEmpty()) return // lo que abriría una ventana de Windows
        val key = root.javaClass.simpleName + " " + root.stackTrace.firstOrNull { "agomm" in it.className }
        synchronized(seen) { seen[key] = (seen[key]?.first ?: 0) + 1 to root }
    }
    Thread.setDefaultUncaughtExceptionHandler { _, e -> note(e) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait { try { f() } catch (e: Throwable) { note(e) } }
    val r = Random(args[0].toInt())
    val names = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up", "fJ9rUzIMcZQ" to "Bohemian Rhapsody", "kXYiU_JCYtU" to "Numb", "hTWKbfoikeg" to "Smells Like Teen Spirit", "djV11Xbc914" to "Take On Me", "HgzGwKwLmgM" to "Don't Stop Me Now", "PIb6AZdTr-A" to "Girls Just Want to Have Fun", "eVTXPUF4Oz4" to "In The End", "9jK-NcRmVcw" to "The Final Countdown", "rY0WxgSXdEE" to "Another One Bites the Dust", "kJQP7kiw5Fk" to "Despacito", "9bZkp7q19f0" to "Gangnam Style")
    val songs = names.mapIndexed { i, (id, t) -> Song(id, t, listOf("Rick Astley", "Queen", "Linkin Park", "Nirvana", "a-ha")[i % 5], "https://i.ytimg.com/vi/$id/mqdefault.jpg") }
    ui { Player.init(); Player.changeVolume(0f) }
    ui { listOf("Clásicos" to songs, "Verano" to songs.take(5), "Vacía" to emptyList()).forEach { (n, l) -> val id = LibraryStore.createPlaylist(n); LibraryStore.addManyToPlaylist(id, l) }; LibraryStore.likeAll(songs.take(7)) }
    val screens = listOf(Screen.Home, Screen.Search, Screen.History, Screen.Stats, Screen.Downloads, Screen.Podcasts, Screen.Friends, Screen.Jam, Screen.Blend, Screen.Liked)
    var scene: ImageComposeScene? = null
    val W = 1280; val H = 900; var taps = 0; val visited = HashMap<String, Int>()
    val end = System.currentTimeMillis() + args[1].toLong() * 1000
    while (System.currentTimeMillis() < end) {
        ui {
            if (Player.volume > 0f) Player.changeVolume(0f)
            if (Nav.screen == Screen.Settings || "Year" in Nav.screen.javaClass.simpleName) Nav.go(Screen.Home)
            Nav.showSpotifyAccount = false; Nav.showYtAccount = false; Nav.showImport = false
            Nav.share = null; Nav.year = null; Nav.nowPlaying = false
            if (taps % 60 == 0) Nav.go(if (r.nextInt(3) == 0 && LibraryStore.playlists.isNotEmpty()) Screen.PlaylistView(LibraryStore.playlists[r.nextInt(LibraryStore.playlists.size)].id) else screens[r.nextInt(screens.size)])
            visited.merge(Nav.screen.javaClass.simpleName, 1, Int::plus)
            if (scene == null) scene = ImageComposeScene(W, H, Density(1f)) { App() }
            val s = scene!!
            try {
                Snapshot.sendApplyNotifications(); s.render(System.nanoTime())
                val p = Offset(r.nextInt(W).toFloat(), r.nextInt(H - 115).toFloat()); val right = r.nextInt(6) == 0; val b = if (right) PointerButton.Secondary else PointerButton.Primary
                s.sendPointerEvent(PointerEventType.Move, p); s.render(System.nanoTime())
                if (r.nextInt(7) == 0) s.sendPointerEvent(PointerEventType.Scroll, p, Offset(0f, r.nextInt(-6, 9).toFloat()))
                else { s.sendPointerEvent(PointerEventType.Press, p, button = b); s.render(System.nanoTime()); s.sendPointerEvent(PointerEventType.Release, p, button = b) }
                Snapshot.sendApplyNotifications(); s.render(System.nanoTime())
            } catch (e: Throwable) { note(e); runCatching { s.close() }; scene = null }
        }
        taps++; Thread.sleep(12)
    }
    println("$taps toques · $visited")
    seen.forEach { (k, v) -> println("CIERRE ×${v.first} $k: ${v.second.message?.take(160)}"); v.second.stackTrace.filter { "agomm" in it.className || "Kt" in it.className }.take(5).forEach { println("    $it") } }
    println(if (seen.isEmpty()) "TODO BIEN" else "${seen.size} MAL"); System.out.flush(); Runtime.getRuntime().halt(seen.size)
}
