import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La copia de seguridad en Ajustes y su aviso, en PNG. Uso: CopiaLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val now = System.currentTimeMillis()
    fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        lateinit var scene: ImageComposeScene
        invokeAndWait { scene = ImageComposeScene(860, 460, Density(1f)) { AgommTheme(Green) { content() } } }
        repeat(25) { invokeAndWait { scene.render(System.nanoTime()) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], name).writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes); scene.close() }
    }
    shot("pc-copia.png") { Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState())) { BackupSettings() } }
    shot("pc-copia2.png") { RestoreDialog(now - 9 * 86_400_000L, Backup.Missing(3, 35, 1, 2, 240, 0, 4), {}) {} }
    Runtime.getRuntime().halt(0)
}
