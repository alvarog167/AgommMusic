package com.example.mussicbrave.ui

import com.example.mussicbrave.playback.PlaybackEvents
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.mussicbrave.ArtistSummary
import com.example.mussicbrave.MusicCollection
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.recommend.HomeRecs
import com.example.mussicbrave.recommend.TasteEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Datos persistentes de la biblioteca (playlists, me gusta, historial) expuestos como estado de Compose. */
class LibraryState(val db: PlaylistDatabaseHelper) {
    var playlists by mutableStateOf<List<Playlist>>(emptyList())
        private set
    var liked by mutableStateOf<List<Song>>(emptyList())
        private set
    var history by mutableStateOf<List<Song>>(emptyList())
        private set
    var likedIds by mutableStateOf<Set<String>>(emptySet())
        private set
    private var mosaics by mutableStateOf<Map<Long, List<String>>>(emptyMap())
    /** Las cuatro primeras de cada playlist, o la que se le haya elegido. */
    val covers: Map<Long, List<String>> by androidx.compose.runtime.derivedStateOf { com.example.mussicbrave.Faces.over(mosaics, uids) }
    /** El id de la cuenta de cada playlist: por él se sabe en qué carpeta está. */
    var uids by mutableStateOf<Map<Long, String>>(emptyMap())
        private set
    var version by mutableIntStateOf(0)
        private set

    init {
        refresh()
    }

    fun refresh() {
        playlists = db.getAllPlaylists()
        uids = db.uids(playlists.map { it.id })
        liked = db.getLikedSongs()
        history = db.getRecentHistory(30)
        likedIds = liked.map { it.id }.toSet()
        val allCovers = db.getPlaylistCovers()
        mosaics = playlists.associate { p -> p.id to allCovers[p.id].orEmpty() }
        version++
        // Que Android Auto también vea los cambios (me gusta, playlists, recientes)
        PlaybackEvents.notifyCarLibraryChanged()
        // …y el PC vinculado (AgommMusic para Windows)
        val sig = playlists.hashCode() * 31 + likedIds.hashCode() + allCovers.hashCode() * 17 + db.getAllPlaylistSongs().hashCode()
        com.example.mussicbrave.PcLink.notifyChanged(minor = sig == lastSig)
        lastSig = sig
    }

    private var lastSig = 0

    fun isLiked(songId: String) = if (com.example.mussicbrave.Stations.isOne(songId)) com.example.mussicbrave.Stations.isMine(songId) else songId in likedIds

    fun toggleLike(song: Song): Boolean {
        if (com.example.mussicbrave.Stations.isOne(song.id)) return com.example.mussicbrave.Stations.toggle(song.id).also { com.example.mussicbrave.playback.PlaybackEvents.notifyLibraryChanged() }
        if (com.example.mussicbrave.LocalMusic.isOne(song.id)) { com.example.mussicbrave.playback.NoSignal.notice.value = com.example.mussicbrave.tr("Es un archivo de este móvil: búscala en internet para guardarla"); return false }
        val result = db.toggleLikeSong(song)
        refresh()
        return result
    }

    /**
     * Marca como «me gusta» las canciones que aún no lo estén (sin repetir) y devuelve cuántas son
     * nuevas. Van en orden inverso para que la primera de la lista quede como la más reciente.
     */
    fun likeAll(songs: List<Song>): Int {
        val new = songs.distinctBy { it.id }.filter { it.id !in likedIds }
        new.asReversed().forEach { db.toggleLikeSong(it) }
        refresh()
        return new.size
    }

    fun addToHistory(song: Song) {
        db.addToHistory(song)
        refresh()
    }

    fun createPlaylist(name: String): Long {
        val id = db.createPlaylist(name)
        refresh()
        return id
    }

    fun renamePlaylist(id: Long, name: String) {
        db.renamePlaylist(id, name)
        refresh()
    }

    fun clearHistory() {
        db.clearHistory()
        refresh()
    }

