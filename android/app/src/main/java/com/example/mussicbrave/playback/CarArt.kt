package com.example.mussicbrave.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import com.example.mussicbrave.R
import com.example.mussicbrave.ui.theme.Accent
import com.example.mussicbrave.ui.theme.LikedGradientEnd
import com.example.mussicbrave.ui.theme.LikedGradientStart

/**
 * Las portadas que la app pinta en el móvil (tus mixes, Tus me gusta, las carpetas…), en imagen: el coche no sabe pintar
 * las nuestras, solo enseñar fotos. Lo que hay que pintar va en la dirección y lo pinta [ArtworkProvider] cuando se la piden.
 */
internal object CarArt {
    const val PATH = "art"
    private const val SIDE = 512
    private const val VERSION = "1" // al cambiar cómo se pintan, para que no salgan las guardadas

    private fun of(kind: String, covers: List<String?> = emptyList(), vararg more: Pair<String, String>): Uri =
        Uri.Builder().scheme("content").authority(ArtworkProvider.AUTHORITY).path(PATH).appendQueryParameter("k", kind).apply {
            covers.filterNotNull().filter { it.startsWith("http") }.forEach { appendQueryParameter("u", it) }
            more.forEach { (k, v) -> appendQueryParameter(k, v) }
            appendQueryParameter("v", VERSION)
        }.build()

    private fun hex(c: Color) = "%06x".format(c.toArgb() and 0xFFFFFF)

    /** Como «Hecho para ti»: la foto teñida con su color y el nombre encima. */
    fun mix(name: String, more: String, cover: String?, color: Color) = of("mix", listOf(cover), "t" to name, "s" to more, "c" to hex(color), "a" to hex(Accent.current))
    fun genre(at: Int, name: String, color: Color, cover: String?) = of("genre", listOf(cover), "t" to name, "c" to hex(color), "n" to "$at")
    /** Las cuatro primeras portadas; con menos, la primera. */
    fun mosaic(covers: List<String>): Uri? = if (covers.size < 4) covers.firstOrNull()?.let { ArtworkProvider.uriFor(it, true) } else of("mosaic", covers.take(4))
    fun round(cover: String?) = of("round", listOf(cover))
    fun folder() = of("folder", emptyList(), "c" to hex(Accent.current))
    fun shuffle() = of("shuffle", emptyList(), "c" to hex(Accent.current))
    fun queue(cover: String?) = of("queue", listOf(cover))
    fun liked() = of("liked")
    fun downloads() = of("downloads")
    /** La portada de un pódcast; las que YouTube ya no tiene se quedan en el micrófono. */
    fun podcast(cover: String?) = of("podcast", listOf(cover))
    /** Una emisora: su nombre en grande, que es lo que se lee conduciendo. Sin nombre, solo la radio. */
    fun station(name: String = "") = of("station", emptyList(), "t" to name)
    /** Los iconos de las pestañas, en blanco: el coche los tiñe. */
    fun icon(context: Context, id: Int): Uri = context.resources.run { Uri.parse("android.resource://${context.packageName}/${getResourceTypeName(id)}/${getResourceEntryName(id)}") }

