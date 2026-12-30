@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
import com.agomm.music.*
import com.agomm.music.ui.Nav
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Y suspender el PC después», sin suspender nada: con nadie delante sí; si se mueve el ratón, se cancela o no se ha pedido, no. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var slept = 0; var input = 7; var bad = 0
    // Las de verdad: solo se mira que la función exista y que lo del ratón conteste
    println("última tecla o ratón: ${SleepPc.lastInput()}"); com.sun.jna.NativeLibrary.getInstance("powrprof").getFunction("SetSuspendState")
    SleepPc.suspendNow = { slept++; true }; SleepPc.lastInput = { input }; SleepPc.wait = 2_000
    fun end() = invokeAndWait { SleepTimer.startEndOfSong(); check(SleepTimer.consumeEndOfSong()) }
    fun ok(what: String, v: Boolean) { println((if (v) "ok   " else "MAL  ") + what + " (${Nav.toast})"); if (!v) bad++ }
    end(); Thread.sleep(3_000); ok("sin pedirlo, nada", slept == 0)
    SleepPc.wanted = true; end(); Thread.sleep(600); ok("avisa", Nav.toast == "El PC se va a suspender" && slept == 0); Thread.sleep(2_600); ok("se suspende", slept == 1 && !SleepPc.wanted)
    end(); Thread.sleep(3_000); ok("solo una vez", slept == 1)
    SleepPc.wanted = true; end(); Thread.sleep(700); input = 8; Thread.sleep(2_600); ok("alguien delante", slept == 1)
    SleepPc.wanted = true; end(); Thread.sleep(700); invokeAndWait { Nav.doUndo() }; Thread.sleep(2_600); ok("cancelado", slept == 1)
    SleepPc.wanted = true; invokeAndWait { SleepTimer.start(30) }; ok("cambiar el temporizador no lo quita", SleepPc.wanted); invokeAndWait { SleepTimer.cancel() }; ok("quitarlo, sí", !SleepPc.wanted)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
