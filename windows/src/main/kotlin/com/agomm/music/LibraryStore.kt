package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Tu biblioteca en el PC: la de tu cuenta (la misma en el móvil, el PC y el iPhone).
 *
 * Se guarda lo último que llegó de la cuenta ("base") y, encima, los cambios hechos aquí que aún no
 * se han mandado ("pendientes", en el formato de la cuenta: AgommRelease/SYNC.md). La pantalla
 * enseña la base con los pendientes aplicados. [AccountSync] manda los pendientes y trae la base.
 *
 * Las playlists tienen en la cuenta un id de texto; la pantalla usa números, así que aquí se
 * guarda la correspondencia.
 */
object LibraryStore {
    private val file = File(AppDirs.data, "library.json")
    private val lock = Any()

    data class CloudPl(val uid: String, val name: String, val songs: List<Song>)

    // Lo último que llegó de la cuenta
    private var basePlaylists: List<CloudPl> = emptyList()
    private var baseLiked: List<Song> = emptyList()
    private var baseHistory: List<Song> = emptyList()
    private var baseFollowed: List<RelatedArtist> = emptyList()

    // Cambios hechos aquí que aún no se han mandado
    private val pending = mutableListOf<JSONObject>()

    // Ids de los últimos cambios ya subidos a la cuenta (para avisar al móvil: LanSync)
    private val uploaded = LinkedHashSet<String>()

    // Playlists compartidas: id de la cuenta -> {id del enlace, own, n personas}
    private var shareMap = JSONObject()

    // Id de texto de la cuenta <-> número de la pantalla
    private val uidToId = HashMap<String, Long>()
    private var nextId = 1L

    // Estado de la sincronización (lo usa AccountSync)
    var since = 0L
    var psince = 0L
    var playAt = 0L
    var merged = false
    var lastSync = 0L
    var device = ""

    // Lo que ve la interfaz (base + pendientes)
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var liked by mutableStateOf<List<Song>>(emptyList())
        private set
    var history by mutableStateOf<List<Song>>(emptyList())
        private set
    var likedIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var followed by mutableStateOf<List<RelatedArtist>>(emptyList())
        private set
    var pendingCount by mutableStateOf(0)
        private set

    init {
        load()
        if (device.isBlank()) device = java.util.UUID.randomUUID().toString()
        rebuild()
    }

    val hasLibrary get() = playlists.isNotEmpty() || liked.isNotEmpty()
    fun isLiked(id: String) = if (Stations.isOne(id)) Stations.isMine(id) else id in likedIds
    fun playlist(id: Long) = playlists.firstOrNull { it.id == id }

    private fun idOf(uid: String): Long = synchronized(lock) { uidToId.getOrPut(uid) { nextId++ } }
    private fun uidOf(id: Long): String? = synchronized(lock) { uidToId.entries.firstOrNull { it.value == id }?.key }

    /** Id de la playlist en la cuenta (y al revés). */
    fun cloudId(id: Long): String? = uidOf(id)
    fun localIdOf(uid: String): Long? = synchronized(lock) { uidToId[uid] }

    /** Si la playlist es compartida: {id, own, n}. */
    fun shareInfo(id: Long): JSONObject? = uidOf(id)?.let { synchronized(lock) { shareMap.optJSONObject(it) } }
    private fun isShared(uid: String?) = !uid.isNullOrBlank() && synchronized(lock) { shareMap.has(uid) }

    // ------------------------------------------------------------------ Cambios desde el PC

    fun toggleLike(song: Song): Boolean {
        if (Stations.isOne(song.id)) return Stations.toggle(song.id)
        if (LocalMusic.isOne(song.id)) return false // no existe en tus otros aparatos
        val nowLiked = !isLiked(song.id)
        addOp(if (nowLiked) JSONObject().put("type", "like").put("song", song.toJson()) else JSONObject().put("type", "unlike").put("songId", song.id))
        return nowLiked
    }

