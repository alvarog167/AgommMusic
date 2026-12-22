import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.*
import java.nio.*
import java.util.prefs.Preferences
import kotlin.math.*

/** PCM en mono a 8 kHz del archivo, como lo descodifica Windows. */
internal fun pcm8k(file: File): FloatArray = MediaFoundation.session {
    MediaFoundation.audio(MediaFoundation.plain(file.readBytes())).use { r ->
        val out = FloatArray(8000 * 900); var n = 0; val step = r.rate / 8000.0; var acc = 0f; var c = 0; var pos = 0L; var limit = step
        while (r.next { _, d, size -> val b = d.getByteBuffer(0, size.toLong()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); var i = 0
            while (i + r.channels <= size / 2) { acc += b.get(i) / 32768f; c++; i += r.channels; if (++pos >= limit) { if (n < out.size) out[n++] = acc / c; acc = 0f; c = 0; limit += step } } } != null) Unit
        out.copyOf(n)
    }
}

/**
 * Cuánto se separa lo que dice el reloj del reproductor de lo que está sonando de verdad en Windows.
 * Se oye solo a sí mismo (casi en silencio). RelojKt <id,título,artista> <Oir.exe>
 */
fun main(args: Array<String>) = runBlocking {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    YouTubeMusic.init(AppDirs.base); Player.init(); Player.changeVolume(0.25f) // unos −48 dB: casi no se oye
    val (id, t, a) = args[0].split(','); val song = Song(id, t, a, "")
    Player.play(listOf(song)); while (Player.isLoading || Player.positionMs < 500) delay(50)
    Player.seek(60_000); delay(3000)
    val f = File(AppDirs.base, "oido.bin"); val told = ArrayList<Triple<Long, Double, Double>>()
    val p = ProcessBuilder(args[1], ProcessHandle.current().pid().toString(), "14", f.path).inheritIO().start()
    val field = Player.javaClass.getDeclaredField("player").apply { isAccessible = true }
    while (p.isAlive) { val m = field.get(Player) as javafx.scene.media.MediaPlayer; val q = System.nanoTime(); told += Triple(q, m.currentTime.toMillis(), Player.positionMs.toDouble()); delay(7) }
    val d = DataInputStream(BufferedInputStream(FileInputStream(f))); val head = ByteArray(12)
    val at = ArrayList<Pair<Long, Int>>(); val heard = FloatArray(8000 * 20); var n = 0
    while (d.available() >= 12) { d.readFully(head); val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN); val q = b.getLong(0) * 100; val c = b.getInt(8); val raw = ByteArray(c * 8); d.readFully(raw)
        val s = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer(); at += q to n
        for (i in 0 until c / 6) { var x = 0f; for (j in 0 until 6) x += s.get((i * 6 + j) * 2); if (n < heard.size) heard[n++] = x / 6 } }
    val file = AudioFetcher.javaClass.let { AppDirs.base.walkTopDown().first { it.name.startsWith(id) && it.length() > 500_000 && it.extension in setOf("m4a", "mp4", "webm") } }
    val ref = pcm8k(file); println("archivo ${file.name} ${ref.size / 8000} s · oído ${n / 8000.0} s, pico ${heard.take(n).maxOf { abs(it) }}")
    val gaps = ArrayList<Double>(); val gapsUi = ArrayList<Double>()
    for (k in 1..10) { // un segundo cada vez
        val from = k * 8000; if (from + 8000 > n) break
        val x = heard.copyOfRange(from, from + 4000); val q = at.last { it.second <= from }.let { it.first + (from - it.second) * 125_000L }
        val (tq, cur, ui) = told.minBy { abs(it.first - q) }; val guess = ((cur + (q - tq) / 1e6) * 8).toInt()
        val best = (guess - 8000..guess + 8000).maxBy { o -> if (o < 0 || o + 4000 > ref.size) -1.0 else { var s = 0.0; var e = 1e-9; for (i in 0 until 4000 step 2) { s += x[i] * ref[o + i]; e += ref[o + i] * ref[o + i] }; s / sqrt(e) } }
        // Lo que de verdad suena menos lo que dice el reloj
        gaps += best / 8.0 - (cur + (q - tq) / 1e6); gapsUi += best / 8.0 - ui
    }
    println("suena − reloj directo (ms): " + gaps.joinToString { "%.0f".format(it) }); println("suena − posición de la app (ms): " + gapsUi.joinToString { "%.0f".format(it) })
    val steps = told.zipWithNext().filter { it.first.second != it.second.second }; println("el reloj directo cambia ${steps.size} veces en ${told.size} lecturas"); Runtime.getRuntime().halt(0)
}
