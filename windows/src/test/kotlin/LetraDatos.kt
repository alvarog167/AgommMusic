import com.agomm.music.*
import kotlinx.coroutines.*
import org.json.*
import java.io.*
import java.net.*
import kotlin.math.*

internal fun voice(file: File): Array<FloatArray> = MediaFoundation.session {
    MediaFoundation.audio(MediaFoundation.plain(file.readBytes())).use { r -> val v = VoiceTrack(r.rate, r.channels)
        while (r.next { _, d, size -> v.add(d.getByteBuffer(0, size.toLong()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(), size / 2) } != null) Unit
        v.bands() } }

class W(val at: Double, val end: Double, val text: String); class L(val at: Double, val end: Double, val text: String, val words: List<W>)
class Datos(val name: String, val seconds: Double, val v: Array<FloatArray>, val source: String, val lines: List<L>, val lrc: List<Pair<Double, String>>)

fun enc(x: String) = URLEncoder.encode(x, "UTF-8")!!
fun cached(name: String, url: String) = File(AppDirs.base, "letra-prueba").apply { mkdirs() }.let { File(it, name) }.let { f -> if (!f.exists()) f.writeText(runCatching { URL(url).readText() }.getOrElse { "{}" }); f.readText() }

/** "título - artista" → su audio de YouTube Music, la letra con palabras y la de LRCLIB. */
suspend fun datos(q: String): Datos? = withContext(Dispatchers.IO) {
    val key = q.filter { it.isLetterOrDigit() }
    val idFile = File(AppDirs.base, "letra-prueba").apply { mkdirs() }.let { File(it, "$key.id") }
    if (!idFile.exists()) YouTubeMusic.searchSongs(q, 3).first().song.let { idFile.writeText(it.id + "\t" + it.title + "\t" + it.artist) }
    val (id, t, a) = idFile.readText().split('\t')
    val file = File(AppDirs.base, "letra-prueba/$key.m4a").also { if (!it.exists()) AudioFetcher.downloadParallel(VideoStreams.audioUrl(id)!!, it) }
    val v = voice(file); val secs = v[0].size / 100.0; val artist = a.split(",", " y ", "&")[0].trim()
    val j = JSONObject(cached("$key.palabras", "https://lyricsplus.binimum.org/v2/lyrics/get?title=${enc(t)}&artist=${enc(artist)}&duration=${secs.toInt()}"))
    val lines = j.optJSONArray("lyrics")?.let { l -> (0 until l.length()).map { l.getJSONObject(it) } }.orEmpty().map { l ->
        val ws = l.optJSONArray("syllabus")?.let { y -> (0 until y.length()).map { y.getJSONObject(it) }.filter { !it.optBoolean("isBackground") }.map { val s = it.getLong("time") / 1000.0; W(s, s + it.getLong("duration") / 1000.0, it.getString("text")) } }.orEmpty()
        val s = l.getLong("time") / 1000.0; L(s, s + l.getLong("duration") / 1000.0, l.getString("text"), ws) }
    val lrc = JSONArray(cached("$key.lrclib", "https://lrclib.net/api/search?track_name=${enc(t)}&artist_name=${enc(artist)}").takeIf { it.startsWith("[") } ?: "[]")
    val best = (0 until lrc.length()).map { lrc.getJSONObject(it) }.filter { !it.isNull("syncedLyrics") && it.optString("syncedLyrics").length > 50 }.minByOrNull { abs(it.optDouble("duration") - secs) }
    val lr = best?.getString("syncedLyrics")?.lines()?.mapNotNull { Regex("""\[(\d+):(\d+\.\d+)] *(\S.*)""").matchEntire(it)?.let { m -> m.groupValues[1].toInt() * 60 + m.groupValues[2].toDouble() to m.groupValues[3] } }.orEmpty()
    Datos("$t (${j.optJSONObject("metadata")?.optString("source")} ${j.optString("type")}, ${j.optJSONObject("metadata")?.optString("totalDuration")})", secs, v, j.optString("type"), lines, lr)
}

val SONGS = "Columbia Quevedo;Caminando por la vida Melendi;Como Camarón Estopa;DESPECHÁ ROSALÍA;ESKELETO Saiko;Playa del Inglés Quevedo;Blinding Lights The Weeknd;Thriller Michael Jackson;Flowers Miley Cyrus;Entre dos tierras Héroes del Silencio;Shape of You Ed Sheeran;Tití Me Preguntó Bad Bunny"

fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base); Player.init()
    SONGS.split(';').map { q -> async(Dispatchers.IO) { runCatching { datos(q) }.onFailure { println("$q: $it") }.getOrNull()?.let { d -> d.name.padEnd(60) + " " + informe(d) } } }.forEach { it.await()?.let(::println) }
    Runtime.getRuntime().halt(0)
}

fun informe(d: Datos): String {
    val n = d.v[0].size; val B = VoiceTrack.BANDS
    val flux = FloatArray(n) { f -> if (f < 3 || f >= n - 3) 0f else (0 until B).sumOf { max(0f, (d.v[it][f + 1] + d.v[it][f + 2]) - (d.v[it][f - 1] + d.v[it][f - 2])).toDouble() }.toFloat() }
    val level = FloatArray(n) { f -> (2 until B - 2).sumOf { d.v[it][f].toDouble() }.toFloat() / (B - 4) }
    fun z(x: DoubleArray): DoubleArray { val m = x.average(); val s = sqrt(x.sumOf { (it - m).pow(2) } / x.size) + 1e-9; return DoubleArray(x.size) { (x[it] - m) / s } }
    val words = d.lines.flatMap { l -> l.words.ifEmpty { listOf(W(l.at, l.end, l.text)) } }
    fun fit(ws: List<W>, r: Int = 150): String { if (ws.size < 5) return "-"
        val a = z(DoubleArray(2 * r + 1) { k -> ws.sumOf { w -> flux.getOrElse((w.at * 100).roundToInt() + k - r) { 0f }.toDouble() } })
        // Voz dentro de las palabras y silencio en los huecos
        val mask = BooleanArray(n); for (w in ws) for (i in (w.at * 100).toInt()..(w.end * 100).toInt()) if (i in 0 until n) mask[i] = true
        val pre = DoubleArray(n + 1); for (i in 0 until n) pre[i + 1] = pre[i] + level[i]
        val runs = ArrayList<IntArray>(); var s = -1; for (i in 0..n) { val m = i < n && mask[i]; if (m && s < 0) s = i; if (!m && s >= 0) { runs += intArrayOf(s, i); s = -1 } }
        val b = z(DoubleArray(2 * r + 1) { k -> val o = k - r; runs.sumOf { (x, y) -> pre[(y + o).coerceIn(0, n)] - pre[(x + o).coerceIn(0, n)] } })
        val sum = DoubleArray(a.size) { a[it] + b[it] }
        fun top(x: DoubleArray) = x.indices.maxBy { x[it] }.let { "${(it - r) * 10}(${"%.1f".format(x[it])}/${"%.1f".format(x[r])})" }
        return "comienzos ${top(a)} voz ${top(b)} juntos ${top(sum)}" }
    return fit(words) + " | LRCLIB " + fit(d.lrc.zipWithNext { x, y -> W(x.first, min(y.first, x.first + 0.3 + x.second.length * 0.07), x.second) })
}
