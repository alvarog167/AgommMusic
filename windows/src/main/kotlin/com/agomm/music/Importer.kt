package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.ListExtractor
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem

sealed class PlaylistImportResult {
    data class Success(val title: String, val songs: List<Song>, val note: String? = null) : PlaylistImportResult()
    data class Failure(val message: String) : PlaylistImportResult()
}

data class SearchCandidate(val song: Song, val rawTitle: String, val durationSec: Int)

private fun videoIdOf(url: String): String? =
    Regex("""(?:v=|youtu\.be/|shorts/)([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.get(1)

private fun cleanArtist(raw: String) = raw.removeSuffix(" - Topic").removeSuffix("VEVO").trim().ifBlank { "Desconocido" }

private fun StreamInfoItem.toSong(): Song? {
    val id = videoIdOf(url) ?: return null
    var title = name
    var artist = cleanArtist(uploaderName.orEmpty())
    // "ARTISTA - Canción (Video Oficial)" → título y artista limpios
    val dash = title.indexOf(" - ")
    if (dash > 0 && !artist.contains(title.substring(0, dash).trim(), true).not()) {
        title = title.substring(dash + 3)
    }
    title = title.replace(Regex("""\s*[(\[](official|video|oficial|lyric|letra|audio)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "").trim()
    return Song(id, title.ifBlank { name }, artist, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
}

/** Búsqueda en YouTube normal (plan B cuando algo no está en YouTube Music). */
object YouTubeSearch {
    suspend fun candidates(query: String): List<SearchCandidate> = withContext(Dispatchers.IO) {
        runCatching {
            val ex = ServiceList.YouTube.getSearchExtractor(query, listOf("videos"), "")
            ex.fetchPage()
            ex.initialPage.items.filterIsInstance<StreamInfoItem>().mapNotNull { item ->
                item.toSong()?.let { SearchCandidate(it, item.name, item.duration.toInt()) }
            }.take(10)
        }.getOrDefault(emptyList())
    }
}

/** Importar de cualquier enlace: Spotify, YouTube / YouTube Music o una playlist compartida de AgommMusic. */
object Importer {
    fun extractYouTubePlaylistId(link: String): String? =
        Regex("""[?&]list=([A-Za-z0-9_-]{10,})""").find(link)?.groupValues?.get(1)
            ?: link.trim().takeIf { it.matches(Regex("""(PL|OLAK5uy_|RD|UU|FL)[A-Za-z0-9_-]{8,}""")) }

    fun canImport(text: String) =
        SpotifyImporter.isSpotifyLink(text) || LinkImport.isLink(text) || SharedPlaylist.parse(text) != null || extractYouTubePlaylistId(text) != null

    suspend fun import(text: String, onProgress: (Int, Int) -> Unit): PlaylistImportResult = withContext(Dispatchers.IO) {
        if (LinkImport.isLink(text)) return@withContext LinkImport.import(text) { done, total, _ -> onProgress(done, total) }
        SharedPlaylist.parse(text)?.let { shared ->
            val songs = shared.ids.map { id ->
                Song(id, "", "", "https://i.ytimg.com/vi/$id/hqdefault.jpg")
            }
            // Pedimos título y artista de cada una
            val named = songs.mapIndexed { i, s ->
                onProgress(i + 1, songs.size)
                runCatching {
                    val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=" + s.id)
                    ex.fetchPage()
                    s.copy(title = ex.name, artist = cleanArtist(ex.uploaderName))
                }.getOrDefault(s.copy(title = tr("Canción"), artist = ""))
            }
            return@withContext PlaylistImportResult.Success(shared.name, named)
        }
        if (SpotifyImporter.isSpotifyLink(text)) {
            return@withContext SpotifyImporter.import(text) { done, total, _ -> onProgress(done, total) }
        }
        val id = extractYouTubePlaylistId(text)
            ?: return@withContext PlaylistImportResult.Failure(tr("Pega un enlace de una playlist de Spotify, YouTube, Deezer o Apple Music"))
        runCatching {
            val ex = ServiceList.YouTube.getPlaylistExtractor("https://www.youtube.com/playlist?list=$id")
            ex.fetchPage()
            val all = ArrayList<Song>()
            var page: ListExtractor.InfoItemsPage<StreamInfoItem> = ex.initialPage
            all += page.items.mapNotNull { it.toSong() }
            onProgress(all.size, ex.streamCount.toInt().coerceAtLeast(all.size))
            while (page.hasNextPage() && all.size < 5000) {
                page = ex.getPage(page.nextPage)
                all += page.items.mapNotNull { it.toSong() }
                onProgress(all.size, ex.streamCount.toInt().coerceAtLeast(all.size))
            }
            if (all.isEmpty()) PlaylistImportResult.Failure(tr("La playlist está vacía o es privada"))
            else PlaylistImportResult.Success(ex.name.ifBlank { tr("Playlist de YouTube") }, all.distinctBy { it.id })
        }.getOrElse { PlaylistImportResult.Failure(tr("No se ha podido leer la playlist (¿es privada?)")) }
    }
}
