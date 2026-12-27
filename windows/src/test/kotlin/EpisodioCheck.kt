import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import org.schabi.newpipe.extractor.ServiceList
import java.io.File

/** Cuánto tarda en estar listo un episodio largo (ver ClipAudio.kt). args: vídeo. */
fun main(args: Array<String>) {
    com.agomm.music.Player.init()
    val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=" + (args.getOrNull(1) ?: "FhZzQn93ZDU"))
    ex.fetchPage()
    println("dura ${ex.length} s")
    val all = ex.audioStreams.filter { it.isUrl && it.format?.name.equals("m4a", true) }.sortedBy { it.averageBitrate }
    println(all.map { "${it.itag} ${it.averageBitrate}k" })
    val f = File(AppDirs.audio, "prueba.m4a"); f.delete()
    var t = System.currentTimeMillis()
    val url = VideoStreams.audioUrl(args.getOrNull(1) ?: "FhZzQn93ZDU"); println("enlace en ${System.currentTimeMillis() - t} ms: ${Regex("itag=\\d+").find(url.orEmpty())?.value}")
    for (n in listOf(6, 16)) { t = System.currentTimeMillis(); val r = runCatching { AudioFetcher.downloadParallel(url!!, f, n) }; println("$n a la vez: ${f.length() / 1_000_000} MB en ${System.currentTimeMillis() - t} ms $r") }
    Runtime.getRuntime().halt(0)
}
