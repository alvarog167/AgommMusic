import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.ui.AgommTheme
import com.agomm.music.ui.Green
import com.agomm.music.ui.MiniPlayer
import com.agomm.music.ui.MiniWindowButtons
import kotlinx.coroutines.delay

/** Prueba visual del reproductor flotante sin barra de Windows. Uso: MiniWindowCheckKt <png> */
@Suppress("UNCHECKED_CAST")
fun main(args: Array<String>) {
    val f = Player::class.java.getDeclaredField("queue\$delegate"); f.isAccessible = true
    (f.get(Player) as MutableState<List<Song>>).value = listOf(Song("RgKAFK5djSk", "See You Again (feat. Charlie Puth)", "Wiz Khalifa, Charlie Puth", "https://i.ytimg.com/vi/RgKAFK5djSk/hqdefault.jpg"))
    application {
        val st = rememberWindowState(size = DpSize(400.dp, 150.dp), position = WindowPosition(200.dp, 200.dp))
        Window(onCloseRequest = ::exitApplication, state = st, title = "Mini", undecorated = true, transparent = true, alwaysOnTop = true, resizable = false) {
            AgommTheme(Green) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp))) {
                    WindowDraggableArea { MiniPlayer {} }
                    MiniWindowButtons({}, {}, Modifier.align(Alignment.TopEnd))
                }
            }
            LaunchedEffect(Unit) {
                delay(4000)
                val b = window.bounds
                val img = java.awt.Robot().createScreenCapture(java.awt.Rectangle(b.x - 20, b.y - 20, b.width + 40, b.height + 40))
                javax.imageio.ImageIO.write(img, "png", java.io.File(args[0]))
                exitApplication()
            }
        }
    }
}
