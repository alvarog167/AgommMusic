package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Busca lo que se ha pedido hablando: primero en lo tuyo y, si no está, fuera. El mismo criterio que en el móvil. */
object VoiceFinder {
    /** [more]: las que también podrían ser, por si no era esa. [ordered]: un episodio y los que van detrás, que no se mezclan. */
    class Found(val songs: List<Song>, val name: String, val mixed: Boolean = false, val more: List<Song> = emptyList(), val startMs: Long = 0, val ordered: Boolean = false)

    /** [said]: lo que se cree haber oído, lo más probable primero; [ask]: lo que se ha entendido de lo primero. */
    suspend fun find(said: List<String>, ask: Ask): Found? = withContext(Dispatchers.IO) {
        val asks = listOf(ask) + said.drop(1).map { Voice.parse(it, Lang.en) }
        val f = (mine(asks) ?: look(ask))?.takeIf { it.songs.isNotEmpty() } ?: return@withContext null
        if (ask.mixed && !f.ordered) Found(f.songs, f.name, mixed = true) else f
    }

    /** Lo que se llama como algo tuyo gana, aunque se haya entendido a la segunda. */
    private fun mine(asks: List<Ask>): Found? {
        val first = asks.first()
        if (first.kind != Ask.Kind.FREE && first.kind != Ask.Kind.PLAYLIST && first.kind != Ask.Kind.SONG) return null
        if (first.kind != Ask.Kind.SONG) (asks.firstNotNullOfOrNull { own(it.what, 1f) }
            ?: asks.filter { first.kind == Ask.Kind.PLAYLIST || ' ' in it.what }.firstNotNullOfOrNull { own(it.what, .85f) })?.let { return it }
        if (first.kind == Ask.Kind.PLAYLIST || first.what.isEmpty() || known(first.what) != null) return null
        val sounds = heard().map { it to Voice.sound(title(it)) }.filter { it.second.isNotEmpty() }
        return asks.filter { it.kind == first.kind && it.what.isNotEmpty() }.firstNotNullOfOrNull { a -> val t = Voice.sound(a.what); sounds.firstOrNull { it.second == t }?.first }?.let { Found(listOf(it), it.title) }
    }

    private suspend fun look(a: Ask): Found? = when (a.kind) {
        Ask.Kind.ANYTHING -> LibraryStore.liked.toList().ifEmpty { LibraryStore.history.toList() }.let { Found(Shuffle.songs(it), tr("Tus me gusta")) }
        Ask.Kind.LIKED -> Found(LibraryStore.liked.toList(), tr("Tus me gusta"))
        Ask.Kind.DOWNLOADS -> Found(Downloads.music.toList(), tr("Descargas"))
        Ask.Kind.FILES -> Found(withContext(Dispatchers.IO) { LocalMusic.load() }, tr("Música de este PC"))
        Ask.Kind.RECENT -> Found(LibraryStore.history.toList(), tr("Recientes"))
        Ask.Kind.DISCOVER, Ask.Kind.RADAR -> Recommender.discovery?.let { Found(it.songs, it.title) }
        Ask.Kind.REPEAT -> Recommender.onRepeat?.let { Found(it.songs, it.title) }
        Ask.Kind.REWIND -> (if (a.what == "memory") Recommender.memory else Recommender.forgotten)?.let { Found(it.songs, it.title) }
        Ask.Kind.MIX -> Recommender.mixes.getOrNull((a.what.toIntOrNull() ?: 1) - 1)?.let { Found(it.songs, it.title) }
        Ask.Kind.PLAYLIST -> own(a.what, .6f) ?: YouTubeMusic.mix("playlist ${a.what}")?.let { (name, songs) -> Found(songs, name) }
        Ask.Kind.ALBUM -> album(a) ?: song(a.what)
        Ask.Kind.ARTIST -> artist(a.what, sure = true, last = a.last)
        Ask.Kind.FROM -> if (a.by == Voice.LIKE) near(a.what) else own(a.what, .85f) ?: artist(a.what) ?: mood(a.what)
        Ask.Kind.MOOD -> own(a.what, 1f) ?: mood(a.what)
        Ask.Kind.STATION -> Stations.named(a.what, a.first).takeIf { it.isNotEmpty() }?.let { l -> Found(l.map { it.song }, tr("Radio en directo"), ordered = true) } ?: if (a.first || a.what.isEmpty()) null else look(Ask(Ask.Kind.FREE, a.what))
        Ask.Kind.PODCAST -> (if (a.what.isEmpty() && a.last) fresh() else null) ?: podcast(if (a.what.isEmpty()) Podcasts.started.firstOrNull()?.show ?: Podcasts.followed.firstOrNull() else Podcasts.followed.firstOrNull { close(it.name, a.what) } ?: Podcasts.search(a.what)?.firstOrNull(), a.last)
        Ask.Kind.SONG -> (if (a.by == Voice.WORDS) LyricFind.said(a.what, withContext(Dispatchers.IO) { heard() })?.let { Found(listOf(it), it.title) } else null) ?: song(if (a.by == Voice.FILM) (if (Lang.en) "song from the movie " else "canción película ") + a.what else a.what)
        Ask.Kind.FREE -> own(a.what, .85f) ?: known(a.what)?.let { songsOf(it.second, it.first) } ?: podcast(Podcasts.followed.firstOrNull { same(it.name, a.what) }) ?: song(a.what)
        else -> null
    }

