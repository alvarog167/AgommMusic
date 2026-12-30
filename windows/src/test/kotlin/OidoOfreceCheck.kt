@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.unit.*
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Si el asistente no encuentra lo que le piden, ofrece el oído mejorado; no lo baja sin pulsarlo. args: un wav con algo que no existe y la carpeta del PNG. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("voice", true); putBoolean("voice_talks", false) }
    YouTubeMusic.init(AppDirs.data); States.create(); invokeAndWait { Player.init(); Player.changeVolume(0f) }
    lateinit var scene: ImageComposeScene; val t0 = System.nanoTime()
    invokeAndWait { scene = ImageComposeScene(560, 200, Density(1f)) { AgommTheme(Green) { AmbientBackground { Box(Modifier.fillMaxSize().padding(20.dp), Alignment.TopCenter) { VoicePanel() } } } } }
    fun run(ms: Int) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - t0) }; Thread.sleep(20) } }
    invokeAndWait { Assistant.wav = args[0]; Assistant.press() }
    val t = System.currentTimeMillis(); while (Assistant.state != Assistant.State.ANSWER && System.currentTimeMillis() - t < 30_000) run(50)
    run(500); println("«${Assistant.heard}» → ${Assistant.answer} · no ha salido: ${Assistant.missed}")
    File(args[1], "ofrece.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
    val ok = Assistant.missed && !BetterEar.ready && BetterEar.progress == null
    println(if (ok) "TODO BIEN" else "1 MAL"); Runtime.getRuntime().halt(if (ok) 0 else 1)
}
