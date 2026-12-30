package com.agomm.music

import org.json.JSONArray
import org.json.JSONObject

/**
 * Tu biblioteca en un archivo que guardas donde quieras: el mismo que hace el móvil, así que vale en los dos.
 * Recuperarla aquí solo añade lo que te falte. No quita ni cambia nada: la biblioteca es la de tu cuenta, y lo que se
 * borrase aquí se borraría en todos tus aparatos.
 */
object Backup {
    private const val FORMAT = "agommmusic-backup"
    const val FILE = "AgommMusic-copia.json"
    /** Más grande que esto no es una copia. */
    const val MAX_BYTES = 200L * 1024 * 1024

    class PlaylistCopy(val name: String, val songs: List<Song>, val folder: String?, val folderName: String?, val pinned: Boolean, val face: String?, val about: String? = null)
    class Copy(val at: Long, val playlists: List<PlaylistCopy>, val liked: List<Song>, val followed: List<RelatedArtist>, val plays: List<PlayLog.Entry>, val hidden: List<Hidden.Entry>, val marks: JSONObject)
    /** Lo que se añadiría. */
    data class Missing(val playlists: Int, val songs: Int, val liked: Int, val followed: Int, val plays: Int, val hidden: Int, val marks: Int) {
        val nothing get() = playlists + songs + liked + followed + plays + hidden + marks == 0
    }

    // ------------------------------------------------------------------ Guardar

    fun text(now: Long = System.currentTimeMillis()): String {
        fun row(s: Song) = JSONObject().put("song_id", s.id).put("title", s.title).put("artist", s.artist).put("thumbnail_url", s.thumbnailUrl)
        val lists = JSONArray(); val inside = JSONArray(); val placed = JSONObject(); val pinned = JSONObject(); val faces = JSONObject(); val abouts = JSONObject()
        val where = Folders.placed(); var entry = 0L
        // El móvil enseña primero la de número más alto
        LibraryStore.playlists.asReversed().forEachIndexed { i, p ->
            val n = i + 1L; val uid = LibraryStore.cloudId(p.id)
            lists.put(JSONObject().put("id", n).put("name", p.name))
            p.songs.forEach { inside.put(row(it).put("id", ++entry).put("playlist_id", n)) }
            uid?.let { where[it] }?.let { placed.put(n.toString(), it) }
            if (Pins.has(uid)) pinned.put(n.toString(), true)
            Faces.of(uid)?.let { faces.put(n.toString(), it) }
            Notes.ofList(uid)?.let { abouts.put(n.toString(), it) }
        }
        val tables = JSONObject().put("playlists", lists).put("playlist_songs", inside)
            .put("liked_songs", JSONArray().also { a -> LibraryStore.liked.forEachIndexed { i, s -> a.put(row(s).put("timestamp", now - i * 1000L)) } })
            .put("listening_history", JSONArray().also { a -> LibraryStore.history.forEachIndexed { i, s -> a.put(row(s).put("id", LibraryStore.history.size - i).put("timestamp", now - i * 1000L)) } })
            .put("play_events", JSONArray().also { a -> PlayLog.entries().forEachIndexed { i, e -> a.put(row(e.song).put("id", i + 1).put("timestamp", e.at).put("listened_ms", e.listenedMs).put("duration_ms", e.durationMs).put("skipped", 0).put("source", "pc")) } })
            .put("hidden_items", JSONArray().also { a -> Hidden.all.filter { it.until == 0L }.forEach { a.put(JSONObject().put("type", if (it.isArtist) "artist" else "song").put("item_key", it.key).put("label", it.label).put("timestamp", it.at)) } })
        val followed = JSONArray().also { a -> LibraryStore.followed.forEach { a.put(JSONObject().put("name", it.name).put("id", it.channelId).put("avatar", it.thumbnailUrl ?: "")) } }
        // Los ajustes de este PC no van: en el móvil quitarían los suyos
        return JSONObject().put("format", FORMAT).put("version", 1).put("createdAt", now).put("tables", tables)
            .put("prefs", JSONObject().put("followed_artists", JSONObject().put("artists", JSONObject().put("s", followed.toString()))))
            .put("folders", JSONObject().apply { Folders.all.forEach { put(it.id, it.name) } }).put("placed", placed).put("pinned", pinned).put("faces", faces).put("abouts", abouts)
            .put("marks", Extras.pack(Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC)).toString()
    }

    // ------------------------------------------------------------------ Leer