    /**
     * Marca como «me gusta» las canciones que aún no lo estén (sin repetir) y devuelve cuántas son
     * nuevas. Van en orden inverso para que la primera de la lista quede como la más reciente.
     */
    fun likeAll(songs: List<Song>): Int {
        val new = songs.distinctBy { it.id }.filter { !isLiked(it.id) && !LocalMusic.isOne(it.id) }
        // De una vez: guardar la biblioteca entera por cada una tardaba mucho con cientos
        val ops = new.asReversed().map { JSONObject().put("type", "like").put("song", it.toJson()).put("oid", LanSync.newOid()) }.ifEmpty { return 0 }
        synchronized(lock) { pending += ops }
        ops.forEach { LanSync.own(it) }
        changed()
        return new.size
    }

    fun addToPlaylist(playlistId: Long, song: Song): Boolean {
        if (LocalMusic.isOne(song.id) || playlist(playlistId)?.songs?.any { it.id == song.id } == true) return false
        val uid = uidOf(playlistId) ?: return false
        addOp(JSONObject().put("type", "add").put("pl", uid).put("songs", JSONArray().put(song.toJson())))
        return true
    }

    /** Añadir muchas de golpe (importar, guardar un mix): se mandan en trozos de 1000. */
    fun addManyToPlaylist(playlistId: Long, songs: List<Song>): Int {
        val uid = uidOf(playlistId) ?: return 0
        val existing = playlist(playlistId)?.songs?.map { it.id }?.toHashSet() ?: hashSetOf()
        val toAdd = songs.distinctBy { it.id }.filter { it.id !in existing && !LocalMusic.isOne(it.id) }
        if (toAdd.isEmpty()) return 0
        val ops = toAdd.chunked(1000).map { c -> JSONObject().put("type", "add").put("pl", uid).put("songs", c.toJsonArray()).put("oid", LanSync.newOid()) }
        synchronized(lock) { pending += ops }
        ops.forEach { LanSync.own(it) }
        changed()
        if (isShared(uid)) AccountSync.soon()
        return toAdd.size
    }

    fun reorderPlaylist(playlistId: Long, songs: List<Song>) {
        val uid = uidOf(playlistId) ?: return
        addOp(JSONObject().put("type", "reorder").put("pl", uid).put("ids", JSONArray(songs.map { it.id })))
    }

    /** Devuelve cómo deshacerlo: la canción vuelve a su sitio. */
    fun removeFromPlaylist(playlistId: Long, songId: String): () -> Unit {
        val uid = uidOf(playlistId) ?: return {}
        val before = playlist(playlistId)?.songs.orEmpty()
        addOp(JSONObject().put("type", "remove").put("pl", uid).put("songId", songId))
        return {
            val now = playlist(playlistId)?.songs
            val song = before.firstOrNull { it.id == songId }
            if (now != null && song != null && addToPlaylist(playlistId, song)) reorderPlaylist(playlistId, putBack(now, before, song))
        }
    }

    /** Quita varias de una vez. Devuelve cómo deshacerlo: cada una vuelve a su sitio. */
    fun removeManyFromPlaylist(playlistId: Long, ids: Set<String>): () -> Unit {
        val uid = uidOf(playlistId) ?: return {}
        val before = playlist(playlistId)?.songs.orEmpty()
        val gone = before.filter { it.id in ids }.distinctBy { it.id }
        gone.forEach { addOp(JSONObject().put("type", "remove").put("pl", uid).put("songId", it.id)) }
        return {
            val now = playlist(playlistId)?.songs
            if (now != null && addManyToPlaylist(playlistId, gone) > 0) {
                reorderPlaylist(playlistId, gone.fold(now) { l, s -> if (l.any { it.id == s.id }) l else putBack(l, before, s) })
            }
        }
    }

