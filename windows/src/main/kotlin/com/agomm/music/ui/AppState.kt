package com.agomm.music.ui

import androidx.compose.ui.focus.onFocusChanged

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.agomm.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed class Screen {
    data object Home : Screen()
    data object Search : Screen()
    data object Liked : Screen()
    data object Link : Screen()
    data object Settings : Screen()
    data class PlaylistView(val id: Long) : Screen()
    data class CuratedView(val key: String) : Screen()
    data class SharedView(val id: String, val key: String?) : Screen()
    data object Downloads : Screen()
    /** Una playlist que se llena sola. */
    data class SmartView(val id: String) : Screen()
    data object History : Screen()
    /** Tus archivos de música ([com.agomm.music.LocalMusic]). */
    data object Files : Screen()
    data object Stats : Screen()
    data object Year : Screen()
    data object Jam : Screen()
    data object Blend : Screen()
    data object Friends : Screen()
    data object Podcasts : Screen()
    data object Radio : Screen()
    data class Show(val podcast: com.agomm.music.Podcast) : Screen()
    data class ArtistView(val channelId: String, val name: String) : Screen()
    data class AlbumView(val browseId: String, val title: String, val cover: String?, val artist: String) : Screen()
    data class ArtistSongs(val channelId: String, val name: String) : Screen()
    /** Lo que tienes de un artista. */
    data class ArtistMine(val name: String) : Screen()
    /** «Otras versiones» de una canción. */
    data class VersionsView(val found: com.agomm.music.Versions.Found) : Screen()
    data class GenreView(val title: String, val query: String, val color: Long) : Screen()
}

enum class SidePanel { None, Lyrics, Queue }

/** Navegación (con atrás/adelante como en Spotify) y avisos breves. */
object Nav {
    /** Lo que se está compartiendo (ShareDialog). */
    var share by mutableStateOf<ToShare?>(null)
    var lyric by mutableStateOf<LyricBit?>(null)
    /** Lo último que se ha buscado en «Pódcasts». */
    var podcastQuery = ""
    /** Código de un Jam abierto desde un enlace. */
    var jamCode by mutableStateOf<String?>(null)
    /** El código de un Blend al que te han invitado, y el amigo a quien mandarle uno nada más abrir la pantalla. */
    var blendCode by mutableStateOf<String?>(null)
    var blendWith by mutableStateOf<com.agomm.music.Friends.Person?>(null)
    /** El @usuario de un enlace de amigo, y el amigo que hay que enseñar. */
    var friendLink by mutableStateOf<String?>(null)
    var friendOpen: Long? = null
    /** El año que se ha elegido en «Tu resumen» (null = el que toca). */
    var year: Int? = null
    internal var yearPage = 0 // solo en las pruebas
    /** Pantalla completa: videoclip en lugar de la portada (modo vídeo). */
    var videoMode by mutableStateOf(false)
    private val back = ArrayDeque<Screen>()
    private val forward = ArrayDeque<Screen>()
    var screen by mutableStateOf<Screen>(Screen.Home)
        private set
    var canBack by mutableStateOf(false)
        private set
    var canForward by mutableStateOf(false)
        private set
    var side by mutableStateOf(SidePanel.None)
    var textFocused = false
    private var writing: Any? = null
    /** [field] empieza o deja de escribirse. Al cerrarse un cuadro con el cursor dentro nadie avisa: lo hace [typing]. */
    fun typing(field: Any, on: Boolean) { if (on) { writing = field; textFocused = true } else if (writing === field) { writing = null; textFocused = false } }
    var searchQuery = ""
    var nowPlaying by mutableStateOf(false)
    var miniPlayer by mutableStateOf(false)
    var nowPlayingTab by mutableStateOf(0)
    var importLink: String? = null
    /** Enlace pegado en el buscador: se deja puesto, pero lo empiezas tú. */
    var pastedLink: String? = null
    var showSwitcher by mutableStateOf(false)
    /** La ventana es estrecha y hay un panel abierto: la biblioteca se encoge sola para que la lista se lea. */
    var tight by mutableStateOf(false)
    val slim: Boolean get() = sidebarCollapsed || tight
    /** Barra lateral plegada (solo iconos y portadas). */
    var sidebarCollapsed by mutableStateOf(java.util.prefs.Preferences.userRoot().node("agommmusic").getBoolean("sidebar_collapsed", false))
    fun toggleSidebar() {
        if (tight) { side = SidePanel.None; if (!sidebarCollapsed) return } // para abrirla hace falta el sitio del panel
        sidebarCollapsed = !sidebarCollapsed
        java.util.prefs.Preferences.userRoot().node("agommmusic").putBoolean("sidebar_collapsed", sidebarCollapsed)
    }
    /** Las carpetas de playlists que están desplegadas en la barra. */
    var openFolders by mutableStateOf(java.util.prefs.Preferences.userRoot().node("agommmusic").get("open_folders", "").split(" ").filter { it.isNotEmpty() }.toSet())
        private set
    fun toggleFolder(id: String) {
        openFolders = if (id in openFolders) openFolders - id else (openFolders + id).toList().takeLast(100).toSet()
        java.util.prefs.Preferences.userRoot().node("agommmusic").put("open_folders", openFolders.joinToString(" "))
    }
    var switcherQuery = ""
    /** El apartado abierto en Ajustes. */
    var settingsPage by mutableStateOf(SettingsPage.ACCOUNT)
    /** Lo que se está buscando en Ajustes. */
    var settingsFind by mutableStateOf("")
    var showShortcuts by mutableStateOf(false)
    var showImport by mutableStateOf(false)
    var showSpotifyAccount by mutableStateOf(false)
    var spotifyHistory by mutableStateOf(false)
    var showYtAccount by mutableStateOf(false)
    var showEqualizer by mutableStateOf(false)
    var libraryFilter by mutableStateOf(0) // 0 playlists, 1 artistas, 2 álbumes

