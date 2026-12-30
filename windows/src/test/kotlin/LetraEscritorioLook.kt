@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.awt.Rectangle
import java.io.File
import java.util.prefs.Preferences

/** «Letra en el escritorio»: qué verso y palabra toca, dónde se coloca y cómo se ve sobre un fondo claro y oscuro. Sin volumen ni ventana. Uso: LetraEscritorioLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0; fun ok(n: String, v: Boolean) { println((if (v) "ok   " else "MAL  ") + n); if (!v) bad++ }
    val l = Lyrics(listOf(LyricLine(1000, "Hola mundo", listOf(LyricWord(1000, 1400, "Hola "), LyricWord(1500, 1900, "mundo"))), LyricLine(5000, "Otra")), "", byWord = true)
    ok("antes de cantar", DeskLyrics.at(l, 500) == -1 to 0); ok("primera palabra", DeskLyrics.at(l, 1200) == 0 to 1); ok("segunda", DeskLyrics.at(l, 1600) == 0 to 2); ok("sin palabras, entera", DeskLyrics.at(l, 6000) == 1 to Int.MAX_VALUE)
    val one = listOf(Rectangle(0, 0, 1920, 1080)); ok("sin mover, donde siempre", DeskLyrics.place(one) == null)
    DeskLyrics.moved(300, 800); ok("donde se dejó", DeskLyrics.place(one)?.x == 300); DeskLyrics.moved(2500, 100); ok("en una pantalla quitada, no", DeskLyrics.place(one) == null); ok("con ella puesta, sí", DeskLyrics.place(one + Rectangle(1920, 0, 1920, 1080)) != null)
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Player.play(listOf(Song("djV11Xbc914", "Take On Me", "a-ha", "https://i.ytimg.com/vi/djV11Xbc914/mqdefault.jpg")), startMs = 58_000) }
    var scene: ImageComposeScene? = null
    ui { scene = ImageComposeScene(DeskLyrics.WIDTH, DeskLyrics.height, Density(1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color.White, Color(0xFF6A8FB5), Color(0xFF101418))))) { DeskLyricsView {} } } } }
    fun run(ms: Long, name: String) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { ui { scene!!.render(System.nanoTime()) }; Thread.sleep(30) }; ui { File(args[0], "$name.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes) } }
    run(9000, "desk1"); ui { scene!!.sendPointerEvent(PointerEventType.Enter, Offset(400f, 60f)); scene!!.sendPointerEvent(PointerEventType.Move, Offset(402f, 61f)) }; run(1200, "desk2")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(0)
}
