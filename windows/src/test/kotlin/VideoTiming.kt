import com.agomm.music.NewPipeDownloader
import com.agomm.music.ui.VideoCache
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

private val keep = mutableListOf<MediaPlayer>() // sin esto Java se lleva el reproductor a medias

/** Mide cuánto tarda el modo vídeo en poder empezar. Uso: VideoTimingKt <videoId>... */
fun main(args: Array<String>) = runBlocking {
    NewPipe.init(NewPipeDownloader.instance, Localization("es", "ES"), ContentCountry("ES"))
    Platform.startup {}
    for (id in args) {
        val t0 = System.currentTimeMillis()
        val url = (if (System.getenv("FULL") != null) VideoCache.get(id, false) else VideoCache.get(id, false, quick = true))?.toURI()?.toString()
        val t1 = System.currentTimeMillis()
        println("$id descarga ${t1 - t0} ms -> ${if (url == null) "NINGUNA" else "ok"}")
        if (url == null) continue
        val ready = CompletableDeferred<String>()
        Platform.runLater {
            runCatching {
                val p = MediaPlayer(Media(url)).also { keep += it }
                p.setOnReady { ready.complete("listo"); p.dispose() }
                p.setOnError { ready.complete("error ${p.error?.message}") }
            }.onFailure { ready.complete("excepcion ${it.message}") }
        }
        val r = withTimeoutOrNull(30_000) { ready.await() } ?: "30 s sin respuesta"
        println("$id reproductor $r en ${System.currentTimeMillis() - t1} ms")
    }
    Platform.exit()
}
