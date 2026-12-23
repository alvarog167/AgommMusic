package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.AppDirs
import com.agomm.music.AudioFetcher
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.VideoPlayer
import com.agomm.music.VideoStreams
import com.agomm.music.windowShown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import java.io.File
import kotlinx.coroutines.async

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

/**
 * Modo vídeo (como en el móvil): el videoclip de la canción que suena, sin cortar el audio. Si dura
 * distinto que la canción, suena el audio del propio videoclip ([Player.useClip]).
 * Se carga solo desde el segundo que suena (ver [VideoStreams]) y lo pinta la propia ventana
 * ([VideoPlayer]).
 */
@Composable
fun VideoSurface(song: Song, modifier: Modifier = Modifier) {
    // 0 = cargando, 1 = se ve, 2 = esta canción no tiene vídeo, 3 = no ha cargado (se reintenta solo)
    var state by remember(song.id) { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<VideoPlayer?>(null) }
    // Con la forma del vídeo, para que no lleve franjas negras
    var aspect by remember { mutableFloatStateOf(16f / 9) }
    DisposableEffect(Unit) {
        Player.videoShown = true
        onDispose { Player.videoShown = false }
    }

    // Enseña [p] hasta que falle
    suspend fun show(p: VideoPlayer) = try {
        player = p
        coroutineScope {
            val waiting = launch { while (!p.hasImage) delay(16); state = 1 }
            p.present { windowShown }
            waiting.cancel()
        }
    } finally {
        player = null
        p.close()
    }

    LaunchedEffect(song.id) {
        state = 0
        var pause = 4000L
        while (true) {
            // Lo normal: por trozos, desde donde va la canción
            // (uno guardado de una canción de solo audio es la portada fija: vale más su videoclip)
            var silent = false // no se ha podido poner el audio del videoclip
            if (VideoCache.cached(song.id) == null || VideoStreams.find(song.id).await()?.let { it.id != song.id } == true) {
                var tries = 0
                while (tries++ < 2 && !silent) {
                    val video = VideoStreams.find(song.id).await() ?: break
                    aspect = video.aspect.coerceIn(4f / 3, 2.8f)
                    if (video.ownAudio && !Player.useClip(song, video)) { silent = true; break }
                    val began = System.currentTimeMillis()
                    coroutineScope {
                        // Se ha pulsado «Canción» y «Vídeo» muy seguido: vuelve a hacer falta el audio del videoclip
                        val sound = launch {
                            while (video.ownAudio) {
                                delay(250)
                                if (Player.clip != video.id && Nav.videoMode && !Player.isLoading && Player.current?.id == song.id) Player.useClip(song, video)
                            }
                        }
                        show(VideoPlayer(video))
                        sound.cancel()
                    }
                    state = 0
                    if (System.currentTimeMillis() - began > 30_000) tries = 0
                    VideoStreams.forget(song.id)
                }
            }
            // Reserva: ya guardado de antes, o bajarlo entero
            val sources: List<suspend () -> File?> = listOf(
                { VideoCache.cached(song.id) },
                { VideoCache.get(song.id, false, quick = true) },
                { VideoCache.get(song.id, true) }
            )
            if (!silent && !VideoStreams.hasNone(song.id) || VideoCache.cached(song.id) != null) for (source in sources) show(VideoPlayer(null, source() ?: continue))
            if (VideoStreams.hasNone(song.id)) { state = 2; return@LaunchedEffect }
            // Fallo de conexión o de YouTube: se vuelve a probar solo
            state = 3
            VideoStreams.forget(song.id)
            delay(pause)
            pause = (pause * 2).coerceAtMost(60_000)
            state = 0
        }
    }
    val shape = RoundedCornerShape(14.dp)
    Box(modifier.aspectRatio(aspect).shadow(40.dp, shape).clip(shape).background(Color.Black), contentAlignment = Alignment.Center) {
        val p = player
        if (state == 1 && p != null) Canvas(Modifier.fillMaxSize()) {
            p.tick // cada fotograma vuelve a dibujar esto
            drawIntoCanvas { p.draw(it.nativeCanvas, size.width, size.height) }
        }
        when (state) {
            0 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Text(tr("Cargando el videoclip…"), color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            }
            3 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("No se ha podido cargar el videoclip"), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text(tr("Se volverá a intentar en unos segundos"), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
            2 -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr("Esta canción no tiene videoclip"), color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
                Text(tr("Sigue sonando el audio"), color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}
