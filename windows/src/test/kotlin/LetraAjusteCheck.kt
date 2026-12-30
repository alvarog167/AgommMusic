@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Ajustar la letra» con letras de verdad: antes/después, otra versión, como estaba, y que se quede guardado. Uso: LetraAjusteCheckKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val s = Song("djV11Xbc914", "Take On Me", "a-ha", ""); val r = LyricsRepository
    fun disk() = File(AppDirs.base, "lyrics/${s.id}.json").let { if (it.isFile) org.json.JSONObject(it.readText()) else null }
    fun first(l: Lyrics?) = l?.synced?.first { it.text.isNotBlank() }?.timeMs ?: -1
    runBlocking {
        val a = r.lyricsFor(s, 228f)!!; val t = first(a); ok("hay letra", a.isSynced, "$t ms, ${a.synced.size} líneas")
        r.nudge(s.id, 250); r.nudge(s.id, 250); r.nudge(s.id, -250); val b = r.lyricsFor(s, 228f)!!
        ok("sale un cuarto de segundo después", first(b) == t + 250 && b.mine); ok("guardada", disk()!!.getBoolean("mine") && disk()!!.getJSONArray("synced").length() == a.synced.size)
        ok("las palabras también", a.synced.zip(b.synced).all { (x, y) -> x.words.zip(y.words).all { (p, q) -> q.timeMs == p.timeMs + 250 && q.endMs == p.endMs + 250 } })
        // Mientras se cuadraba con la voz, se corrige a mano: vale lo corregido
        r.reset(s.id); val c = r.lyricsFor(s, 228f)!!; ok("como estaba", first(c) == t && !c.mine)
        val gate = CompletableDeferred<Unit>(); val job = async { r.fit(s, c) { gate.await(); Array(2_000) { FloatArray(4) } } }
        delay(200); r.nudge(s.id, 1_000); gate.complete(Unit); val got = job.await()
        ok("no se pierde al cuadrar", first(got) == t + 1_000 && first(r.lyricsFor(s, 228f)) == t + 1_000 && disk()!!.getBoolean("mine"))
        r.reset(s.id); r.lyricsFor(s, 228f)
        val all = r.others(s, 228f); println("     versiones: " + all.map { "${it.synced.size} líneas, por palabras ${it.byWord}, desde ${first(it)}" })
        ok("hay otras", all.size > 1); ok("la primera, la de siempre", all[0].synced == r.lyricsFor(s, 228f)!!.synced)
        all.getOrNull(1)?.let { r.use(s.id, it); val n = r.lyricsFor(s, 228f)!!; ok("se pone la otra", n.synced == it.synced && n.mine && !n.fitted && disk()!!.getBoolean("mine")) }
        r.reset(s.id); ok("y se vuelve", r.lyricsFor(s, 228f)!!.let { it.synced == all[0].synced && !it.mine })
    }
    // Los botones
    val said = ArrayList<String>()
    val scene = ImageComposeScene(380, 130, Density(1f)) { Box(Modifier.fillMaxSize().background(Color(0xFF3A5A78)).padding(12.dp)) { LyricsAdjust(s, true, { 228f }, Green, { said += it }) } }; val t0 = System.nanoTime()
    fun run(ms: Long, f: () -> Boolean = { false }): Boolean { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { var y = false; invokeAndWait { Snapshot.sendApplyNotifications(); scene.render(System.nanoTime() - t0); y = f() }; if (y) return true; Thread.sleep(16) }; return false }
    fun click(x: Float, y: Float) { invokeAndWait { scene.sendPointerEvent(PointerEventType.Press, Offset(x, y)); scene.sendPointerEvent(PointerEventType.Release, Offset(x, y)) }; run(300) }
    fun now() = runBlocking { r.lyricsFor(s, 228f) }
    val t = first(now()); run(300); click(320f, 40f); click(320f, 40f); click(320f, 40f); ok("botón Después", first(now()) == t + 750, first(now()) - t); click(60f, 40f); ok("botón Antes", first(now()) == t + 500)
    invokeAndWait { File(args[0], "pc-ajustar.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    click(100f, 85f); ok("botón Otra letra", run(10_000) { now()?.fitted == false && now()?.mine == true }, said); invokeAndWait { File(args[0], "pc-ajustar2.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData(EncodedImageFormat.PNG)!!.bytes) }
    click(280f, 85f); ok("botón Como estaba", run(5_000) { now()?.mine == false && first(now()) == t })
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
