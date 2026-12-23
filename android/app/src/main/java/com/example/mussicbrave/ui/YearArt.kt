package com.example.mussicbrave.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Las piezas de «Tu resumen» y «Tu año»: el año escrito con tus portadas, el calendario y el reloj.
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 */

/** [text] (el año) relleno con las portadas de lo que has escuchado, en [rows] filas. */
@Composable
internal fun CoverText(text: String, covers: List<ImageBitmap>, size: TextUnit, font: FontFamily, modifier: Modifier = Modifier, rows: Int = 2) {
    val density = LocalDensity.current
    val t = rememberTextMeasurer().measure(text, TextStyle(color = Color.White, fontSize = size, fontWeight = FontWeight.Black, fontFamily = font, letterSpacing = size * -0.045f), softWrap = false, maxLines = 1)
    // Las cifras no llenan toda la línea: se recorta lo que sobra por arriba y por abajo
    val top = t.size.height * 0.2f; val h = t.size.height * 0.62f
    with(density) {
        Canvas(modifier.width((t.size.width + h * 0.09f).toDp()).height(h.toDp()).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawText(t, topLeft = Offset(0f, -top))
            if (covers.isEmpty()) return@Canvas
            val c = drawContext.canvas
            c.saveLayer(Rect(Offset.Zero, this.size), Paint().apply { blendMode = BlendMode.SrcIn })
            val side = h / rows; val cols = (this.size.width / side).toInt() + 1
            for (y in 0 until rows) for (x in 0 until cols) {
                val i = covers[(x * 3 + y * 5) % covers.size]
                // Las de YouTube son apaisadas y con franjas: se coge el cuadrado del centro
                val cut = if (i.width > i.height * 1.2f) (i.height * 0.74f).toInt() else minOf(i.width, i.height)
                drawImage(i, IntOffset((i.width - cut) / 2, (i.height - cut) / 2), IntSize(cut, cut), IntOffset((x * side).toInt(), (y * side).toInt()), IntSize(side.toInt() + 1, side.toInt() + 1), filterQuality = FilterQuality.High)
            }
            // Un poco más claras: con portadas oscuras tampoco se pierde el número
            drawRect(Color.White.copy(alpha = 0.22f))
            c.restore()
        }
    }
}

/**
 * Todos los días de [year], más claros cuanta más música; el de más, en [accent].
 * [wide]: una columna por semana (PC). Si no, doce meses pequeños, de tres en tres (móvil).
 */
@Composable
internal fun DayGrid(year: Int, days: Map<LocalDate, Long>, accent: Color, font: FontFamily, wide: Boolean, months: List<String>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    val best = days.maxByOrNull { it.value }
    val top = (best?.value ?: 1L).coerceAtLeast(1L).toFloat()
    val label = TextStyle(color = Color.White.copy(alpha = 0.6f), fontSize = if (wide) 13.sp else 11.sp, fontFamily = font)
    Canvas(modifier) {
        fun cell(d: LocalDate, x: Float, y: Float, side: Float, order: Float) {
            val a = ((shown.value * 1.4f - order) / 0.4f).coerceIn(0f, 1f)
            val v = days[d] ?: 0L
            val color = if (v > 0 && d == best?.key) accent else Color.White.copy(alpha = if (v <= 0) 0.07f else 0.2f + 0.75f * sqrt(v / top))
            drawRoundRect(color.copy(alpha = color.alpha * a), Offset(x, y), Size(side, side), CornerRadius(side * 0.28f))
        }
        val first = LocalDate.of(year, 1, 1); val n = first.lengthOfYear()
        if (wide) {
            val skip = first.dayOfWeek.value - 1; val cols = (skip + n + 6) / 7
            val step = minOf(size.width / cols, (size.height - 26.sp.toPx()) / 7); val side = step * 0.8f
            repeat(n) { i -> val d = first.plusDays(i.toLong()); val k = skip + i; cell(d, k / 7 * step, k % 7 * step, side, i / n.toFloat()) }
            repeat(12) { m -> drawText(measurer, months[m], Offset((skip + LocalDate.of(year, m + 1, 1).dayOfYear - 1 + 6) / 7 * step, 7 * step + 6.sp.toPx()), label, softWrap = false) }
        } else {
            val head = 20.sp.toPx(); val step = minOf(size.width / 23.4f, (size.height - 4 * head) / 26.4f); val side = step * 0.8f
            repeat(12) { m ->
                val x = m % 3 * step * 8.2f; val y = m / 3 * (head + step * 6.8f)
                drawText(measurer, months[m], Offset(x, y), label, softWrap = false)
                val day = LocalDate.of(year, m + 1, 1); val skip = day.dayOfWeek.value - 1
                repeat(day.lengthOfMonth()) { i -> val k = skip + i; cell(day.plusDays(i.toLong()), x + k % 7 * step, y + head + k / 7 * step, side, (m * 31 + i) / 372f) }
            }
        }
    }
}

/** Un reloj de 24 horas: cada hora es un punto, más grande cuanta más música. [part]: las tuyas, en claro. */
@Composable
internal fun HourDial(hours: List<Long>, part: IntRange, accent: Color, font: FontFamily, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val top = (hours.maxOrNull() ?: 1L).coerceAtLeast(1L).toFloat()
    Canvas(modifier) {
        val big = size.minDimension * 0.058f; val r = size.minDimension / 2 - big
        fun at(h: Int, radius: Float): Offset { val a = h / 24.0 * 2 * PI - PI / 2; return Offset(center.x + (cos(a) * radius).toFloat(), center.y + (sin(a) * radius).toFloat()) }
        hours.forEachIndexed { h, v ->
            val best = v > 0 && v.toFloat() == top
            drawCircle(if (best) accent else Color.White.copy(alpha = if (h in part) 0.92f else 0.3f), big * (0.14f + 0.86f * sqrt(v / top)) * grow.value, at(h, r))
        }
        for (h in listOf(0, 6, 12, 18)) {
            val t = measurer.measure("$h", TextStyle(color = Color.White.copy(alpha = 0.55f), fontSize = (size.minDimension * 0.052f).toSp(), fontWeight = FontWeight.SemiBold, fontFamily = font))
            drawText(t, topLeft = at(h, r - big * 2.6f) - Offset(t.size.width / 2f, t.size.height / 2f))
        }
    }
}
