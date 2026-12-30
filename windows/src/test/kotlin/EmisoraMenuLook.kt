@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Clic derecho en una emisora: guardarla y quitarla de las oídas. Uso: EmisoraMenuLookKt <carpeta> [x y de la primera oída]. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    YouTubeMusic.init(AppDirs.base)
    invokeAndWait { Player.init(); Player.changeVolume(0f) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun wait(ms: Long, until: () -> Boolean = { false }) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end && !until()) { invokeAndWait { scene.render(System.nanoTime() - t0).close() }; Thread.sleep(30) } }
    fun shot(name: String) = invokeAndWait { File(args[0], name).writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    fun right(x: Float, y: Float) { val b = PointerButtons(isSecondaryPressed = true); invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(x, y)) }; wait(60); invokeAndWait { scene.sendPointerEvent(PointerEventType.Press, Offset(x, y), buttons = b, button = PointerButton.Secondary) }; wait(60); invokeAndWait { scene.sendPointerEvent(PointerEventType.Release, Offset(x, y), buttons = PointerButtons(), button = PointerButton.Secondary) }; wait(500) }
    fun click(x: Float, y: Float) { listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release).forEach { t -> invokeAndWait { scene.sendPointerEvent(t, Offset(x, y)) }; wait(60) } }
    val all = (1..3).map { Station("00000000-0000-0000-0000-00000000000$it", "Radio de prueba $it", "https://a.example/$it", "", "Madrid, España", "", false) }
    invokeAndWait { Stations.know(all); all.forEach { Stations.started(it.song.id) }; toggleLike(all[0].song) }
    invokeAndWait { Nav.go(Screen.Radio) }; wait(4000)
    val x = args.getOrNull(1)?.toFloat() ?: 380f; val y = args.getOrNull(2)?.toFloat() ?: 520f
    right(x, y); shot("em-1.png"); ok(Player.current == null, "el clic derecho no la pone a sonar")
    args.getOrNull(3)?.let { click(it.toFloat(), args[4].toFloat()); wait(600); shot("em-2.png"); ok(Stations.recent.map { s -> s.name }.none { n -> n.endsWith("3") } && Stations.recent.size == 2, "quitada: ${Stations.recent.map { s -> s.name }}"); ok(Stations.mine.size == 1, "la guardada sigue") }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
