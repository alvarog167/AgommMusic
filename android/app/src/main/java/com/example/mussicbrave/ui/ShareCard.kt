package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.FileProvider
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongLink
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.ui.components.ShareArt
import com.example.mussicbrave.ui.components.hiResThumbnail
import com.example.mussicbrave.ui.components.softCover
import com.example.mussicbrave.ui.components.whoIsIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** «Compartir»: prepara la imagen (ShareArt) y la manda junto al enlace. */
object ShareCard {

    /** [ms]: para que a quien se la mandas le suene desde ahí. */
    suspend fun share(context: Context, song: Song, ms: Long = 0) {
        val image = make { art(context, song.thumbnailUrl).poster(song.title, song.artist, null, covers(context, listOf(song.thumbnailUrl))) }
        send(context, image, "${song.title} · ${song.artist}\n${SongLink.of(song, ms)}", tr("Compartir canción"))
    }

    /** La imagen con esas frases, para verla antes de mandarla. */
    suspend fun lyrics(context: Context, song: Song, lines: List<String>): ImageBitmap? =
        make { art(context, song.thumbnailUrl).lyrics(song.title, song.artist, lines, covers(context, listOf(song.thumbnailUrl))) }

    fun lyricsText(song: Song, lines: List<String>) = "«${lines.joinToString("\n")}»\n${song.title} · ${song.artist}\n${SongLink.of(song)}"

    /** La tarjeta de «Tu año», para verla antes de mandarla. */
    suspend fun year(context: Context, r: TasteEngine.YearRecap, minutes: String): ImageBitmap? = make {
        val artists = r.stats.topArtists.take(5); val songs = r.stats.topSongs.take(5)
        val pics = pictures(context, artists.map { it.song.thumbnailUrl } + songs.map { it.song.thumbnailUrl })
        art(context, (songs.firstOrNull()?.song ?: artists.firstOrNull()?.song)?.thumbnailUrl).year(tr("Mi {0}", r.year), minutes, tr("minutos de música"),
            artists.mapIndexed { i, a -> ShareArt.Row(a.name, pics[i]) }, songs.mapIndexed { i, s -> ShareArt.Row(s.song.title, pics[artists.size + i]) }, tr("Mis artistas") to tr("Mis canciones"))
    }

    /** Portadas pequeñas, para pintar el número del año. */
    suspend fun small(context: Context, urls: List<String>): List<ImageBitmap> = coroutineScope { urls.map { u -> async { picture(context, u, 320) } }.awaitAll().filterNotNull() }

    suspend fun shareYear(context: Context, r: TasteEngine.YearRecap, minutes: String, ready: ImageBitmap?) {
        val image = ready ?: year(context, r, minutes)
        send(context, image, tr("Mi {0} en AgommMusic: {1} minutos", r.year, minutes) + (r.stats.topArtists.firstOrNull()?.let { tr(", mi artista del año es {0}", it.name) } ?: ""), tr("Compartir tu {0}", r.year))
    }

    /** La imagen de una playlist, para verla antes de mandarla. */
    suspend fun playlist(context: Context, name: String, songs: List<Song>): ImageBitmap? = make {
        val urls = songs.map { it.thumbnailUrl }.distinct().take(4)
        art(context, urls.firstOrNull()).poster(name, songsLabel(songs.size), whoIsIn(songs), covers(context, urls))
    }

    /** La vista previa que sale al mandar el enlace de la playlist (JPEG apaisado). */
    suspend fun playlistPreview(context: Context, name: String, songs: List<Song>): ByteArray? = make {
        val urls = songs.map { it.thumbnailUrl }.distinct().take(4)
        art(context, urls.firstOrNull()).wide(name, songsLabel(songs.size), covers(context, urls))
    }?.let { image -> withContext(Dispatchers.Default) { ByteArrayOutputStream().also { image.asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, 86, it) }.toByteArray() } }

    suspend fun send(context: Context, image: ImageBitmap?, text: String, title: String) {
        val uri = image?.let { runCatching { save(context, it) }.getOrNull() }
        val intent = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
        if (uri != null) {
            intent.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            intent.clipData = ClipData.newRawUri(null, uri) // así Android enseña la imagen al elegir a quién mandarla
        } else intent.type = "text/plain" // si algo falla, al menos el enlace
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private suspend fun save(context: Context, image: ImageBitmap): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // solo guardamos la última
        val file = File(dir, "AgommMusic_${System.currentTimeMillis()}.png")
        file.outputStream().use { image.asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileProvider.getUriForFile(context, "com.example.mussicbrave.share", file)
    }

    private suspend fun <T> make(block: suspend () -> T): T? = withContext(Dispatchers.Default) { runCatching { block() }.getOrNull() }

    private suspend fun art(context: Context, url: String?) = ShareArt(
        TextMeasurer(createFontFamilyResolver(context), Density(1f), LayoutDirection.Ltr, 0),
        BitmapFactory.decodeResource(context.resources, R.drawable.agomm_logo).asImageBitmap(), softCover(context.applicationContext, url)
    )

    private suspend fun covers(context: Context, urls: List<String>) = pictures(context, urls).filterNotNull()

    private suspend fun pictures(context: Context, urls: List<String>): List<ImageBitmap?> = coroutineScope {
        urls.map { u -> async { picture(context, hiResThumbnail(u)) ?: picture(context, u) } }.awaitAll()
    }

    private suspend fun picture(context: Context, url: String, size: Int = 900): ImageBitmap? {
        val asked = ImageRequest.Builder(context).data(url).allowHardware(false).size(size).build()
        return ((context.imageLoader.execute(asked) as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }
}
