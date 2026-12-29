@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences

/** La ventana de novedades, como sale al actualizar. Uso: NovedadesLookKt <carpeta> [en] */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 0); putBoolean("spotify_offer_shown", true) }
    Lang.init(AppDirs.data); Lang.choose(args.getOrElse(1) { "es" })
    val scene = ImageComposeScene(1000, 760, Density(1f)) { AgommTheme(Green) { WhatsNewDialog() } }
    val start = System.nanoTime(); repeat(40) { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - start); Thread.sleep(30) }
    File(args[0], "novedades.png").writeBytes(scene.render(System.nanoTime() - start).encodeToData()!!.bytes)
    println("hecho"); Runtime.getRuntime().halt(0)
}
