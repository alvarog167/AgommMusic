@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.background
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** La pronunciación debajo de la letra, en grande, con una canción coreana de verdad y sin volumen. Uso: PronunciarLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    val song = Song("9bZkp7q19f0", "Gangnam Style", "PSY", "https://i.ytimg.com/vi/9bZkp7q19f0/mqdefault.jpg")
    LyricsSound.init(AppDirs.data); LyricsSound.turn(args.size < 2)
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Player.play(listOf(song), startMs = 28_000); Nav.nowPlaying = true; Nav.nowPlayingTab = 0 }
    var scene: ImageComposeScene? = null; val t = System.nanoTime(); val end = System.currentTimeMillis() + 14_000
    ui { scene = ImageComposeScene(1280, 860, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(androidx.compose.ui.graphics.Color.Black)) { App() } } }
    while (System.currentTimeMillis() < end) { ui { Snapshot.sendApplyNotifications(); scene!!.render(System.nanoTime() - t) }; Thread.sleep(30) }
    ui { File(args[0], "pc-pronunciar.png").writeBytes(scene!!.render(System.nanoTime() - t).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    val l = LyricsRepository.saved(song.id); println(if (LyricsSound.offered(l)) "TODO BIEN" else "1 MAL: $l"); Runtime.getRuntime().halt(0)
}
