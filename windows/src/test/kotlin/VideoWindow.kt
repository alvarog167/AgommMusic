import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.agomm.music.NewPipeDownloader
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.ui.VideoSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

@Suppress("UNCHECKED_CAST")
private fun <T> setState(name: String, v: T) {
    val f = Player::class.java.getDeclaredField("$name\$delegate"); f.isAccessible = true
    (f.get(Player) as MutableState<T>).value = v
}

/** Prueba visual del modo vídeo: ventana con el videoclip sincronizado a una posición simulada (sin sonido). */
fun main(args: Array<String>) {
    NewPipe.init(NewPipeDownloader.instance, Localization("es", "ES"), ContentCountry("ES"))
    javafx.application.Platform.startup {}
    javafx.application.Platform.setImplicitExit(false)
    application {
        val st = rememberWindowState(width = 960.dp, height = 580.dp)
        Window(onCloseRequest = ::exitApplication, state = st, title = "Prueba modo vídeo", alwaysOnTop = true) {
            VideoSurface(Song(args[0], "Prueba", "Prueba", ""), Modifier.fillMaxSize())
            LaunchedEffect(Unit) {
                window.toFront(); window.requestFocus()
                setState("isPlaying", true)
                val robot = java.awt.Robot()
                fun shot() = robot.createScreenCapture(window.bounds)
                var began = System.currentTimeMillis(); var from = 60_000L; var playing = true
                launch { while (true) { setState("positionMs", if (playing) from + System.currentTimeMillis() - began else from); delay(30) } }
                var n = 0
                suspend fun step(name: String) {
                    println(name); delay(3000)
                    val at = Player.positionMs; val img = shot()
                    javax.imageio.ImageIO.write(img, "png", java.io.File(args[1] + "-${n++}.png"))
                    println("  captura en el segundo ${at / 1000.0}")
                }
                step("abrir en 1:00")
                from = 150_000; began = System.currentTimeMillis(); step("saltar a 2:30")
                from = 20_000; began = System.currentTimeMillis(); step("volver a 0:20")
                from = Player.positionMs; playing = false; setState("isPlaying", false); delay(1000); step("pausa")
                exitApplication()
            }
        }
    }
    System.exit(0)
}
