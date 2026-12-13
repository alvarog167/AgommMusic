package com.example.mussicbrave.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import androidx.compose.ui.graphics.toArgb
import com.example.mussicbrave.ui.components.extractDominantColor
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.components.hiResThumbnail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * "Compartir" como Spotify: una tarjeta tipo historia (1080×1920) con la portada grande,
 * el fondo del color de la canción, el título y la marca de la app. Se comparte junto al enlace.
 */
object ShareCard {

    suspend fun share(context: Context, song: Song) {
        val link = "https://music.youtube.com/watch?v=${song.id}"
        val text = "${song.title} · ${song.artist}\n$link"
        val uri = runCatching {
            val file = withContext(Dispatchers.IO) { render(context, song) }
            FileProvider.getUriForFile(context, "com.example.mussicbrave.share", file)
        }.getOrNull()
        val intent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, text)
            if (uri != null) {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain" // si la portada no carga, al menos el enlace
            }
        }
        context.startActivity(Intent.createChooser(intent, "Compartir canción").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Compartir un trozo de la letra (como en Spotify): tarjeta con el color de la canción,
     * la portada pequeña con título y artista, y las líneas elegidas en grande.
     */
    suspend fun shareLyrics(context: Context, song: Song, lines: List<String>) {
        val text = lines.joinToString("\n")
        val uri = runCatching {
            val file = withContext(Dispatchers.IO) { renderLyrics(context, song, lines) }
            FileProvider.getUriForFile(context, "com.example.mussicbrave.share", file)
        }.getOrNull()
        val intent = Intent(Intent.ACTION_SEND).apply {
            putExtra(Intent.EXTRA_TEXT, "«" + text + "»\n" + song.title + " · " + song.artist + "\nhttps://music.youtube.com/watch?v=" + song.id)
            if (uri != null) {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else type = "text/plain"
        }
        context.startActivity(Intent.createChooser(intent, "Compartir letra").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun renderLyrics(context: Context, song: Song, lines: List<String>): File {
        val width = 1080
        val height = 1920
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cover = loadCover(context, song.thumbnailUrl)?.let(::squareCrop)
        val base = cover?.let { extractDominantColor(it).toArgb() } ?: 0xFF1DB954.toInt()
        canvas.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(lighten(base), base, darken(base)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        })
        val bold = ResourcesCompat.getFont(context, R.font.figtree_900)
        val medium = ResourcesCompat.getFont(context, R.font.figtree_600)

        // Medimos la letra primero para que la tarjeta tenga justo su altura (y quede centrada)
        val margin = 90f
        val inner = 60f
        val coverSize = 120f
        val lyricText = lines.joinToString("\n")
        val lyricPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 78f; typeface = bold }
        val lyricWidth = (width - margin * 2 - inner * 2).toInt()
        fun measure() = android.text.StaticLayout.Builder.obtain(lyricText, 0, lyricText.length, lyricPaint, lyricWidth).setLineSpacing(10f, 1f).build()
        var layout = measure()
        while (layout.height > 900 && lyricPaint.textSize > 40f) { lyricPaint.textSize -= 6f; layout = measure() }
        val cardHeight = inner + coverSize + 80f + layout.height + inner
        val cardTop = (height - cardHeight) / 2f - 40f
        val cardRect = RectF(margin, cardTop, width - margin, cardTop + cardHeight)
        canvas.drawRoundRect(cardRect, 44f, 44f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 })

        // Portada pequeña + título y artista
        val cx = cardRect.left + inner
        val cy = cardRect.top + inner
        if (cover != null) {
            val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply { val sc = coverSize / cover.width; setScale(sc, sc); postTranslate(cx, cy) })
            }
            canvas.drawRoundRect(RectF(cx, cy, cx + coverSize, cy + coverSize), 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        }
        val textLeft = cx + coverSize + 32f
        val textWidth = cardRect.right - inner - textLeft
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 46f; typeface = bold }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 36f; typeface = medium }
        canvas.drawText(TextUtils.ellipsize(song.title, titlePaint, textWidth, TextUtils.TruncateAt.END).toString(), textLeft, cy + 52f, titlePaint)
        canvas.drawText(TextUtils.ellipsize(song.artist, artistPaint, textWidth, TextUtils.TruncateAt.END).toString(), textLeft, cy + 102f, artistPaint)

        canvas.save()
        canvas.translate(cardRect.left + inner, cy + coverSize + 80f)
        layout.draw(canvas)
        canvas.restore()

        // Marca abajo
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 44f; typeface = bold }
        val brand = "AgommMusic"
        val brandX = (width - brandPaint.measureText(brand)) / 2f + 22f
        val brandY = height - 200f
        canvas.drawCircle(brandX - 40f, brandY - 15f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1ED760.toInt() })
        canvas.drawText(brand, brandX, brandY, brandPaint)

        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "agommmusic_lyrics_" + song.id + "_" + System.currentTimeMillis() + ".png")
        file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private fun darken(color: Int): Int {
        val r = ((color shr 16 and 0xFF) * 0.45f).toInt()
        val g = ((color shr 8 and 0xFF) * 0.45f).toInt()
        val b = ((color and 0xFF) * 0.45f).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private suspend fun loadCover(context: Context, url: String): Bitmap? {
        val request = ImageRequest.Builder(context).data(hiResThumbnail(url)).allowHardware(false).size(900).build()
        val result = context.imageLoader.execute(request)
        return ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
    }

    /** Tarjeta de una playlist (mosaico de portadas) lista para compartir; devuelve su URI o null. */
    suspend fun playlistCardUri(context: Context, name: String, songs: List<Song>): android.net.Uri? = runCatching {
        val covers = songs.map { it.thumbnailUrl }.distinct().take(4)
        val file = withContext(Dispatchers.IO) {
            renderCard(context, name, songsLabelFor(songs.size) + " · Playlist", covers, "playlist_" + name.hashCode())
        }
        FileProvider.getUriForFile(context, "com.example.mussicbrave.share", file)
    }.getOrNull()

    private fun songsLabelFor(n: Int) = com.example.mussicbrave.songsLabel(n)

    private suspend fun render(context: Context, song: Song): File =
        renderCard(context, song.title, song.artist, listOf(song.thumbnailUrl), song.id)

    private suspend fun renderCard(context: Context, titleText: String, subtitleText: String, coverUrls: List<String>, tag: String): File {
        val width = 1080
        val height = 1920
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        // Una portada, o un mosaico 2×2 si es una playlist con 4 o más canciones
        val covers = coverUrls.take(4).mapNotNull { loadCover(context, it)?.let(::squareCrop) }
        val cover = if (covers.size >= 4) mosaic(covers) else covers.firstOrNull()

        // Fondo: degradado del color principal de la portada hacia negro
        val base = cover?.let { extractDominantColor(it).toArgb() } ?: 0xFF2A2A2A.toInt()
        canvas.drawPaint(Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, height.toFloat(), intArrayOf(lighten(base), base, 0xFF000000.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        })

        // Portada grande con esquinas redondeadas y sombra
        val size = 820f
        val left = (width - size) / 2f
        val top = 380f
        val rect = RectF(left, top, left + size, top + size)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF000000.toInt()
            setShadowLayer(60f, 0f, 30f, 0x99000000.toInt())
        }
        canvas.drawRoundRect(rect, 28f, 28f, shadow)
        if (cover != null) {
            val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                setLocalMatrix(Matrix().apply {
                    val scale = size / cover.width
                    setScale(scale, scale)
                    postTranslate(left, top)
                })
            }
            canvas.drawRoundRect(rect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader })
        }

        val bold = ResourcesCompat.getFont(context, R.font.figtree_900)
        val medium = ResourcesCompat.getFont(context, R.font.figtree_600)
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 72f; typeface = bold }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 48f; typeface = medium }
        val title = TextUtils.ellipsize(titleText, titlePaint, size, TextUtils.TruncateAt.END).toString()
        val artist = TextUtils.ellipsize(subtitleText, artistPaint, size, TextUtils.TruncateAt.END).toString()
        canvas.drawText(title, left, top + size + 130f, titlePaint)
        canvas.drawText(artist, left, top + size + 200f, artistPaint)

        // Marca: punto verde + "AgommMusic" abajo
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 44f; typeface = bold }
        val brand = "AgommMusic"
        val brandWidth = brandPaint.measureText(brand)
        val brandX = (width - brandWidth) / 2f + 22f
        val brandY = height - 150f
        canvas.drawCircle(brandX - 40f, brandY - 15f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1ED760.toInt() })
        canvas.drawText(brand, brandX, brandY, brandPaint)

        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // solo guardamos la última tarjeta
        val file = File(dir, "agommmusic_${tag}_${System.currentTimeMillis()}.png")
        file.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }

    private fun mosaic(covers: List<Bitmap>): Bitmap {
        val side = 800
        val half = side / 2
        val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        covers.take(4).forEachIndexed { i, bmp ->
            val dst = android.graphics.Rect((i % 2) * half, (i / 2) * half, (i % 2) * half + half, (i / 2) * half + half)
            canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return out
    }

    /** Las miniaturas de YouTube traen franjas negras: nos quedamos con el cuadrado central del vídeo. */
    private fun squareCrop(bitmap: Bitmap): Bitmap {
        val contentHeight = minOf(bitmap.height, bitmap.width * 9 / 16)
        val side = minOf(bitmap.width, if (bitmap.height > bitmap.width * 9 / 16 + 4) contentHeight else bitmap.height)
        return Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
    }

    private fun lighten(color: Int): Int {
        val r = ((color shr 16 and 0xFF) * 1.5f).toInt().coerceAtMost(255)
        val g = ((color shr 8 and 0xFF) * 1.5f).toInt().coerceAtMost(255)
        val b = ((color and 0xFF) * 1.5f).toInt().coerceAtMost(255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
