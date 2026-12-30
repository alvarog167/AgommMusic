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

/** Guardar discos: el mismo disco venga del móvil o del PC, y cómo se ve. Uso: DiscosLookKt <carpeta> <id de lista OLAK…>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    YouTubeMusic.init(AppDirs.data); Extras.init(File(AppDirs.data, "extras.json"), { false }) { 0 to null }
    val rel = runBlocking { YouTubeMusic.about(Song("5g2hT4GmAGU", "DESPECHÁ", "ROSALÍA", ""))!! }
    val pc = Discs.Disc(rel.albumId, rel.album, "ROSALÍA", null); val songs = runBlocking { discSongs(pc.src) }; println("${pc.id}: ${songs.size}"); check(songs.isNotEmpty())
    args.getOrNull(1)?.let { id -> val s = runBlocking { discSongs(id) }; println("con el nombre de la lista: ${s.size} ${s.take(3).map { it.title }}"); check(s.isNotEmpty()) }
    // El móvil lo apunta con otra dirección y el nombre completo: es el mismo
    val phone = Discs.Disc("OLAK5uy_x", rel.album.uppercase(), "Rosalía, Otra", "https://i.ytimg.com/vi/5g2hT4GmAGU/hqdefault.jpg"); check(phone.id == pc.id) { phone.id + " / " + pc.id }
    ui { Discs.save(pc); check(Discs.has(phone)); Discs.save(phone); check(Discs.all.size == 1); Discs.remove(pc); check(Discs.all.isEmpty()); Discs.save(pc.copy(cover = songs[0].thumbnailUrl)) }
    ui { Nav.go(Screen.AlbumView(pc.src, pc.name, songs[0].thumbnailUrl, "ROSALÍA · 2022")) }
    ui { Nav.libraryFilter = 2; Nav.go(Screen.Home) }
    val scene = ImageComposeScene(1280, 860, Density(1f)) { App() }
    repeat(60) { Snapshot.sendApplyNotifications(); ui { scene.render(it * 60_000_000L) }; Thread.sleep(60) }
    File(args[0], "pc-disco.png").writeBytes(scene.render(6_000_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes); scene.close(); println("bien"); Runtime.getRuntime().halt(0)
}
