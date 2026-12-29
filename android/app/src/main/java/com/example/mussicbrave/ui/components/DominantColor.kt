package com.example.mussicbrave.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

private object DominantColorCache {
    val colors = HashMap<String, Color>()
}

val DefaultArtColor = Color(0xFF535353)

/** Extrae (y anima) el color predominante de una portada, como hace Spotify con sus fondos. */
@Composable
fun rememberDominantColor(url: String?, fallback: Color = DefaultArtColor): Color {
    val context = LocalContext.current
    var target by remember { mutableStateOf(url?.let { DominantColorCache.colors[it] } ?: fallback) }

    LaunchedEffect(url, fallback) {
        if (url == null) {
            target = fallback
            return@LaunchedEffect
        }
        target = dominantColor(context, url) ?: return@LaunchedEffect
    }

    return animateColorAsState(target, tween(700), label = "dominantColor").value
}

private suspend fun dominantColor(context: android.content.Context, url: String): Color? {
    DominantColorCache.colors[url]?.let { return it }
    val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(96).build()
    val bitmap = ((context.imageLoader.execute(request) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap ?: return null
    return withContext(Dispatchers.Default) { extractDominantColor(bitmap) }.also { DominantColorCache.colors[url] = it }
}

/** Cuatro colores vivos y distintos sacados de esas portadas, por orden. Las grises no cuentan y, si faltan, los pone la app. */
suspend fun livelyColors(context: android.content.Context, urls: List<String>): List<Color> {
    val hsv = FloatArray(3); val hues = ArrayList<Float>()
    fun far(h: Float) = hues.all { o -> kotlin.math.abs(h - o).let { minOf(it, 360 - it) } > 28 }
    for (url in urls.distinct().take(12)) {
        if (hues.size == 4) break
        val c = runCatching { dominantColor(context, url) }.getOrNull() ?: continue
        android.graphics.Color.RGBToHSV((c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(), hsv)
        if (hsv[1] > 0.3f && far(hsv[0])) hues += hsv[0]
    }
    for (h in listOf(145f, 222f, 268f, 330f, 18f)) if (hues.size < 4 && far(h)) hues += h
    // Los amarillos y verdes, algo más oscuros: con el mismo brillo, el texto blanco no se leería
    return hues.map { Color.hsv(it, 0.72f, if (it in 40f..190f) 0.55f else 0.68f) }
}

internal fun extractDominantColor(bitmap: Bitmap): Color {
    val width = bitmap.width
    val height = bitmap.height
    // Cada "bin" acumula: peso, r, g, b
    val bins = Array(12) { FloatArray(4) }
    val hsv = FloatArray(3)
    val step = max(1, minOf(width, height) / 32)

    // Ignoramos las franjas negras superior e inferior de las miniaturas de YouTube
    var y = (height * 0.15f).toInt()
    while (y < height * 0.85f) {
        var x = 0
        while (x < width) {
            val pixel = bitmap.getPixel(x, y)
            android.graphics.Color.colorToHSV(pixel, hsv)
            val saturation = hsv[1]
            val value = hsv[2]
            if (value > 0.15f) {
                val weight = saturation * saturation * value + 0.02f
                val bin = (hsv[0] / 30f).toInt().coerceIn(0, 11)
                bins[bin][0] += weight
                bins[bin][1] += android.graphics.Color.red(pixel) * weight
                bins[bin][2] += android.graphics.Color.green(pixel) * weight
                bins[bin][3] += android.graphics.Color.blue(pixel) * weight
            }
            x += step
        }
        y += step
    }

    val best = bins.maxByOrNull { it[0] } ?: return DefaultArtColor
    if (best[0] < 0.5f) return DefaultArtColor

    val r = (best[1] / best[0]).toInt()
    val g = (best[2] / best[0]).toInt()
    val b = (best[3] / best[0]).toInt()
    android.graphics.Color.RGBToHSV(r, g, b, hsv)
    hsv[1] = hsv[1].coerceAtMost(0.75f)
    hsv[2] = hsv[2].coerceIn(0.35f, 0.62f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
