import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import javax.swing.SwingUtilities

/** Prueba de "Tu año", igualar volumen y la rueda suave (otro LOCALAPPDATA + AGOMM_TEST=1). args: salida */
fun main(args: Array<String>) {
    val out = File(args[0]).apply { mkdirs() }
    fun ok(c: Boolean, m: String) = println((if (c) "OK   " else "FAIL ") + m)
    val songs = listOf(
        Song("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee", "https://i.ytimg.com/vi/kJQP7kiw5Fk/hqdefault.jpg"),
        Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg"),
        Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"),
        Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg"),
        Song("09R8_2nJtjg", "Sugar", "Maroon 5", "https://i.ytimg.com/vi/09R8_2nJtjg/hqdefault.jpg"),
        Song("hT_nvWreIhg", "Counting Stars", "OneRepublic", "https://i.ytimg.com/vi/hT_nvWreIhg/hqdefault.jpg"),
        Song("RgKAFK5djSk", "See You Again", "Wiz Khalifa", "https://i.ytimg.com/vi/RgKAFK5djSk/hqdefault.jpg")
    )
    // Escuchas inventadas de este año (más en noviembre, sobre todo por la noche)
    val zone = ZoneId.systemDefault()
    val rnd = java.util.Random(7)
    val lines = StringBuilder()
    for (i in 0 until 900) {
        val month = if (rnd.nextInt(3) == 0) 11 else 1 + rnd.nextInt(11)
        val day = 1 + rnd.nextInt(28)
        val hour = if (rnd.nextInt(3) > 0) 20 + rnd.nextInt(4) else rnd.nextInt(24)
        val at = LocalDate.of(2026, month, day).atTime(hour, rnd.nextInt(60)).atZone(zone).toInstant().toEpochMilli()
        val s = songs[minOf(rnd.nextInt(songs.size), rnd.nextInt(songs.size))]
        lines.append(s.toJson().put("at", at).put("ms", 150_000L + rnd.nextInt(90_000)).toString()).append('\n')
    }
    File(AppDirs.data, "plays.jsonl").writeText(lines.toString())
    val r = YearRecap.compute(2026, PlayLog.entries(0))
    println("recap: min=${r.minutes} plays=${r.plays} songs=${r.songsCount} artists=${r.artistsCount} top=${r.topArtists.map { it.first }} months=${r.months} moment=${r.moment} best=${r.bestDay}")
    ok(r.plays == 900 && r.topArtists.isNotEmpty() && r.months[10] == r.months.max() && r.moment == 2, "Tu año calculado (noviembre y noches)")

    // Igualar volumen
    runBlocking { songs.take(3).forEach { Loudness.fetch(it.id) } }
    songs.take(3).forEach { println("gain ${it.title}: " + "%.3f".format(Loudness.gain(it.id))) }
    ok(songs.take(3).any { Loudness.gain(it.id) < 0.99 }, "Loudness baja las canciones fuertes")
    ok(File(AppDirs.data, "loudness.json").exists(), "loudness.json guardado")

    YouTubeMusic.init(AppDirs.base)
    val pid = LibraryStore.createPlaylist("Larga")
    LibraryStore.addManyToPlaylist(pid, (0 until 60).map { i -> songs[i % songs.size].let { it.copy(id = it.id.take(9) + "%02d".format(i), title = "${it.title} $i") } })
    java.util.prefs.Preferences.userRoot().node("agommmusic").putInt("whats_new", 17)
    var scene: ImageComposeScene? = null
    SwingUtilities.invokeAndWait {
        Player.init()
        scene = ImageComposeScene(1320, 860, Density(1f)) {
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } }
        }
    }
    val t0 = System.nanoTime()
    fun frame() = SwingUtilities.invokeAndWait { scene!!.render(System.nanoTime() - t0) }
    fun run(ms: Long, name: String?) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { frame(); Thread.sleep(16) }
        if (name != null) SwingUtilities.invokeAndWait { File(out, "$name.png").writeBytes(scene!!.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    fun go(s: Screen) = SwingUtilities.invokeAndWait { Nav.go(s) }

    // Rueda suave: un golpe de rueda y fotos a mitad del deslizamiento
    go(Screen.PlaylistView(pid)); run(2500, "s0_antes")
    SwingUtilities.invokeAndWait { scene!!.sendPointerEvent(PointerEventType.Move, Offset(800f, 500f)) }
    SwingUtilities.invokeAndWait { scene!!.sendPointerEvent(PointerEventType.Scroll, Offset(800f, 500f), scrollDelta = Offset(0f, 3f)) }
    run(40, "s1_40ms"); run(80, "s2_120ms"); run(200, "s3_320ms"); run(600, "s4_fin")

    go(Screen.Stats); run(2500, "y_stats")
    go(Screen.Year)
    for (p in 0 until 9) { run(3000, "y_p$p"); if (p < 8) run(6100, null) }
    println("ok"); Runtime.getRuntime().halt(0)
}
