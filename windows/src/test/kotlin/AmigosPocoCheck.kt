import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La pantalla de Amigos pregunta al servidor cada rato, y nada con la ventana minimizada o detrás de otra. Con un servidor de mentira. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    States.create(); Names.init(File(AppDirs.data, "n.json").apply { parentFile.mkdirs(); writeText("""{"uname":"yo.mismo","name":"Yo"}""") }, { true }) { _, _ -> 0 to null }; val asked = java.util.concurrent.atomic.AtomicInteger()
    Friends.init(File(AppDirs.data, "f.json"), { true }) { _, _ -> asked.incrementAndGet(); 200 to JSONObject().put("friends", JSONArray().put(JSONObject().put("id", 2).put("user", "ana").put("name", "Ana"))) }
    Friends.close = 400; var t = 0L
    val scene = ImageComposeScene(1000, 700, Density(1f)) { AgommTheme(Green) { FriendsScreen() } }
    fun run(ms: Int): Int { val n = asked.get(); val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { t += 20_000_000; invokeAndWait { Snapshot.sendApplyNotifications(); scene.render(t) }; Thread.sleep(15) }; return asked.get() - n }
    val seen = run(1500); invokeAndWait { windowShown = false }; run(100); val hidden = run(1500)
    invokeAndWait { windowShown = true }; val back = run(1000); invokeAndWait { windowFocused = false }; run(100); val behind = run(1500)
    args.firstOrNull()?.let { File(it, "amigos-poco.png").writeBytes(scene.render(t + 1).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) }
    println("a la vista $seen, minimizada $hidden, al volver $back, detrás de otra $behind")
    val ok = seen in 2..5 && hidden == 0 && back in 1..4 && behind == 0
    println(if (ok) "TODO BIEN" else "1 MAL"); Runtime.getRuntime().halt(if (ok) 0 else 1)
}
