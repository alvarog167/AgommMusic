import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Qué puedes pedir» en PNG, y que cada ejemplo se entienda. Uso: IdeasLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val bad = assistantIdeas().flatMap { (_, t) -> Regex("«([^»]+)»").findAll(t).map { it.groupValues[1] } }.filter { Voice.parse(it, false, true).kind.name == "FREE" && "Columbia" !in it }
    println(if (bad == listOf("de la cola")) "TODO BIEN" else "MAL $bad")
    lateinit var scene: ImageComposeScene
    invokeAndWait { scene = ImageComposeScene(860, 640, Density(1f)) { AgommTheme(Green) { IdeasDialog {} } } }
    repeat(25) { invokeAndWait { scene.render(System.nanoTime()) }; Thread.sleep(25) }
    invokeAndWait { File(args[0], "pc-ideas.png").writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes); scene.close() }
    Runtime.getRuntime().halt(0)
}
