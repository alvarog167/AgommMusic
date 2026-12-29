import com.agomm.music.*
import org.schabi.newpipe.extractor.ServiceList

/** Por qué no se lee una playlist de YouTube. Uso: ListaYtCheckKt <id> [más ids] */
fun main(args: Array<String>) {
    YouTubeMusic.init(AppDirs.base); Player.init()
    args.forEach { id ->
        runCatching { ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/playlist?list=$id").run { fetchPage(); println("$id «$name» $streamCount, primera página ${initialPage.items.size}, más: ${initialPage.hasNextPage()}") } }
            .onFailure { e -> println("$id ${e.javaClass.simpleName}: ${e.message}"); generateSequence(e.cause) { it.cause }.forEach { println("   por ${it.javaClass.simpleName}: ${it.message}") }; println(e.stackTrace.take(6).joinToString("\n") { "   $it" }) }
    }
    Runtime.getRuntime().halt(0)
}
