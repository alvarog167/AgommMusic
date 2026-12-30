import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import javax.swing.SwingUtilities.invokeAndWait

/** El historial de Spotify de verdad: lee el archivo, busca en YouTube Music y lo guarda. Uso: HistorialSpotifyLook <zip>. */
fun main(args: Array<String>) {
    fun shot(name: String) {
        lateinit var scene: ImageComposeScene
        invokeAndWait { scene = ImageComposeScene(620, 620, Density(1f)) { AgommTheme(Green) { Box(Modifier.fillMaxSize().background(Color(0xFF101010)), Alignment.Center) { SpotifyHistoryPanel {} } } } }
        repeat(20) { invokeAndWait { scene.render(System.nanoTime()).close() }; Thread.sleep(25) }
        invokeAndWait { File(AppDirs.data, "$name.png").writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes); scene.close() }; println(File(AppDirs.data, "$name.png").path)
    }
    fun wait(what: String, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { check(System.currentTimeMillis() - t < 50_000) { what }; Thread.sleep(50) } }
    shot("h-pedir")
    HistoryTrip.read(listOf { "no es".byteInputStream() }); wait("malo") { HistoryTrip.step == HistoryTrip.Ask }; check(HistoryTrip.wrong)
    HistoryTrip.read(listOf { File(args[0]).inputStream() }); wait("leer") { HistoryTrip.step is HistoryTrip.Ready }; shot("h-leido")
    val f = (HistoryTrip.step as HistoryTrip.Ready).found; val memory = File(AppDirs.data, SpotifyHistory.MEMORY); val before = PlayLog.entries().size
    HistoryTrip.start(f, 1000, memory) { all -> PlayLog.keep(all.map { PlayLog.Entry(it.song, it.at, it.ms) }) }
    wait("traer") { HistoryTrip.step is HistoryTrip.Done }; shot("h-hecho")
    val r = (HistoryTrip.step as HistoryTrip.Done).result; val got = PlayLog.entries().size - before
    println("canciones ${r.songs}, escuchas ${r.plays}, guardadas $got, sin encontrar ${r.missing}"); check(got == r.plays && r.songs >= 17)
    check(PlayLog.ownAfter(0, 5000).isEmpty()) { "no se sube a la cuenta" }
    val t = System.currentTimeMillis(); HistoryTrip.start(f, 1000, memory) { all -> PlayLog.keep(all.map { PlayLog.Entry(it.song, it.at, it.ms) }) }; wait("otra vez") { HistoryTrip.step is HistoryTrip.Done }
    println("otra vez en ${System.currentTimeMillis() - t} ms"); check(PlayLog.entries().size - before == got) { "repetidas" }
    check(smartSongs(Smart.Rule("x", "x", from = Smart.HEARD, most = 3)).first().title == "Columbia"); println("bien"); Runtime.getRuntime().halt(0)
}
