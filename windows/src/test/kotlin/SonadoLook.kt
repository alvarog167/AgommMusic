@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Lo que ha sonado en la radio: verlo todo y guardarlo de golpe. Uso: SonadoLookKt <carpeta>. */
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
    fun click(x: Float, y: Float) { listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release).forEach { t -> invokeAndWait { scene.sendPointerEvent(t, Offset(x, y)) }; wait(60) } }
    val s = Station("00000000-0000-0000-0000-000000000001", "Radio de prueba", "https://a.example/1", "", "Madrid, España", "", false)
    invokeAndWait { Stations.know(listOf(s)) }
    listOf("Queen - Bohemian Rhapsody", "Mecano - Hijo de la Luna", "ABBA - Dancing Queen", "Coldplay - Yellow", "Shakira - Antología", "U2 - One", "Estopa - Como Camarón").forEach { t -> invokeAndWait { Stations.heard(s.song.id, t) } }
    ok(Stations.aired.size == 7, "siete canciones han sonado")
    invokeAndWait { Nav.go(Screen.Radio) }; wait(5000); shot("son-1.png")
    if (args.size > 2) { click(args[1].toFloat(), args[2].toFloat()); wait(25_000) { Nav.addToPlaylist != null }; wait(800); shot("son-2.png"); ok((Nav.addToPlaylist?.size ?: 0) >= 6, "encontradas ${Nav.addToPlaylist?.size}: " + Nav.addToPlaylist?.joinToString { it.title + " / " + it.artist }) }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
