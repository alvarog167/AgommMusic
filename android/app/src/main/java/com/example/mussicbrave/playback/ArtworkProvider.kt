package com.example.mussicbrave.playback

import android.content.ContentProvider
import android.content.ContentValues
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

/**
 * Sirve las portadas a Android Auto. El coche no carga imágenes de internet: necesita URIs
 * "content://". Aquí las descargamos, las recortamos en cuadrado (sin las franjas negras de YouTube)
 * y las guardamos en caché.
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = "image/jpeg"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val source = uri.getQueryParameter("u") ?: throw FileNotFoundException("Sin imagen")
        // El proveedor es público (el coche tiene que poder leerlo): solo servimos portadas de YouTube/Google
        val host = Uri.parse(source).host.orEmpty()
        if (Uri.parse(source).scheme != "https" || ALLOWED_HOSTS.none { host == it || host.endsWith(".$it") }) {
            throw FileNotFoundException("Origen no permitido")
        }
        val context = context ?: throw FileNotFoundException("Sin contexto")
        val dir = File(context.cacheDir, "auto_artwork").apply { mkdirs() }
        val large = uri.getQueryParameter("big") != null
        val file = File(dir, sha1(source) + (if (large) "-big" else "") + ".jpg")
        if (!file.exists() || file.length() == 0L) {
            // La grande de YouTube no existe en todos los vídeos: si no está, la de siempre
            val bitmap = (if (large && "/hqdefault" in source) download(source.replace("/hqdefault", "/maxresdefault")) else null)
                ?: download(source) ?: throw FileNotFoundException("No se pudo descargar $source")
            val prepared = squareAndScale(bitmap, isYouTubeThumbnail = source.contains("ytimg.com"))
            val tmp = File(dir, file.name + ".tmp")
            tmp.outputStream().use { prepared.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            tmp.renameTo(file)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun download(url: String): Bitmap? = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.inputStream.use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        null
    }

    private fun squareAndScale(bitmap: Bitmap, isYouTubeThumbnail: Boolean): Bitmap {
        // Las miniaturas de YouTube son 4:3 con el vídeo 16:9 en medio: nos quedamos con el centro
        val contentHeight = if (isYouTubeThumbnail) minOf(bitmap.height, bitmap.width * 9 / 16) else bitmap.height
        val side = minOf(bitmap.width, contentHeight)
        val square = Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        return if (side > 512) Bitmap.createScaledBitmap(square, 512, 512, true) else square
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
        private val ALLOWED_HOSTS = listOf("ytimg.com", "ggpht.com", "googleusercontent.com", "youtube.com", "sndcdn.com")

        private fun allowed(url: String) = Uri.parse(url).let { u -> u.scheme == "https" && ALLOWED_HOSTS.any { u.host == it || u.host.orEmpty().endsWith(".$it") } }

        /** La portada de la que suena: cuadrada, sin franjas y en grande. Las de otros sitios, tal cual. */
        fun playing(imageUrl: String): Uri =
            if (allowed(imageUrl)) uriFor(imageUrl)!!.buildUpon().appendQueryParameter("big", "1").build() else Uri.parse(imageUrl)

        /** La dirección de internet de una portada de [playing] o [uriFor]. */
        fun original(uri: Uri): String = if (uri.authority == AUTHORITY) uri.getQueryParameter("u") ?: uri.toString() else uri.toString()

        /** URI de contenido para una imagen de internet (null si no hay imagen). */
        fun uriFor(imageUrl: String?): Uri? = imageUrl?.takeIf { it.startsWith("http") }?.let {
            Uri.Builder().scheme("content").authority(AUTHORITY).path("img").appendQueryParameter("u", it).build()
        }
    }
}
