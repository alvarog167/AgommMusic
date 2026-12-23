package com.example.mussicbrave.ui.components

import com.example.mussicbrave.tr
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.hypot
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.theme.AppFont

private val ArtFont get() = AppFont

/**
 * Las imágenes que se comparten (canción, letra, playlist, Tu año y la vista previa de los enlaces): los colores
 * de la portada de fondo, las portadas y, siempre, el logo con el nombre de la app. Este archivo es el mismo en
 * el móvil y en el PC salvo la cabecera: si se cambia uno, se cambia el otro.
 */
class ShareArt internal constructor(private val measurer: TextMeasurer, private val logo: ImageBitmap, private val soft: SoftArt?) {
    class Row(val text: String, val cover: ImageBitmap?)

    private val dim = Color.White.copy(alpha = 0.72f)

    /** Historia (1080×1920) de una canción o una playlist. Con cuatro portadas o más, mosaico. */
    fun poster(title: String, subtitle: String, note: String?, covers: List<ImageBitmap>) = paint(1080, 1920) {
        val side = 864f; val left = 108f
        val t = text(title, 82f, side, FontWeight.Bold, lines = 2)
        val s = text(subtitle, 46f, side, FontWeight.Medium, dim)
        val n = note?.takeIf { it.isNotBlank() }?.let { text(it, 38f, side, FontWeight.Normal, Color.White.copy(alpha = 0.55f), lines = 2) }
        val all = side + 64 + t.size.height + 14 + s.size.height + (n?.let { 18 + it.size.height } ?: 0)
        var y = ((1920 - 250 - all) / 2f).coerceAtLeast(110f)
        cover(covers, left, y, side, 48f); y += side + 64
        drawText(t, topLeft = Offset(left, y)); y += t.size.height + 14
        drawText(s, topLeft = Offset(left, y)); y += s.size.height + 18
        n?.let { drawText(it, topLeft = Offset(left, y)) }
        brand(540f, 1920f - 210, 92f, centered = true)
    }

    /** Un trozo de la letra, en grande. */
    fun lyrics(title: String, artist: String, lines: List<String>, covers: List<ImageBitmap>) = paint(1080, 1920) {
        val left = 96f; val w = 888f
        var size = 96f
        var body = text(lines.joinToString("\n"), size, w, FontWeight.Bold, lines = 40)
        while (body.size.height > 1080 && size > 44f) { size -= 6f; body = text(lines.joinToString("\n"), size, w, FontWeight.Bold, lines = 40) }
        var y = (1920 - 250 - (156 + 84 + body.size.height)) / 2f
        cover(covers.take(1), left, y, 156f, 24f)
        val t = text(title, 48f, w - 192, FontWeight.Bold); val a = text(artist, 40f, w - 192, FontWeight.Medium, dim)
        val ty = y + (156 - t.size.height - 6 - a.size.height) / 2
        drawText(t, topLeft = Offset(left + 192, ty)); drawText(a, topLeft = Offset(left + 192, ty + t.size.height + 6))
        y += 156 + 84
        drawText(body, topLeft = Offset(left, y))
        brand(540f, 1920f - 210, 92f, centered = true)
    }

    /** Tu año: los minutos, tus artistas y tus canciones. */
    fun year(title: String, big: String, small: String, artists: List<Row>, songs: List<Row>, labels: Pair<String, String>) = paint(1080, 1920) {
        val left = 96f; val w = 888f
        var y = 120f
        fun put(t: TextLayoutResult, gap: Float) { drawText(t, topLeft = Offset(left, y)); y += t.size.height + gap }
        put(text(title, 56f, w, FontWeight.Bold, dim), 0f)
        put(text(big, 176f, w, FontWeight.ExtraBold), 0f)
        put(text(small, 46f, w, FontWeight.Medium, dim), 52f)
        for ((label, rows, corner) in listOf(Triple(labels.first, artists, 41f), Triple(labels.second, songs, 16f))) {
            if (rows.isEmpty()) continue
            put(text(label, 42f, w, FontWeight.Bold), 18f)
            rows.take(5).forEach { r ->
                val t = text(r.text, 46f, w - 116, FontWeight.SemiBold)
                cover(listOfNotNull(r.cover), left, y, 82f, corner, shadow = false)
                drawText(t, topLeft = Offset(left + 116, y + (82 - t.size.height) / 2)); y += 98
            }
            y += 40
        }
        brand(540f, 1920f - 176, 92f, centered = true)
    }

    /** Apaisada (1200×630): lo que enseña WhatsApp al mandar un enlace. Sin portadas sale el logo en grande. */
    fun wide(title: String, subtitle: String, covers: List<ImageBitmap>) = paint(1200, 630) {
        if (covers.isEmpty()) image(logo, 80f, 105f, 420f, 96f) else cover(covers, 80f, 80f, 470f, 36f)
        val left = if (covers.isEmpty()) 570f else 604f; val w = 1200 - left - 60
        val t = text(title, 68f, w, FontWeight.Bold, lines = 3)
        val s = text(subtitle, 34f, w, FontWeight.Medium, dim, lines = 2)
        val all = t.size.height + 14 + s.size.height
        val y = if (covers.isEmpty()) (630f - all) / 2 - 40 else (630f - 150 - all) / 2 + 40
        drawText(t, topLeft = Offset(left, y)); drawText(s, topLeft = Offset(left, y + t.size.height + 14))
        if (covers.isEmpty()) drawText(text("AgommMusic", 40f, w, FontWeight.Bold), topLeft = Offset(left, y + all + 34)) else brand(left, 482f, 68f, centered = false)
    }

