package com.example.mussicbrave.playback

import android.content.Context
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Categories
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Podcast
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Stations
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongList
import com.example.mussicbrave.Voice
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.episodesFrom
import com.example.mussicbrave.pending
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
    /**
     * [mixed]: pedido en aleatorio. [inOrder]: un episodio y los que van detrás, que no se mezclan nunca. [list]: la playlist
     * tuya que es, si lo es. [more]: las que también podrían ser, por si no era esa. [from]: por cuál empezar.
     * [style]: el estilo o el momento que se ha pedido, por si no gusta esa lista. [doubt]: lo primero que sale al buscarlo es otra cosa.
     */
    class Found(val songs: List<Song>, val name: String, val startMs: Long = 0, val mixed: Boolean = false, val inOrder: Boolean = false, val list: Long = 0, val more: List<Song> = emptyList(), val from: Int = 0, val style: String = "", val doubt: Boolean = false)

    /**
     * [said]: lo que el móvil cree haber oído, lo más probable primero. [extras]: lo que añade el asistente del coche.
     * [ask]: lo que se ha entendido de lo primero, si ya se sabe. null: nada.
     */
    suspend fun find(said: List<String>, extras: Bundle? = null, ask: Ask? = null): Found? = withContext(Dispatchers.IO) {
        val asks = asks(said, ask)
        val first = asks.firstOrNull() ?: return@withContext null
        val found = (mine(asks) ?: look(first.takeIf { it.kind != Ask.Kind.FREE } ?: detail(extras) ?: first))?.takeIf { it.songs.isNotEmpty() } ?: return@withContext null
        mix(found, first)
    }

    /** Solo si es algo tuyo: una playlist o una canción que ya tienes, dicho de cualquiera de las maneras que cree haber oído. */
    suspend fun owned(said: List<String>, ask: Ask): Found? = withContext(Dispatchers.IO) { mine(asks(said, ask))?.let { mix(it, ask) } }

    private fun asks(said: List<String>, ask: Ask?) = listOfNotNull(ask) + said.drop(if (ask == null) 0 else 1).map { Voice.parse(it, Lang.en) }
    private fun mix(f: Found, a: Ask) = if (a.mixed && !f.inOrder) Found(f.songs, f.name, mixed = true, list = f.list, style = f.style) else f

    private fun mine(asks: List<Ask>): Found? {
        val first = asks.first()
        // Lo que se llama igual que una playlist tuya gana, aunque el móvil lo haya entendido a la segunda; y si no hay ninguna,
        // lo que se llama casi igual: «techno gym» es tu «Tecno Gym»
        val list = when (first.kind) {
            Ask.Kind.FREE, Ask.Kind.PLAYLIST -> asks.firstNotNullOfOrNull { own(it.what, 1f) } ?: asks.filter { first.kind == Ask.Kind.PLAYLIST || ' ' in it.what }.firstNotNullOfOrNull { own(it.what, .85f) }
            // «Techno» y, a la segunda, «techno gym»: era tu «Tecno Gym»
            Ask.Kind.MOOD -> asks.drop(1).filter { (it.kind == Ask.Kind.FREE || it.kind == Ask.Kind.PLAYLIST) && ' ' in it.what }.firstNotNullOfOrNull { own(it.what, .85f) }
            else -> null
        }
        if (list != null || first.kind != Ask.Kind.FREE && first.kind != Ask.Kind.SONG || first.what.isEmpty() || known(first.what) != null) return list
        return yours(asks.filter { it.kind == first.kind }.map { it.what })?.let { Found(listOf(it), it.title) }
    }

    /** El artista que se llama así: nombre y canal. null: no hay ninguno. */
    suspend fun who(what: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        known(what) ?: YouTubeMusic.searchSongs(what).firstOrNull { isBy(it, what) }?.let { t -> t.artistIds.firstOrNull()?.let { (if (t.artistIds.size > 1) t.song.artist.substringBefore(", ") else t.song.artist) to it } }
    }

    suspend fun songsBy(channel: String, name: String): Found = withContext(Dispatchers.IO) { songsOf(channel, name) }

    /** Más de quien canta [s], sin ella. */
    suspend fun by(s: Song): Found? = withContext(Dispatchers.IO) { artist(Voice.plain(s.artist.substringBefore(", ")), sure = true)?.let { f -> Found(f.songs.filter { it.id != s.id }, f.name) } }

    /** El disco entero en el que está [s]. */
    suspend fun albumOf(s: Song): Found? = withContext(Dispatchers.IO) { YouTubeMusic.about(s)?.let { a -> Found(YouTubeMusic.albumTracks(a.albumId).map { it.song }, a.album) } }

    /** Otras que podrían ser lo que se ha pedido con [what]. */
    suspend fun others(what: String): List<Song> = YouTubeMusic.searchSongs(what).map { it.song }

    private suspend fun look(a: Ask): Found? = when (a.kind) {
        Ask.Kind.ANYTHING -> list(AutoLibrary.LIKED, tr("Tus me gusta"))?.let { Found(com.example.mussicbrave.Shuffle.songs(it.songs), it.name) } ?: list(AutoLibrary.RECENT, tr("Recientes"))
        Ask.Kind.LIKED -> list(AutoLibrary.LIKED, tr("Tus me gusta"))
        Ask.Kind.DOWNLOADS -> list(AutoLibrary.DOWNLOADS, tr("Descargas"))
        Ask.Kind.FILES -> list(AutoLibrary.FILES, tr("Música de este móvil"))
        Ask.Kind.RECENT -> list(AutoLibrary.RECENT, tr("Recientes"))
        Ask.Kind.DISCOVER -> list(AutoLibrary.DISCOVER, tr("Descubrimiento semanal"))
        Ask.Kind.RADAR -> list(AutoLibrary.RADAR, tr("Radar de novedades"))
        Ask.Kind.REPEAT -> list(AutoLibrary.ON_REPEAT, tr("En repetición"))
        Ask.Kind.REWIND -> if (a.what == "memory") com.example.mussicbrave.recommend.TasteEngine.loadCached(context)?.withoutHidden()?.memory?.let { Found(it.songs, it.title) } else list(AutoLibrary.REWIND, tr("Cápsula del tiempo"))
        Ask.Kind.MIX -> list(AutoLibrary.MIX_PREFIX + a.what, "Daily Mix ${a.what}")
        Ask.Kind.PLAYLIST -> own(a.what, .6f) ?: public(a.what)
        Ask.Kind.ALBUM -> album(a) ?: song(a.what)
        Ask.Kind.ARTIST -> (if (a.last) Podcasts.followed.firstOrNull { close(it.name, a.what) }?.let { podcast(it, true) } else null) ?: artist(a.what, sure = true, last = a.last) // «el último de La Ruina»
        Ask.Kind.FROM -> if (a.by == Voice.LIKE) near(a.what) else own(a.what, .85f) ?: artist(a.what) ?: some(a.what)
        Ask.Kind.MOOD -> own(a.what, 1f) ?: mood(a.what)
        Ask.Kind.STATION -> Stations.named(a.what, a.first).takeIf { it.isNotEmpty() }?.let { l -> Found(l.map { it.song }, tr("Radio en directo"), inOrder = true) } ?: if (a.first || a.what.isEmpty()) null else look(Ask(Ask.Kind.FREE, a.what))
        // Sin decir cuál: el que se ha dejado a medias o, si quiere lo último, lo último del que está oyendo
        Ask.Kind.PODCAST -> if (a.what.isEmpty()) (if (a.last) fresh() else null) ?: Podcasts.started.firstOrNull().let { h -> podcast(h?.show ?: Podcasts.followed.firstOrNull(), a.last) } else podcast(Podcasts.followed.firstOrNull { close(it.name, a.what) } ?: Podcasts.search(if (a.what != "noticias") a.what else if (Lang.en) "daily news" else "noticias diarias " + java.util.Locale.getDefault().getDisplayCountry(java.util.Locale("es")))?.firstOrNull(), a.last)
        // «La canción de la película Titanic»: no se llama Titanic
        Ask.Kind.SONG -> (if (a.by == Voice.WORDS) com.example.mussicbrave.LyricFind.said(a.what, (heard("live") + db.getAllPlaylistSongs()).distinctBy { it.id })?.let { Found(listOf(it), it.title) } else if (a.by == Voice.FILM) YouTubeMusic.searchSongs((if (Lang.en) "song from the movie " else "canción película ") + a.what).map { it.song }.takeIf { it.isNotEmpty() }?.let { l -> Found(l.take(1), l[0].title, more = l.drop(1)) } else null) ?: song(a.what)
        // Un nombre a secas: una playlist, un artista o un pódcast tuyos; si no, una canción (o un artista) de fuera
        Ask.Kind.FREE -> own(a.what, .85f) ?: known(a.what)?.let { songsOf(it.second, it.first) } ?: podcast(Podcasts.followed.firstOrNull { same(it.name, a.what) })
            // «La Ruina» y «Nadie sabe nada» son pódcast: hay canciones que se llaman así, pero no es lo primero que sale
            ?: song(a.what).let { f -> if (f == null || f.doubt) Podcasts.search(a.what)?.firstOrNull { same(Voice.plain(it.name).replace(Regex(" (?:el |the )?podcast$|^(?:el |the )?podcast (?:de )?| (?:con|with|by) .+$"), ""), a.what) }?.let { podcast(it) } ?: f else f }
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

    private fun same(name: String, what: String) = Voice.sound(name) == Voice.sound(what)
    private fun close(name: String, what: String): Boolean {
        val n = Voice.bare(Voice.plain(name)); val w = Voice.bare(what)
        return n == w || w.length >= 3 && " $w " in " $n " || Voice.alike(n, w) >= .75f
    }

    /** Una playlist tuya, también si está vacía. [exact]: que se llame igual. */
    suspend fun playlist(what: String, exact: Boolean = false): Playlist? = withContext(Dispatchers.IO) { named(what, if (exact) 1f else .6f, db.getAllPlaylists()) }

    private fun own(what: String, like: Float): Found? = named(what, like, db.getAllPlaylists().filter { it.songsCount > 0 })?.let { Found(db.getSongsForPlaylist(it.id), it.name, list = it.id) }
        // Y las que se llenan solas, que no están guardadas como las demás
        ?: com.example.mussicbrave.Smart.all.let { all -> named(what, like, all.mapIndexed { i, r -> Playlist(i.toLong(), r.name, 1) })?.let { all[it.id.toInt()] } }?.let { r -> com.example.mussicbrave.ui.smartSongs(r, db).takeIf { it.isNotEmpty() }?.let { Found(it, r.name) } }

    /** [like]: lo que se tiene que parecer el nombre; con 1, el mismo. */
    private fun named(what: String, like: Float, lists: List<Playlist>): Playlist? {
        val w = Voice.bare(what)
        if (w.length < 2) return null
        val all = lists.map { it to Voice.bare(Voice.plain(it.name)) }
        val hit = all.firstOrNull { it.second == w } ?: all.firstOrNull { Voice.sound(it.second) == Voice.sound(w) }
            ?: all.takeIf { like < 1 && w.length >= 3 }?.filter { " $w " in " ${it.second} " }?.minByOrNull { it.second.length }
            // Una sola palabra parecida no basta para darla por buena: «Columbia» no es tu playlist «Colombia»
            ?: all.takeIf { like < .8f || like < 1 && ' ' in w }?.map { it to Voice.alike(it.second, w) }?.filter { it.second >= like }?.maxByOrNull { it.second }?.first
        return hit?.first
    }

    /** Un artista que sigues o que escuchas mucho: nombre y canal. */
    private fun known(what: String): Pair<String, String>? =
        (FollowedArtists(context).artists.map { it.name to it.channelId } + TasteEngine.loadCached(context)?.topArtists.orEmpty().mapNotNull { a -> a.channelId?.let { a.name to it } })
            .firstOrNull { same(it.first, what) }

    // ------------------------------------------------------------------ Fuera

    private fun isBy(t: MusicTrack, what: String): Boolean {
        val who = Voice.bare(Voice.plain(t.song.artist)); val w = Voice.bare(what)
        return who == w || Voice.sound(who) == Voice.sound(w) || t.artistIds.size > 1 && who.startsWith("$w ") || Voice.alike(who, w) >= .85f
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

    private val score = Regex("\\b(?:soundtrack|motion picture|banda sonora|ost|score|music from|songs from|pelicula|serie|movie|film|bso|television)\\b")

    /** La música de una película, una serie o un juego: su disco o, si no, la lista de alguien. */
    private suspend fun film(what: String, sure: Boolean = true): Found? {
        val query = if (Lang.en) "$what soundtrack" else "banda sonora $what"
        val name = Voice.bare(what)
        // «La música de Titanic»: solo si hay un disco que es justo la banda sonora de eso
        if (!sure) return YouTubeMusic.searchAlbums(query).firstOrNull { (r, _) -> score.containsMatchIn(Voice.plain(r.title)) && Voice.alike(Voice.sound(r.title.replace(Regex("""\s+[–-]\s.*|\s*[(\[:].*"""), "")), Voice.sound(what)) >= .9f }
            ?.let { (r, _) -> Found(YouTubeMusic.albumTracks(r.browseId).map { it.song }, r.title) }?.takeIf { it.songs.size > 3 }
        val best = YouTubeMusic.searchAlbums(query).filter { (r, _) -> " $name " in " ${Voice.bare(Voice.plain(r.title))} " }.let { all -> all.firstOrNull { (r, _) -> score.containsMatchIn(Voice.plain(r.title)) } ?: all.firstOrNull() }?.first
        best?.let { r -> Found(YouTubeMusic.albumTracks(r.browseId).map { it.song }, r.title) }?.takeIf { it.songs.size > 3 }?.let { return it }
        return YouTubeMusic.mix(query)?.let { (list, songs) -> Found(songs, list) }
    }

    private suspend fun album(a: Ask): Found? {
        if (a.by == Voice.FILM) film(a.what)?.let { return it }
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

    /** Las canciones que ya tienes o has escuchado. Una en directo que solo se ha oído no es la que se quiere al decir su nombre. */
    private fun heard(said: String = ""): List<Song> {
        val yours = (db.getLikedSongs() + OfflineDownloads.music).distinctBy { it.id }; val ids = yours.mapTo(HashSet()) { it.id }
        val all = (yours + db.getRecentHistory(300)).distinctBy { it.id }
        if (odd.containsMatchIn(said)) return all
        val (others, plain) = all.partition { odd.containsMatchIn(Voice.plain(it.title).removePrefix(title(it))) }
        return plain + others.filter { it.id in ids }
    }
    private val odd = Regex("\\b(?:directo|vivo|live|acustic[oa]|acoustic|unplugged|concierto|gira|tour|remix|rmx|karaoke|instrumental|sped|slowed|nightcore|8d|cover|version|mix|edit|extended|demo|salsa|bachata|cumbia|merengue|flamenc[oa]|reverb|parodia|parody|medley|tribute|tributo)\\b")
    /** La de [songs] que se llama como [what]: «La Perla», «La Perla de Rosalía». */
    fun among(songs: List<Song>, what: String): Song? {
        val w = Voice.sound(what)
        return songs.map { s -> val t = title(s); s to maxOf(Voice.alike(Voice.sound(t), w), Voice.alike(Voice.sound("$t de ${Voice.plain(s.artist.substringBefore(", "))}"), w)) }.filter { it.second >= .75f }.maxByOrNull { it.second }?.first
    }
    private fun title(s: Song) = Voice.plain(s.title.replace(Regex("""\s*[(\[].*"""), ""))
    private fun by(s: Song, who: String) = s.artist.split(", ").maxOf { Voice.alike(Voice.sound(it), who) }
    private val whose = Regex(" (?:de|del|by) ")

    /** Una de esas, aunque el móvil la haya escrito a su manera («Columbia de quavido») o la haya entendido a la segunda. */
    private fun yours(whats: List<String>): Song? {
        val mine = heard(whats.firstOrNull().orEmpty()).map { it to Voice.sound(title(it)) }.filter { it.second.isNotEmpty() }
        for (w in whats) for (cut in whose.findAll(w)) {
            val t = Voice.sound(w.substring(0, cut.range.first)); val who = Voice.sound(w.substring(cut.range.last + 1))
            mine.map { (s, name) -> Triple(s, Voice.alike(name, t), by(s, who)) }.filter { it.second >= .8f && it.third >= .6f }.maxByOrNull { it.second + it.third }?.let { return it.first }
        }
        return whats.firstNotNullOfOrNull { w -> val t = Voice.sound(w); mine.firstOrNull { it.second == t }?.first }
    }

    private val version = Regex(" (?:(?:la )?version )?(?:en (?:directo|vivo|acustico|concierto)|acustic[oa]|directo|live|acoustic|unplugged)$")
    private val remix = Regex(" (?:version )?remix$")
    private val live = Regex("\\b(?:directo|vivo|live|acustic[oa]|acoustic|unplugged|concierto|gira|tour)\\b")

    /** «La flaca en directo»: la de quien la canta, tocada así; si no la hay, la de otro, y si tampoco, la de siempre. [hits]: lo que ha salido al buscarla. */
    private suspend fun played(name: String, hits: List<Song>): Song? {
        fun same(s: Song) = title(s) == name || Voice.alike(Voice.sound(title(s)), Voice.sound(name)) >= .85f
        fun isLive(s: Song) = live.containsMatchIn(Voice.plain(s.title))
        val first = YouTubeMusic.searchSongs(name).map { it.song }.let { l -> l.firstOrNull { title(it) == name } ?: l.firstOrNull(::same) }
        val who = first?.artist?.substringBefore(", ")
        fun its(l: List<Song>) = l.firstOrNull { same(it) && isLive(it) && who != null && by(it, Voice.sound(who)) >= .85f }
        return its(hits) ?: who?.let { its(YouTubeMusic.searchSongs("$name $it ${if (Lang.en) "live" else "en directo"}").map { t -> t.song }) } 
            ?: who?.let { YouTubeRepository.searchSongs("$name $it ${if (Lang.en) "live" else "en directo"}").firstOrNull { s -> Voice.plain(s.title).let { t -> name in t && live.containsMatchIn(t) } } }
            ?: hits.firstOrNull { title(it) == name && isLive(it) } ?: first ?: hits.firstOrNull { same(it) && isLive(it) }
    }

    private suspend fun song(what: String): Found? {
        if (what.isBlank()) return null
        // Si ya la tienes o la has escuchado, esa
        val mine = heard(what)
        mine.firstOrNull { s ->
            val t = title(s); val who = Voice.plain(s.artist)
            t.isNotEmpty() && (what == t || what == "$t $who" || what == "$t de $who" || what == "$who $t" || what == "$t by $who")
        }?.let { return Found(listOf(it), it.title) }
        val hits = YouTubeMusic.searchSongs(what)
        remix.find(what)?.let { v -> val name = what.substring(0, v.range.first); hits.map { it.song }.firstOrNull { name in Voice.plain(it.title) && Regex("\\b(?:remix|rmx|mix)\\b").containsMatchIn(Voice.plain(it.title)) }?.let { s -> return Found(listOf(s), s.title, more = hits.map { it.song }.filter { it.id != s.id }) } }
        version.find(what)?.let { v -> played(what.substring(0, v.range.first), hits.map { it.song })?.let { s -> return Found(listOf(s), s.title, more = hits.map { it.song }.filter { it.id != s.id }) } }
        // «Pon Quevedo»: es quien la canta, no el título
        hits.firstOrNull()?.let { top -> if (isBy(top, what) && !same(top.song.title, what)) artist(what)?.takeIf { it.songs.isNotEmpty() }?.let { return it } }
        // El título está bien y a quien la canta lo ha escrito a su manera: por el título, la de alguien que suene parecido
        val top = hits.firstOrNull()?.song
        if (top != null && Voice.alike(Voice.sound(title(top)), Voice.sound(what)) < .8f) whose.findAll(what).lastOrNull()?.let { cut ->
            val t = what.substring(0, cut.range.first); val who = Voice.sound(what.substring(cut.range.last + 1))
            if (by(top, who) < .6f) YouTubeMusic.searchSongs(t).map { it.song }.firstOrNull { Voice.alike(Voice.sound(title(it)), Voice.sound(t)) >= .8f && by(it, who) >= .6f }
                ?.let { s -> return Found(listOf(s), s.title, more = hits.map { it.song }.filter { it.id != s.id }) }
        }
        // Lo primero que sale no se llama así ni es de alguien que se llame así, y otra sí: esa
        val doubt = top != null && !resembles(top, what)
        val named = top?.takeIf { doubt }?.let { hits.map { t -> t.song }.firstOrNull { s -> title(s) == what || same(title(s), what) } }
        val hit = named ?: top ?: SongList.search(mine, what).firstOrNull() ?: YouTubeRepository.searchSongs(what).firstOrNull() ?: return null
        return Found(listOf(hit), hit.title, more = hits.map { it.song }.filter { it.id != hit.id }, doubt = doubt)
    }

    /** Si [s] lleva [what] en el título o es de quien se llama así. */
    private fun resembles(s: Song, what: String): Boolean {
        val w = Voice.bare(what)
        return " $w " in " ${Voice.plain(s.title)} " || s.artist.split(", ").any { a -> Voice.bare(Voice.plain(a)).let { it == w || it.startsWith("$w ") || Voice.alike(it, w) >= .85f } } ||
            // «Columbia Quevedo»: está todo lo que ha dicho, y el título no dice mucho más
            Voice.plain(s.title + " " + s.artist).split(' ').map(Voice::sound).let { its -> w.split(' ').filter { it.length > 2 }.let { all -> all.size > 1 && all.all { x -> its.any { Voice.alike(it, Voice.sound(x)) >= .8f } } } } &&
            title(s).split(' ').let { its -> its.count { x -> w.split(' ').any { Voice.alike(Voice.sound(it), Voice.sound(x)) >= .8f } } * 2 >= its.size }
    }

    /** «Algo de…» lo que no es ningún artista: un estilo; y si no sale nada que se llame parecido, quien cante algo así («Los Rodríguez Calamaro»). */
    private suspend fun some(what: String): Found? {
        val asked = Voice.plain(what).split(' ').filter { it.length > 3 }.map(Voice::sound)
        fun shared(name: String) = Voice.plain(name).split(' ').map(Voice::sound).let { its -> asked.count { a -> its.any { Voice.alike(a, it) >= .8f } } }
        if (!Voice.isStyle(what)) film(what, sure = false)?.let { return it }
        val style = mood(what)
        if (style != null && shared(style.name) > 0) return style
        val near = YouTubeMusic.searchSongs(what).filter { it.artistIds.size == 1 }.maxByOrNull { shared(it.song.artist) }?.takeIf { shared(it.song.artist).let { n -> n > 0 && n * 2 >= asked.size } }
        return near?.let { songsOf(it.artistIds[0], it.song.artist) }?.takeIf { it.songs.isNotEmpty() } ?: style
    }

    /** «Algo parecido a Vetusta Morla» (o a una canción): lo que YouTube Music pone detrás, sin lo suyo si queda bastante. */
    private suspend fun near(what: String): Found? {
        val (name, id) = who(what) ?: ("" to "")
        val seed = (if (id.isEmpty()) null else YouTubeMusic.artistTop(id).firstOrNull()?.song) ?: song(what)?.songs?.firstOrNull() ?: return null
        val all = YouTubeMusic.radio(seed.id).map { it.song }.filter { it.id != seed.id }
        val others = if (name.isEmpty()) all else all.filter { by(it, Voice.sound(name)) < .85f }
        return Found(if (others.size >= 10) others else all, tr("Parecido a {0}", name.ifEmpty { title(seed).replaceFirstChar { it.uppercase() } }))
    }

    /** Una playlist de otra gente: la primera que se deja abrir. */
    private suspend fun public(what: String): Found? = YouTubeRepository.search("playlist $what").playlists.take(4).firstNotNullOfOrNull { p ->
        YouTubeRepository.playlistSongs(p.playlistId).takeIf { it.size > 5 }?.let { Found(it, p.title) }
    }

    /** Otra lista de lo mismo, que no sea ninguna de [not]. */
    suspend fun another(style: String, not: Set<String>): Found? = withContext(Dispatchers.IO) { YouTubeMusic.mix(YouTubeMusic.moodQuery(style), not = not)?.let { (name, songs) -> Found(songs.shuffled(), name, style = style) } }

    /** Un estilo o un momento: «rock», «los 80», «para estudiar». */
    private suspend fun mood(what: String): Found? {
        Categories.firstOrNull { same(it.title, what) }?.let { return Found(YouTubeMusic.genre(it).shuffled(), it.title, style = what) }
        YouTubeMusic.mood(what)?.let { (name, songs) -> return Found(songs.shuffled(), name, style = what) }
        val query = YouTubeMusic.moodQuery(what)
        return public(query) ?: Found(YouTubeRepository.searchSongs(query), query)
    }

    /** [last]: el último que ha salido; si no, el que dejaste a medias o el más nuevo sin oír. */
    /** Los que han salido en los pódcasts que sigues y aún no has oído. */
    private fun fresh(): Found? {
        val new = Podcasts.news.ifEmpty { return null }
        new.forEach { Podcasts.know(listOf(it.episode), it.show) }
        return Found(new.map { it.episode.song }, tr("Episodios nuevos"), inOrder = true)
    }

    private suspend fun podcast(show: Podcast?, last: Boolean = false): Found? {
        val list = Podcasts.page(show ?: return null)?.episodes.orEmpty() // sin conexión se puede seguir con el que está a medias
        val chosen = (if (last) list.firstOrNull() else Podcasts.pending(show, list)) ?: return null
        val queue = episodesFrom(list, chosen)
        Podcasts.know(queue, show)
        return Found(queue.map { it.song }, show.name, Podcasts.resumeAt(chosen.song.id), inOrder = true)
    }
}