    // ------------------------------------------------------------------ Lo tuyo

    private fun same(name: String, what: String) = Voice.sound(name) == Voice.sound(what)
    private fun close(name: String, what: String): Boolean {
        val n = Voice.bare(Voice.plain(name)); val w = Voice.bare(what)
        return n == w || w.length >= 3 && " $w " in " $n " || Voice.alike(n, w) >= .75f
    }

    private fun own(what: String, like: Float): Found? = playlist(what, like, LibraryStore.playlists.filter { it.songs.isNotEmpty() })?.let { Found(it.songs, it.name) }
        // Y las que se llenan solas, que no están guardadas como las demás
        ?: Smart.all.let { all -> playlist(what, like, all.mapIndexed { i, r -> Playlist(i.toLong(), r.name, emptyList()) })?.let { all[it.id.toInt()] } }?.let { r -> com.agomm.music.ui.smartSongs(r).takeIf { it.isNotEmpty() }?.let { Found(it, r.name) } }

    /** Una playlist tuya. [like]: lo que se tiene que parecer el nombre; con 1, el mismo. */
    fun playlist(what: String, like: Float = .6f, lists: List<Playlist> = LibraryStore.playlists.toList()): Playlist? {
        val w = Voice.bare(Voice.plain(what)); if (w.length < 2) return null
        val all = lists.map { it to Voice.bare(Voice.plain(it.name)) }
        return (all.firstOrNull { it.second == w } ?: all.firstOrNull { Voice.sound(it.second) == Voice.sound(w) }
            ?: all.takeIf { like < 1 && w.length >= 3 }?.filter { " $w " in " ${it.second} " }?.minByOrNull { it.second.length }
            // Una sola palabra parecida no basta: «Columbia» no es tu playlist «Colombia»
            ?: all.takeIf { like < .8f || like < 1 && ' ' in w }?.map { it to Voice.alike(it.second, w) }?.filter { it.second >= like }?.maxByOrNull { it.second }?.first)?.first
    }

    private fun known(what: String): Pair<String, String>? = (Followed.artists + Recommender.artists).firstOrNull { same(it.name, what) }?.let { it.name to it.channelId }

    private fun heard() = (LibraryStore.liked + Downloads.music + LibraryStore.playlists.flatMap { it.songs } + LibraryStore.history).distinctBy { it.id }

    /** La de [songs] que se llama como [what]. */
    fun among(songs: List<Song>, what: String): Song? {
        val w = Voice.sound(what)
        return songs.map { it to Voice.alike(Voice.sound(title(it)), w) }.filter { it.second >= .75f }.maxByOrNull { it.second }?.first
    }
    private fun title(s: Song) = Voice.plain(s.title.replace(Regex("""\s*[(\[].*"""), ""))

    // ------------------------------------------------------------------ Fuera

    private fun isBy(t: MusicTrack, what: String): Boolean {
        val who = Voice.bare(Voice.plain(t.song.artist)); val w = Voice.bare(what)
        return who == w || Voice.sound(who) == Voice.sound(w) || t.artistIds.size > 1 && who.startsWith("$w ") || Voice.alike(who, w) >= .85f
    }
    private fun lead(t: MusicTrack) = if (t.artistIds.size > 1) t.song.artist.substringBefore(", ") else t.song.artist

    /** El artista que se llama así: nombre y canal. */
    suspend fun who(what: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        known(what) ?: YouTubeMusic.searchSongs(what).firstOrNull { isBy(it, what) }?.let { t -> t.artistIds.firstOrNull()?.let { lead(t) to it } }
    }

    /** [sure]: han dicho que es un artista; si no, solo vale si se llama así. [last]: lo último que ha sacado. */
    private suspend fun artist(what: String, sure: Boolean = false, last: Boolean = false): Found? {
        val (name, id) = known(what) ?: run {
            val tracks = YouTubeMusic.searchSongs(what)
            val t = tracks.firstOrNull { isBy(it, what) } ?: tracks.firstOrNull()?.takeIf { sure } ?: return null
            lead(t) to (t.artistIds.firstOrNull() ?: return null)
        }
        if (last) YouTubeMusic.artistReleases(id)?.let { r -> (r.singles + r.albums).maxByOrNull { it.year ?: 0 } }?.let { opened(it) }?.let { return it }
        return songsOf(id, name)
    }

