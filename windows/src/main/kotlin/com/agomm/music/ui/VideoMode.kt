package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.AppDirs
import com.agomm.music.AudioFetcher
import com.agomm.music.Player
import com.agomm.music.Song
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.layout.StackPane
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.scene.media.MediaView
import javafx.util.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import java.io.File
import kotlin.math.abs

/** Vídeos del modo vídeo: se bajan una vez (como el audio) y se guardan los últimos. */
object VideoCache {
    private val dir: File by lazy { File(AppDirs.base, "video").apply { mkdirs() } }

    /** [muxed]: vídeo normal (360p con sonido, que va silenciado). Si no, solo la imagen hasta 720p. */
    suspend fun get(videoId: String, muxed: Boolean): File? = withContext(Dispatchers.IO) {
        val file = File(dir, videoId + if (muxed) "-m.mp4" else ".mp4")
        if (file.exists() && file.length() > 50_000) return@withContext file.also { it.setLastModified(System.currentTimeMillis()) }
        runCatching {
            val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
            ex.fetchPage()
            val h = { s: org.schabi.newpipe.extractor.stream.VideoStream -> s.height.takeIf { it > 0 } ?: s.getResolution().filter(Char::isDigit).toIntOrNull() ?: 0 }
            val url = if (muxed) ex.videoStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == MediaFormat.MPEG_4 }.maxByOrNull(h)?.content
            else ex.videoOnlyStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == MediaFormat.MPEG_4 && h(it) in 1..720 }.maxByOrNull(h)?.content
            url ?: return@withContext null
            if (muxed) AudioFetcher.download(url, file) {}
            else {
                // YouTube lo da en MP4 fragmentado y JavaFX no lo abre: se pasa a MP4 normal (medio segundo)
                val raw = File(dir, "$videoId.frag")
                AudioFetcher.download(url, raw) {}
                try {
                    val movie = org.mp4parser.muxer.container.mp4.MovieCreator.build(raw.path)
                    val tmp = File(dir, "$videoId.tmp")
                    java.io.FileOutputStream(tmp).channel.use { org.mp4parser.muxer.builder.DefaultMp4Builder().build(movie).writeContainer(it) }
                    tmp.renameTo(file)
                } finally { if (!raw.delete()) raw.deleteOnExit() }
            }
            trim()
            file
        }.getOrNull()
    }

    /** Como mucho 500 MB de vídeos: fuera los más antiguos. */
    private fun trim(max: Long = 500L * 1024 * 1024) {
        dir.listFiles()?.filter { it.name.endsWith(".frag") || it.name.endsWith(".tmp") }?.forEach { it.delete() }
        val files = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".mp4") } ?: return
        var total = files.sumOf { it.length() }
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= max) break
            total -= f.length(); f.delete()
        }
    }
}

/**
 * Modo vídeo (como en el móvil): el videoclip de la canción que suena, sin cortar el audio.
 * El vídeo va mudo y sigue al reproductor: los desfases pequeños se corrigen acelerándolo o
 * frenándolo un poco y solo si se separa mucho salta al punto correcto.
 */
@Composable
fun VideoSurface(song: Song, modifier: Modifier = Modifier) {
    // 0 = cargando, 1 = se ve, 2 = esta canción no tiene vídeo
    var state by remember(song.id) { mutableIntStateOf(0) }
    val panel = remember { JFXPanel() }
    val holder = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) {
        onDispose { val p = holder[0]; holder[0] = null; Platform.runLater { p?.dispose() } }
    }
    LaunchedEffect(song.id) {
        state = 0
        holder[0]?.let { old -> holder[0] = null; Platform.runLater { old.dispose() } }
        // Primero la imagen a 720p; si JavaFX no puede con ella, el vídeo normal a 360p
        for (muxed in listOf(false, true)) {
            val file = VideoCache.get(song.id, muxed) ?: continue
            val made = CompletableDeferred<MediaPlayer?>()
            Platform.runLater {
                made.complete(runCatching {
                    val p = MediaPlayer(Media(file.toURI().toString())).apply { isMute = true }
                    val view = MediaView(p).apply { isPreserveRatio = true; isSmooth = true }
                    val root = StackPane(view).apply { style = "-fx-background-color: black;" }
                    view.fitWidthProperty().bind(root.widthProperty())
                    view.fitHeightProperty().bind(root.heightProperty())
                    panel.scene = Scene(root, javafx.scene.paint.Color.BLACK)
                    p
                }.getOrNull())
            }
            val p = made.await() ?: continue
            holder[0] = p
            // Esperar a que cargue (o falle) como mucho 8 s
            var waited = 0
            while (p.status == MediaPlayer.Status.UNKNOWN && p.error == null && waited < 8000) { delay(100); waited += 100 }
            if (p.error != null || p.status == MediaPlayer.Status.UNKNOWN || p.status == MediaPlayer.Status.HALTED) {
                holder[0] = null; Platform.runLater { p.dispose() }; continue
            }
            state = 1
            while (isActive && holder[0] === p) {
                if (p.error != null || p.status == MediaPlayer.Status.HALTED) { state = 2; return@LaunchedEffect }
                val target = Player.positionMs
                val playing = Player.isPlaying
                Platform.runLater {
                    val diff = target - p.currentTime.toMillis() // > 0: el vídeo va por detrás
                    when {
                        abs(diff) > 1500 -> { p.seek(Duration.millis(target + 200.0)); p.rate = 1.0 }
                        abs(diff) > 80 -> p.rate = 1.0 + (diff / 1000.0).coerceIn(-0.12, 0.12)
                        else -> p.rate = 1.0
                    }
                    if (playing && p.status != MediaPlayer.Status.PLAYING) p.play()
                    if (!playing && p.status == MediaPlayer.Status.PLAYING) p.pause()
                }
                delay(250)
            }
            return@LaunchedEffect
        }
        state = 2
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // El panel de JavaFX se pinta encima de todo: solo se pone cuando ya hay imagen
        if (state == 1) SwingPanel(factory = { panel }, modifier = Modifier.fillMaxSize(), background = Color.Black)
        when (state) {
            0 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Text("Cargando el videoclip…", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            2 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Esta canción no tiene videoclip", color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text("Sigue sonando el audio", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}
