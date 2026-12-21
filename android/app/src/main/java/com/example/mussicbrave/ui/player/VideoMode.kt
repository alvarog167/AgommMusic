package com.example.mussicbrave.ui.player

import android.view.SurfaceView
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.NewPipeDownloader
import com.example.mussicbrave.playback.StreamResolver
import com.example.mussicbrave.ui.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Modo vídeo: muestra el videoclip de la canción que suena SIN cortar el audio.
 * Un segundo reproductor, mudo y solo con la imagen, sigue al reproductor de audio:
 * los desfases pequeños se corrigen acelerando o frenando un poco el vídeo (sin tirones)
 * y solo si se separa más de 1,5 s salta al punto correcto.
 */
@Composable
fun VideoSurface(song: Song, controller: PlayerController, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val video = remember {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(NewPipeDownloader.USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            // Empieza en cuanto hay medio segundo de vídeo (antes esperaba a tener varios)
            .setLoadControl(
                androidx.media3.exoplayer.DefaultLoadControl.Builder()
                    .setBufferDurationsMs(3_000, 20_000, 500, 1_000)
                    .build()
            )
            .build()
            .apply { volume = 0f; repeatMode = Player.REPEAT_MODE_OFF }
    }
    DisposableEffect(Unit) { onDispose { video.release() } }

    // 0 = cargando, 1 = se ve, 2 = esta canción no tiene vídeo
    var state by remember(song.id) { mutableIntStateOf(0) }

    LaunchedEffect(song.id) {
        state = 0
        // La de la siguiente canción, preparada mientras suena esta
        controller.queue.getOrNull(controller.currentIndex + 1)?.let { StreamResolver.prefetchVideo(it.id) }
        video.stop()
        video.clearMediaItems()
        val url = withContext(Dispatchers.IO) { runCatching { StreamResolver.resolveVideoUrl(song.id) }.getOrNull() }
        if (url == null) { state = 2; return@LaunchedEffect }
        video.setMediaItem(MediaItem.fromUri(url))
        video.prepare()
        // Un poco por delante: lo que tarda en cargar
        video.seekTo(controller.currentPositionMs + 300)
        while (true) {
            if (video.playerError != null) { state = 2; return@LaunchedEffect }
            if (video.playbackState == Player.STATE_READY && state == 0) state = 1
            val target = controller.currentPositionMs
            video.playWhenReady = controller.isPlaying
            if (video.playbackState == Player.STATE_READY || video.playbackState == Player.STATE_BUFFERING) {
                val diff = target - video.currentPosition // > 0: el vídeo va por detrás
                val speed = when {
                    abs(diff) > 1500 -> { video.seekTo(target + 200); 1f }
                    abs(diff) > 60 -> 1f + (diff / 1000f).coerceIn(-0.12f, 0.12f)
                    else -> 1f
                }
                if (video.playbackParameters.speed != speed) video.playbackParameters = PlaybackParameters(speed)
            }
            delay(250)
        }
    }

    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        AndroidView(
            factory = { ctx -> SurfaceView(ctx).also { video.setVideoSurfaceView(it) } },
            modifier = Modifier.fillMaxSize()
        )
        when (state) {
            0 -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
            2 -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Esta canción no tiene videoclip", color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text("Sigue sonando el audio", color = Color.White.copy(alpha = 0.6f), fontSize = 12.sp)
            }
        }
    }
}