    private suspend fun opened(r: Release) = Found(YouTubeMusic.albumTracks(r.browseId).map { it.song }, r.title).takeIf { it.songs.isNotEmpty() }
    private suspend fun songsOf(channel: String, name: String) = Found(YouTubeMusic.artistPage(channel)?.topSongs.orEmpty().ifEmpty { YouTubeMusic.artistAllSongs(channel) }, name)

    suspend fun by(s: Song): Found? = withContext(Dispatchers.IO) { artist(Voice.plain(primaryArtist(s.artist)), sure = true)?.let { f -> Found(f.songs.filter { it.id != s.id }, f.name) } }
    suspend fun albumOf(s: Song): Found? = withContext(Dispatchers.IO) { YouTubeMusic.albumsOf(s.title, s.artist).firstOrNull()?.let { id -> Found(YouTubeMusic.albumTracks(id).map { it.song }, title(s).replaceFirstChar { it.uppercase() }) } }

    private suspend fun album(a: Ask): Found? {
        if (a.what.isEmpty()) return who(a.by)?.let { (name, id) -> YouTubeMusic.artistReleases(id)?.albums?.firstOrNull()?.let { opened(it) } ?: songsOf(id, name) }
        val name = if (a.by.isEmpty()) a.what else a.what.removeSuffix(a.by).trim().substringBeforeLast(' ')
        return YouTubeMusic.searchAlbums(if (a.by.isEmpty()) a.what else "$name ${a.by}").maxByOrNull { r ->
            val t = Voice.plain(r.title); val who = Voice.plain(YouTubeMusic.albumArtists[r.browseId].orEmpty())
            maxOf(Voice.alike(t, a.what), Voice.alike(t, name) + if (a.by.isNotEmpty() && Voice.bare(a.by) in who) 1f else 0f) - r.title.length / 1000f // «MOTOMAMI» antes que «MOTOMAMI +»
        }?.let { opened(it) }
    }

    private suspend fun song(what: String): Found? {
        if (what.isBlank()) return null
        heard().firstOrNull { s -> val t = title(s); val who = Voice.plain(s.artist); t.isNotEmpty() && (what == t || what == "$t $who" || what == "$t de $who" || what == "$t by $who") }?.let { return Found(listOf(it), it.title) }
        val hits = YouTubeMusic.searchSongs(what); val top = hits.firstOrNull() ?: return null
        // «Pon Quevedo»: es quien la canta, no el título
        if (isBy(top, what) && !same(top.song.title, what)) artist(what)?.takeIf { it.songs.isNotEmpty() }?.let { return it }
        val songs = hits.map { it.song }; val hit = songs.firstOrNull { title(it) == what } ?: top.song
        return Found(listOf(hit), hit.title, more = songs.filter { it.id != hit.id })
    }

    /** «Algo parecido a…»: lo que YouTube Music pone detrás. */
    private suspend fun near(what: String): Found? {
        val seed = who(what)?.let { (_, id) -> YouTubeMusic.artistPage(id)?.topSongs?.firstOrNull() } ?: song(what)?.songs?.firstOrNull() ?: return null
        return Found(YouTubeMusic.radio(seed.id).map { it.song }.filter { it.id != seed.id }, tr("Parecido a {0}", what.replaceFirstChar { it.uppercase() }))
    }

    private suspend fun mood(what: String): Found? = YouTubeMusic.mix(query(what), Voice.isStyle(what))?.let { (name, songs) -> Found(songs.shuffled(), name) }
        ?: YouTubeMusic.searchSongs(query(what)).map { it.song }.let { Found(it, what.replaceFirstChar { c -> c.uppercase() }) }
    private fun query(what: String) = when {
        Lang.en -> if (Regex("(?:for|in|to|from) .+").matches(what)) "songs $what" else "$what music"
        else -> MixPicker.saying(what) ?: when {
            what in setOf("verano", "navidad") -> "canciones de $what"
            what in setOf("bailar", "estudiar", "entrenar") -> "música para $what"
            what in setOf("fiesta", "discoteca", "piano", "gimnasio", "boda", "cumpleanos", "halloween") -> "música de $what"
            what.startsWith("exitos") -> "éxitos" + what.removePrefix("exitos")
            Voice.isOne(what) -> what
            else -> "música $what"
        }
    }

    /** Los que han salido en los pódcasts que sigues y aún no has oído. */
    private fun fresh(): Found? {
        val new = Podcasts.news.ifEmpty { return null }
        new.forEach { Podcasts.know(listOf(it.episode), it.show) }
        return Found(new.map { it.episode.song }, tr("Episodios nuevos"), ordered = true)
    }

    private suspend fun podcast(show: Podcast?, last: Boolean = false): Found? {
        val list = Podcasts.page(show ?: return null)?.episodes.orEmpty() // sin conexión se puede seguir con el que está a medias
        val chosen = (if (last) list.firstOrNull() else Podcasts.pending(show, list)) ?: return null
        val queue = episodesFrom(list, chosen); Podcasts.know(queue, show)
        return Found(queue.map { it.song }, show.name, startMs = Podcasts.resumeAt(chosen.song.id), ordered = true)
    }
}