    /** Aplica lo elegido en «Limpiar la biblioteca» (ver [LibraryCleaner]). */
    fun clean(repeated: List<LibraryCleaner.Repeated>, gone: List<LibraryCleaner.Gone>) {
        repeated.forEach { r -> r.shelf.id?.let { removeFromPlaylist(it, r.extra.id) } ?: run { if (isLiked(r.extra.id)) toggleLike(r.extra) } }
        for (id in playlists.map { it.id }) for (g in gone) {
            val songs = playlist(id)?.songs ?: continue
            if (songs.none { it.id == g.song.id }) continue
            g.other?.let { addToPlaylist(id, it) }
            removeFromPlaylist(id, g.song.id)
            if (g.other != null) reorderPlaylist(id, LibraryCleaner.swapped(songs, g.song.id, g.other))
        }
        for (g in gone) if (isLiked(g.song.id)) {
            toggleLike(g.song)
            g.other?.let { if (!isLiked(it.id)) toggleLike(it) }
        }
    }

    /** La que ya tienes de una importación anterior, para añadirle lo nuevo en vez de hacer otra copia. Las compartidas con amigos no se tocan. */
    fun alreadyImported(name: String, songs: List<Song>, link: String = ""): Playlist? =
        (if (link.isBlank()) null else playlists.firstOrNull { p -> shareInfo(p.id) == null && Origins.of(cloudId(p.id)) == link.trim() })
        ?: playlists.firstOrNull { p -> p.name == name && shareInfo(p.id) == null && SongList.sameList(p.songs.map { it.id }, songs.map { it.id }) }

    fun createPlaylist(name: String): Long {
        val uid = java.util.UUID.randomUUID().toString().replace("-", "")
        val id = idOf(uid)
        addOp(JSONObject().put("type", "create").put("pl", uid).put("name", name))
        return id
    }

    fun renamePlaylist(id: Long, name: String) { uidOf(id)?.let { addOp(JSONObject().put("type", "rename").put("pl", it).put("name", name)) } }
    /** La borra y devuelve cómo recuperarla, con sus canciones, en su carpeta y fijada si lo estaba. */
    fun removePlaylist(id: Long): () -> Unit {
        val list = playlist(id) ?: return {}
        val uid = uidOf(id); val folder = uid?.let { Folders.placed()[it] }; val pinned = Pins.has(uid); val face = Faces.of(uid); val about = Notes.ofList(uid); val from = Origins.of(uid)
        uid?.let(KeepNew::stop)
        Trash.put(list.name, list.songs)
        deletePlaylist(id)
        return {
            Trash.back(list.name, list.songs)
            val again = createPlaylist(list.name)
            addManyToPlaylist(again, list.songs)
            uidOf(again)?.let { from?.let { l -> Origins.set(it, l) }; if (folder != null) Folders.put(it, folder); if (pinned) Pins.set(it, true); if (face != null) Faces.set(it, face); if (about != null) Notes.set(Notes.key(it), about) }
        }
    }
    fun deletePlaylist(id: Long) { uidOf(id)?.let { addOp(JSONObject().put("type", "delete").put("pl", it)) } }
    fun follow(a: RelatedArtist, on: Boolean) = addOp(
        if (on) JSONObject().put("type", "follow").put("artistId", a.channelId).put("name", a.name).put("avatar", a.thumbnailUrl ?: "")
        else JSONObject().put("type", "unfollow").put("artistId", a.channelId)
    )

    /** Las escuchas del día van juntas en un solo cambio (las 100 últimas, sin repetir). */
    fun recordPlay(song: Song) {
        if (LocalMusic.isOne(song.id)) return
        val oid = synchronized(lock) {
            val last = pending.lastOrNull()
            // Las que vienen del móvil se dejan tal cual (el móvil espera saber cuándo se han subido)
            if (last?.optString("type") == "played" && !last.has("ph")) {
                val list = last.optJSONArray("songs") ?: JSONArray()
                val kept = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.filter { it.optString("id") != song.id }.takeLast(99)
                last.put("songs", JSONArray(kept).put(song.toJson()))
                last.optString("oid").ifBlank { LanSync.newOid().also { last.put("oid", it) } }
            } else LanSync.newOid().also { pending += JSONObject().put("type", "played").put("songs", JSONArray().put(song.toJson())).put("oid", it) }
        }
        LanSync.own(JSONObject().put("type", "played").put("songs", JSONArray().put(song.toJson())).put("oid", oid))
        changed()
    }

