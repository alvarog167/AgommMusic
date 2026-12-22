import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.*

/** La letra tal como la enseña la app (canción y videoclip), en un archivo por canción para medirla aparte. args: carpeta */
fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base); Player.init()
    // Sin preguntar a YouTube Music
    if (System.getenv("SIN_YT") != null) YouTubeMusic::class.java.getDeclaredField("restUntil").apply { isAccessible = true }.setLong(null, Long.MAX_VALUE)
    val out = File(args[0]); val gate = kotlinx.coroutines.sync.Semaphore(4)
    val only = System.getenv("SOLO")?.split(',')
    fun read(f: File): Array<FloatArray> = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).let { b -> val r = b.getInt(); val n = b.getInt(); Array(r) { FloatArray(n) { b.getFloat() } } }
    fun save(b: Array<FloatArray>, f: File) { val buf = ByteBuffer.allocate(8 + b.size * b[0].size * 4).order(ByteOrder.LITTLE_ENDIAN).putInt(b.size).putInt(b[0].size); for (r in b) for (x in r) buf.putFloat(x); f.writeBytes(buf.array()) }
    fun dump(l: Lyrics) = l.synced.joinToString("\n") { x -> "${x.timeMs}\t${x.text}\t" + x.words.joinToString(",") { "${it.timeMs}-${it.endMs}" } }
    File(out, "../mias.tsv").readLines().filter { it.isNotBlank() && (only == null || it.substringBefore('\t') in only) }.map { row -> async(Dispatchers.IO) {
        val (id, title, artist, path) = row.split('\t'); gate.acquire()
        try {
            val v = read(File(out, "$id.voz")); val song = Song(id, title, artist, "")
            val raw = LyricsRepository.lyricsFor(song, v[0].size / 100f)
            if (raw == null) { println("${title.take(28)}: sin letra"); return@async }
            val fit = LyricsRepository.fit(song, raw) { v }
            File(out, "$id.app").writeText(dump(fit))
            var text = "${title.take(28).padEnd(28)} palabras=${raw.byWord} frases=${raw.synced.size} movida=${if (raw.isSynced) fit.synced[0].timeMs - raw.synced[0].timeMs else "sin tiempos"}"
            if (System.getenv("CLIP") != null) VideoStreams.find(id).await()?.let { c ->
                text += " | vídeo ${c.id} ${c.seconds.toInt()} s propio=${c.ownAudio}"
                if (c.ownAudio) {
                    for ((x, given) in listOf(id to path, c.id to "-")) File(AppDirs.audio, "$x.m4a").let { f -> if (!f.exists()) { val g = File(given); if (g.exists()) g.copyTo(f) else AudioFetcher.downloadParallel(VideoStreams.audioUrl(x)!!, f) } }
                    val a = AudioSync.features(File(AppDirs.audio, "$id.m4a")); val b = AudioSync.features(File(AppDirs.audio, "${c.id}.m4a"))
                    val o = if (a != null && b != null) AudioSync.offsets(a, b) else null
                    save(voice(File(AppDirs.audio, "${c.id}.m4a")), File(out, "$id.cvoz"))
                    File(out, "$id.capp").writeText(if (o == null) "" else dump(Lyrics(fit.synced.map { l -> l.shift((o[(l.timeMs / 4000).toInt().coerceIn(0, o.lastIndex)] * 1000).toLong()) }, "")))
                    text += " desfases=" + (o?.toList()?.let { l -> l.filterIndexed { i, x -> i == 0 || kotlin.math.abs(x - l[i - 1]) > 0.03 }.take(12) } ?: "NO ENCAJA")
                }
            }
            println(text)
        } catch (e: Exception) { println("$title: $e") } finally { gate.release() }
    } }.awaitAll()
    Runtime.getRuntime().halt(0)
}
