import com.agomm.music.VideoStreams
import javafx.application.Platform
import javafx.scene.media.*
import kotlinx.coroutines.*

private val keep = mutableListOf<Any>()

/** Abre un vídeo muchas veces en puntos distintos: tiempos hasta que se mueve la imagen, y fallos. Uso: VideoOpensKt <veces> <videoId>... */
fun main(a: Array<String>) = runBlocking {
    Platform.startup {}
    for (id in a.drop(1)) {
        var t = System.currentTimeMillis()
        val v = VideoStreams.find(id).await() ?: run { println("$id sin vídeo"); null } ?: continue
        println("$id dirección y cabecera ${System.currentTimeMillis() - t} ms")
        val n0 = System.getenv("SAME")?.toDouble()
        repeat(a[0].toInt()) { i ->
            t = System.currentTimeMillis()
            val (u, start) = VideoStreams.open(v, n0 ?: (v.seconds * i / a[0].toInt()))
            val cut = System.currentTimeMillis() - t
            val r = CompletableDeferred<String>()
            lateinit var p: MediaPlayer
            Platform.runLater {
                p = MediaPlayer(Media(u)); keep.clear(); keep += p; p.isMute = true
                p.setOnError { r.complete("ERROR ${p.error}") }
                p.setOnReady { p.play() }
                p.currentTimeProperty().addListener { _, _, c -> if (c.toMillis() > 0) r.complete("imagen") }
            }
            println("  en ${"%.1f".format(start)} s: ${withTimeoutOrNull(6000) { r.await() } ?: "NADA"} a los ${System.currentTimeMillis() - t} ms (recorte $cut)")
            if (System.getenv("M") == "play") delay(700)
            val gone = CompletableDeferred<Unit>(); Platform.runLater { p.dispose(); gone.complete(Unit) }; gone.await()
            if (System.getenv("M") != null) delay(400)
        }
    }
    System.exit(0)
}
