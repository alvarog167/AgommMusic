@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)

import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Buscar en la cola: encuentra más allá de las 100 que se ven, y «Que suene la siguiente» la sube. Uso: ColaBuscarCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    var bad = 0; fun ok(b: Boolean, t: String) { println((if (b) "OK   " else "MAL  ") + t); if (!b) bad++ }
    val songs = List(140) { Song("cola$it", if (it == 130) "La Canción Perdida" else "Tema número $it", if (it % 2 == 0) "Los Unos" else "Los Otros", "") }
    ok(SongList.where(songs, "cancion perdida").single().index == 130, "encuentra sin tilde y dice dónde está")
    ok(SongList.where(songs, "").size == 140 && SongList.where(songs, "otros 7").all { "7" in it.value.title }, "sin nada, todas; con dos palabras, las dos")
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Player.play(songs, 1, "Mis favoritas"); Nav.toggleSide(SidePanel.Queue) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(1320, 860, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } } }
    fun wait(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) } }
    fun shot(n: String) = invokeAndWait { File(args[0], n).writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    wait(3000); shot("cola-b1.png")
    fun type(c: Char) = scene.sendKeyEvent(androidx.compose.ui.input.key.KeyEvent(androidx.compose.ui.input.key.Key.Unknown, androidx.compose.ui.input.key.KeyEventType.Unknown, codePoint = c.code, nativeEvent = java.awt.event.KeyEvent(java.awt.Label(), java.awt.event.KeyEvent.KEY_TYPED, 0, 0, 0, c)))
    invokeAndWait { scene.sendPointerEvent(PointerEventType.Move, Offset(1130f, 122f)); scene.sendPointerEvent(PointerEventType.Press, Offset(1130f, 122f)); scene.sendPointerEvent(PointerEventType.Release, Offset(1130f, 122f)) }; wait(400)
    "canc".forEach { c -> invokeAndWait { type(c) } }; wait(800); shot("cola-b3.png"); "z".forEach { c -> invokeAndWait { type(c) } }; wait(500); shot("cola-b4.png")
    invokeAndWait { val from = Player.queue.indexOfFirst { it.id == "cola130" }; Player.moveInQueue(from, Player.index + 1) }
    ok(Player.queue[Player.index + 1].id == "cola130" && Player.queue.size == 140, "pasa a ser la siguiente y no se pierde ninguna")
    wait(600); shot("cola-b2.png")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
