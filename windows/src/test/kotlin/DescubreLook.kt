@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Descubre deslizando» en PNG, con canciones de verdad pero sin sonido: que pase sola, y que se salte la que no suena. Uso: DescubreLookKt <carpeta>. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    val list = listOf("fJ9rUzIMcZQ" to "Bohemian Rhapsody", "mala" to "Esta no suena", "9bZkp7q19f0" to "Gangnam Style", "kJQP7kiw5Fk" to "Despacito (con una versión de título muy largo para ver cómo se corta)").map { (id, t) -> Song(id, t, "Artista de $t", "https://i.ytimg.com/vi/$id/hqdefault.jpg") }
    class Deck : YearDeck { override val durationMs = 200_000L; override val positionMs = 1_000L; var on = false; override fun play() { on = true }; override fun pause() { on = false }; override fun level(v: Float) {}; override fun close() { on = false } }
    val t = Tasting(Tasted(null), { false }, Taste::trackKey) { _, _ -> emptyList() }; val scope = CoroutineScope(Dispatchers.Main + SupervisorJob()); val liked = HashSet<String>()
    lateinit var pager: PagerState; lateinit var scene: ImageComposeScene; lateinit var sound: YearSound
    invokeAndWait {
        t.add(list); sound = YearSound(scope, false, emptyMap(), { s, _ -> if (s.id == "mala") null else Deck() }, { _, _ -> listOf(0L to "Is this the real life? Is this just fantasy?") }, {})
        scene = ImageComposeScene(520, 820, Density(1f), coroutineContext = Dispatchers.Main) { AgommTheme(Green) { pager = rememberPagerState { t.songs.size }
            TastingStage(t, { true }, pager, sound, false, {}, Green, { s, m -> Box(m) { Thumb(s.thumbnailUrl, Modifier.fillMaxSize(), 0.dp); Sharper(s.thumbnailUrl.replace("hqdefault", "sddefault")) } }, { animatedCoverColor(it.thumbnailUrl) }, TastingActs({ it.id in liked }, { liked += it.id }, {}, {}, {}, {}), Modifier.fillMaxSize()) } }
    }
    fun run(ms: Long, name: String? = null) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime()) }; Thread.sleep(25) }; if (name != null) invokeAndWait { File(args[0], name).writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes) } }
    var bad = 0; fun ok(b: Boolean, w: String) { println((if (b) "ok   " else "MAL  ") + w); if (!b) bad++ }
    run(5_000, "pc-descubre.png"); ok(pager.settledPage == 0 && sound.song?.id == "fJ9rUzIMcZQ", "empieza por la primera")
    run(29_000); ok(pager.settledPage == 1, "a los 30 s pasa sola (va por ${pager.settledPage})")
    run(17_000, "pc-descubre2.png"); ok(pager.settledPage == 2 && sound.song?.id == "9bZkp7q19f0", "la que no suena se salta (va por ${pager.settledPage}, suena ${sound.song?.title})")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
