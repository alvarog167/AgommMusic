import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** El diálogo de compartir y «Tus momentos», en PNG. Uso: CompartirLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val song = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
    val image = runBlocking { ShareImages.song(song) }
    lateinit var s: ImageComposeScene
    invokeAndWait {
        Moments.add(song, 83_000)
        s = ImageComposeScene(1180, 520, Density(1f)) { AgommTheme(Green) { Row(Modifier.fillMaxSize().background(Color.Black).padding(20.dp), Arrangement.spacedBy(20.dp)) {
            ShareView(song.title, song.artist, image, false, false, {}, {}, {}, null, "1:23", true)
            MomentsView {}
        } } }
    }
    repeat(40) { invokeAndWait { s.render(System.nanoTime()) }; Thread.sleep(25) }
    invokeAndWait { File(args[0], "pc-compartir.png").writeBytes(s.render(System.nanoTime()).encodeToData()!!.bytes) }
    Runtime.getRuntime().halt(0)
}
