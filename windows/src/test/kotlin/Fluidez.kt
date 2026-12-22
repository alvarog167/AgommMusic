import androidx.compose.foundation.layout.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.lang.management.ManagementFactory
import java.util.prefs.Preferences

/**
 * ¿Va fluida la letra? Mide cada cuánto da un paso, que es cada cuánto se dibuja. Ventana fuera de la vista, sin foco y en silencio (ver ClipAudio.kt).
 */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    YouTubeMusic.init(AppDirs.base); Player.init(); Player.toggleMute()
    val os = ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
    application {
        Window(onCloseRequest = ::exitApplication, title = "Fluidez", focusable = false,
            state = rememberWindowState(width = 1320.dp, height = 860.dp, position = WindowPosition((-4000).dp, 100.dp))) {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } }
            LaunchedEffect(Unit) {
                suspend fun measure(name: String, ms: Long = 9000) {
                    delay(1500)
                    val times = java.util.Collections.synchronizedList(ArrayList<Long>())
                    val cpu = os.processCpuTime; val t0 = System.nanoTime()
                    val watch = launch(Dispatchers.Unconfined) { LyricsBeat.frames.collect { times += System.nanoTime() } }
                    delay(ms); watch.cancel()
                    val used = (os.processCpuTime - cpu) * 100.0 / (System.nanoTime() - t0)
                    val gaps = times.zipWithNext { a, b -> (b - a) / 1e6 }.sorted()
                    if (gaps.isEmpty()) { println("%-26s sin dibujos".format(name)); return }
                    val mean = gaps.average(); val dev = Math.sqrt(gaps.sumOf { (it - mean) * (it - mean) } / gaps.size)
                    println("%-26s %5.1f por segundo · entre dibujos: normal %4.1f ms, 95 %% %4.1f, 99 %% %4.1f, peor %5.1f · desigual ±%4.1f · más de 30 ms: %d · CPU %.0f %%".format(
                        name, times.size * 1000.0 / ms, gaps[gaps.size / 2], gaps[(gaps.size * 0.95).toInt()], gaps[(gaps.size * 0.99).toInt()], gaps.last(), dev, gaps.count { it > 30 }, used))
                }
                Player.play(listOf(Song("p_sf9DFRgBE", "Columbia", "Quevedo", "https://i.ytimg.com/vi/p_sf9DFRgBE/hqdefault.jpg")))
                var w = 0; while ((Player.isLoading || Player.positionMs == 0L) && w++ < 200) delay(100)
                Player.seek(58_000)
                Nav.nowPlaying = true; delay(2500); measure("canción ampliada")
                windowFocused = false; measure("ampliada, otra ventana", 5000); windowFocused = true
                Nav.videoMode = true; delay(4000); measure("con el videoclip")
                Nav.videoMode = false; Player.useSong(); Nav.nowPlaying = false; Nav.side = SidePanel.Lyrics; delay(1500); measure("letra al lado", 6000)
                Runtime.getRuntime().halt(0)
            }
        }
    }
}
