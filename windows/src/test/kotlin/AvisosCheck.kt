@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Deshacer» con un diálogo abierto: se pulsa el aviso y el diálogo sigue ahí. Uso: AvisosCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var closed = 0; var undone = 0
    lateinit var s: ImageComposeScene
    fun frames(n: Int) = repeat(n) { invokeAndWait { Snapshot.sendApplyNotifications(); s.render(System.nanoTime()) }; Thread.sleep(16) }
    invokeAndWait { s = ImageComposeScene(1100, 760, Density(1f)) { AgommTheme(Green) { Box(Modifier.fillMaxSize()) { Dialog(onDismissRequest = { closed++ }) { Box(Modifier.size(420.dp, 300.dp)) {} }; Toasts() } } } }
    frames(10)
    repeat(2) { i ->
        invokeAndWait { Nav.toast("Momento quitado") { undone++ } }; frames(40)
        invokeAndWait { File(args[0], "pc-aviso.png").writeBytes(s.render(System.nanoTime()).encodeToData()!!.bytes) }
        // De derecha a izquierda, a la altura del aviso, hasta dar con el botón
        val y = 760f - 120f - 22f
        val p = Offset(640f, y)
        invokeAndWait { s.sendPointerEvent(PointerEventType.Move, p); s.sendPointerEvent(PointerEventType.Press, p, button = PointerButton.Primary); s.sendPointerEvent(PointerEventType.Release, p, button = PointerButton.Primary) }; frames(30)
        println("vuelta $i: deshecho=$undone, diálogo cerrado=$closed, aviso=${Nav.toast}")
    }
    check(undone == 2 && closed == 0) { "MAL" }; println("BIEN")
    Runtime.getRuntime().halt(0)
}
