import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.delay
import java.lang.management.ManagementFactory
import java.util.prefs.Preferences

/** Gasto de la app en cada pantalla: ventana sin foco y fuera de la vista, en silencio y con datos aparte (ver ClipAudio.kt). */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base); Player.init(); Player.toggleMute()
    val os = ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
    val pid = ProcessHandle.current().pid()
    fun memory() = ProcessBuilder("powershell", "-NoProfile", "-Command", "\$p=Get-Process -Id $pid; [int](\$p.PrivateMemorySize64/1MB); [int](\$p.WorkingSet64/1MB)")
        .start().inputStream.bufferedReader().readLines().joinToString("/")
    val beans = ManagementFactory.getThreadMXBean()
    fun threads(): Map<String, Long> = beans.allThreadIds.toList().mapNotNull { id -> beans.getThreadInfo(id)?.let { info -> "$id|${info.threadName}" to beans.getThreadCpuTime(id) } }.toMap()
    application {
        Window(onCloseRequest = ::exitApplication, title = "Consumo", focusable = false,
            state = rememberWindowState(width = 1320.dp, height = 860.dp, position = WindowPosition((-4000).dp, 100.dp))) {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } }
            LaunchedEffect(Unit) {
                suspend fun measure(name: String) {
                    delay(2000)
                    val before = threads()
                    val c = os.processCpuTime; val t = System.nanoTime(); delay(4000)
                    val cpu = (os.processCpuTime - c) * 100.0 / (System.nanoTime() - t)
                    val after = threads()
                    val top = after.map { (k, v) -> k to (v - (before[k] ?: 0)) / 40_000_000.0 }.sortedByDescending { it.second }.take(3).joinToString { "${it.first.substringAfter('|')} ${it.second.toInt()}" }
                    val m = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { memory() }
                    println("%-22s CPU %5.1f %% de un núcleo   memoria privada/en uso %s MB   [%s]".format(name, cpu, m, top))
                }
                println("dibujo: ${window.renderApi}")
                Player.play(listOf(Song("d-4hcL6S57s", "Caminando por la vida", "Melendi", "https://i.ytimg.com/vi/d-4hcL6S57s/hqdefault.jpg")))
                var w = 0; while ((Player.isLoading || Player.positionMs == 0L) && w++ < 200) delay(100)
                measure("inicio, sonando")
                if (System.getenv("VIDEO") != null) {
                    Nav.videoMode = true; Nav.nowPlaying = true; delay(3000); measure("videoclip")
                    Runtime.getRuntime().halt(0)
                }
                if (System.getenv("CRECE") != null) {
                    // ¿Crece al usarla? Ir y venir por las pantallas
                    repeat(System.getenv("VUELTAS")?.toInt() ?: 24) { n ->
                        listOf(Screen.Liked, Screen.Search, Screen.Settings, Screen.Home).forEach { Nav.go(it); delay(250) }
                        Nav.nowPlaying = true; delay(500); Nav.nowPlaying = false; delay(400)
                        if (n % 6 == 5) println("  tras ${n + 1} vueltas: " + kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { memory() } + " MB CPU")
                    }
                    Runtime.getRuntime().halt(0)
                }
                Nav.nowPlaying = true; measure("reproductor y letra")
                Player.toggle(); measure("reproductor en pausa")
                Nav.nowPlaying = false; measure("inicio en pausa")
                Player.toggle(); window.isVisible = false; windowShown = false; measure("en la bandeja, sonando")
                Runtime.getRuntime().halt(0)
            }
        }
    }
}
