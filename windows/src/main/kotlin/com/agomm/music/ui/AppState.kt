package com.agomm.music.ui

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
    data object History : Screen()
    data object Stats : Screen()
    data object Year : Screen()
    data object Jam : Screen()
    data class ArtistView(val channelId: String, val name: String) : Screen()
    data class AlbumView(val browseId: String, val title: String, val cover: String?, val artist: String) : Screen()
    data class ArtistSongs(val channelId: String, val name: String) : Screen()
}

enum class SidePanel { None, Lyrics, Queue }

/** Navegación (con atrás/adelante como en Spotify) y avisos breves. */
object Nav {
    /** Lo que se está compartiendo (ShareDialog). */
    var share by mutableStateOf<ToShare?>(null)
    /** Código de un Jam abierto desde un enlace. */
    var jamCode by mutableStateOf<String?>(null)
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
    var searchQuery = ""
    var nowPlaying by mutableStateOf(false)
    var miniPlayer by mutableStateOf(false)
    var nowPlayingTab by mutableStateOf(0)
    var importLink: String? = null
    var showSwitcher by mutableStateOf(false)
    /** Barra lateral plegada (solo iconos y portadas). */
    var sidebarCollapsed by mutableStateOf(java.util.prefs.Preferences.userRoot().node("agommmusic").getBoolean("sidebar_collapsed", false))
    fun toggleSidebar() {
        sidebarCollapsed = !sidebarCollapsed
        java.util.prefs.Preferences.userRoot().node("agommmusic").putBoolean("sidebar_collapsed", sidebarCollapsed)
    }
    var switcherQuery = ""
    var showShortcuts by mutableStateOf(false)
    var showImport by mutableStateOf(false)
    var showSpotifyAccount by mutableStateOf(false)
    var showYtAccount by mutableStateOf(false)
    var showEqualizer by mutableStateOf(false)
    var libraryFilter by mutableStateOf(0) // 0 playlists, 1 artistas

    fun go(s: Screen) {
        if (s == screen) return
        back.addLast(screen)
        forward.clear()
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

    fun toast(text: String) {
        toastJob?.cancel()
        toast = text
        toastJob = scope.launch {
            delay(2600)
            toast = null
        }
    }

    // Diálogo "Añadir a playlist"
    var addToPlaylist by mutableStateOf<Song?>(null)
}
