package com.example.mussicbrave.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import coil.imageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.sin

/** La portada reducida a sus colores: [full] entera y [round] con los bordes desvanecidos. */
class SoftArt(val full: ImageBitmap, val round: ImageBitmap)

/**
 * Los colores de la portada llenando la ventana, mezclándose muy despacio. La imagen es diminuta y ya
 * va difuminada: ampliarla no cuesta nada.
 */
@Composable
fun CoverBackdrop(url: String?, clock: State<Long>, modifier: Modifier = Modifier) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val art by produceState<SoftArt?>(null, url) { softCover(app, url)?.let { value = it } }
    Crossfade(art, modifier, tween(1400)) { a ->
        Canvas(Modifier.fillMaxSize().grain()) {
            if (a != null) {
                val t = clock.value / 1000f; val w = size.width; val h = size.height; val all = hypot(w, h) * 1.08f
                rotate(t * 1.6f % 360, center) { art(a.full, center, all, 1f) }
                rotate(-t * 2.6f % 360, center) { art(a.round, Offset(w * (0.80f + 0.06f * sin(t / 11)), h * (0.32f + 0.10f * sin(t / 9))), all * 0.95f, 0.85f) }
                rotate(t * 2.1f % 360 + 140, center) { art(a.round, Offset(w * (0.30f + 0.10f * sin(t / 13)), h * (0.90f + 0.06f * sin(t / 8))), all * 0.8f, 0.75f) }
            }
            drawRect(Color.Black, alpha = 0.40f)
            drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), 0.35f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.30f)))
        }
    }
}

/** Lo mismo pero quieto, para tarjetas y cabeceras: solo se dibuja una vez. Con [fade] se va perdiendo hacia abajo. */
@Composable
fun SoftBackground(url: String?, modifier: Modifier = Modifier, fallback: Color = com.example.mussicbrave.ui.theme.SpotifyHighlight, fade: Boolean = false) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val art by produceState<SoftArt?>(url?.let { softCache[it] }, url) { value = softCover(app, url) }
    Crossfade(art, modifier, tween(500)) { a ->
        Canvas(Modifier.fillMaxSize().then(if (fade) Modifier.graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen } else Modifier)) {
            if (a == null) drawRect(fallback)
            else drawImage(a.full, IntOffset.Zero, IntSize(a.full.width, a.full.height), IntOffset(0, (-(size.width - size.height) / 2).toInt().coerceAtMost(0)), IntSize(size.width.toInt(), maxOf(size.width, size.height).toInt()), filterQuality = FilterQuality.High)
            drawRect(Color.Black, alpha = 0.26f)
            if (fade) drawRect(Brush.verticalGradient(0f to Color.Black, 0.45f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
    }
}

private fun DrawScope.art(image: ImageBitmap, at: Offset, side: Float, alpha: Float) = drawImage(
    image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset((at.x - side / 2).toInt(), (at.y - side / 2).toInt()), IntSize(side.toInt(), side.toInt()),
    alpha = alpha, filterQuality = FilterQuality.High
)

private val softCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SoftArt>(16, 0.75f, true) {
    override fun removeEldestEntry(e: Map.Entry<String, SoftArt>) = size > 24
})

internal suspend fun softCover(app: android.content.Context, url: String?): SoftArt? {
    if (url.isNullOrBlank()) return null
    softCache[url]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val asked = coil.request.ImageRequest.Builder(app).data(url).allowHardware(false).size(200).build()
            val image = (app.imageLoader.execute(asked) as? coil.request.SuccessResult)?.drawable?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap } ?: return@runCatching null
            // Las de YouTube (4:3) traen franjas negras arriba y abajo
            val crop = if ("ytimg.com" in url && ("hqdefault" in url || "sddefault" in url)) (minOf(image.width, image.height) * 0.74f).toInt() else minOf(image.width, image.height)
            val n = SOFT; val ch = Array(3) { FloatArray(n * n) }
            for (y in 0 until n) for (x in 0 until n) {
                val x0 = (image.width - crop) / 2 + x * crop / n; val y0 = (image.height - crop) / 2 + y * crop / n; val s = (crop / n).coerceAtLeast(1)
                var c = 0
                for (yy in y0 until minOf(y0 + s, image.height)) for (xx in x0 until minOf(x0 + s, image.width)) { val p = image.getPixel(xx, yy); for (k in 0..2) ch[k][y * n + x] += (p shr (16 - 8 * k) and 255) / 255f; c++ }
                for (k in 0..2) ch[k][y * n + x] /= c.coerceAtLeast(1).toFloat()
            }
            repeat(3) { for (c in ch) smooth(c, n) }
            vivid(ch)
            // El móvil amplía a trazos rectos: se le da ya más grande y suave
            val big = Array(3) { grow(ch[it], n, 4) }
            SoftArt(bitmap(big, n * 4, false), bitmap(big, n * 4, true)).also { softCache[url] = it }
        }.getOrNull()
    }
}

