import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait
import org.json.JSONArray

/**
 * Las pantallas del PC con una biblioteca inventada, para repasarlas y para el vídeo. Sin ventanas ni sonido.
 * Con CLIPS=1, en vez de una foto por pantalla graba una carpeta de JPG a 30 por segundo.
 * Uso: VideoLookKt <carpeta con canciones.json y escuchas.txt> <carpeta para los PNG> <ancho> <alto> [pantallas…]
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    val (dir, out) = args; val w = args[2].toInt(); val h = args[3].toInt(); val only = args.drop(4)
    val songs = JSONArray(File(dir, "canciones.json").readText()).let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Song(it.getString("song_id"), it.getString("title"), it.getString("artist"), it.getString("thumbnail_url")) } }.filter { "hristmas" !in it.title }
    val byId = songs.associateBy { it.id }
    File(AppDirs.data, "plays.jsonl").writeText(File(dir, "escuchas.txt").readLines().mapNotNull { l -> l.split('|').let { (id, at, ms) -> byId[id]?.toJson()?.put("at", at.toLong())?.put("ms", ms.toLong())?.put("dur", 215_000) } }.joinToString("\n", postfix = "\n"))
    YouTubeMusic.init(AppDirs.base)
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 9999); putBoolean("spotify_offer_shown", true); putBoolean("voice", true) }
    val ids = listOf("Para el coche" to 0, "Gym" to 9, "Fiesta" to 21, "Verano 2026" to 34, "De noche" to 52).map { (n, from) -> LibraryStore.createPlaylist(n).also { LibraryStore.addManyToPlaylist(it, songs.drop(from).take(24)) } }
    LibraryStore.likeAll(songs.filterIndexed { i, _ -> i % 3 == 1 })
    Pins.set(LibraryStore.cloudId(ids[0])!!, true)
    var scene: ImageComposeScene? = null
    invokeAndWait {
        Player.init(); Player.toggleMute(); Player.play(System.getenv("SONG")?.let { t -> songs.filter { it.title.startsWith(t) } + songs } ?: songs.drop(4).take(30), startMs = 40_000, source = "Para el coche")
        scene = ImageComposeScene(w, h, Density(System.getenv("SCALE")?.toFloat() ?: 1f), coroutineContext = kotlinx.coroutines.Dispatchers.Main) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    fun run(ms: Long, name: String? = null) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene!!.render(System.nanoTime()) }; Thread.sleep(40) }
        if (name != null) invokeAndWait { File(out, "$name.png").writeBytes(scene!!.render(System.nanoTime()).encodeToData()!!.bytes) }
    }
    val clips = System.getenv("CLIPS") != null
    val pool = java.util.concurrent.Executors.newFixedThreadPool(3)
    /** Graba [ms] a 30 por segundo mientras [act] corre a cada fotograma (número de fotograma). */
    fun clip(name: String, ms: Long, act: (Int) -> Unit = {}) {
        if (!clips || only.isNotEmpty() && name !in only) return
        val to = File(out, name).apply { deleteRecursively(); mkdirs() }; val t0 = System.nanoTime(); var late = 0
        for (i in 0 until (ms * 30 / 1000).toInt()) {
            val due = t0 + i * 33_333_333L; val left = (due - System.nanoTime()) / 1_000_000; if (left > 0) Thread.sleep(left) else late++
            invokeAndWait { act(i); val img = scene!!.render(System.nanoTime()); val copy = org.jetbrains.skia.Bitmap().apply { allocN32Pixels(w, h); img.readPixels(this) }; pool.execute { File(to, "%04d.jpg".format(i)).writeBytes(org.jetbrains.skia.Image.makeFromBitmap(copy).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 93)!!.bytes); copy.close() } }
        }
        println("$name: tarde $late")
    }
    /** Rueda del ratón suave entre los fotogramas [from] y [to]. */
    fun wheel(i: Int, from: Int, to: Int, x: Float = w * .6f, y: Float = h * .55f, dy: Float = .35f) { if (i in from until to) scene!!.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Scroll, androidx.compose.ui.geometry.Offset(x, y), scrollDelta = androidx.compose.ui.geometry.Offset(0f, dy)) }
    if (clips) {
        run(9_000); invokeAndWait { Nav.go(Screen.Home) }; run(5_000)
        clip("inicio", 4_000) { i -> wheel(i, 24, 110) }
        invokeAndWait { Nav.go(Screen.PlaylistView(ids[0])) }; run(2_500)
        clip("lista", 4_000) { i -> wheel(i, 30, 100) }
        clip("letra", 7_000) { i -> if (i == 12) Nav.toggleSide(SidePanel.Lyrics) }
        clip("cola", 3_000) { i -> if (i == 8) Nav.toggleSide(SidePanel.Queue) }
        invokeAndWait { Nav.side = SidePanel.None; Nav.go(Screen.Home) }; run(1_500)
        clip("buscar", 6_000) { i -> if (i == 6) { Nav.searchQuery = "Anuel AA"; Nav.go(Screen.Search) }; wheel(i, 110, 170) }
        invokeAndWait { Nav.go(Screen.Home) }; run(800)
        clip("resumen", 5_000) { i -> if (i == 6) Nav.go(Screen.Stats); wheel(i, 60, 140) }
        clip("podcasts", 3_000) { i -> if (i == 6) Nav.go(Screen.Podcasts) }
        clip("colores", 4_000) { i -> if (i == 0) { Nav.settingsPage = SettingsPage.LOOK; Nav.go(Screen.Settings) } else if (i % 16 == 14) Accent.options.getOrNull(1 + i / 16)?.let { Accent.choose(it.first); Accent.current = Accent.target } }
        invokeAndWait { Accent.choose("Verde"); Accent.current = Accent.target; Nav.go(Screen.PlaylistView(ids[0])); Nav.nowPlaying = true }; run(4_000)
        clip("grande", 6_000)
        pool.shutdown(); pool.awaitTermination(60, java.util.concurrent.TimeUnit.SECONDS); println("hecho"); Runtime.getRuntime().halt(0)
    }
    fun shot(name: String, ms: Long, act: () -> Unit) { if (only.isNotEmpty() && name !in only) return; invokeAndWait(act); run(ms, name) }
    run(5_000)
    shot("inicio", 5_000) { Nav.go(Screen.Home) }
    shot("buscar", 5_000) { Nav.go(Screen.Search) }
    shot("playlist", 3_000) { Nav.go(Screen.PlaylistView(ids[0])) }
    shot("megusta", 2_500) { Nav.go(Screen.Liked) }
    shot("resumen", 4_000) { Nav.go(Screen.Stats) }
    shot("podcasts", 5_000) { Nav.go(Screen.Podcasts) }
    shot("descargas", 2_000) { Nav.go(Screen.Downloads) }
    shot("jam", 2_500) { Nav.go(Screen.Jam) }
    shot("ajustes", 2_000) { Nav.go(Screen.Settings) }
    shot("letra", 5_000) { Nav.go(Screen.PlaylistView(ids[1])); Nav.toggleSide(SidePanel.Lyrics) }
    shot("cola", 2_000) { Nav.toggleSide(SidePanel.Queue) }
    shot("grande", 5_000) { Nav.nowPlaying = true }
    println("hecho"); Runtime.getRuntime().halt(0)
}