    // ------------------------------------------------------------------ piezas

    private fun paint(w: Int, h: Int, block: DrawScope.() -> Unit): ImageBitmap {
        val out = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(out), Size(w.toFloat(), h.toFloat())) { backdrop(); block() }
        return out
    }

    /** El mismo fondo que el reproductor, parado en un momento bonito. */
    private fun DrawScope.backdrop() {
        drawRect(Color(0xFF17131F))
        soft?.let { a ->
            val all = hypot(size.width, size.height) * 1.08f
            fun blob(i: ImageBitmap, x: Float, y: Float, side: Float, alpha: Float) = drawImage(i, IntOffset.Zero, IntSize(i.width, i.height),
                IntOffset((x - side / 2).toInt(), (y - side / 2).toInt()), IntSize(side.toInt(), side.toInt()), alpha = alpha, filterQuality = FilterQuality.High)
            blob(a.full, center.x, center.y, all, 1f)
            rotate(-62f) { blob(a.round, size.width * 0.84f, size.height * 0.30f, all * 0.95f, 0.85f) }
            rotate(190f) { blob(a.round, size.width * 0.36f, size.height * 0.92f, all * 0.8f, 0.75f) }
        }
        drawRect(Color.Black, alpha = 0.34f)
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.55f to Color.Black.copy(alpha = 0.10f), 1f to Color.Black.copy(alpha = 0.55f)))
        drawRect(grain)
    }

    private fun DrawScope.brand(x: Float, y: Float, side: Float, centered: Boolean) {
        val t = text("AgommMusic", side * 0.56f, 700f, FontWeight.Bold)
        val left = if (centered) x - (side + side * 0.26f + t.size.width) / 2 else x
        image(logo, left, y, side, side * 0.24f)
        drawText(t, topLeft = Offset(left + side * 1.26f, y + (side - t.size.height) / 2))
    }

    private fun text(t: String, size: Float, width: Float, weight: FontWeight, color: Color = Color.White, lines: Int = 1) = measurer.measure(
        AnnotatedString(t), TextStyle(color = color, fontSize = size.sp, fontFamily = ArtFont, fontWeight = weight, lineHeight = (size * 1.16f).sp),
        overflow = TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = width.toInt()), layoutDirection = LayoutDirection.Ltr, density = Density(1f)
    )

    /** Una portada, o cuatro en mosaico, con las esquinas redondas. */
    private fun DrawScope.cover(covers: List<ImageBitmap>, x: Float, y: Float, side: Float, corner: Float, shadow: Boolean = true) {
        if (shadow) for (i in 1..26) drawRoundRect(Color.Black, Offset(x - i * 2.2f, y - i * 2.2f + 26), Size(side + i * 4.4f, side + i * 4.4f), CornerRadius(corner + i * 2.2f), alpha = 0.018f)
        if (covers.isEmpty()) { drawRoundRect(Color.White.copy(alpha = 0.12f), Offset(x, y), Size(side, side), CornerRadius(corner)); return }
        if (covers.size < 4) { image(covers[0], x, y, side, corner); return }
        val n = side.toInt(); val half = n / 2
        val out = ImageBitmap(n, n); val c = Canvas(out); val p = Paint().apply { filterQuality = FilterQuality.High }
        covers.take(4).forEachIndexed { i, b -> val (o, s) = square(b); c.drawImageRect(b, o, IntSize(s, s), IntOffset(i % 2 * half, i / 2 * half), IntSize(n - half, n - half), p) }
        image(out, x, y, side, corner)
    }

    private fun DrawScope.image(b: ImageBitmap, x: Float, y: Float, side: Float, corner: Float) {
        // Primero a su tamaño justo y luego como relleno: así las esquinas salen suaves
        val n = side.toInt(); val (o, s) = square(b)
        val out = ImageBitmap(n, n)
        Canvas(out).drawImageRect(b, o, IntSize(s, s), IntOffset.Zero, IntSize(n, n), Paint().apply { filterQuality = FilterQuality.High })
        translate(x, y) { drawRoundRect(ShaderBrush(ImageShader(out)), size = Size(n.toFloat(), n.toFloat()), cornerRadius = CornerRadius(corner)) }
    }

    /** El cuadrado del centro. Las miniaturas 4:3 de YouTube traen además franjas negras arriba y abajo. */
    private fun square(b: ImageBitmap): Pair<IntOffset, Int> {
        val ratio = b.height.toFloat() / b.width
        val s = if (ratio in 0.72f..0.78f) (b.width * 9 / 16 * 0.985f).toInt() else minOf(b.width, b.height)
        return IntOffset((b.width - s) / 2, (b.height - s) / 2) to s
    }
}

/** «Con Queen, Dua Lipa, Coldplay y más»: los artistas que más salen en una playlist. */
fun whoIsIn(songs: List<Song>): String? {
    val names = songs.map { it.artist.split(",", " & ", " y ", " feat", " · ").first().trim() }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    return when (names.size) { 0 -> null; 1 -> names[0]; 2, 3 -> tr("Con ") + names.dropLast(1).joinToString(", ") + tr(" y ") + names.last(); else -> tr("Con ") + names.take(3).joinToString(", ") + tr(" y más") }
}
