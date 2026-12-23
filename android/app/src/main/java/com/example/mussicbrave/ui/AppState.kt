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
    var covers by mutableStateOf<Map<Long, List<String>>>(emptyMap())
        private set
    var version by mutableIntStateOf(0)
        private set

    init {
        refresh()
    }

    fun refresh() {
        playlists = db.getAllPlaylists()
        liked = db.getLikedSongs()
        history = db.getRecentHistory(30)
        likedIds = liked.map { it.id }.toSet()
        val allCovers = db.getPlaylistCovers()
        covers = playlists.associate { p -> p.id to allCovers[p.id].orEmpty() }
        version++
        // Que Android Auto también vea los cambios (me gusta, playlists, recientes)
        PlaybackEvents.notifyCarLibraryChanged()
        // …y el PC vinculado (AgommMusic para Windows)
        val sig = playlists.hashCode() * 31 + likedIds.hashCode() + allCovers.hashCode() * 17 + db.getAllPlaylistSongs().hashCode()
        com.example.mussicbrave.PcLink.notifyChanged(minor = sig == lastSig)
        lastSig = sig
    }

    private var lastSig = 0

    fun isLiked(songId: String) = songId in likedIds

    fun toggleLike(song: Song): Boolean {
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

    fun deletePlaylist(id: Long) {
        db.deletePlaylist(id)
        refresh()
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

    /** Añade varias canciones a una playlist, saltándose las que ya tiene. Devuelve cuántas se añadieron. */
    fun addSongsToPlaylist(playlistId: Long, songs: List<Song>): Int {
        val existing = db.getSongsForPlaylist(playlistId).map { it.id }.toSet()
        val toAdd = songs.distinctBy { it.id }.filter { it.id !in existing }
        if (toAdd.isNotEmpty()) db.addSongsToPlaylist(playlistId, toAdd)
        refresh()
        return toAdd.size
    }

    fun removeFromPlaylist(playlistId: Long, songId: String) {
        db.removeSongFromPlaylist(playlistId, songId)
        refresh()
    }

    fun songsOf(playlistId: Long): List<Song> = db.getSongsForPlaylist(playlistId)

    fun reorderPlaylist(playlistId: Long, songs: List<Song>) {
        db.reorderPlaylist(playlistId, songs)
        refresh()
    }

    /** "No me interesa": la canción deja de salir en recomendaciones, mixes y autoplay. */
    fun hideSong(song: Song) {
        db.hide(PlaylistDatabaseHelper.HIDDEN_SONG, song.id, song.title)
        TasteEngine.invalidateProfile()
    }

    /** "No me interesa este artista". */
    fun hideArtist(artist: String) {
        db.hide(PlaylistDatabaseHelper.HIDDEN_ARTIST, TasteEngine.artistKey(artist), primaryArtist(artist))
        TasteEngine.invalidateProfile()
    }
}

class SearchState(context: android.content.Context) {
    private val prefs = context.getSharedPreferences("search", android.content.Context.MODE_PRIVATE)

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Song>>(emptyList())
    var artist by mutableStateOf<ArtistSummary?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var playlists by mutableStateOf<List<com.example.mussicbrave.AlbumInfo>>(emptyList())
    var isLoading by mutableStateOf(false)
    var lastQuery by mutableStateOf("")

    /** Búsquedas recientes (las más nuevas primero). */
    var recent by mutableStateOf(
        prefs.getString("recent", null)?.split("\n")?.filter { it.isNotBlank() }.orEmpty()
    )
        private set

    fun addRecent(text: String) {
        val q = text.trim()
        if (q.length < 2) return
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
    var message by mutableStateOf<String?>(null)
        private set
    var id by mutableIntStateOf(0)
        private set

    fun show(text: String) {
        message = text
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
    val back: () -> Unit,
    /** "Tu resumen" (estadísticas tipo Wrapped). */
    val openStats: () -> Unit = {},
    val openAlarms: () -> Unit = {},
    val openPcRemote: () -> Unit = {},
    /** Blend: playlists que mezclan tus gustos con los de un amigo. */
    val openBlend: () -> Unit = {},
    /** Jam: una cola entre todos, con votos. */
    val openJam: () -> Unit = {}
)
