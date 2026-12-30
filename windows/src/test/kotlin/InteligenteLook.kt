import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*

/** El formulario de una playlist inteligente y su pantalla, con música inventada. */
fun main() {
    AppDirs.data.mkdirs()
    val songs = (1..9).map { Song("vid0000000$it", "Canción $it", if (it % 2 == 0) "Quevedo" else "Rosalía", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg") }
    LibraryStore.likeAll(songs); val id = LibraryStore.createPlaylist("Verano"); LibraryStore.addManyToPlaylist(id, songs.take(4))
    val r = Smart.new("Lo de Quevedo").copy(from = Smart.LIKED, artist = "Quevedo", by = Smart.By.TITLE); Smart.save(r)
    check(Smart.get(r.id) == r) { "se guarda igual: ${Smart.get(r.id)}" }; check(smartSongs(r).size == 4) { smartSongs(r).size }
    check(smartSongs(r.copy(from = LibraryStore.cloudId(id)!!, artist = "")).size == 4)
    println("voz: " + kotlinx.coroutines.runBlocking { VoiceFinder.find(listOf("pon mi playlist lo de quevedo"), Voice.parse("pon mi playlist lo de quevedo", false)) }?.let { it.name + " " + it.songs.size })
    fun shot(name: String, w: Int, h: Int, f: @androidx.compose.runtime.Composable () -> Unit) {
        lateinit var scene: ImageComposeScene
        javax.swing.SwingUtilities.invokeAndWait { scene = ImageComposeScene(w, h, Density(1f)) { AgommTheme(Green) { Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF121212)), Alignment.Center) { f() } } } }
        repeat(45) { javax.swing.SwingUtilities.invokeAndWait { scene.render(System.nanoTime()).close() }; Thread.sleep(25) }
        javax.swing.SwingUtilities.invokeAndWait { java.io.File(AppDirs.data, "$name.png").writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes); scene.close() }; println(java.io.File(AppDirs.data, "$name.png").path)
    }
    shot("nueva", 640, 780) { SmartPanel(Smart.new()) {} }
    shot("lista", 1000, 760) { SmartScreen(r.id) }
    Smart.remove(r.id); check(Smart.all.isEmpty()); println("bien"); Runtime.getRuntime().halt(0)
}
