package com.example.mussicbrave.ui.player

import android.content.Context
import android.graphics.Paint
import android.os.PowerManager
import android.provider.Settings
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.CoverMotion
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.components.Artwork
import com.example.mussicbrave.ui.components.hiResThumbnail
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay

/** Qué hace la portada grande del reproductor. */
enum class CoverMode {
    /** El vídeo oficial del disco ([CoverMotion]); si no tiene, o mientras llega, se anima su dibujo. */
    CANVAS,

    /** Como [CANVAS], pero llenando la pantalla del reproductor. */
    SCREEN,

    /** Siempre se anima el propio dibujo de la portada ([CoverRelief]): no busca ni baja nada. */
    ANIMATION,

    /** Quieta. */
    OFF;

    companion object {
        /** [saved]: lo elegido. [before]: el interruptor de la 3.13, que solo tenía sí o no. */
        fun of(saved: String?, before: Boolean): CoverMode = entries.find { it.name == saved } ?: if (before) CANVAS else OFF
    }
}

/**
 * La portada con vida, según lo elegido en Ajustes ([CoverMode]). En pausa se queda quieta.
 *
 * [live]: es la canción que suena y la portada está en grande. [screen]: llena la pantalla (sin sombra y con el
 * vídeo a más tamaño).
 */
@Composable
fun LivingCover(song: Song, controller: PlayerController, live: Boolean, shape: Shape, modifier: Modifier = Modifier, screen: Boolean = false) {
    val context = LocalContext.current
    // Con el ahorro de batería, o las animaciones quitadas en el móvil, la portada de siempre
    val on = live && !com.example.mussicbrave.Podcasts.isEpisode(song.id) && controller.coverMode != CoverMode.OFF && remember(live) { movementAllowed(context) }
    var official by remember(song.id) { mutableStateOf(false) }
    Box((if (screen) modifier else modifier.shadow(34.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)).clip(shape)) {
        Artwork(hiResThumbnail(song.thumbnailUrl), Modifier.fillMaxSize(), RectangleShape, fallbackUrl = song.thumbnailUrl)
        if (on) {
            Moving(song.thumbnailUrl, playedTime(controller.isPlaying && !official))
            if (controller.coverMode != CoverMode.ANIMATION) Official(song, controller, screen) { official = it }
        }
    }
}

private fun movementAllowed(c: Context): Boolean =
    c.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true &&
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

/** Milisegundos que lleva moviéndose: se para con la música y sigue por donde iba, sin saltos. */
@Composable
private fun playedTime(running: Boolean): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            delay(10) // unos 60 por segundo, también en pantallas de 120
            withFrameNanos { time.longValue += (it - last) / 1_000_000; last = it }
        }
    }
    return time
}

/** Una portada que se mueve aunque no sea la que suena («Tu año»). */
@Composable
internal fun MovingCover(url: String) {
    val context = LocalContext.current
    if (remember { movementAllowed(context) }) Moving(url, playedTime(true))
}

/** El dibujo de la portada, movido por capas y con un brillo que lo cruza de vez en cuando. */
@Composable
private fun Moving(url: String, time: State<Long>) {
    val context = LocalContext.current
    val art by produceState<MovingArt?>(null, url) { value = movingArt(context, url) }
    val a = art ?: return
    val points = remember(a) { FloatArray(CoverRelief.POINTS) }
    val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG) }
    val began = remember(a) { time.value }
    Canvas(Modifier.fillMaxSize()) {
        val t = (time.value - began) / 1000f
        a.relief.place(t, size.minDimension, points)
        drawContext.canvas.nativeCanvas.drawBitmapMesh(a.image, CoverRelief.MESH, CoverRelief.MESH, points, 0, null, 0, paint)
        val shine = (t % 9f - 5f) / 2.2f
        if (shine in 0f..1f) {
            val x = size.width * (-0.6f + 2.2f * shine)
            drawRect(Brush.linearGradient(
                0f to Color.Transparent, 0.5f to Color.White.copy(alpha = 0.17f), 1f to Color.Transparent,
                start = Offset(x - size.width * 0.28f, 0f), end = Offset(x + size.width * 0.28f, size.height * 0.3f)
            ))
        }
    }
}

/** La portada animada oficial del disco, muda y en bucle, si la tiene. */
@Composable
private fun Official(song: Song, controller: PlayerController, big: Boolean, onSeen: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playing by rememberUpdatedState(controller.isPlaying)
    val seen = remember(song.id) { Animatable(0f) }
    val player = remember(song.id) { mutableStateOf<ExoPlayer?>(null) }

    LaunchedEffect(song.id) {
        // Al pasar canciones deprisa no se busca nada
        delay(500)
        CoverMotion.file(context, song, big)?.let { file ->
            player.value = ExoPlayer.Builder(context).build().apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file)))
                prepare()
            }
        }
        // La de la siguiente canción, lista ya: al cambiar sale antes
        delay(3_000)
        controller.nextSong?.let { CoverMotion.file(context, it, big) }
    }
    DisposableEffect(song.id) { onDispose { player.value?.release(); onSeen(false) } }

    val exo = player.value ?: return
    var drawn by remember(exo) { mutableStateOf(false) }
    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { drawn = true }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { drawn = false; onSeen(false); CoverMotion.forget(context, song, big) }
        }
        exo.addListener(listener)
        onDispose { exo.removeListener(listener) }
    }
    // Parado en pausa y con la app fuera de la vista
    LaunchedEffect(exo, playing) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            exo.playWhenReady = playing
            try { awaitCancellation() } finally { exo.playWhenReady = false }
        }
    }
    LaunchedEffect(exo, drawn) { seen.animateTo(if (drawn) 1f else 0f, tween(600)); if (drawn) onSeen(true) }
    AndroidView(
        factory = { TextureView(it).also { v -> v.isOpaque = false; exo.setVideoTextureView(v) } },
        // Casi invisible, pero no del todo: si no se dibuja, no llegan las imágenes
        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = seen.value.coerceAtLeast(0.01f) }
    )
}