    fun clearHistory() = addOp(JSONObject().put("type", "clearhistory"))

    /** Pide a la cuenta que lo borre todo (solo lo usa [AccountSync.clearLibrary]). */
    fun askClear() { synchronized(lock) { pending += JSONObject().put("type", "clear") }; save() }

    /** Si no llegó a mandarse, fuera: nada de borrar más tarde sin avisar. Devuelve true si seguía pendiente. */
    fun forgetClear(): Boolean = synchronized(lock) { pending.removeAll { it.optString("type") == "clear" } }.also { if (it) save() }

    private fun addOp(op: JSONObject) {
        op.put("oid", LanSync.newOid())
        synchronized(lock) { pending += op }
        LanSync.own(op)
        changed()
        // En una playlist compartida los cambios se mandan enseguida (los demás los ven antes)
        if (isShared(op.optString("pl"))) AccountSync.soon()
    }

    private fun changed() {
        save()
        rebuild()
    }

    // ------------------------------------------------------------------ Para la sincronización

    /** Copia de lo pendiente (para mandarlo). */
    fun pendingOps(): List<JSONObject> = synchronized(lock) { pending.map { JSONObject(it.toString()).apply { remove("oid"); remove("ph") } } }

    /**
     * Ya se mandaron los [n] primeros: pasan a la base (el servidor ya los tiene; si no, se verían
     * desaparecer hasta la próxima biblioteca entera) y se apunta su id para avisar al móvil.
     */
    fun dropSent(n: Int) {
        synchronized(lock) {
            val sent = List(minOf(n, pending.size)) { pending.removeAt(0) }
            val b = Base(basePlaylists.toMutableList(), baseLiked.toMutableList(), baseHistory.toMutableList(), baseFollowed.toMutableList())
            sent.forEach { op -> if (op.optString("type") != "merge") runCatching { apply(b, op) } }
            basePlaylists = b.pls; baseLiked = b.liked; baseHistory = b.hist; baseFollowed = b.fol
            sent.forEach { op -> op.optString("oid").takeIf { it.isNotBlank() }?.let { uploaded += it } }
            while (uploaded.size > MAX_UPLOADED) uploaded.remove(uploaded.first())
        }
        changed()
    }

    // ------------------------------------------------------------------ Con el móvil por la red de casa (LanSync)

    private const val MAX_UPLOADED = 3000
    private val lanTypes = setOf("create", "rename", "delete", "add", "remove", "reorder", "like", "unlike", "follow", "unfollow", "played", "clearhistory")
    private val oidRegex = Regex("[0-9A-Za-z_-]{8,64}")

    /**
     * Cambios del móvil: se apuntan como si se hubieran hecho aquí (los subirá este PC). Devuelve los
     * ids que el PC ya tiene (los nuevos y los que ya tenía).
     */
    fun takeFromPhone(ops: JSONArray): List<String> {
        val took = ArrayList<String>()
        var shared = false
        synchronized(lock) {
            val have = pending.mapNotNull { it.optString("oid").ifBlank { null } }.toHashSet()
            for (i in 0 until minOf(ops.length(), 2000)) {
                val op = ops.optJSONObject(i) ?: continue
                val oid = op.optString("oid")
                if (!oidRegex.matches(oid) || op.optString("type") !in lanTypes) continue
                if (oid !in have && oid !in uploaded) {
                    val copy = JSONObject(op.toString()).put("ph", 1)
                    copy.remove("h"); copy.remove("ht"); copy.remove("cid")
                    pending += copy
                    have += oid
                    if (shareMap.has(copy.optString("pl"))) shared = true
                }
                took += oid
            }
        }
        if (took.isNotEmpty()) changed()
        if (shared) AccountSync.soon()
        return took
    }

