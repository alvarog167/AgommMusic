import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File
import java.nio.*

/**
 * Datos para medir la sincronía de la letra: de cada canción de la lista (id, título, artista, archivo)
 * guarda su voz y todas las letras que se encuentran. args: lista.tsv y carpeta de salida.
 */
fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base); Player.init()
    val out = File(args[0]).apply { mkdirs() }; val gate = kotlinx.coroutines.sync.Semaphore(5)
    File(out, "../mias.tsv").readLines().filter { it.isNotBlank() }.map { row -> async(Dispatchers.IO) {
        val (id, title, artist, path) = row.split('\t')
        gate.acquire()
        try {
            val v = File(out, "$id.voz")
            if (!v.exists()) {
                val audio = File(path).takeIf { path != "-" && it.exists() } ?: File(out, "$id.m4a").also { if (!it.exists()) AudioFetcher.downloadParallel(VideoStreams.audioUrl(id)!!, it) }
                val b = voice(audio); val n = b[0].size
                val buf = ByteBuffer.allocate(8 + b.size * n * 4).order(ByteOrder.LITTLE_ENDIAN).putInt(b.size).putInt(n)
                for (r in b) for (x in r) buf.putFloat(x)
                v.writeBytes(buf.array())
            }
            val secs = ByteBuffer.wrap(v.inputStream().use { it.readNBytes(8) }).order(ByteOrder.LITTLE_ENDIAN).getInt(4) / 100
            val t = title.replace(Regex("""\s*[(\[](feat|ft|with|con)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "").trim(); val a = primaryArtist(artist)
            fun get(name: String, url: String) { val f = File(out, "$id.$name"); if (!f.exists()) f.writeText(runCatching { val c = java.net.URL(url).openConnection(); c.connectTimeout = 5000; c.readTimeout = 9000; c.setRequestProperty("User-Agent", "AgommMusic (Windows)"); c.getInputStream().bufferedReader().readText() }.getOrElse { "ERROR $it" }) }
            get("pal", "https://lyricsplus.binimum.org/v2/lyrics/get?title=${enc(t)}&artist=${enc(a)}")
            get("pald", "https://lyricsplus.binimum.org/v2/lyrics/get?title=${enc(t)}&artist=${enc(a)}&duration=$secs")
            get("lrc", "https://lrclib.net/api/search?track_name=${enc(t)}&artist_name=${enc(a)}")
            get("lrcq", "https://lrclib.net/api/search?q=${enc("$a $t")}")
        } catch (e: Exception) { println("$title: $e") } finally { gate.release() }
    } }.awaitAll()
    Runtime.getRuntime().halt(0)
}
