import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import javax.swing.SwingUtilities

/** Dibuja pantallas en PNG sin abrir ventanas (solo para revisar el diseño). */
fun main(args: Array<String>) {
    YouTubeMusic.init(AppDirs.base)
    SwingUtilities.invokeAndWait { Player.init(); Recommender.start(); LinkServer.start() }
    val out = File(args[0])
    val w = args.getOrNull(1)?.toInt() ?: 1440
    val h = args.getOrNull(2)?.toInt() ?: 900
    var scene: ImageComposeScene? = null
    SwingUtilities.invokeAndWait {
        scene = ImageComposeScene(w, h, Density(1f)) {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } }
        }
    }
    val t0 = System.nanoTime()
    fun run(ms: Long, name: String?) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { SwingUtilities.invokeAndWait { scene!!.render(System.nanoTime() - t0) }; Thread.sleep(40) }
        if (name != null) SwingUtilities.invokeAndWait { File(out, "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    fun go(s: Screen) = SwingUtilities.invokeAndWait { Nav.go(s) }
    run(15000, "v_home")
    go(Screen.Liked); run(2500, "v_liked")
    LibraryStore.playlists.maxByOrNull { it.songs.size }?.let { go(Screen.PlaylistView(it.id)); run(3000, "v_playlist") }
    go(Screen.Search); run(2500, "v_search")
    go(Screen.Link); run(1500, "v_link")
    go(Screen.Settings); run(1500, "v_settings")
    go(Screen.Stats); run(1500, "v_stats")
    Recommender.newReleases.firstOrNull()?.let { go(Screen.AlbumView(it.first.browseId, it.first.title, it.first.thumbnailUrl, it.second)); run(4000, "v_album") }
    Followed.artists.firstOrNull()?.let { go(Screen.ArtistView(it.channelId, it.name)); run(4000, "v_artist") }
    go(Screen.Home); SwingUtilities.invokeAndWait { Nav.toggleSide(SidePanel.Queue) }; run(2500, "v_queue")
    SwingUtilities.invokeAndWait { Nav.nowPlaying = true }; run(3500, "v_now")
    println("ok"); Runtime.getRuntime().halt(0)
}
