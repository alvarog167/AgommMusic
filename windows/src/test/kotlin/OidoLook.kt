@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences

/** Los ajustes del asistente, con el oído mejorado sin bajar. Uso: OidoLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    Preferences.userRoot().node("agommmusic").apply { putBoolean("voice", true) }; States.create()
    val scene = ImageComposeScene(900, 620, Density(1f)) { AgommTheme(Green) { Column(Modifier.padding(20.dp)) { VoiceSettings() } } }
    repeat(12) { Snapshot.sendApplyNotifications(); scene.render(it * 40_000_000L); Thread.sleep(20) }
    File(args[0], "oido.png").writeBytes(scene.render(600_000_000L).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
    println("bien"); Runtime.getRuntime().halt(0)
}