    /** De estos ids: cuáles ya están en la cuenta y cuáles ya no tiene este PC (se perdieron). */
    fun lanStatus(oids: List<String>): Pair<List<String>, List<String>> = synchronized(lock) {
        val have = pending.mapNotNull { it.optString("oid").ifBlank { null } }.toHashSet()
        oids.filter { it in uploaded } to oids.filter { it !in uploaded && it !in have }
    }

    /** Lo que se ve ahora, en el formato de la cuenta (para sumarlo a la cuenta al entrar). */
    fun currentLibrary(): JSONObject = JSONObject()
        .put("playlists", JSONArray().also { a ->
            playlists.forEach { p -> a.put(JSONObject().put("id", uidOf(p.id) ?: return@forEach).put("name", p.name).put("songs", p.songs.toJsonArray())) }
        })
        .put("liked", liked.toJsonArray())
        .put("history", history.take(100).toJsonArray())
        .put("followed", JSONArray().also { a -> followed.forEach { a.put(JSONObject().put("id", it.channelId).put("name", it.name).put("avatar", it.thumbnailUrl ?: "")) } })

    /** Primera vez con la cuenta: lo que hay en el PC se suma a la cuenta (un solo cambio "merge"). */
    fun prepareMerge() {
        val lib = currentLibrary()
        synchronized(lock) {
            pending.clear()
            pending += JSONObject().put("type", "merge").put("library", lib)
            since = 0; psince = 0; playAt = 0; merged = false
        }
        changed()
    }

    /** La biblioteca entera de la cuenta. */
    fun applySnapshot(s: JSONObject) {
        synchronized(lock) {
            val pls = s.optJSONArray("playlists") ?: JSONArray()
            basePlaylists = (0 until pls.length()).mapNotNull { pls.optJSONObject(it) }.mapNotNull { o ->
                val uid = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                CloudPl(uid, o.optString("name").ifBlank { "Playlist" }, o.optJSONArray("songs").songs())
            }
            baseLiked = s.optJSONArray("liked").songs()
            baseHistory = s.optJSONArray("history").songs()
            baseFollowed = parseFollowed(s.optJSONArray("followed"))
            basePlaylists.forEach { idOf(it.uid) }
            shareMap = JSONObject().also { m -> (0 until pls.length()).mapNotNull { pls.optJSONObject(it) }.forEach { o -> o.optJSONObject("sh")?.let { m.put(o.optString("id"), it) } } }
        }
        LanSync.reset()
        changed()
    }

    /** Un cambio que llega de otro dispositivo. Devuelve true si hay que pedir la biblioteca entera. */
    fun applyRemote(op: JSONObject): Boolean {
        if (op.optString("type") == "refresh") return true
        synchronized(lock) {
            val b = Base(basePlaylists.toMutableList(), baseLiked.toMutableList(), baseHistory.toMutableList(), baseFollowed.toMutableList())
            runCatching { apply(b, op) }
            basePlaylists = b.pls; baseLiked = b.liked; baseHistory = b.hist; baseFollowed = b.fol
            basePlaylists.forEach { idOf(it.uid) }
        }
        LanSync.fromCloud(op)
        changed()
        return false
    }

    fun syncSaved() = save()

    /** Al cerrar sesión: fuera todo lo de la cuenta de este PC. */
    fun clear() {
        synchronized(lock) {
            basePlaylists = emptyList(); baseLiked = emptyList(); baseHistory = emptyList(); baseFollowed = emptyList()
            pending.clear(); uidToId.clear(); nextId = 1; shareMap = JSONObject(); uploaded.clear()
            since = 0; psince = 0; playAt = 0; merged = false; lastSync = 0
        }
        Podcasts.clear()
        Extras.forget()
        Trash.clear()
        LanSync.reset()
        changed()
    }

    // ------------------------------------------------------------------ Vista = base + pendientes

    private class Base(var pls: MutableList<CloudPl>, val liked: MutableList<Song>, val hist: MutableList<Song>, val fol: MutableList<RelatedArtist>)