    /** La borra y devuelve cómo recuperarla, con sus canciones, en su carpeta y fijada si lo estaba. */
    fun deletePlaylist(id: Long): () -> Unit {
        val name = playlists.firstOrNull { it.id == id }?.name; val songs = songsOf(id); val uid = uids[id]
        val folder = uid?.let { com.example.mussicbrave.Folders.placed()[it] }; val pinned = com.example.mussicbrave.Pins.has(uid); val face = com.example.mussicbrave.Faces.of(uid); val about = com.example.mussicbrave.Notes.ofList(uid); val from = com.example.mussicbrave.Origins.of(uid)
        db.toTrash(id)
        db.deletePlaylist(id)
        refresh()
        return {
            if (name != null) {
                val again = importPlaylist(name, songs)
                com.example.mussicbrave.Trash.back(name, songs)
                uids[again]?.let { from?.let { l -> com.example.mussicbrave.Origins.set(it, l) }; if (folder != null) com.example.mussicbrave.Folders.put(it, folder); if (pinned) com.example.mussicbrave.Pins.set(it, true); if (face != null) com.example.mussicbrave.Faces.set(it, face); if (about != null) com.example.mussicbrave.Notes.set(com.example.mussicbrave.Notes.key(it), about) }
            }
        }
    }

    fun addToPlaylist(playlistId: Long, song: Song) {
        db.addSongToPlaylist(playlistId, song)
        refresh()
    }

    /** Crea una playlist con todas las canciones importadas y devuelve su ID. */
    fun importPlaylist(name: String, songs: List<Song>): Long {
        val id = db.createPlaylist(name)
        db.addSongsToPlaylist(id, songs.distinctBy { it.id })
        refresh()
        return id
    }

    /** La que ya tienes de una importación anterior, para añadirle lo nuevo en vez de hacer otra copia. Las compartidas con amigos no se tocan. */
    fun alreadyImported(context: android.content.Context, name: String, songs: List<Song>, link: String = ""): Playlist? {
        val free = playlists.filter { com.example.mussicbrave.AccountSync.shareInfo(context, it.id) == null }
        if (link.isNotBlank()) free.firstOrNull { com.example.mussicbrave.Origins.of(uids[it.id]) == link.trim() }?.let { return it }
        val coming = songs.map { it.id }
        return free.firstOrNull { p -> p.name == name && com.example.mussicbrave.SongList.sameList(songsOf(p.id).map { it.id }, coming) }
    }

    /** Lo mismo que [addSongsToPlaylist], y cómo deshacerlo: quita solo las que no estaban. */
    fun addUndoable(playlistId: Long, songs: List<Song>): Pair<Int, (() -> Unit)?> {
        val had = songsOf(playlistId).mapTo(HashSet()) { it.id }
        val added = addSongsToPlaylist(playlistId, songs)
        if (added == 0) return 0 to null
        val new = songs.map { it.id }.distinct().filter { it !in had }
        return added to { new.forEach { db.removeSongFromPlaylist(playlistId, it) }; refresh() }
    }

    /** Añade varias canciones a una playlist, saltándose las que ya tiene. Devuelve cuántas se añadieron. */
    fun addSongsToPlaylist(playlistId: Long, songs: List<Song>): Int {
        val existing = db.getSongsForPlaylist(playlistId).map { it.id }.toSet()
        val toAdd = songs.distinctBy { it.id }.filter { it.id !in existing }
        if (toAdd.isNotEmpty()) db.addSongsToPlaylist(playlistId, toAdd)
        refresh()
        return toAdd.size
    }

