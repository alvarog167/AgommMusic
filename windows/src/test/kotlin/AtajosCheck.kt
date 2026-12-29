import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.*
import com.agomm.music.*
import com.agomm.music.ui.*
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Los atajos de teclado, sin ventana. Muda y con datos aparte. */
@OptIn(InternalComposeUiApi::class)
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    fun press(k: Key, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false): Boolean {
        var r = false; invokeAndWait { r = shortcut(KeyEvent(k, KeyEventType.KeyDown, isCtrlPressed = ctrl, isAltPressed = alt, isShiftPressed = shift)) }; return r
    }
    YouTubeMusic.init(AppDirs.base)
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Player.play(listOf(Song("p_sf9DFRgBE", "Prueba", "Prueba", ""))) }
    val end = System.currentTimeMillis() + 40_000
    while (System.currentTimeMillis() < end && !(Player.isPlaying && Player.positionMs > 0 && Player.durationMs > 60_000)) Thread.sleep(50)
    val p0 = Player.positionMs
    ok("Mayús+→ adelanta 10 s", press(Key.DirectionRight, shift = true) && run { Thread.sleep(1200); Player.positionMs in p0 + 9_000..p0 + 13_000 })
    ok("Mayús+← los atrasa", press(Key.DirectionLeft, shift = true) && run { Thread.sleep(1200); Player.positionMs < p0 + 6_000 })
    Nav.textFocused = true; ok("escribiendo, no", !press(Key.DirectionRight, shift = true) && !press(Key.Spacebar)); Nav.textFocused = false
    ok("Ctrl+R repite", press(Key.R, ctrl = true) && Player.repeat == Player.Repeat.ALL)
    ok("Ctrl+M silencia y vuelve", press(Key.M, ctrl = true) && Player.muted && press(Key.M, ctrl = true) && !Player.muted)
    val liked = LibraryStore.isLiked("p_sf9DFRgBE"); ok("Ctrl+G me gusta", press(Key.G, ctrl = true) && LibraryStore.isLiked("p_sf9DFRgBE") != liked)
    invokeAndWait { Nav.go(Screen.Liked) }
    ok("Alt+← atrás y Alt+→ adelante", press(Key.DirectionLeft, alt = true) && Nav.screen == Screen.Home && press(Key.DirectionRight, alt = true) && Nav.screen == Screen.Liked)
    invokeAndWait { Nav.pick.toggle("liked", "x") }
    ok("Esc deja de elegir", press(Key.Escape) && Nav.pick.list == null && !press(Key.Escape))
    ok("Ctrl+A sin lista, nada", !press(Key.A, ctrl = true))
    ok("una letra suelta, nada", !press(Key.R))
    invokeAndWait { Player.addToQueue(Song("p_sf9DFRgBF", "Otra", "Prueba", "")); Nav.toast("Cola vacía", Player.clearUpcoming()) }; val left = Player.queue.size
    Nav.textFocused = true; ok("Ctrl+Z escribiendo, nada", !press(Key.Z, ctrl = true)); Nav.textFocused = false
    ok("Ctrl+Z deshace lo del aviso", left == 1 && press(Key.Z, ctrl = true) && Player.queue.size == 2)
    ok("y una sola vez", !press(Key.Z, ctrl = true))
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
