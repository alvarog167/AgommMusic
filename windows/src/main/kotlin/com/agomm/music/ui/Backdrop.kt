package com.agomm.music.ui

import androidx.compose.animation.Crossfade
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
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
    val art by produceState<SoftArt?>(null, url) { softCover(url)?.let { value = it } }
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

private fun DrawScope.art(image: ImageBitmap, at: Offset, side: Float, alpha: Float) = drawImage(
    image, IntOffset.Zero, IntSize(image.width, image.height), IntOffset((at.x - side / 2).toInt(), (at.y - side / 2).toInt()), IntSize(side.toInt(), side.toInt()),
    alpha = alpha, filterQuality = FilterQuality.High
)

private val softCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, SoftArt>(16, 0.75f, true) {
    override fun removeEldestEntry(e: Map.Entry<String, SoftArt>) = size > 24
})

internal suspend fun softCover(url: String?): SoftArt? {
    if (url.isNullOrBlank()) return null
    softCache[url]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val bytes = com.agomm.music.http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { it.body!!.bytes() }
            val image = javax.imageio.ImageIO.read(bytes.inputStream()) ?: return@runCatching null
            // Las de YouTube (4:3) traen franjas negras arriba y abajo
            val crop = if ("i.ytimg.com/vi" in url) (minOf(image.width, image.height) * 0.74f).toInt() else minOf(image.width, image.height)
            val n = SOFT; val ch = Array(3) { FloatArray(n * n) }
            for (y in 0 until n) for (x in 0 until n) {
                val x0 = (image.width - crop) / 2 + x * crop / n; val y0 = (image.height - crop) / 2 + y * crop / n; val s = (crop / n).coerceAtLeast(1)
                var c = 0
                for (yy in y0 until minOf(y0 + s, image.height) step 2) for (xx in x0 until minOf(x0 + s, image.width) step 2) { val p = image.getRGB(xx, yy); for (k in 0..2) ch[k][y * n + x] += (p shr (16 - 8 * k) and 255) / 255f; c++ }
                for (k in 0..2) ch[k][y * n + x] /= c.coerceAtLeast(1).toFloat()
            }
            repeat(3) { for (c in ch) smooth(c, n) }
            vivid(ch)
            SoftArt(bitmap(ch, n, false), bitmap(ch, n, true)).also { softCache[url] = it }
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

private fun bitmap(ch: Array<FloatArray>, n: Int, round: Boolean): ImageBitmap {
    val out = BufferedImage(n, n, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until n) for (x in 0 until n) {
        val i = y * n + x
        val d = hypot(x - (n - 1) / 2f, y - (n - 1) / 2f) / (n / 2f)
        val a = if (!round) 1f else (1 - d).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        out.setRGB(x, y, ((a * 255).toInt() shl 24) or ((ch[0][i] * 255).toInt() shl 16) or ((ch[1][i] * 255).toInt() shl 8) or (ch[2][i] * 255).toInt())
    }
    return out.toComposeImageBitmap()
}

/** Una pizca de grano: sin él, los degradados tan oscuros se ven a rayas. */
internal val grain by lazy {
    val n = 160; val r = java.util.Random(7)
    val im = java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until n) for (x in 0 until n) im.setRGB(x, y, (r.nextInt(6) shl 24) or if (r.nextBoolean()) 0xFFFFFF else 0)
    ShaderBrush(ImageShader(im.toComposeImageBitmap(), TileMode.Repeated, TileMode.Repeated))
}
fun Modifier.grain(): Modifier = drawBehind { drawRect(grain) }
