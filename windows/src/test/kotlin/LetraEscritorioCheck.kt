import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.application
import com.agomm.music.*
import com.agomm.music.ui.DeskLyrics
import java.util.prefs.Preferences
import kotlin.concurrent.thread

/** La ventana de «Letra en el escritorio», abierta de verdad unos 3 segundos y sin música: sin marco, encima, sin foco; crece y se cierra. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0; fun ok(n: String, v: Boolean, more: Any? = "") { println((if (v) "ok   " else "MAL  ") + n + " " + more); if (!v) bad++ }
    Thread.setDefaultUncaughtExceptionHandler { _, e -> println("MAL  excepcion $e"); bad++ }
    DeskLyrics.turn(true)
    thread {
        fun find() = java.awt.Window.getWindows().filterIsInstance<ComposeWindow>().firstOrNull { it.isShowing }
        fun wait(ms: Long, f: () -> Boolean): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { if (f()) return true; Thread.sleep(50) }; return f() }
        ok("se abre", wait(8000) { find() != null }); val w = find()!!
        ok("sin marco, transparente y encima", w.isUndecorated && w.isTransparent && w.isAlwaysOnTop); ok("no quita el foco", !w.focusableWindowState && !w.isFocused); ok("no sale en la barra de tareas", w.type == java.awt.Window.Type.UTILITY)
        val area = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds; ok("dentro de la pantalla", area.contains(w.bounds), w.bounds)
        val bottom = w.y + w.height; val h = w.height; javax.swing.SwingUtilities.invokeAndWait { DeskLyrics.grow(1) }; ok("crece hacia arriba", wait(2000) { w.height > h } && w.y + w.height == bottom, w.bounds)
        javax.swing.SwingUtilities.invokeAndWait { w.setLocation(w.x - 40, w.y - 60) }; val x = w.x; Thread.sleep(300); ok("recuerda el sitio", DeskLyrics.place(listOf(area))?.x == x)
        javax.swing.SwingUtilities.invokeAndWait { DeskLyrics.turn(false) }; ok("se cierra", wait(2000) { find() == null })
        println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
    }
    application(exitProcessOnExit = false) { if (DeskLyrics.on) DeskLyricsWindow() else androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(5000) } }
}
