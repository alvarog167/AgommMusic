package com.example.mussicbrave.playback

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Sirve las portadas a Android Auto. El coche no carga imágenes de internet: necesita URIs
 * "content://". Aquí las descargamos, las recortamos en cuadrado (sin las franjas negras de YouTube)
 * y las guardamos en caché.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = if (uri.getQueryParameter("k") == "round") "image/png" else "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException("Sin contexto")
        val file = if (uri.path == "/${CarArt.PATH}") drawn(context, uri) else picture(context, uri.getQueryParameter("u") ?: throw FileNotFoundException("Sin imagen"), uri.getQueryParameter("big") != null)
        return ParcelFileDescriptor.open(file ?: throw FileNotFoundException("No se pudo descargar $uri"), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun folder(context: Context) = File(context.cacheDir, "auto_artwork").apply { mkdirs() }

    private fun save(b: Bitmap, file: File) {
        val tmp = File(file.path + "." + Thread.currentThread().id + ".tmp")
        tmp.outputStream().use { if (file.extension == "png") b.compress(Bitmap.CompressFormat.PNG, 100, it) else b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        tmp.renameTo(file)
        tidy(file.parentFile ?: return)
    }

    /** De vez en cuando, fuera las que hace más que no se piden: así no crece sin parar. */
    private fun tidy(dir: File) {
        if (++saved % 50 != 0) return
        val all = dir.listFiles().orEmpty()
        if (all.size > 900) all.sortedBy { it.lastModified() }.take(all.size - 600).forEach { it.delete() }
    }

    /** Una portada de internet en cuadrado, o null si no se puede bajar. [large]: en grande, si la hay. */
    private fun picture(context: Context, source: String, large: Boolean): File? {
        // El proveedor es público (el coche tiene que poder leerlo): solo servimos portadas de YouTube/Google
        if (!allowed(source)) throw FileNotFoundException("Origen no permitido")
        val file = File(folder(context), sha1(source) + (if (large) "-big" else "") + ".jpg")
        if (!file.exists() || file.length() == 0L) {
            // La grande de YouTube no existe en todos los vídeos: si no está, la de siempre
            val bitmap = (if (large && "/hqdefault" in source) download(source.replace("/hqdefault", "/maxresdefault")) else null)
                ?: download(if (large) source.replace(Regex("=s\\d+"), "=s$BIG") else source) ?: return null
            save(squareAndScale(bitmap, isYouTubeThumbnail = source.contains("ytimg.com"), if (large) BIG else 512), file)
        }
        return file
    }

    /** Una portada de las que pinta la app. Si le falta la foto porque no hay internet, no se guarda como buena. */
    private fun drawn(context: Context, uri: Uri): File {
        val round = uri.getQueryParameter("k") == "round"
        val file = File(folder(context), "art-" + sha1(uri.toString()) + if (round) ".png" else ".jpg")
        if (file.exists() && file.length() > 0) return file
        var whole = true
        fun load(url: String) = runCatching { picture(context, url, true) }.getOrNull()?.let { BitmapFactory.decodeFile(it.path) }.also { if (it == null) whole = false }
        // Un género sin foto fija lleva la de su primera canción, como en la app (se pregunta una vez por semana)
        val asked = if (uri.getQueryParameter("k") == "genre" && uri.getQueryParameter("u") == null) uri.getQueryParameter("n")?.toIntOrNull()?.let(com.example.mussicbrave.Categories::getOrNull)?.let { g ->
            runBlocking { withTimeoutOrNull(8_000) { runCatching { com.example.mussicbrave.recommend.YouTubeMusic.searchSongs(g.searchQuery).firstOrNull()?.song?.thumbnailUrl }.getOrNull() } }.also { if (it == null) whole = false }
        } else null
        val out = CarArt.draw(context, asked?.let { uri.buildUpon().appendQueryParameter("u", it).build() } ?: uri, ::load)
        return (if (whole) file else File(file.parentFile, "sin-" + file.name)).also { save(out, it) }
    }

    private fun download(url: String): Bitmap? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.inputStream.use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }

    private fun squareAndScale(bitmap: Bitmap, isYouTubeThumbnail: Boolean, most: Int): Bitmap {
        // Las miniaturas de YouTube son 4:3 con el vídeo 16:9 en medio: nos quedamos con el centro
        val video = if (isYouTubeThumbnail) minOf(bitmap.height, bitmap.width * 9 / 16) else bitmap.height
        val contentHeight = if (isYouTubeThumbnail) video - 2 * bars(bitmap, video) else video
        val side = minOf(bitmap.width, contentHeight)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        return if (side > most) Bitmap.createScaledBitmap(square, most, most, true) else square
    }

    /** Lo que ocupan las franjas negras de arriba y abajo que trae el propio vídeo, si es de cine. */
    private fun bars(b: Bitmap, height: Int): Int {
        val top = (b.height - height) / 2
        fun black(y: Int) = (1..23).all { i -> b.getPixel(b.width * i / 24, y).let { p -> maxOf(p shr 16 and 255, p shr 8 and 255, p and 255) < 20 } }
        var n = 0
        while (n < height / 5 && black(top + n) && black(top + height - 1 - n)) n++
        return if (n in height / 25..<height / 5) n + 1 else 0
    }

    private fun sha1(value: String) =
        MessageDigest.getInstance("SHA-1").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    // Solo lectura de ficheros
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        const val AUTHORITY = "com.example.mussicbrave.artwork"
        private const val BIG = 720
        @Volatile private var saved = 0
        private val ALLOWED_HOSTS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com", "youtube.com", "sndcdn.com")

        private fun allowed(url: String) = Uri.parse(url).let { u -> u.scheme == "https" && ALLOWED_HOSTS.any { u.host == it || u.host.orEmpty().endsWith(".$it") } }

        /** La portada de la que suena: cuadrada, sin franjas y en grande. Las de otros sitios, tal cual. */
        fun playing(imageUrl: String): Uri =
            if (allowed(imageUrl)) uriFor(imageUrl, true)!! else Uri.parse(imageUrl)

        /** La dirección de internet de una portada de [playing] o [uriFor]. */
        fun original(uri: Uri): String = if (uri.authority == AUTHORITY) uri.getQueryParameter("u") ?: uri.toString() else uri.toString()

        /** URI de contenido para una imagen de internet (null si no hay imagen). [large]: en grande. */
        fun uriFor(imageUrl: String?, large: Boolean = false): Uri? = imageUrl?.takeIf { it.startsWith("http") }?.let {
            Uri.Builder().scheme("content").authority(AUTHORITY).path("img").appendQueryParameter("u", it).apply { if (large) appendQueryParameter("big", "1") }.build()
        }
    }
}
