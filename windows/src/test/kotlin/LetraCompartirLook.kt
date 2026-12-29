@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.agomm.music.*
import com.agomm.music.ui.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences

/** Clic derecho en una frase de la letra: sale la ventana para compartirla. args: carpeta. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val song = Song("JGwWNGJdvx8", "Canción de prueba", "Artista de prueba", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg")
    val l = Lyrics(listOf("Primera frase inventada", "", "Segunda frase inventada", "Tercera, algo más larga que las otras", "Cuarta frase", "Quinta frase", "Sexta", "Séptima", "Octava").mapIndexed { i, t -> LyricLine(i * 4000L, t) }, "")
    var picked = -1
    val scene = ImageComposeScene(1000, 700, Density(1f)) {
        Row { LyricsView(l, androidx.compose.runtime.remember { LyricsClock() }, LyricsLook(androidx.compose.ui.text.TextStyle(fontFamily = Figtree, fontSize = 23.sp, lineHeight = 29.sp), gap = androidx.compose.ui.unit.Dp(18f), anchor = 0.3f), Modifier.fillMaxSize(), onHold = { picked = it; shareLyric(song, l, it) }) {} }
        Nav.lyric?.let { LyricShareDialog(it) { Nav.lyric = null } }
    }
    val start = System.nanoTime()
    fun run(ms: Int) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start); Thread.sleep(15) } }
    run(1500)
    scene.sendPointerEvent(PointerEventType.Move, Offset(80f, 225f)); run(100)
    scene.sendPointerEvent(PointerEventType.Press, Offset(80f, 225f), buttons = PointerButtons(isSecondaryPressed = true), button = PointerButton.Secondary); run(60)
    scene.sendPointerEvent(PointerEventType.Release, Offset(80f, 225f), buttons = PointerButtons(), button = PointerButton.Secondary); run(5000)
    ok("clic derecho en una frase", picked >= 0 && Nav.lyric != null, picked)
    ok("sin frases vacías", Nav.lyric?.lines?.none { it.isBlank() } == true, Nav.lyric?.lines.toString())
    File(args[0], "letra_pc.png").writeBytes(scene.render(System.nanoTime() - start).encodeToData(EncodedImageFormat.PNG)!!.bytes)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(0)
}
