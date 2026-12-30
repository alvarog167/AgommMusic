@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Quién la hizo» y «Sobre el artista», en PNG. Uso: CreditosLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val song = Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg")
    var scene: ImageComposeScene? = null
    invokeAndWait { scene = ImageComposeScene(480, 640, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { Box { androidx.compose.foundation.layout.Column { CreditsBox(song, Credits.Sheet(listOf(Credits.Row("Interpretada por", listOf("Queen")), Credits.Row("Escrita por", listOf("Freddie Mercury")), Credits.Row("Producida por", listOf("Queen", "Roy Thomas Baker"))), "Columbia") to null); BioView(Bio(List(9) { "Queen es una banda británica de rock formada en 1970 en Londres." }.joinToString(" "), "https://es.wikipedia.org/wiki/Queen"), Green) {} } } } } }
    val end = System.currentTimeMillis() + 2500
    while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }
    invokeAndWait { File(args[0], "pc-creditos.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }; Runtime.getRuntime().halt(0)
}
