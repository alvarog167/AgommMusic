package com.agomm.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.VertexMode

/**
 * La portada con vida, según lo elegido en Ajustes ([CoverMode]). Se mueve con la música y se para con ella.
 * [url]: la portada que se está enseñando; [live]: es la de la canción que suena.
 */
@Composable
fun LivingCover(song: Song, url: String?, live: Boolean) = Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp))) {
    Thumb(url, Modifier.fillMaxSize(), 20.dp)
    if (!live || url == null || Settings.coverMode == CoverMode.OFF) return@Box
    var official by remember(song.id) { mutableStateOf(false) }
    Moving(url, Player.isPlaying && !official)
    if (Settings.coverMode == CoverMode.CANVAS) key(song.id) { Official(song) { official = it } }
}

/** Una portada lista para moverse: la imagen, cuadrada, y su relieve. */
private class MovingArt(val image: Image, val relief: CoverRelief)

private suspend fun movingArt(url: String): MovingArt? = withContext(Dispatchers.IO) {
    fun load(u: String) = runCatching {
        if (u.startsWith("file:")) javax.imageio.ImageIO.read(coverBytes(u).inputStream())
        else http.newCall(okhttp3.Request.Builder().url(u).build()).execute().use { r -> if (r.isSuccessful) javax.imageio.ImageIO.read(r.body!!.byteStream()) else null }
    }.getOrNull()
    // Más grande si la hay, y con el mismo recorte que la portada quieta: no se nota el cambio
    val art = (if ("hqdefault" in url) load(url.replace("hqdefault", "sddefault")) else null) ?: load(url) ?: return@withContext null
    withContext(Dispatchers.Default) {
        val side = (minOf(art.width, art.height) / if ("i.ytimg.com/vi" in url) 1.34f else 1f).toInt()
        fun square(n: Int) = java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_INT_RGB).also { out ->
            val x = (art.width - side) / 2; val y = (art.height - side) / 2
            out.createGraphics().apply {
                setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                drawImage(if (n < side) art.getSubimage(x, y, side, side).getScaledInstance(n, n, java.awt.Image.SCALE_AREA_AVERAGING) else art.getSubimage(x, y, side, side), 0, 0, n, n, null)
                dispose()
            }
        }
        val n = CoverRelief.SMALL
        val big = square(side)
        val image = Image.makeFromEncoded(java.io.ByteArrayOutputStream().also { javax.imageio.ImageIO.write(big, "png", it) }.toByteArray())
        MovingArt(image, CoverRelief.of(square(n).getRGB(0, 0, n, n, null, 0, n)))
    }
}

private val triangles: ShortArray by lazy {
    val m = CoverRelief.MESH; val row = m + 1
    ShortArray(m * m * 6).also { out ->
        var k = 0
        for (y in 0 until m) for (x in 0 until m) {
            val a = y * row + x
            for (i in intArrayOf(a, a + 1, a + row, a + 1, a + row + 1, a + row)) out[k++] = i.toShort()
        }
    }
}

/** El dibujo de la portada, movido por capas y con un brillo que lo cruza de vez en cuando. */
@Composable
internal fun Moving(url: String, running: Boolean) {
    val art by produceState<MovingArt?>(null, url) { value = runCatching { movingArt(url) }.getOrNull() }
    val a = art ?: return
    val ticker = rememberTicker(running, 30)
    val clock = remember(a) { PlayedClock().also { it.now() } }
    val points = remember(a) { FloatArray(CoverRelief.POINTS) }
    val flat = remember(a) { val m = CoverRelief.MESH; FloatArray(CoverRelief.POINTS) { i -> (if (i % 2 == 0) i / 2 % (m + 1) else i / 2 / (m + 1)) * a.image.width / m.toFloat() } }
    val shader = remember(a) { a.image.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, null) }
    val paint = remember(a) { Paint().apply { this.shader = shader; isAntiAlias = true } }
    Canvas(Modifier.fillMaxSize()) {
        ticker.value
        val t = clock.now().toFloat()
        a.relief.place(t, size.minDimension, points)
        drawIntoCanvas { it.nativeCanvas.drawVertices(VertexMode.TRIANGLES, points, null, flat, triangles, BlendMode.SRC_OVER, paint) }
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
private fun Official(song: Song, onSeen: (Boolean) -> Unit) {
    var player by remember { mutableStateOf<VideoPlayer?>(null) }
    val seen = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        // Si ya está en el PC sale al momento; si no, al pasar canciones deprisa no se busca nada
        val file = CoverMotion.ready(song) ?: run { delay(600); CoverMotion.file(song) } ?: return@LaunchedEffect
        val p = VideoPlayer(null, file, loop = true)
        try {
            player = p
            coroutineScope {
                val show = launch { while (!p.hasImage) delay(16); seen.animateTo(1f, tween(600)); onSeen(true) }
                p.present { windowShown }
                show.cancel()
            }
            if (p.failed != null) CoverMotion.forget(song)
        } finally {
            player = null; onSeen(false); p.close()
        }
    }
    val p = player ?: return
    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value }) {
        p.tick // cada fotograma vuelve a dibujar esto
        drawIntoCanvas { p.draw(it.nativeCanvas, size.width, size.height) }
    }
}
