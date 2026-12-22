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
import com.agomm.music.VideoStreams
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
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import java.io.File
import kotlinx.coroutines.async
import kotlin.math.abs

/** Reserva del modo vídeo, para los que no se pueden ver por trozos: se bajan enteros y se guardan los últimos. */
object VideoCache {
    private val dir: File by lazy { File(AppDirs.base, "video").apply { mkdirs() } }

    private class Urls(val muxed: String?, val videoOnly: String?, val quick: String?, val at: Long)

    /** Direcciones de los vídeos, pedidas una sola vez a YouTube (valen unas horas). */
    private val urls = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Urls?>>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    private fun urlsFor(videoId: String): kotlinx.coroutines.Deferred<Urls?> {
        urls[videoId]?.let { d ->
            val fresh = !d.isCompleted || runCatching { d.getCompleted()?.let { System.currentTimeMillis() - it.at < 4 * 3600_000L } }.getOrNull() == true
            if (fresh) return d
        }
        return scope.async {
            runCatching {
                val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
                ex.fetchPage()
                val h = { s: org.schabi.newpipe.extractor.stream.VideoStream -> s.height.takeIf { it > 0 } ?: s.getResolution().filter(Char::isDigit).toIntOrNull() ?: 0 }
                Urls(
                    muxed = ex.videoStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == MediaFormat.MPEG_4 }.maxByOrNull(h)?.content,
                    videoOnly = ex.videoOnlyStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == MediaFormat.MPEG_4 && h(it) in 1..720 }.maxByOrNull(h)?.content,
                    // Uno pequeño (360p, unos 5 MB) para empezar a verlo enseguida
                    quick = ex.videoOnlyStreams.filter { !it.content.isNullOrBlank() && it.isUrl && it.format == MediaFormat.MPEG_4 && h(it) in 240..480 }.minByOrNull { kotlin.math.abs(h(it) - 360) }?.content,
                    at = System.currentTimeMillis()
                )
            }.onFailure { System.err.println("VideoCache urls $videoId: $it") }.getOrNull()
        }.also { urls[videoId] = it }
    }

    /** El vídeo ya guardado (720p, o si no el pequeño o el normal), o null. */
    fun cached(videoId: String): File? = listOf(File(dir, "$videoId.mp4"), File(dir, "$videoId-q.mp4"), File(dir, "$videoId-m.mp4"))
        .firstOrNull { it.exists() && it.length() > 50_000 }?.also { it.setLastModified(System.currentTimeMillis()) }

    /** [muxed]: vídeo normal (360p con sonido, que va silenciado). Si no, solo la imagen hasta 720p. */
    suspend fun get(videoId: String, muxed: Boolean, quick: Boolean = false): File? = withContext(Dispatchers.IO) {
        val file = File(dir, videoId + if (muxed) "-m.mp4" else if (quick) "-q.mp4" else ".mp4")
        if (file.exists() && file.length() > 50_000) return@withContext file.also { it.setLastModified(System.currentTimeMillis()) }
        runCatching {
            val found = urlsFor(videoId).await() ?: return@withContext null
            val url = (if (muxed) found.muxed else if (quick) found.quick else found.videoOnly) ?: return@withContext null
            if (muxed) AudioFetcher.downloadParallel(url, file)
            else {
                // YouTube lo da en MP4 fragmentado y JavaFX no lo abre: se pasa a MP4 normal (medio segundo)
                val raw = File(dir, file.nameWithoutExtension + ".frag")
                AudioFetcher.downloadParallel(url, raw)
                try {
                    val movie = org.mp4parser.muxer.container.mp4.MovieCreator.build(raw.path)
                    val tmp = File(dir, file.nameWithoutExtension + ".tmp")
                    java.io.FileOutputStream(tmp).channel.use { org.mp4parser.muxer.builder.DefaultMp4Builder().build(movie).writeContainer(it) }
                    tmp.renameTo(file)
                } finally { if (!raw.delete()) raw.deleteOnExit() }
            }
            trim()
            file
        }.onFailure { System.err.println("VideoCache get $videoId: $it") }.getOrNull()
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

/** Lo que tarda JavaFX desde que se le dice que arranque hasta que se mueve. */
private const val START_MS = 300L

/** Abre [uri] en JavaFX y espera a que esté listo; null si no se puede. */
private suspend fun openPlayer(uri: String): MediaPlayer? {
    val made = CompletableDeferred<MediaPlayer?>()
    Platform.runLater { made.complete(runCatching { MediaPlayer(Media(uri)).apply { isMute = true } }.getOrNull()) }
    val p = made.await() ?: return null
    try {
        var waited = 0
        while (p.status == MediaPlayer.Status.UNKNOWN && p.error == null && waited < 8000) { delay(20); waited += 20 }
    } catch (e: kotlinx.coroutines.CancellationException) {
        Platform.runLater { p.dispose() } // se cambió de canción mientras cargaba
        throw e
    }
    if (p.error != null || p.status == MediaPlayer.Status.UNKNOWN || p.status == MediaPlayer.Status.HALTED) {
        Platform.runLater { p.dispose() }
        return null
    }
    return p
}

/**
 * Modo vídeo (como en el móvil): el videoclip de la canción que suena, sin cortar el audio. Si dura
 * distinto que la canción, suena el audio del propio videoclip ([Player.useClip]).
 * Se carga solo desde el segundo que suena (ver [VideoStreams]) y va mudo. Se abre un poco por
 * delante del audio y arranca cuando este llega. Ojo: por trozos no se puede cambiar la velocidad
 * ni saltar (JavaFX vuelve al principio del trozo), así que para corregir se vuelve a abrir.
 */
@Composable
fun VideoSurface(song: Song, modifier: Modifier = Modifier) {
    // 0 = cargando, 1 = se ve, 2 = esta canción no tiene vídeo, 3 = no ha cargado (se reintenta solo)
    var state by remember(song.id) { mutableIntStateOf(0) }
    val panel = remember { JFXPanel() }
    val holder = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) {
        Player.videoShown = true
        onDispose { Player.videoShown = false; val p = holder[0]; holder[0] = null; Platform.runLater { p?.dispose() } }
    }

    // Pone [p] en pantalla y retira el anterior
    fun show(p: MediaPlayer) {
        val old = holder[0]
        holder[0] = p
        Platform.runLater {
            val view = MediaView(p).apply { isPreserveRatio = true; isSmooth = true }
            val root = StackPane(view).apply { style = "-fx-background-color: black;" }
            view.fitWidthProperty().bind(root.widthProperty())
            view.fitHeightProperty().bind(root.heightProperty())
            panel.scene = Scene(root, javafx.scene.paint.Color.BLACK)
            old?.dispose()
        }
    }

    // Por trozos: [base] = segundo de la canción en el que empieza [p].
    // Devuelve true si hay que abrirlo en otro punto y false si el vídeo ha fallado.
    suspend fun followStream(p: MediaPlayer, base: Double, video: VideoStreams.Video): Boolean {
        val seconds = video.seconds
        val opened = System.currentTimeMillis()
        var behindSince = 0L
        while (holder[0] === p) {
            if (p.error != null || p.status == MediaPlayer.Status.HALTED) return false
            // Se ha pulsado «Canción» y «Vídeo» muy seguido: vuelve a hacer falta el audio del videoclip
            if (video.ownAudio && Player.clip != video.id && Nav.videoMode && !Player.isLoading && Player.current?.id == song.id) return true
            val target = Player.positionMs
            val at = p.currentTime.toMillis()
            val diff = target - base * 1000 - at // > 0: el vídeo va por detrás
            val ended = target > seconds * 1000 - 500 // el vídeo es más corto que la canción
            val now = System.currentTimeMillis()
            if (!ended) {
                if (abs(diff) > 1500) return true
                // Por detrás un rato seguido (la conexión se paró, o tardó en abrir): otra vez por delante
                if (diff > 150 && Player.isPlaying) { if (behindSince == 0L) behindSince = now } else behindSince = 0L
                if (behindSince != 0L && now - behindSince > 600 && now - opened > 1500) return true
            }
            if (at > 0) state = 1
            // Primero, un fotograma puesto; luego, si va por delante, espera parado al audio
            val run = at <= 0 || (Player.isPlaying && diff > (if (p.status == MediaPlayer.Status.PLAYING) -150 else -20))
            Platform.runLater {
                if (run && p.status != MediaPlayer.Status.PLAYING) p.play()
                if (!run && p.status == MediaPlayer.Status.PLAYING) p.pause()
            }
            delay(if (state == 0 || abs(diff) > 80) 20 else 200)
        }
        return false
    }

    // Archivo entero: se corrige acelerando o frenando un poco y, si se separa mucho, salta
    suspend fun followFile(p: MediaPlayer) {
        state = 1
        while (holder[0] === p) {
            if (p.error != null || p.status == MediaPlayer.Status.HALTED) return
            val target = Player.positionMs
            val playing = Player.isPlaying
            Platform.runLater {
                val diff = target - p.currentTime.toMillis()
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
    }

    LaunchedEffect(song.id) {
        state = 0
        val asked = System.currentTimeMillis()
        holder[0]?.let { old -> holder[0] = null; Platform.runLater { old.dispose() } }
        var pause = 4000L
        while (true) {
            // Lo normal: por trozos, desde donde va la canción
            // (uno guardado de una canción de solo audio es la portada fija: vale más su videoclip)
            var silent = false // no se ha podido poner el audio del videoclip
            if (VideoCache.cached(song.id) == null || VideoStreams.find(song.id).await()?.let { it.id != song.id } == true) {
                var fails = 0
                var lead = 650L // lo que tarda en abrirse: se aprende de la vez anterior
                while (fails < 8) {
                    val video = VideoStreams.find(song.id).await() ?: break
                    if (video.ownAudio && !Player.useClip(song, video)) { silent = true; break }
                    val began = System.currentTimeMillis()
                    val from = Player.positionMs + if (Player.isPlaying) lead else 0
                    val opened = runCatching { VideoStreams.open(video, from / 1000.0) }.getOrNull()
                    val p = opened?.let { openPlayer(it.first) }
                    if (p != null) {
                        show(p)
                        val took = System.currentTimeMillis() - began
                        lead = (took + START_MS + 50).coerceIn(500, 1500)
                        if (System.getenv("AGOMM_TEST") != null) println("vídeo abierto en ${opened.second} s: $took ms (${System.currentTimeMillis() - asked} desde el principio)")
                        val again = followStream(p, opened.second, video)
                        if (System.currentTimeMillis() - began > 10_000) fails = 0
                        if (again) continue
                    }
                    // JavaFX a veces rechaza un vídeo bueno: casi siempre basta con abrirlo otra vez
                    fails++
                    if (fails % 4 == 0) VideoStreams.forget(song.id)
                }
            }
            // Reserva: ya guardado de antes, o bajarlo entero
            val sources: List<suspend () -> File?> = listOf(
                { VideoCache.cached(song.id) },
                { VideoCache.get(song.id, false, quick = true) },
                { VideoCache.get(song.id, true) }
            )
            if (!silent) for (source in sources) {
                val p = openPlayer((source() ?: continue).toURI().toString()) ?: continue
                show(p)
                followFile(p)
            }
            if (VideoStreams.hasNone(song.id)) { state = 2; return@LaunchedEffect }
            // Fallo de conexión o de YouTube: se vuelve a probar solo
            state = 3
            VideoStreams.forget(song.id)
            delay(pause)
            pause = (pause * 2).coerceAtMost(60_000)
            state = 0
        }
    }
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // El panel de JavaFX se pinta encima de todo: solo se pone cuando ya hay imagen
        if (state == 1) SwingPanel(factory = { panel }, modifier = Modifier.fillMaxSize(), background = Color.Black)
        when (state) {
            0 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Text("Cargando el videoclip…", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            3 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("No se ha podido cargar el videoclip", color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text("Se volverá a intentar en unos segundos", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
            2 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Esta canción no tiene videoclip", color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text("Sigue sonando el audio", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}