    /** Devuelve cómo deshacerlo: la canción vuelve a su sitio. */
    fun removeFromPlaylist(playlistId: Long, songId: String): () -> Unit {
        val before = db.getSongsForPlaylist(playlistId)
        db.removeSongFromPlaylist(playlistId, songId)
        refresh()
        return {
            val now = db.getSongsForPlaylist(playlistId)
            before.firstOrNull { it.id == songId }?.takeIf { now.none { s -> s.id == songId } && playlists.any { p -> p.id == playlistId } }?.let { song ->
                db.addSongToPlaylist(playlistId, song)
                db.reorderPlaylist(playlistId, com.example.mussicbrave.putBack(now, before, song))
                refresh()
            }
        }
    }

    /** Quita varias de una vez. Devuelve cómo deshacerlo: cada una vuelve a su sitio. */
    fun removeManyFromPlaylist(playlistId: Long, ids: Set<String>): () -> Unit {
        val before = db.getSongsForPlaylist(playlistId)
        val gone = before.filter { it.id in ids }.distinctBy { it.id }
        gone.forEach { db.removeSongFromPlaylist(playlistId, it.id) }
        refresh()
        return {
            val now = db.getSongsForPlaylist(playlistId)
            val back = gone.filter { s -> now.none { it.id == s.id } }
            if (back.isNotEmpty() && playlists.any { it.id == playlistId }) {
                db.addSongsToPlaylist(playlistId, back)
                db.reorderPlaylist(playlistId, back.fold(now) { l, s -> com.example.mussicbrave.putBack(l, before, s) })
                refresh()
            }
        }
    }

    fun unlikeAll(songs: List<Song>) {
        songs.distinctBy { it.id }.forEach { db.setLikedByUser(it, false) }
        refresh()
    }

    /** Canciones que se están eligiendo en una lista. */
    val pick = com.example.mussicbrave.SongPick()

    /** Aplica lo elegido en «Limpiar la biblioteca» (ver [com.example.mussicbrave.LibraryCleaner]). */
    fun clean(repeated: List<com.example.mussicbrave.LibraryCleaner.Repeated>, gone: List<com.example.mussicbrave.LibraryCleaner.Gone>) {
        repeated.forEach { r -> r.shelf.id?.let { db.removeSongFromPlaylist(it, r.extra.id) } ?: db.setLikedByUser(r.extra, false) }
        for (p in db.getAllPlaylists()) {
            var songs = db.getSongsForPlaylist(p.id)
            for (g in gone) if (songs.any { it.id == g.song.id }) {
                val after = com.example.mussicbrave.LibraryCleaner.swapped(songs, g.song.id, g.other)
                g.other?.takeIf { o -> songs.none { it.id == o.id } }?.let { db.addSongToPlaylist(p.id, it) }
                db.removeSongFromPlaylist(p.id, g.song.id)
                if (g.other != null) db.reorderPlaylist(p.id, after)
                songs = after
            }
        }
        for (g in gone) if (db.isSongLiked(g.song.id)) {
            db.setLikedByUser(g.song, false)
            g.other?.let { db.setLikedByUser(it, true) }
        }
        refresh()
    }

    fun songsOf(playlistId: Long): List<Song> = db.getSongsForPlaylist(playlistId)

    fun reorderPlaylist(playlistId: Long, songs: List<Song>) {
        db.reorderPlaylist(playlistId, songs)
        refresh()
    }

    /** "No me interesa": la canción deja de salir en recomendaciones, mixes y autoplay. */
    fun hideSong(song: Song) {
        com.example.mussicbrave.Hidden.hide(song)
    }

    /** "No me interesa este artista". */
    fun hideArtist(artist: String) {
        com.example.mussicbrave.Hidden.hideArtist(artist)
    }
}

