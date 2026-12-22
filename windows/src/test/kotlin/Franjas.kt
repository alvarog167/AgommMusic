import com.agomm.music.*
import kotlinx.coroutines.*
import java.io.File

/** Medidas de los clips y de qué color es lo que sobra al descodificarlos. args: archivo con "id…" por línea */
fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base); val gate = kotlinx.coroutines.sync.Semaphore(4)
    File(args[0]).readLines().filter { it.isNotBlank() }.map { row -> async(Dispatchers.IO) {
        val c = row.split('\t'); gate.acquire()
        try {
            val v = VideoStreams.find(c[0]).await() ?: return@async println("${c.getOrNull(1)}: sin vídeo")
            val mp4 = MediaFoundation.plain(v.bytes(v.count / 2))
            MediaFoundation.session { MediaFoundation.video(mp4).use { r ->
                var text = ""; var n = 0
                while (n++ < 20) r.next { _, d, size ->
                    if (n == 20) { val stride = size * 2 / 3 / r.height; val y0 = stride.toLong() * r.height
                        fun at(x: Int, y: Int) = listOf(d.getByte(y.toLong() * stride + x), d.getByte(y0 + (y / 2).toLong() * stride + x / 2 * 2), d.getByte(y0 + (y / 2).toLong() * stride + x / 2 * 2 + 1)).map { it.toInt() and 255 }
                        text = "guardado ${r.width}×${r.height} (paso $stride) se ve ${r.shownWidth}×${r.shownHeight} desde ${r.left},${r.top} | derecha del todo ${at(r.width - 1, r.height / 2)} última visible ${at(r.left + r.shownWidth - 1, r.height / 2)} abajo ${at(r.width / 2, r.height - 1)}" }
                } ?: break
                println("${c.getOrNull(1)?.take(22)?.padEnd(22)} ${v.id} aspecto ${"%.3f".format(v.aspect)} $text")
            } }
        } catch (e: Throwable) { println("${c.getOrNull(1)}: $e") } finally { gate.release() }
    } }.awaitAll()
    Runtime.getRuntime().halt(0)
}
