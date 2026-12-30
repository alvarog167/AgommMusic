import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import javax.swing.SwingUtilities.invokeAndWait

/** Tu música en archivos: qué se lee de ellos, que suena, que nada va a la cuenta y que no se tocan. Uso: ArchivosLook <carpeta de prueba>. */
fun main(args: Array<String>) {
    fun shot(name: String) {
        lateinit var scene: ImageComposeScene
        invokeAndWait { scene = ImageComposeScene(1100, 720, Density(1f)) { AgommTheme(Green) { Box(Modifier.fillMaxSize().background(Color(0xFF101010))) { LocalScreen() } } } }
        repeat(40) { invokeAndWait { scene.render(System.nanoTime()).close() }; Thread.sleep(25) }
        invokeAndWait { File(AppDirs.data, "$name.png").writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes); scene.close() }; println(File(AppDirs.data, "$name.png").path)
    }
    fun wait(what: String, ms: Long = 15_000, f: () -> Boolean) { val t = System.currentTimeMillis(); while (!f()) { check(System.currentTimeMillis() - t < ms) { what }; Thread.sleep(30) } }
    val dir = File(args[0]); val before = dir.walk().filter { it.isFile }.associate { it to (it.length() to it.lastModified()) }
    invokeAndWait { Player.init() }
    shot("a-sin-carpeta"); LocalMusic.choose(dir)
    var t = System.currentTimeMillis(); val all = LocalMusic.load(); println("leídas ${all.size} en ${System.currentTimeMillis() - t} ms"); all.forEach { println("  ${it.title} | ${it.artist} | ${it.thumbnailUrl.takeLast(24)}") }
    t = System.currentTimeMillis(); LocalMusic.load(); println("otra vez en ${System.currentTimeMillis() - t} ms")
    fun one(title: String) = all.first { it.title == title }
    check(one("Canción con eñe").let { it.artist == "Grupo del barrio" && it.thumbnailUrl.startsWith("file:") }); check(one("Dúo").artist == "Uno, Dos"); check(one("Con Altura").artist == "Rosalía"); check(all.none { it.title == "notas" })
    shot("a-lista")
    val plays = PlayLog.entries().size
    for (s in all.filter { it.title != "roto" }) {
        t = System.currentTimeMillis(); invokeAndWait { Player.play(listOf(s), 0, source = "x") }
        wait("suena ${s.title}") { Player.isPlaying && !Player.isLoading && Player.positionMs > 200 }; println("suena ${s.title} a los ${System.currentTimeMillis() - t} ms, dura ${Player.durationMs}")
    }
    Thread.sleep(4000)
    // Un archivo estropeado: se pasa al siguiente y sigue en su sitio
    invokeAndWait { Player.play(listOf(one("roto"), one("Con Altura")), 0, source = "x") }; wait("salta el roto") { Player.current?.title == "Con Altura" && Player.positionMs > 200 }; println("el roto se salta")
    runBlocking {
        check(!LibraryStore.toggleLike(all[0]) && LibraryStore.likeAll(all) == 0 && LibraryStore.liked.none { LocalMusic.isOne(it.id) })
        val id = LibraryStore.createPlaylist("Prueba"); check(!LibraryStore.addToPlaylist(id, all[0]) && LibraryStore.addManyToPlaylist(id, all) == 0); check(Moments.add(all[0], 5000) == null)
        val found = VoiceFinder.find(listOf("pon mis archivos"), Voice.parse("pon mis archivos")); println("por voz: ${found?.name} ${found?.songs?.size}")
    }
    invokeAndWait { Player.play(listOf(one("Dúo")), 0, source = "x") }; Thread.sleep(500)
    check(PlayLog.entries().size == plays && LibraryStore.history.none { LocalMusic.isOne(it.id) }) { "no cuenta en el historial" }
    val after = dir.walk().filter { it.isFile }.associate { it to (it.length() to it.lastModified()) }; check(before == after) { "archivos cambiados: ${before.keys - after.keys}" }
    println("los archivos siguen igual. bien"); Runtime.getRuntime().halt(0)
}
