package com.example.mussicbrave.ui.player

import com.example.mussicbrave.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.VideoFinder
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/**
 * Modo vídeo: muestra el videoclip de la canción que suena SIN cortar el audio. Si dura distinto
 * que la canción, pasa a sonar el audio del propio videoclip, en el mismo segundo.
 * Un segundo reproductor, mudo y solo con la imagen, sigue al reproductor de audio:
 * los desfases pequeños se corrigen acelerando o frenando un poco el vídeo (sin tirones)
 * y solo si se separa más de 1,5 s salta al punto correcto.
 */
@Composable
fun VideoSurface(song: Song, controller: PlayerController, modifier: Modifier = Modifier, onRatio: (Float) -> Unit = {}) {
    val context = LocalContext.current
    val video = remember {
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(VideoFinder.sourceFactory(context)))
            // Empieza en cuanto hay un cuarto de segundo de vídeo
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(3_000, 20_000, 250, 1_000)
                    .build()
            )
            .build()
            .apply { volume = 0f; repeatMode = Player.REPEAT_MODE_OFF }
    }
    // Ancho entre alto de la imagen: hay videoclips cuadrados y verticales
    var ratio by remember { mutableFloatStateOf(16f / 9f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    // Al cerrar, la siguiente vuelve a su propio audio (la que suena no se corta)
    DisposableEffect(Unit) { onDispose { controller.useSongs(current = false); video.release() } }

    // 0 = cargando, 1 = se ve, 2 = esta canción no tiene vídeo, 3 = no ha cargado (se reintenta solo)
    var state by remember(song.id) { mutableIntStateOf(0) }

    // «Se ve» en cuanto se pinta el primer fotograma, sin esperar a la siguiente vuelta del bucle
    DisposableEffect(song.id) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { state = 1 }
            override fun onVideoSizeChanged(v: androidx.media3.common.VideoSize) { if (v.width > 0 && v.height > 0) { ratio = v.width * v.pixelWidthHeightRatio / v.height; zoom = zoomFor(v.width, v.height); onRatio(ratio) } }
        }
        video.addListener(listener)
        onDispose { video.removeListener(listener) }
    }

    LaunchedEffect(song.id) {
        state = 0
        // La siguiente canción, preparada mientras suena esta: dirección y primeros segundos
        // y, si hace falta, ya con el audio de su videoclip
        launch {
            delay(1_500)
            val next = controller.nextSong ?: return@launch
            VideoFinder.prefetch(context, next.id)
            val found = withContext(Dispatchers.IO) { runCatching { VideoFinder.find(next.id) }.getOrNull() } ?: return@launch
            found.clip?.let { controller.useClip(next.id, it, found.clipMs) }
        }
        var fails = 0
        while (true) {
            video.stop()
            val began = System.currentTimeMillis()
            var none = false // YouTube dice que no hay vídeo
            val found = withContext(Dispatchers.IO) {
                try { VideoFinder.find(song.id) } catch (e: java.io.IOException) { none = e is VideoFinder.NoVideo; null }
            }
            if (none) { state = 2; return@LaunchedEffect }
            if (found?.clip != null && controller.clip != found.clip) {
                controller.useClip(song.id, found.clip, found.clipMs)
                withTimeoutOrNull(3_000) { androidx.compose.runtime.snapshotFlow { controller.clip }.first { it == found.clip } }
            }
            // Directo al segundo que suena, un poco por delante: lo que tarda en cargar
            if (found != null) video.setMediaItem(VideoFinder.mediaItem(song.id, found), controller.currentPositionMs + if (controller.isPlaying) 300 else 0)
            if (found != null) video.prepare()
            var audioAt = -1L       // última posición del audio y cuándo se movió
            var movedAt = 0L
            var soughtAt = 0L
            var adjusted = false    // ya se ha saltado lo que tardó en cargar
            // (si falla el audio del videoclip vuelve el de la canción, y la imagen ya no cuadra)
            while (found != null && video.playerError == null && controller.clip == found.clip) {
                val target = controller.currentPositionMs
                val now = System.currentTimeMillis()
                if (target != audioAt) { if (audioAt >= 0) movedAt = now; audioAt = target }
                // Mientras el audio no arranca (cargando), el vídeo espera con su primer fotograma
                video.playWhenReady = controller.isPlaying && now - movedAt < 1_200
                if (video.playbackState == Player.STATE_READY) {
                    val diff = target - video.currentPosition // > 0: el vídeo va por detrás
                    val speed = when {
                        // Al abrir, de un salto lo que tardó en cargar; después solo si se separa mucho
                        (abs(diff) > 1500 || (diff > 400 && !adjusted)) && now - soughtAt > 2_000 && (video.playWhenReady || !controller.isPlaying) -> { soughtAt = now; adjusted = true; video.seekTo(target + 250); 1f }
                        diff > 400 -> 1.25f
                        abs(diff) > 60 -> 1f + (diff / 1000f).coerceIn(-0.12f, 0.12f)
                        else -> 1f
                    }
                    (speed * controller.speed).let { if (video.playbackParameters.speed != it) video.playbackParameters = PlaybackParameters(it) }
                }
                // Acabó (es más corto que la canción) y se ha vuelto atrás
                if (video.playbackState == Player.STATE_ENDED && target < video.duration - 1_000) video.seekTo(target + 200)
                delay(if (state == 0) 50 else 250)
            }
            // Ha fallado: solo se dice que no tiene videoclip si YouTube lo confirma
            VideoFinder.forget(song.id)
            var cause: Throwable? = video.playerError
            while (cause != null && cause !is VideoFinder.NoVideo) cause = cause.cause
            if (cause != null) { state = 2; return@LaunchedEffect }
            if (System.currentTimeMillis() - began > 30_000) fails = 0
            fails++
            // No insistir más: cada intento cambiaría el audio que está sonando
            if (found?.clip != null && fails > 2) { state = 2; return@LaunchedEffect }
            if (fails > 1) {
                state = 3
                delay((2_000L shl fails.coerceAtMost(5)))
                state = 0
            }
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        // Lo que no llena la imagen (o mientras carga), con los colores de la portada
        com.example.mussicbrave.ui.components.SoftBackground(song.thumbnailUrl, Modifier.fillMaxSize())
        AndroidView(
            factory = { ctx -> android.view.TextureView(ctx).also { video.setVideoTextureView(it) } },
            modifier = (if (kotlin.math.abs(maxWidth / maxHeight - ratio) < 0.05f) Modifier.fillMaxSize() else Modifier.aspectRatio(ratio, maxWidth / maxHeight > ratio))
                .clipToBounds().graphicsLayer { scaleX = zoom; scaleY = zoom }
        )
        when (state) {
            0 -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            3 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("No se ha podido cargar el videoclip"), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(tr("Se volverá a intentar en unos segundos"), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
            2 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Esta canción no tiene videoclip"), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(tr("Sigue sonando el audio"), color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
    }
}

/**
 * Los vídeos se descodifican con medidas múltiplo de 16 y el relleno es verde: con algunas medidas,
 * hay móviles que lo dejan ver en los bordes. Se amplía lo justo para que quede fuera.
 */
private fun zoomFor(width: Int, height: Int): Float {
    val extra = maxOf((16 - width % 16) % 16 / width.toFloat(), if (width % 16 == 0 && height == 1080) 0f else (16 - height % 16) % 16 / height.toFloat())
    return 1f + 2 * extra.coerceAtMost(0.02f) + 2f / minOf(width, height)
}
