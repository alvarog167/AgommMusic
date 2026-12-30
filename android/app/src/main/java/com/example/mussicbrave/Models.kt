package com.example.mussicbrave

import androidx.compose.ui.graphics.Color

data class Song(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String
)

data class MusicCategory(
    val title: String,
    val color: Color,
    val searchQuery: String,
    val coverVideoId: String? = null
) {
    val coverUrl: String? get() = coverVideoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}

/** Colecciones navegables (pantalla de detalle estilo playlist de Spotify). */
sealed class MusicCollection {
    abstract val key: String
    abstract val title: String

    data object Liked : MusicCollection() {
        override val key = "liked"
        override val title: String get() = tr("Tus me gusta")
    }

    data object Downloads : MusicCollection() {
        override val key = "downloads"
        override val title: String get() = tr("Descargas")
    }

    /** Los archivos de música que ya están en el móvil ([LocalMusic]). */
    data object Local : MusicCollection() {
        override val key = "local"
        override val title: String get() = tr("Música de este móvil")
    }

    data object History : MusicCollection() {
        override val key = "history"
        override val title: String get() = tr("Escuchado recientemente")
    }

    /** Tus momentos guardados: se abren en una hoja, no en una pantalla. */
    data object Moments : MusicCollection() {
        override val key = "moments"
        override val title: String get() = tr("Tus momentos")
    }

    /** Las playlists borradas hace poco: también en una hoja. */
    data object Trash : MusicCollection() {
        override val key = "trash"
        override val title: String get() = tr("Eliminadas hace poco")
    }

    /** Los pódcasts: buscar, los que sigues y los que tienes a medias. */
    data object Podcasts : MusicCollection() {
        override val key = "podcasts"
        override val title: String get() = tr("Pódcasts")
    }

    /** La radio en directo. */
    data object Live : MusicCollection() {
        override val key = "live"
        override val title: String get() = tr("Radio en directo")
    }

    data class Show(val podcast: Podcast) : MusicCollection() {
        override val key = "show-${podcast.id}"
        override val title = podcast.name
    }

    data class UserPlaylist(val id: Long, val name: String) : MusicCollection() {
        override val key = "playlist-$id"
        override val title = name
    }

    /** Una playlist que se llena sola (ver [com.example.mussicbrave.Smart]). */
    data class Smart(val id: String, val name: String) : MusicCollection() {
        override val key = "smart-$id"
        override val title: String get() = com.example.mussicbrave.Smart.get(id)?.name ?: name
    }

    /** Una carpeta con playlists tuyas (ver [Folders]). */
    data class Folder(val id: String, val name: String) : MusicCollection() {
        override val key = "dir-$id"
        override val title = name
    }

    data class Mix(val category: MusicCategory) : MusicCollection() {
        override val key = "mix-${category.searchQuery}"
        override val title = category.title
    }

    /** Perfil de artista. Si no se conoce el canal, se busca por nombre. */
    data class Artist(
        val name: String,
        val channelId: String? = null,
        val summary: ArtistSummary? = null
    ) : MusicCollection() {
        override val key = "artist-${channelId ?: name.lowercase()}"
        override val title = name
    }

    /** Todas las canciones de un artista (de todos sus discos y sencillos). */
    data class ArtistAllSongs(val name: String, val channelId: String, val avatarUrl: String?) : MusicCollection() {
        override val key = "allsongs-$channelId"
        override val title = tr("Todo de {0}", name)
    }

    /** Disco o playlist de YouTube. */
    data class YtPlaylist(
        val playlistId: String,
        val name: String,
        val thumbnailUrl: String?,
        val subtitle: String,
        val artistName: String = ""
    ) : MusicCollection() {
        override val key = "ytpl-$playlistId"
        val disc get() = Discs.Disc(playlistId, name, artistName, thumbnailUrl)
        override val title = name
    }

    /** Radio basada en una canción (canciones parecidas). */
    data class Radio(val seed: Song) : MusicCollection() {
        override val key = "radio-${seed.id}"
        override val title = tr("Radio de {0}", seed.title)
    }

    /** Lista ya calculada (recomendaciones). [style] = portada "Hecho para ti" (Daily Mix, Descubrimiento…). */
    data class Curated(
        override val key: String,
        override val title: String,
        val subtitle: String,
        val songs: List<Song>,
        val style: CoverStyle? = null
    ) : MusicCollection()
}

/** Portada de las listas "Hecho para ti": imagen, texto grande y color de marca, como en Spotify. */
data class CoverStyle(val label: String, val sublabel: String = "", val imageUrl: String? = null, val color: Color)

private val featuringRegex = Regex("""\s*(,|\s+ft\.?\s|\s+feat\.?\s|\s+x\s)\s*""", RegexOption.IGNORE_CASE)

