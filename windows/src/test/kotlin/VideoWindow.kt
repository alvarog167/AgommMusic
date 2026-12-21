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
                var pos = 60_000L
                repeat(70) { setState("positionMs", pos); delay(250); pos += 250 }
                val b = window.bounds
                val img = java.awt.Robot().createScreenCapture(java.awt.Rectangle(b.x, b.y, b.width, b.height))
                javax.imageio.ImageIO.write(img, "png", java.io.File(args[1]))
                println("CAPTURA ${b.width}x${b.height}")
                exitApplication()
            }
        }
    }
    System.exit(0)
}
