package com.example.mussicbrave

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * La música que ya está en el móvil como archivos (de un disco, de un grupo de amigos…). Suena como cualquier canción, con su
 * cola, su letra y en el coche, pero solo existe aquí: no se puede guardar en tus listas ni en Me gusta, que van a tus otros
 * aparatos, ni cuenta en tu resumen.
 */
object LocalMusic {
    private const val MARK = "local-"
    /** Los avisos y los audios de WhatsApp no son canciones. */
    private const val SHORT = 30_000L

    fun isOne(id: String?) = id != null && id.startsWith(MARK)
    fun uri(id: String): Uri? = id.removePrefix(MARK).toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }

    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    fun allowed(c: Context) = c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    /** Las que hay, las últimas que llegaron primero; null = sin mirar aún o sin permiso. */
    var songs by mutableStateOf<List<Song>?>(null)
        private set

    /** Mira qué hay. Fuera del hilo principal. */
    fun load(c: Context): List<Song> {
        if (!allowed(c)) { songs = null; return emptyList() }
        val a = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val folder = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        val found = runCatching {
            c.contentResolver.query(
                a, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM_ID, folder),
                "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= $SHORT", null, "${MediaStore.Audio.Media.DATE_ADDED} DESC, ${MediaStore.Audio.Media._ID} DESC"
            )?.use { q ->
                buildList {
                    while (q.moveToNext()) {
                        if ("/${q.getString(4).orEmpty()}".contains("/AgommMusic/")) continue // las que ha descargado la app ya están en Descargas
                        val (title, artist) = names(q.getString(1).orEmpty(), q.getString(2).orEmpty())
                        add(Song(MARK + q.getLong(0), title, artist, ContentUris.withAppendedId(COVERS, q.getLong(3)).toString()))
                    }
                }
            }
        }.getOrNull().orEmpty()
        if (found != songs) songs = found
        return found
    }

    private val COVERS get() = Uri.parse("content://media/external/audio/albumart")

    /** Muchos archivos no dicen quién canta y lo llevan en el nombre: «Artista - Canción». */
    internal fun names(title: String, artist: String): Pair<String, String> {
        val t = title.replace('_', ' ').trim(); val known = artist.trim().takeUnless { it.isEmpty() || it.equals("<unknown>", true) }
        if (known != null) return t to known
        val clean = t.replace(Regex("""^\d{1,3}\s*[.\-)]\s+"""), "")
        val cut = clean.indexOf(" - ")
        return if (cut > 0 && cut < clean.length - 3) clean.substring(cut + 3).trim() to clean.substring(0, cut).trim() else clean to tr("Artista desconocido")
    }
}