    /** Aplica un cambio (el mismo que aplica el servidor). Lo que no se puede aplicar se ignora. */
    private fun apply(b: Base, op: JSONObject) {
        val uid = op.optString("pl")
        val songs = op.optJSONArray("songs").songs() + listOfNotNull(op.optJSONObject("song")?.let { runCatching { Song.fromJson(it) }.getOrNull() })
        fun edit(f: (CloudPl) -> CloudPl) { b.pls = b.pls.map { if (it.uid == uid) f(it) else it }.toMutableList() }
        when (op.optString("type")) {
            "create" -> if (uid.isNotBlank() && b.pls.none { it.uid == uid }) b.pls.add(0, CloudPl(uid, op.optString("name").ifBlank { "Playlist" }, emptyList()))
            "rename" -> edit { it.copy(name = op.optString("name").ifBlank { it.name }) }
            "delete" -> b.pls.removeAll { it.uid == uid }
            "add" -> edit { p -> val have = p.songs.map { it.id }.toHashSet(); p.copy(songs = p.songs + songs.filter { have.add(it.id) }) }
            "remove" -> edit { p -> p.copy(songs = p.songs.filter { it.id != op.optString("songId") }) }
            "reorder" -> edit { p ->
                val order = op.optJSONArray("ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                val byId = p.songs.associateBy { it.id }
                p.copy(songs = (order.mapNotNull { byId[it] } + p.songs.filter { it.id !in order }).distinctBy { it.id })
            }
            "like" -> songs.firstOrNull()?.let { s -> b.liked.removeAll { it.id == s.id }; b.liked.add(0, s) }
            "unlike" -> b.liked.removeAll { it.id == op.optString("songId") }
            "played" -> songs.forEach { s -> b.hist.removeAll { it.id == s.id }; b.hist.add(0, s) }
            "clearhistory" -> b.hist.clear()
            "follow" -> { b.fol.removeAll { it.channelId == op.optString("artistId") }; b.fol.add(0, RelatedArtist(op.optString("artistId"), op.optString("name"), op.optString("avatar").ifBlank { null }, tr("Artista"))) }
            "unfollow" -> b.fol.removeAll { it.channelId == op.optString("artistId") }
        }
        while (b.hist.size > 100) b.hist.removeAt(b.hist.size - 1)
    }

    private fun rebuild() {
        val b: Base
        val ops: List<JSONObject>
        synchronized(lock) {
            b = Base(basePlaylists.toMutableList(), baseLiked.toMutableList(), baseHistory.toMutableList(), baseFollowed.toMutableList())
            ops = pending.toList()
        }
        ops.forEach { op -> if (op.optString("type") != "merge") runCatching { apply(b, op) } }
        val lists = b.pls.map { Playlist(idOf(it.uid), it.name, it.songs) }
        val ids = b.liked.map { it.id }.toSet()
        val pend = ops.count { it.optString("type") != "played" }
        val show = {
            playlists = lists
            liked = b.liked
            if (b.hist.isEmpty() && history.isNotEmpty()) PlayLog.historyCleared()
            history = b.hist.take(50)
            likedIds = ids
            followed = b.fol
            pendingCount = pend
        }
        // La pantalla se actualiza siempre desde su hilo (los datos de la cuenta llegan por la red)
        if (javax.swing.SwingUtilities.isEventDispatchThread()) show() else javax.swing.SwingUtilities.invokeLater(show)
    }

    private fun parseFollowed(a: JSONArray?): List<RelatedArtist> =
        if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            RelatedArtist(id, o.optString("name"), o.optString("avatar").ifBlank { null }, tr("Artista"))
        }

    private fun followedJson(list: List<RelatedArtist>) = JSONArray().also { a -> list.forEach { a.put(JSONObject().put("id", it.channelId).put("name", it.name).put("avatar", it.thumbnailUrl ?: "")) } }

    // ------------------------------------------------------------------ Disco