class SearchState(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("search", android.content.Context.MODE_PRIVATE)

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Song>>(emptyList())
    /** Lo que hay en SoundCloud: llega un poco después. */
    var cloud by mutableStateOf<List<Song>>(emptyList())
    var artist by mutableStateOf<ArtistSummary?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var playlists by mutableStateOf<List<com.example.mussicbrave.AlbumInfo>>(emptyList())
    /** Los álbumes que responden a la búsqueda. En [com.example.mussicbrave.AlbumInfo.subtitle], de quién son. */
    var albums by mutableStateOf<List<com.example.mussicbrave.AlbumInfo>>(emptyList())
    var isLoading by mutableStateOf(false)
    var lastQuery by mutableStateOf("")

    /** Abrir con el teclado listo para escribir (desde el acceso rápido «Buscar»). */
    var focus by mutableStateOf(false)

    /** Búsquedas recientes (las más nuevas primero). */
    var recent by mutableStateOf(
        prefs.getString("recent", null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty()
    )
        private set

    fun addRecent(text: String) {
        val q = text.trim()
        if (q.length < 2 || "http" in q) return
        recent = (listOf(q) + recent.filterNot { it.equals(q, ignoreCase = true) }).take(12)
        save()
    }

    fun removeRecent(text: String) {
        recent = recent - text
        save()
    }

    fun clearRecent() {
        recent = emptyList()
        save()
    }

    private fun save() {
        prefs.edit().putString("recent", recent.joinToString("\n")).apply()
    }
}

/** Recomendaciones de la pantalla de inicio (motor [TasteEngine]). */
class RecommendationState(private val context: android.content.Context, private val db: PlaylistDatabaseHelper) {
    var home by mutableStateOf(HomeRecs())
        private set
    var isLoading by mutableStateOf(false)
        private set
    private var loadedCache = false
    private var lastRun = 0L

    /** Lo guardado de la última vez: la pantalla de inicio aparece al instante. */
    suspend fun loadCached() {
        if (loadedCache) return
        loadedCache = true
        withContext(Dispatchers.IO) { TasteEngine.loadCached(context) }?.let { if (home.isEmpty) home = it }
    }

    /** Quita al momento lo que se acaba de marcar como «No me interesa» (aquí o en otro aparato). */
    fun dropHidden() { home = home.withoutHidden() }

    /**
     * Recalcula en segundo plano. Para no gastar datos ni batería, como mucho cada 10 minutos
     * salvo que lo pidas ([force]), cambie el día o aún no haya nada.
     */
    suspend fun refresh(force: Boolean = false) {
        loadCached()
        if (isLoading) return
        val now = System.currentTimeMillis()
        val today = ((now + java.util.TimeZone.getDefault().getOffset(now)) / (24 * 60 * 60 * 1000L)).toInt()
        val due = force || home.isEmpty || home.dayKey != today || home.nowMix == null && now - lastRun > 60_000L || now - lastRun > 10 * 60 * 1000L
        if (!due) return
        isLoading = true
        lastRun = now
        try {
            // Cada fase se pinta en cuanto está lista (lo primero sale en pocos segundos)
            home = TasteEngine.compute(context, db, home.takeIf { it.dayKey >= 0 }) { partial ->
                withContext(Dispatchers.Main) { home = partial }
            }
            // Android Auto lee lo mismo: que vuelva a pedir la pestaña "Para ti"
            com.example.mussicbrave.playback.PlaybackEvents.notifyCarLibraryChanged()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoading = false
        }
    }
}

/** Estado del diálogo "Importar playlist" (YouTube o Spotify). */
class ImportState {
    var visible by mutableStateOf(false)
    var link by mutableStateOf("")
    var isLoading by mutableStateOf(false)
    var progress by mutableIntStateOf(0)

    /** Total de canciones a buscar (solo en Spotify, donde cada canción se busca en YouTube). 0 = desconocido. */
    var total by mutableIntStateOf(0)

    /** Primer paso al pegar una lista de canciones: leerlas de Spotify (luego se buscan en YouTube). */
    var readingSpotify by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** Archivo CSV de Exportify elegido (en vez de un enlace) y su nombre. */
    var csv by mutableStateOf<String?>(null)
    var csvName by mutableStateOf("")

    fun open(prefill: String = "") {
        csv = null
        link = prefill.replace(Regex("\\s+"), " ").trim()
        error = null
        progress = 0
        total = 0
        isLoading = false
        visible = true
    }
}

class ToastState {
    companion object {
        /** El de la app, para que también lo pinten las hojas. */
        var now: ToastState? = null
    }

    /** Lo está enseñando una hoja: el de detrás sobra. */
    var inSheet by mutableIntStateOf(0)

    var message by mutableStateOf<String?>(null)
        private set
    var id by mutableIntStateOf(0)
        private set

    /** «Deshacer», mientras se ve el aviso. */
    var undo by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** Lo que pone el botón. */
    var undoLabel by mutableStateOf("")
        private set

    fun show(text: String, onUndo: (() -> Unit)? = null) = offer(text, com.example.mussicbrave.tr("Deshacer"), onUndo)

    /** Un aviso con otro botón: [label]. */
    fun offer(text: String, label: String, onUndo: (() -> Unit)?) {
        message = text
        undoLabel = label
        undo = onUndo
        id++
    }

    fun dismiss() {
        message = null
    }
}

data class AppActions(
    val play: (songs: List<Song>, index: Int, source: String) -> Unit,
    val openCollection: (MusicCollection) -> Unit,
    val showSongOptions: (song: Song, from: MusicCollection?) -> Unit,
    val showPlaylistOptions: (Playlist) -> Unit,
    val toggleLike: (Song) -> Unit,
    val createPlaylist: () -> Unit,
    val goToSearch: () -> Unit,
    val openSettings: () -> Unit,
    val download: (List<Song>) -> Unit,
    val removeDownload: (List<Song>) -> Unit,
    /** Guardar varias canciones: crear una playlist con ellas o añadirlas a una existente. */
    val saveSongs: (title: String, songs: List<Song>) -> Unit,
    /** Varias a la cola: justo después de la que suena o al final. */
    val queueSongs: (songs: List<Song>, next: Boolean) -> Unit,
    /** Pone algo parecido a unas cuantas canciones. */
    val playLike: (List<Song>) -> Unit,
    /** «Esta lista en números». */
    val openNumbers: (name: String, songs: List<Song>) -> Unit,
    /** La quita de esa playlist, con aviso y «Deshacer». */
    val removeFromPlaylist: (playlist: MusicCollection.UserPlaylist, song: Song) -> Unit,
    /** Aviso abajo, con «Deshacer» si se da cómo. */
    val notify: (text: String, undo: (() -> Unit)?) -> Unit,
    val back: () -> Unit,
    /** "Tu resumen" (estadísticas tipo Wrapped). */
    val openStats: () -> Unit = {},
    val openAlarms: () -> Unit = {},
    val openPcRemote: () -> Unit = {},
    /** Blend: playlists que mezclan tus gustos con los de un amigo. */
    val openBlend: () -> Unit = {},
    val openTasting: () -> Unit = {},
    val openQuiz: (com.example.mussicbrave.Quiz.From?) -> Unit = {},
    val playBest: (List<Song>, String) -> Unit = { _, _ -> },
    /** Tus amigos, o uno de ellos. */
    val openFriends: (com.example.mussicbrave.Friends.Friend?) -> Unit = {},
    /** Jam: una cola entre todos, con votos. */
    val openJam: () -> Unit = {},
    /** Hacer lo que se ha pedido hablando. */
    val obey: (List<String>) -> Unit = {},
    /** Crear una playlist inteligente (null) o cambiar sus reglas. */
    val editSmart: (com.example.mussicbrave.Smart.Rule?) -> Unit = {},
    val showFolderOptions: (com.example.mussicbrave.Folders.Folder) -> Unit = {},
    /** Elegir qué playlists van dentro. */
    val fillFolder: (com.example.mussicbrave.Folders.Folder) -> Unit = {},
    /** Importar la playlist de ese enlace. */
    val importLink: (String) -> Unit = {}
)