    /** null: no es una copia de AgommMusic. Lo que no se entienda se salta. */
    fun read(text: String): Copy? {
        val root = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.optString("format") == FORMAT } ?: return null
        val tables = root.optJSONObject("tables") ?: JSONObject()
        fun rows(name: String): List<JSONObject> = tables.optJSONArray(name)?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty()
        fun song(o: JSONObject): Song? = runCatching { Song.fromJson(JSONObject().put("id", o.getString("song_id")).put("t", o.optString("title")).put("a", o.optString("artist")).put("th", o.optString("thumbnail_url"))) }.getOrNull()
        val songs = rows("playlist_songs").sortedBy { it.optLong("id") }.groupBy { it.optLong("playlist_id") }
        val folders = root.optJSONObject("folders"); val placed = root.optJSONObject("placed"); val pinned = root.optJSONObject("pinned"); val faces = root.optJSONObject("faces")
        fun JSONObject?.word(k: String) = this?.optString(k)?.ifBlank { null }
        val followed = runCatching { JSONArray(root.getJSONObject("prefs").getJSONObject("followed_artists").getJSONObject("artists").getString("s")) }.getOrNull()
        return Copy(
            root.optLong("createdAt"),
            rows("playlists").sortedByDescending { it.optLong("id") }.mapNotNull { o ->
                val n = o.optLong("id"); val name = o.optString("name").trim().take(200).ifEmpty { return@mapNotNull null }; val folder = placed.word("$n")
                PlaylistCopy(name, songs[n].orEmpty().mapNotNull(::song).distinctBy { it.id }, folder, folder?.let { folders.word(it) }, pinned?.has("$n") == true, faces.word("$n")?.let(::safeImage), root.optJSONObject("abouts").word("$n"))
            },
            rows("liked_songs").sortedByDescending { it.optLong("timestamp") }.mapNotNull(::song).distinctBy { it.id },
            followed?.let { a -> (0 until a.length()).mapNotNull(a::optJSONObject) }.orEmpty().filter { it.optString("id").isNotBlank() && it.optString("name").isNotBlank() }
                .map { RelatedArtist(it.getString("id"), it.getString("name"), safeImage(it.optString("avatar")), tr("Artista")) },
            rows("play_events").filter { it.optInt("skipped") == 0 && it.optLong("timestamp") > 0 }.mapNotNull { o -> song(o)?.let { PlayLog.Entry(it, o.optLong("timestamp"), o.optLong("listened_ms").coerceIn(0, 6 * 3600_000L), o.optLong("duration_ms")) } },
            rows("hidden_items").filter { it.optString("item_key").isNotBlank() }.map { Hidden.Entry(it.optString("type") == "artist", it.getString("item_key"), it.optString("label").ifBlank { it.getString("item_key") }, "", it.optLong("timestamp")) },
            root.optJSONObject("marks") ?: JSONObject()
        )
    }

    // ------------------------------------------------------------------ Recuperar

    /** Cada playlist de la copia y la tuya que le toca (null: no la tienes). Las compartidas con amigos están en la cuenta: no se tocan. */
    private fun pairs(c: Copy): List<Pair<PlaylistCopy, Playlist?>> {
        val free = LibraryStore.playlists.toMutableList()
        return c.playlists.mapNotNull { p ->
            val same = free.filter { it.name == p.name }
            // Dos con el mismo nombre: la que más se le parezca
            val ids = p.songs.mapTo(HashSet()) { it.id }
            val mine = same.maxByOrNull { x -> x.songs.count { it.id in ids } }?.also(free::remove)
            if (mine != null && LibraryStore.shareInfo(mine.id) != null) null else p to mine
        }
    }

    private fun Copy.newLiked() = liked.filter { !LibraryStore.isLiked(it.id) }
    private fun Copy.newFollowed() = followed.filter { !Followed.isFollowing(it.channelId) }
    private fun Copy.newHidden() = Hidden.all.map { it.isArtist to it.key }.toSet().let { have -> hidden.filter { (it.isArtist to it.key) !in have } }

    fun missing(c: Copy): Missing {
        val all = pairs(c)
        return Missing(
            all.count { it.second == null },
            all.sumOf { (p, mine) -> if (mine == null) 0 else mine.songs.mapTo(HashSet()) { it.id }.let { have -> p.songs.count { it.id !in have } } },
            c.newLiked().size, c.newFollowed().size, PlayLog.unknown(c.plays).size, c.newHidden().size, Extras.unpack(c.marks, false, Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC)
        )
    }

    fun add(c: Copy) {
        // Al revés: la última en crearse sale la primera
        for ((p, mine) in pairs(c).asReversed()) {
            if (mine != null) { LibraryStore.addManyToPlaylist(mine.id, p.songs); continue }
            val id = LibraryStore.createPlaylist(p.name)
            LibraryStore.addManyToPlaylist(id, p.songs)
            val uid = LibraryStore.cloudId(id) ?: continue
            if (p.folder != null) {
                val folder = Folders.all.firstOrNull { it.id == p.folder } ?: Folders.all.firstOrNull { it.name == p.folderName } ?: p.folderName?.let(Folders::create)
                folder?.let { Folders.put(uid, it.id) }
            }
            if (p.pinned) Pins.set(uid, true)
            p.face?.let { Faces.set(uid, it) }
            p.about?.let { if (Notes.ofList(uid) == null) Notes.set(Notes.key(uid), it) }
        }
        LibraryStore.likeAll(c.liked)
        c.newFollowed().asReversed().forEach { LibraryStore.follow(it, true) }
        c.newHidden().asReversed().forEach { Hidden.put(it.isArtist, it.key, it.label) }
        PlayLog.keep(c.plays)
        Extras.unpack(c.marks, true, Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC)
    }
}