    private fun save() {
        val json = synchronized(lock) {
            JSONObject()
                .put("v", 2)
                .put("playlists", JSONArray().also { a -> basePlaylists.forEach { a.put(JSONObject().put("id", it.uid).put("name", it.name).put("songs", it.songs.toJsonArray())) } })
                .put("liked", baseLiked.toJsonArray())
                .put("history", baseHistory.toJsonArray())
                .put("followed", followedJson(baseFollowed))
                .put("pending", JSONArray(pending))
                .put("ids", JSONObject(uidToId as Map<*, *>))
                .put("nextId", nextId)
                .put("since", since).put("psince", psince).put("playAt", playAt)
                .put("merged", merged).put("last", lastSync).put("dev", device)
                .put("shared", shareMap)
                .put("up", JSONArray(uploaded.toList()))
        }
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.toString())
            file.delete()
            tmp.renameTo(file)
        }
    }

    private fun load() {
        val o = runCatching { JSONObject(file.readText()) }.getOrNull() ?: return
        if (o.optInt("v") < 2) { loadOld(o); return }
        o.optJSONObject("ids")?.let { m -> m.keySet().forEach { k -> uidToId[k] = m.optLong(k) } }
        nextId = maxOf(o.optLong("nextId", 1), (uidToId.values.maxOrNull() ?: 0) + 1)
        basePlaylists = o.optJSONArray("playlists")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { p -> CloudPl(p.optString("id"), p.optString("name"), p.optJSONArray("songs").songs()) }
        }.orEmpty()
        baseLiked = o.optJSONArray("liked").songs()
        baseHistory = o.optJSONArray("history").songs()
        baseFollowed = parseFollowed(o.optJSONArray("followed"))
        o.optJSONArray("pending")?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) }.forEach { pending += it } }
        since = o.optLong("since"); psince = o.optLong("psince"); playAt = o.optLong("playAt")
        merged = o.optBoolean("merged"); lastSync = o.optLong("last"); device = o.optString("dev")
        shareMap = o.optJSONObject("shared") ?: JSONObject()
        o.optJSONArray("up")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { uploaded += it } }
        // Cambios de antes (sin id): se les pone uno
        pending.forEach { if (it.optString("type") != "merge" && it.optString("oid").isBlank()) it.put("oid", LanSync.newOid()) }
    }

    /**
     * Biblioteca de antes de las cuentas (copia de la del móvil + cambios del PC sin mandar): se pasa
     * al formato nuevo. Al entrar con la cuenta, todo esto se suma a la cuenta.
     */
    private fun loadOld(o: JSONObject) {
        fun uidFor(id: Long): String = uidToId.entries.firstOrNull { it.value == id }?.key
            ?: ("pc" + (if (id < 0) "n" else "") + kotlin.math.abs(id) + "x" + java.util.UUID.randomUUID().toString().take(8)).also { uidToId[it] = id }
        val pls = o.optJSONArray("playlists")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { p -> CloudPl(uidFor(p.getLong("id")), p.optString("name"), p.optJSONArray("songs").songs()) }
        }.orEmpty()
        basePlaylists = pls
        baseLiked = o.optJSONArray("liked").songs()
        baseHistory = o.optJSONArray("history").songs()
        baseFollowed = parseFollowed(o.optJSONArray("followed"))
        o.optJSONArray("pending")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it) }.forEach { old ->
                val op = JSONObject(old.toString())
                op.remove("id")
                if (op.has("playlist")) op.put("pl", uidFor(op.optLong("playlist"))).remove("playlist")
                when (op.optString("type")) {
                    "add", "played" -> op.optJSONObject("song")?.let { op.put("songs", JSONArray().put(it)).remove("song") }
                    "unlike" -> op.optJSONObject("song")?.let { op.put("songId", it.optString("id")) }
                }
                pending += op
            }
        }
        nextId = (uidToId.values.maxOrNull() ?: 0).coerceAtLeast(0) + 1
        // Los ids negativos (playlists creadas en el PC) pasan a números normales
        uidToId.entries.filter { it.value <= 0 }.forEach { it.setValue(nextId++) }
        save()
    }
}
