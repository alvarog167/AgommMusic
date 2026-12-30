@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «En números» de una playlist, en PNG, con escuchas inventadas. Uso: NumerosLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val who = listOf("Queen", "Nirvana", "Queen", "a-ha", "Los Fabulosos Cadillacs y amigos", "Adele", "Queen", "Oasis", "Blur")
    val list = who.mapIndexed { i, a -> Song("n$i", "Canción $i", a, "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg") }; val now = System.currentTimeMillis()
    val d = ListNumbers.of(list, (0 until 143).map { SongStory.Play(list[it * it % 7], now - it * 9_000_000L, 200_000) }, Taste::trackKey)
    var scene: ImageComposeScene? = null
    invokeAndWait { scene = ImageComposeScene(500, 800, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { Box { ListNumbersBox("Para el coche", list, d) {} } } } }
    val end = System.currentTimeMillis() + 2500
    while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }
    invokeAndWait { File(args[0], "pc-numeros.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }; Runtime.getRuntime().halt(0)
}
