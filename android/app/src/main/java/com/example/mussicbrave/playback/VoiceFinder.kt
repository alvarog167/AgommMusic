package com.example.mussicbrave.playback

import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Categories
import com.example.mussicbrave.Lang
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Podcast
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongList
import com.example.mussicbrave.Voice
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.episodesFrom
import com.example.mussicbrave.recommend.MusicTrack
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.FollowedArtists
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Busca lo que se ha pedido hablando: primero en lo tuyo y, si no está, fuera. */
@OptIn(UnstableApi::class)
class VoiceFinder(private val context: Context, private val db: PlaylistDatabaseHelper, private val library: AutoLibrary = AutoLibrary(context, db)) {
    /** [mixed]: pedido en aleatorio. [inOrder]: un episodio y los que van detrás, que no se mezclan nunca. */
    class Found(val songs: List<Song>, val name: String, val startMs: Long = 0, val mixed: Boolean = false, val inOrder: Boolean = false)

    /** [said]: lo que el móvil cree haber oído, lo más probable primero. [extras]: lo que añade el asistente del coche. null: nada. */
    suspend fun find(said: List<String>, extras: Bundle? = null): Found? = withContext(Dispatchers.IO) {
        val asks = said.map { Voice.parse(it, Lang.en) }
        val first = asks.firstOrNull() ?: return@withContext null
        // Lo que se llama igual que una playlist tuya gana, aunque el móvil lo haya entendido a la segunda; y si no hay ninguna,
        // lo que se llama casi igual: «techno gym» es tu «Tecno Gym»
        val mine = if (first.kind != Ask.Kind.FREE && first.kind != Ask.Kind.PLAYLIST) null
            else asks.firstNotNullOfOrNull { own(it.what, 1f) } ?: asks.filter { first.kind == Ask.Kind.PLAYLIST || ' ' in it.what }.firstNotNullOfOrNull { own(it.what, .85f) }
        val ask = first.takeIf { it.kind != Ask.Kind.FREE } ?: detail(extras) ?: first
        val found = (mine ?: look(ask))?.takeIf { it.songs.isNotEmpty() } ?: return@withContext null
        if (first.mixed && !found.inOrder) Found(found.songs, found.name, mixed = true) else found
    }

    private suspend fun look(a: Ask): Found? = when (a.kind) {
        Ask.Kind.ANYTHING -> list(AutoLibrary.LIKED, tr("Tus me gusta"))?.let { Found(it.songs.shuffled(), it.name) } ?: list(AutoLibrary.RECENT, tr("Recientes"))
        Ask.Kind.LIKED -> list(AutoLibrary.LIKED, tr("Tus me gusta"))
        Ask.Kind.DOWNLOADS -> list(AutoLibrary.DOWNLOADS, tr("Descargas"))
        Ask.Kind.RECENT -> list(AutoLibrary.RECENT, tr("Recientes"))
        Ask.Kind.DISCOVER -> list(AutoLibrary.DISCOVER, tr("Descubrimiento semanal"))
        Ask.Kind.RADAR -> list(AutoLibrary.RADAR, tr("Radar de novedades"))
        Ask.Kind.REPEAT -> list(AutoLibrary.ON_REPEAT, tr("En repetición"))
        Ask.Kind.REWIND -> list(AutoLibrary.REWIND, tr("Cápsula del tiempo"))
        Ask.Kind.MIX -> list(AutoLibrary.MIX_PREFIX + a.what, "Daily Mix ${a.what}")
        Ask.Kind.PLAYLIST -> own(a.what, .6f) ?: public(a.what)
        Ask.Kind.ALBUM -> album(a) ?: song(a.what)
        Ask.Kind.ARTIST -> artist(a.what, sure = true, last = a.last)
        Ask.Kind.FROM -> own(a.what, .85f) ?: artist(a.what) ?: mood(a.what)
        Ask.Kind.MOOD -> mood(a.what)
        Ask.Kind.PODCAST -> podcast(Podcasts.followed.firstOrNull { close(it.name, a.what) } ?: Podcasts.search(a.what)?.firstOrNull(), a.last)
        Ask.Kind.SONG -> song(a.what)
        // Un nombre a secas: una playlist, un artista o un pódcast tuyos; si no, una canción (o un artista) de fuera
        Ask.Kind.FREE -> own(a.what, .85f) ?: known(a.what)?.let { songsOf(it.second, it.first) } ?: podcast(Podcasts.followed.firstOrNull { same(it.name, a.what) }) ?: song(a.what)
        else -> null
    }