    fun go(s: Screen) {
        if (s == screen) return
        back.addLast(screen)
        forward.clear(); Places.forget(s)
        screen = s
        update()
    }

    fun back() {
        val s = back.removeLastOrNull() ?: return
        forward.addLast(screen)
        screen = s
        update()
    }

    fun forward() {
        val s = forward.removeLastOrNull() ?: return
        back.addLast(screen)
        screen = s
        update()
    }

    private fun update() {
        canBack = back.isNotEmpty()
        canForward = forward.isNotEmpty()
    }

    fun toggleSide(p: SidePanel) {
        side = if (side == p) SidePanel.None else p
    }

    // ------------------------------------------------------------------ Avisos

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var toastJob: Job? = null
    var toast by mutableStateOf<String?>(null)
        private set

    /** «Deshacer», mientras se ve el aviso. */
    var undo by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** Lo que pone el botón. */
    var undoLabel by mutableStateOf("")
        private set

    /** Cambia con cada aviso. */
    var toastTurn by mutableStateOf(0)
        private set

    fun toast(text: String, onUndo: (() -> Unit)? = null) = offer(text, com.agomm.music.tr("Deshacer"), onUndo = onUndo)

    /** Un aviso con otro botón: [label]. [ms]: lo que se ve. */
    fun offer(text: String, label: String, ms: Long = 5_500, onUndo: (() -> Unit)?) {
        toastJob?.cancel()
        toastTurn++
        undoLabel = label
        toast = text
        undo = onUndo
        toastJob = scope.launch {
            delay(if (onUndo != null) ms else 2600)
            toast = null
        }
    }

    /** Lo del botón del aviso, si se está viendo (también con Ctrl + Z). */
    fun doUndo(): Boolean {
        val go = undo.takeIf { toast != null } ?: return false
        val label = undoLabel; go()
        toast(if (label == com.agomm.music.tr("Deshacer")) com.agomm.music.tr("Deshecho") else com.agomm.music.tr("Hecho"))
        return true
    }

    // Diálogo "Añadir a playlist"
    var addToPlaylist by mutableStateOf<List<Song>?>(null)
    /** «Tu historia con esta canción». */
    /** Las playlists borradas hace poco. */
    var trash by mutableStateOf(false)
    /** «Descubre deslizando». */
    var tasting by mutableStateOf(false)
    /** «Adivina la canción». */
    var quiz by mutableStateOf(false)
    /** Con las canciones de una lista, en vez de con todas. */
    var quizFrom by mutableStateOf<com.agomm.music.Quiz.From?>(null)
    var story by mutableStateOf<Song?>(null)
    /** «Quién la hizo». */
    var credits by mutableStateOf<Song?>(null)
    /** «De qué va» un episodio. */
    var about by mutableStateOf<Song?>(null)
    /** «Esta lista en números»: su nombre y sus canciones. */
    var numbers by mutableStateOf<Pair<String, List<Song>>?>(null)
    /** Practicar la que suena, y los momentos guardados. */
    var practice by mutableStateOf(false)
    /** La playlist inteligente que se está creando o cambiando. */
    var smart by mutableStateOf<com.agomm.music.Smart.Rule?>(null)
    var moments by mutableStateOf(false)

    /** Canciones que se están eligiendo en una lista. */
    val pick = com.agomm.music.SongPick()
    /** Las que se ven en esa pantalla, para Ctrl+A. */
    var pickAll: (() -> Unit)? = null
}

/** En todo campo de texto: mientras se escribe en él, el espacio y los demás atajos son letras. */
@androidx.compose.runtime.Composable
internal fun androidx.compose.ui.Modifier.typing(): androidx.compose.ui.Modifier {
    val field = androidx.compose.runtime.remember { Any() }
    androidx.compose.runtime.DisposableEffect(field) { onDispose { Nav.typing(field, false) } }
    return this.then(androidx.compose.ui.Modifier.onFocus(field))
}
private fun androidx.compose.ui.Modifier.onFocus(field: Any) = onFocusChanged { Nav.typing(field, it.isFocused) }