private const val SOFT = 40

/** Media con los vecinos, en las dos direcciones. */
internal fun smooth(c: FloatArray, n: Int, r: Int = 4) {
    val t = FloatArray(n * n)
    for (y in 0 until n) for (x in 0 until n) { var s = 0f; for (d in -r..r) s += c[y * n + (x + d).coerceIn(0, n - 1)]; t[y * n + x] = s / (2 * r + 1) }
    for (y in 0 until n) for (x in 0 until n) { var s = 0f; for (d in -r..r) s += t[(y + d).coerceIn(0, n - 1) * n + x]; c[y * n + x] = s / (2 * r + 1) }
}

/** Colores más vivos (al difuminar se apagan) y ni muy claros, para leer encima, ni negros del todo. */
internal fun vivid(ch: Array<FloatArray>) {
    val n = ch[0].size
    var light = 0f
    for (i in 0 until n) {
        val g = 0.3f * ch[0][i] + 0.59f * ch[1][i] + 0.11f * ch[2][i]
        for (k in 0..2) ch[k][i] = (g + (ch[k][i] - g) * 1.9f).coerceIn(0f, 1f)
        light += g / n
    }
    val gain = (0.42f / light.coerceAtLeast(0.02f)).coerceIn(0.55f, 2.6f)
    for (c in ch) for (i in 0 until n) c[i] = (c[i] * gain).let { it / (1 + it * 0.35f) }.coerceIn(0f, 1f)
}

/** La agranda [by] veces y la vuelve a suavizar. */
private fun grow(c: FloatArray, n: Int, by: Int): FloatArray {
    val m = n * by
    val out = FloatArray(m * m) { i ->
        val x = ((i % m + 0.5f) / by - 0.5f).coerceIn(0f, n - 1f); val y = ((i / m + 0.5f) / by - 0.5f).coerceIn(0f, n - 1f)
        val a = x.toInt(); val b = y.toInt(); val a1 = minOf(a + 1, n - 1); val b1 = minOf(b + 1, n - 1); val u = x - a; val v = y - b
        (c[b * n + a] * (1 - u) + c[b * n + a1] * u) * (1 - v) + (c[b1 * n + a] * (1 - u) + c[b1 * n + a1] * u) * v
    }
    smooth(out, m, by)
    return out
}

private fun bitmap(ch: Array<FloatArray>, n: Int, round: Boolean): ImageBitmap {
    val px = IntArray(n * n) { i ->
        val d = hypot(i % n - (n - 1) / 2f, i / n - (n - 1) / 2f) / (n / 2f)
        val a = if (!round) 1f else (1 - d).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        ((a * 255).toInt() shl 24) or ((ch[0][i] * 255).toInt() shl 16) or ((ch[1][i] * 255).toInt() shl 8) or (ch[2][i] * 255).toInt()
    }
    return android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

// ---------------------------------------------------------------------- Fondo de toda la app

/** Una pizca de grano: sin él, los degradados tan oscuros se ven a rayas. */
internal val grain by lazy {
    val n = 160; val r = java.util.Random(7)
    val px = IntArray(n * n) { (r.nextInt(6) shl 24) or if (r.nextBoolean()) 0xFFFFFF else 0 }
    ShaderBrush(ImageShader(android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}
fun Modifier.grain(): Modifier = drawBehind { drawRect(grain) }