/** "Bad Bunny ft. Chencho, Jhay Cortez" -> "Bad Bunny" */
/** Separadores entre artistas: "A, B & C", "A feat. B", "A x B", "A · B"... */
private val artistSeparators = Regex("""\s*(?:,|&|·|•|\s(?:ft\.?|feat\.?|featuring|x|with|con)\s)\s*""", RegexOption.IGNORE_CASE)

/** "Bad Bunny, Jhay Cortez & Chencho" -> ["Bad Bunny", "Jhay Cortez", "Chencho"] (sin repetir). */
fun splitArtists(artist: String): List<String> =
    artist.split(artistSeparators).map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf(artist.trim()) }

fun primaryArtist(artist: String): String =
    artist.split(featuringRegex).firstOrNull()?.trim()?.ifBlank { null } ?: artist.trim()

/** "1 canción", "5 canciones" */
fun songsLabel(count: Int) = if (count == 1) tr("1 canción") else tr("{0} canciones", count)

fun formatTime(seconds: Float): String {
    if (seconds.isNaN() || seconds < 0f) return "0:00"
    val totalSecs = seconds.toInt()
    if (totalSecs >= 3600) return String.format(java.util.Locale.US, "%d:%02d:%02d", totalSecs / 3600, totalSecs / 60 % 60, totalSecs % 60)
    val mins = totalSecs / 60
    val secs = totalSecs % 60
    return String.format(java.util.Locale.US, "%d:%02d", mins, secs)
}

val SampleSongs = listOf(
    Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"),
    Song("3JZ_D3ELwOQ", "Radioactive", "Imagine Dragons", "https://i.ytimg.com/vi/3JZ_D3ELwOQ/hqdefault.jpg"),
    Song("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen", "https://i.ytimg.com/vi/fJ9rUzIMcZQ/hqdefault.jpg"),
    Song("kJQP7kiw5Fk", "Despacito", "Luis Fonsi ft. Daddy Yankee", "https://i.ytimg.com/vi/kJQP7kiw5Fk/hqdefault.jpg"),
    Song("09R8_2nJtjg", "Sugar", "Maroon 5", "https://i.ytimg.com/vi/09R8_2nJtjg/hqdefault.jpg")
)

val Categories: List<MusicCategory> get() = listOf(
    MusicCategory(tr("Pop Latino"), Color(0xFFE8115B), "Pop Latino", "kJQP7kiw5Fk"),
    MusicCategory("Reggaeton", Color(0xFFE1118C), "Reggaeton"),
    MusicCategory(tr("Rock Clásico"), Color(0xFFBA5D07), "Rock Clasicos", "fJ9rUzIMcZQ"),
    MusicCategory("Chill", Color(0xFF477D95), "Lo Fi Beats Chill"),
    MusicCategory(tr("Electrónica"), Color(0xFF7358FF), "EDM Music Festival", "3JZ_D3ELwOQ"),
    MusicCategory(tr("Entrenamiento"), Color(0xFF1E3264), "Gym Workout Music", "btPJPFnesV4"),
    MusicCategory("Pop", Color(0xFF148A08), "Pop Hits", "09R8_2nJtjg"),
    MusicCategory(tr("Años 80"), Color(0xFFD84000), "80s Hits", "dQw4w9WgXcQ"),
    MusicCategory("Hip Hop", Color(0xFFBC5900), "Hip Hop Hits"),
    MusicCategory("Indie", Color(0xFF608108), "Indie Hits"),
    MusicCategory("Jazz", Color(0xFF8D67AB), "Jazz Classics"),
    MusicCategory(tr("Para dormir"), Color(0xFF1E3264), "Música para dormir")
)

/** [now] con [song] otra vez en su sitio: detrás de la que tenía delante en [before]. */
fun putBack(now: List<Song>, before: List<Song>, song: Song): List<Song> {
    val at = before.take(before.indexOfFirst { it.id == song.id }).asReversed().firstNotNullOfOrNull { p -> now.indexOfFirst { it.id == p.id }.takeIf { it >= 0 } }?.plus(1) ?: 0
    return now.take(at) + song + now.drop(at)
}

private val imageHosts = listOf("ytimg.com", "googleusercontent.com", "ggpht.com", "gstatic.com", "youtube.com", "scdn.co", "sndcdn.com")

/** Solo portadas por https de los servicios de música: nada que llegue de fuera (un archivo, la cuenta) puede hacer que el móvil abra otra dirección. */
fun safeImage(url: String): String? {
    val u = runCatching { java.net.URI(url) }.getOrNull() ?: return null
    val h = u.host?.lowercase() ?: return null
    return url.takeIf { u.scheme == "https" && u.userInfo == null && (u.port == -1 || u.port == 443) && imageHosts.any { h == it || h.endsWith(".$it") } }
}