    /** Pinta [uri]. [load] da una portada cuadrada, o null si no se ha podido bajar. */
    fun draw(context: Context, uri: Uri, load: (String) -> Bitmap?): Bitmap {
        val covers = uri.getQueryParameters("u").take(4)
        val color = 0xFF000000.toInt() or (uri.getQueryParameter("c")?.toIntOrNull(16) ?: 0x333333)
        val text = uri.getQueryParameter("t").orEmpty().take(60)
        val out = createBitmap(SIDE, SIDE)
        val c = Canvas(out)
        when (uri.getQueryParameter("k")) {
            "mix" -> {
                c.drawColor(color)
                covers.firstOrNull()?.let(load)?.let { c.photo(it, all) }
                c.fade(intArrayOf(alpha(color, .15f), alpha(color, .35f), alpha(color, .97f)), floatArrayOf(0f, .45f, 1f))
                c.drawCircle(46f, 46f, 17f, ink(0xFF000000.toInt() or (uri.getQueryParameter("a")?.toIntOrNull(16) ?: 0x1ED760)))
                val more = uri.getQueryParameter("s").orEmpty().take(60)
                val paint = letters(context, R.font.figtree_800, 66f, listOf(text, more))
                val name = block(text, paint, 2); val rest = more.takeIf { it.isNotBlank() }?.let { block(it, paint, 1) }
                c.write(name, SIDE - 32f - name.height - (rest?.height ?: 0)); rest?.let { c.write(it, SIDE - 32f - it.height) }
            }
            "genre" -> {
                c.drawColor(ColorUtils.blendARGB(color, 0xFF000000.toInt(), .32f))
                c.drawRect(all, ink(0).apply { shader = LinearGradient(0f, 0f, SIDE.toFloat(), SIDE.toFloat(), color, alpha(color, 0f), Shader.TileMode.CLAMP) })
                c.save(); c.rotate(25f, 400f, 400f)
                val at = RectF(250f, 250f, 550f, 550f)
                c.drawRoundRect(at, 18f, 18f, ink(0xFF2A2A2A.toInt()).apply { setShadowLayer(26f, 0f, 8f, 0x73000000) })
                covers.firstOrNull()?.let(load)?.let { c.photo(it, at, 18f) }
                c.restore()
                c.write(block(text, letters(context, R.font.figtree_800, 70f, listOf(text)), 2), 34f)
            }
            "mosaic" -> covers.forEachIndexed { i, url ->
                val half = SIDE / 2f; val x = i % 2 * half; val y = i / 2 * half
                c.drawRect(x, y, x + half, y + half, ink(0xFF2A2A2A.toInt())); load(url)?.let { c.photo(it, RectF(x, y, x + half, y + half)) }
            }
            "round" -> covers.firstOrNull()?.let(load)?.let { c.photo(it, all, SIDE / 2f) } ?: run { c.drawCircle(SIDE / 2f, SIDE / 2f, SIDE / 2f, ink(0xFF2A2A2A.toInt())); c.icon(context, R.drawable.ic_car_mic, .4f, 0xFFB3B3B3.toInt()) }
            "queue" -> {
                c.drawColor(0xFF242424.toInt())
                covers.firstOrNull()?.let(load)?.let { c.photo(it, all) }
                c.drawColor(0x99000000.toInt()); c.icon(context, R.drawable.ic_car_queue, .5f)
            }
            "folder" -> { c.drawColor(0xFF2A2A2A.toInt()); c.icon(context, R.drawable.ic_car_folder, .5f, color) }
            "shuffle" -> { c.drawColor(color); c.icon(context, R.drawable.ic_car_shuffle, .56f, 0xFF000000.toInt()) }
            "station" -> {
                c.slope(0xFF0E6377.toInt(), 0xFF2A9D8F.toInt())
                if (text.isBlank()) c.icon(context, R.drawable.ic_car_radio, .5f)
                else {
                    c.save(); c.translate(-SIDE * .33f, -SIDE * .33f); c.icon(context, R.drawable.ic_car_radio, .24f); c.restore()
                    val name = block(text, letters(context, R.font.figtree_800, 74f, listOf(text)), 3); c.write(name, SIDE - 32f - name.height)
                }
            }
            "liked" -> { c.slope(LikedGradientStart.toArgb(), LikedGradientEnd.toArgb()); c.icon(context, R.drawable.ic_car_heart, .46f) }
            "downloads" -> { c.slope(0xFF148A08.toInt(), 0xFF1ED760.toInt()); c.icon(context, R.drawable.ic_car_download, .5f) }
            else -> covers.firstOrNull()?.let(load)?.let { c.photo(it, all) } ?: run { c.slope(0xFF6A3BA8.toInt(), 0xFFB5479A.toInt()); c.icon(context, R.drawable.ic_car_mic, .46f) }
        }
        return out
    }

    private val all = RectF(0f, 0f, SIDE.toFloat(), SIDE.toFloat())
    private fun alpha(c: Int, a: Float) = ColorUtils.setAlphaComponent(c, (a * 255).toInt())
    private fun ink(c: Int) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { color = c }

    private fun Canvas.fade(colors: IntArray, at: FloatArray) = drawRect(all, ink(-1).apply { shader = LinearGradient(0f, 0f, 0f, SIDE.toFloat(), colors, at, Shader.TileMode.CLAMP) })
    private fun Canvas.slope(from: Int, to: Int) = drawRect(all, ink(-1).apply { shader = LinearGradient(0f, 0f, SIDE.toFloat(), SIDE.toFloat(), from, to, Shader.TileMode.CLAMP) })

    private fun Canvas.photo(b: Bitmap, at: RectF, round: Float = 0f) = drawRoundRect(at, round, round, ink(-1).apply {
        shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            val k = maxOf(at.width() / b.width, at.height() / b.height)
            setLocalMatrix(Matrix().apply { setScale(k, k); postTranslate(at.centerX() - b.width * k / 2, at.centerY() - b.height * k / 2) })
        }
    })

    private fun Canvas.icon(context: Context, id: Int, size: Float, tint: Int = -1) {
        val d = ContextCompat.getDrawable(context, id)?.mutate() ?: return
        val side = (SIDE * size).toInt(); val at = (SIDE - side) / 2
        d.setTint(tint); d.setBounds(at, at, at + side, at + side); d.draw(this)
    }

    private const val WIDTH = SIDE - 70

    /** La letra más grande, hasta [size], con la que cabe entera la palabra más larga. */
    private fun letters(context: Context, font: Int, size: Float, texts: List<String>) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        color = -1; textSize = size; typeface = runCatching { ResourcesCompat.getFont(context, font) }.getOrNull()
        val widest = texts.flatMap { it.split(' ') }.maxOfOrNull { measureText(it) } ?: 0f
        if (widest > WIDTH) textSize = (size * WIDTH / widest).coerceAtLeast(size * .55f)
    }

    private fun block(text: String, paint: TextPaint, lines: Int): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, .92f).setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).build()

    private fun Canvas.write(t: StaticLayout, y: Float) { save(); translate(35f, y); t.draw(this); restore() }
}