    /** Cuando el asistente ya dice qué es lo que se ha pedido. */
    private fun detail(extras: Bundle?): Ask? {
        fun got(key: String) = extras?.getString(key)?.let(Voice::plain)?.ifEmpty { null }
        val artist = got(MediaStore.EXTRA_MEDIA_ARTIST)
        return when (extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS)) {
            MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE -> artist?.let { Ask(Ask.Kind.ARTIST, it) }
            MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE -> got(MediaStore.EXTRA_MEDIA_ALBUM)?.let { Ask(Ask.Kind.ALBUM, if (artist == null) it else "$it de $artist", artist.orEmpty()) }
            MediaStore.Audio.Genres.ENTRY_CONTENT_TYPE -> got("android.intent.extra.genre")?.let { Ask(Ask.Kind.MOOD, it) }
            MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE -> got("android.intent.extra.playlist")?.let { Ask(Ask.Kind.PLAYLIST, it) }
            else -> null
        }
    }

    // ------------------------------------------------------------------ Lo tuyo

    private suspend fun list(id: String, name: String): Found? = library.songsOf(id).takeIf { it.isNotEmpty() }?.let { Found(it, name) }

    private fun same(name: String, what: String) = Voice.bare(Voice.plain(name)) == Voice.bare(what)
    private fun close(name: String, what: String): Boolean {
        val n = Voice.bare(Voice.plain(name)); val w = Voice.bare(what)
        return n == w || w.length >= 3 && " $w " in " $n " || Voice.alike(n, w) >= .75f
    }

    /** Una playlist tuya. [like]: lo que se tiene que parecer el nombre; con 1, el mismo. */
    private fun own(what: String, like: Float): Found? {
        val w = Voice.bare(what)
        if (w.length < 2) return null
        val all = db.getAllPlaylists().filter { it.songsCount > 0 }.map { it to Voice.bare(Voice.plain(it.name)) }
        val hit = all.firstOrNull { it.second == w }
            ?: all.takeIf { like < 1 && w.length >= 3 }?.filter { " $w " in " ${it.second} " }?.minByOrNull { it.second.length }
            // Una sola palabra parecida no basta para darla por buena: «Columbia» no es tu playlist «Colombia»
            ?: all.takeIf { like < .8f || like < 1 && ' ' in w }?.map { it to Voice.alike(it.second, w) }?.filter { it.second >= like }?.maxByOrNull { it.second }?.first
        return hit?.let { Found(db.getSongsForPlaylist(it.first.id), it.first.name) }
    }

    /** Un artista que sigues o que escuchas mucho: nombre y canal. */
    private fun known(what: String): Pair<String, String>? =
        (FollowedArtists(context).artists.map { it.name to it.channelId } + TasteEngine.loadCached(context)?.topArtists.orEmpty().mapNotNull { a -> a.channelId?.let { a.name to it } })
            .firstOrNull { same(it.first, what) }

    // ------------------------------------------------------------------ Fuera

    private fun isBy(t: MusicTrack, what: String): Boolean {
        val who = Voice.bare(Voice.plain(t.song.artist)); val w = Voice.bare(what)
        return who == w || t.artistIds.size > 1 && who.startsWith("$w ") || Voice.alike(who, w) >= .85f
    }

    /** [sure]: han dicho que es un artista; si no, solo vale si se llama así. [last]: lo último que ha sacado. */
    private suspend fun artist(what: String, sure: Boolean = false, last: Boolean = false): Found? {
        val (name, id) = known(what) ?: run {
            val tracks = YouTubeMusic.searchSongs(what)
            val t = tracks.firstOrNull { isBy(it, what) } ?: tracks.firstOrNull()?.takeIf { sure } ?: return null
            (if (t.artistIds.size > 1) t.song.artist.substringBefore(", ") else t.song.artist) to (t.artistIds.firstOrNull() ?: return null)
        }
        if (last) YouTubeMusic.artistReleases(id)?.let { r -> (r.singles + r.albums).maxByOrNull { it.year ?: 0 } }?.let { r -> Found(YouTubeMusic.albumTracks(r.browseId).map { it.song }, r.title) }?.takeIf { it.songs.isNotEmpty() }?.let { return it }
        return songsOf(id, name)
    }

    private suspend fun songsOf(channel: String, name: String) = Found(YouTubeMusic.artistTop(channel).map { it.song }.ifEmpty { YouTubeRepository.artistAllSongs(channel) }, name)

    private suspend fun album(a: Ask): Found? {
        if (a.what.isEmpty()) return artist(a.by, sure = true)?.let { who -> // «el último disco de Rosalía»
            val id = known(a.by)?.second ?: YouTubeMusic.searchSongs(a.by).firstOrNull { isBy(it, a.by) }?.artistIds?.firstOrNull()
            id?.let { YouTubeMusic.artistReleases(it) }?.albums?.firstOrNull()?.let { r -> Found(YouTubeMusic.albumTracks(r.browseId).map { it.song }, r.title) } ?: who
        }
        val name = if (a.by.isEmpty()) a.what else a.what.removeSuffix(a.by).trim().substringBeforeLast(' ')
        val best = YouTubeMusic.searchAlbums(if (a.by.isEmpty()) a.what else "$name ${a.by}").maxByOrNull { (r, who) ->
            val title = Voice.plain(r.title)
            maxOf(Voice.alike(title, a.what), Voice.alike(title, name) + if (a.by.isNotEmpty() && Voice.bare(a.by) in Voice.plain(who)) 1f else 0f)
        }?.first ?: return null
        return Found(YouTubeMusic.albumTracks(best.browseId).map { it.song }, best.title)
    }

    private suspend fun song(what: String): Found? {
        if (what.isBlank()) return null
        // Si ya la tienes o la has escuchado, esa
        val mine = (db.getLikedSongs() + OfflineDownloads.music + db.getRecentHistory(300)).distinctBy { it.id }
        mine.firstOrNull { s ->
            val t = Voice.plain(s.title.replace(Regex("""\s*[(\[].*"""), "")); val who = Voice.plain(s.artist)
            t.isNotEmpty() && (what == t || what == "$t $who" || what == "$t de $who" || what == "$who $t" || what == "$t by $who")
        }?.let { return Found(listOf(it), it.title) }
        val hits = YouTubeMusic.searchSongs(what)
        // «Pon Quevedo»: es quien la canta, no el título
        hits.firstOrNull()?.let { top -> if (isBy(top, what) && !same(top.song.title, what)) artist(what)?.takeIf { it.songs.isNotEmpty() }?.let { return it } }
        val hit = hits.firstOrNull()?.song ?: SongList.search(mine, what).firstOrNull() ?: YouTubeRepository.searchSongs(what).firstOrNull() ?: return null
        return Found(listOf(hit), hit.title)
    }

    /** Una playlist de otra gente: la primera que se deja abrir. */
    private suspend fun public(what: String): Found? = YouTubeRepository.search("playlist $what").playlists.take(4).firstNotNullOfOrNull { p ->
        YouTubeRepository.playlistSongs(p.playlistId).takeIf { it.size > 5 }?.let { Found(it, p.title) }
    }

    /** Un estilo o un momento: «rock», «los 80», «para estudiar». */
    private suspend fun mood(what: String): Found? {
        Categories.firstOrNull { same(it.title, what) }?.let { return Found(YouTubeRepository.searchSongs(it.searchQuery), it.title) }
        val query = if (Lang.en) "$what music" else "música $what"
        return public(query) ?: Found(YouTubeRepository.searchSongs(query), query)
    }

    /** [last]: el último que ha salido; si no, el que dejaste a medias o el más nuevo sin oír. */
    private suspend fun podcast(show: Podcast?, last: Boolean = false): Found? {
        val list = show?.let { Podcasts.page(it) }?.episodes?.takeIf { it.isNotEmpty() } ?: return null
        val going = Podcasts.started.map { it.song.id }.toSet()
        val chosen = list.first().takeIf { last } ?: list.firstOrNull { it.song.id in going } ?: list.firstOrNull { Podcasts.heard[it.song.id]?.done != true } ?: list.first()
        val queue = episodesFrom(list, chosen)
        Podcasts.know(queue, show)
        return Found(queue.map { it.song }, show.name, Podcasts.resumeAt(chosen.song.id), inOrder = true)
    }
}
