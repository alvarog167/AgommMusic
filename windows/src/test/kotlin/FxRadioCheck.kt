import com.agomm.music.*
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import kotlin.concurrent.thread

/** El reproductor del PC, a pelo, con cada dirección. */
fun main(args: Array<String>) {
    Platform.startup {}
    (if (args[0] == "top") kotlinx.coroutines.runBlocking { Stations.top().orEmpty() }.drop(args[1].toInt()).take(args[2].toInt()).map { it.url } else args.toList()).map { u -> thread {
        val t = System.currentTimeMillis(); fun at() = "%.1f".format((System.currentTimeMillis() - t) / 1000.0)
        val said = StringBuffer()
        val p = runCatching { MediaPlayer(Media(u)) }.getOrElse { println("trozos= NO SE ABRE $u $it"); return@thread }
        said.append("abierta ${at()} "); p.volume = 0.0; var beats = 0; var loud = -99f
        p.audioSpectrumInterval = 0.5; p.setAudioSpectrumListener { _, _, m, _ -> beats++; m.maxOrNull()?.let { if (it > loud) loud = it } }
        p.setOnError { said.append("ERROR ${at()} ${p.error?.type} ${p.error?.message} ") }; p.setOnReady { said.append("lista ${at()} ") }; p.setOnPlaying { said.append("suena ${at()} ") }; p.setOnStalled { said.append("parada ${at()} ") }
        p.play(); Thread.sleep(30_000); println("trozos= ${p.status} ${p.currentTime.toSeconds().toInt()} s, ${beats} latidos, ${loud.toInt()} dB · $said · $u")
    } }.forEach { it.join() }
    Runtime.getRuntime().halt(0)
}
