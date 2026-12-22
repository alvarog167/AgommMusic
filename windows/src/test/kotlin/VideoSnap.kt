import com.agomm.music.VideoStreams
import javafx.application.Platform
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.scene.media.*
import kotlinx.coroutines.*

private val keep = mutableListOf<Any>() // sin esto Java se lleva el reproductor a medias

/** Guarda lo que pinta JavaFX a los 0,2 / 1,5 / 4 / 8 s de abrir. Uso: VideoSnapKt <uri|videoId> <segundo> <salida> */
fun main(a: Array<String>) = runBlocking {
    Platform.startup {}
    val (u, start) = if ("://" in a[0]) a[0] to 0.0 else VideoStreams.open(VideoStreams.find(a[0]).await()!!, a[1].toDouble())
    val out = java.awt.image.BufferedImage(1280, 180, 1)
    lateinit var p: MediaPlayer; lateinit var view: MediaView
    val done = CompletableDeferred<Unit>(); val marks = listOf(0.2, 1.5, 4.0, 8.0); var k = 0
    Platform.runLater {
        p = MediaPlayer(Media(u)); p.isMute = true; keep += p
        view = MediaView(p).apply { fitWidth = 320.0; fitHeight = 180.0 }
        Scene(StackPane(view), 320.0, 180.0)
        p.setOnError { println("ERROR ${p.error}") }
        p.statusProperty().addListener { _, _, st -> println("${a[2].takeLast(6)} $st") }
        p.setOnReady { p.play(); if (a[0].startsWith("file")) p.seek(javafx.util.Duration.seconds(a[1].toDouble())) }
        p.currentTimeProperty().addListener { _, _, t ->
            val rel = t.toSeconds() - if (a[0].startsWith("file")) a[1].toDouble() else 0.0
            if (k < marks.size && rel >= marks[k]) {
                val im = view.snapshot(null, null)
                for (y in 0 until minOf(180, im.height.toInt())) for (x in 0 until minOf(320, im.width.toInt())) out.setRGB(k * 320 + x, y, im.pixelReader.getArgb(x, y))
                println("${a[2].takeLast(12)} foto $k: el reproductor dice ${"%.2f".format((if (a[0].startsWith("file")) 0.0 else start) + t.toSeconds())}")
                if (++k == marks.size) done.complete(Unit)
            }
        }
    }
    withTimeoutOrNull(20_000) { done.await() }
    javax.imageio.ImageIO.write(out, "png", java.io.File(a[2])); System.exit(0)
}
