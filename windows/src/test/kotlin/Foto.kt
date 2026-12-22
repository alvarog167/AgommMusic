import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences

private var suelta by mutableStateOf("")

/**
 * Fotos de la propia ventana, fuera de la pantalla y en silencio. FotoKt "<id,título,artista;…>" "<pasos>".
 * Pasos separados por «;»: seg=30 · video · cancion · ampliar · cerrar · tab=1 · lado=letra · ir=buscar · espera=2000 · raton · foto=ruta.png · cpu
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").let { p -> p.putInt("whats_new", 9999); p.putBoolean("spotify_offer_shown", true) }
    YouTubeMusic.init(AppDirs.base); Player.init(); Player.toggleMute()
    val songs = args[0].split(';').filter { it.isNotBlank() }.map { it.split(',').let { (id, t, a) -> Song(id, t, a, cover("$t $a", id).orEmpty()) } }
    val os = java.lang.management.ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    application { CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides WindowExceptionHandlerFactory { _ -> WindowExceptionHandler { e -> println("FALLO $e"); e.stackTrace.filter { "agomm" in it.className }.take(5).forEach { println("   $it") }; Runtime.getRuntime().halt(1) } }) {
        Window(onCloseRequest = ::exitApplication, focusable = false, state = rememberWindowState(width = 1320.dp, height = 860.dp, position = WindowPosition((-6000).dp, 100.dp)), title = "Prueba fotos") {
            
            AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { when (suelta) { "entrar" -> AccountGate(); "mini" -> Box(Modifier.padding(60.dp).size(400.dp, 150.dp)) { MiniPlayer {} }; else -> App() } } } } }
            LaunchedEffect(Unit) {
                if (songs.isNotEmpty()) { Player.play(songs); withTimeoutOrNull(15_000) { while (Player.isLoading || Player.positionMs < 200) delay(50) } }
                for (step in args[1].split(';')) {
                    val (k, v) = step.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                    when (k) {
                        "seg" -> Player.seek((v.toDouble() * 1000).toLong()); "video" -> Nav.videoMode = true; "cancion" -> { Nav.videoMode = false; Player.useSong() }
                        "ampliar" -> Nav.nowPlaying = true; "cerrar" -> Nav.nowPlaying = false; "tab" -> Nav.nowPlayingTab = v.toInt(); "pausa" -> Player.toggle(); "siguiente" -> Player.next()
                        "lado" -> Nav.side = if (v == "letra") SidePanel.Lyrics else SidePanel.Queue
                        "ir" -> Nav.go(when (v) { "buscar" -> Screen.Search; "ajustes" -> Screen.Settings; "gustos" -> Screen.Liked; "resumen" -> Screen.Stats; "historial" -> Screen.History; "movil" -> Screen.Link; "descargas" -> Screen.Downloads; else -> Screen.Home })
                        "mixes" -> { Recommender.start(); withTimeoutOrNull(25_000) { while (Recommender.mixes.isEmpty() || Recommender.loading) delay(100) }; println("mixes: ${Recommender.mixes.size}") }
                        "mix" -> Nav.go(Screen.CuratedView(Recommender.mixes[v.toInt()].key)); "lista" -> Nav.go(Screen.PlaylistView(LibraryStore.playlists[v.toInt()].id))
                        "artista" -> openArtist(v); "plegar" -> Nav.toggleSidebar(); "eq" -> Nav.showEqualizer = !Nav.showEqualizer; "atajos" -> Nav.showShortcuts = !Nav.showShortcuts; "importar" -> Nav.showImport = !Nav.showImport
                        "rapido" -> { Nav.switcherQuery = v; Nav.showSwitcher = !Nav.showSwitcher }; "spotify" -> Nav.showSpotifyAccount = !Nav.showSpotifyAccount; "ano" -> Nav.go(Screen.Year); "licencias" -> Legal.showLicenses = !Legal.showLicenses
                        "medida" -> v.split('x').let { window.setSize(it[0].toInt(), it[1].toInt()) }
                        // Ratón de mentira, solo dentro de esta ventana
                        "raton", "clic", "derecho" -> { val (x, y) = v.split(',').map { it.toInt() }; mouse(window, x, y, k) }
                        "escribe" -> v.forEach { c -> val t = javax.swing.SwingUtilities.getDeepestComponentAt(window.contentPane, 600, 400); t.dispatchEvent(java.awt.event.KeyEvent(t, java.awt.event.KeyEvent.KEY_TYPED, System.currentTimeMillis(), 0, 0, c)); delay(40) }
                        "sola" -> suelta = v; "novedades" -> { Preferences.userRoot().node("agommmusic").putInt("whats_new", 0); suelta = "mini"; delay(200); suelta = "" }
                        "espera" -> delay(v.toLong())
                        "cpu" -> { val a = os.processCpuTime; val t = System.nanoTime(); delay(6000); println("CPU $v ${"%.0f".format((os.processCpuTime - a) * 100.0 / (System.nanoTime() - t))} % de un núcleo · ${(os.committedVirtualMemorySize shr 20)} MB reservados") }
                        "foto" -> { photo(window, File(v)); println("foto ${File(v).name} en ${Player.positionMs / 1000.0}") }
                    }
                }
                Runtime.getRuntime().halt(0)
            }
        }
    } }
}
private fun cover(q: String, id: String) = runBlocking { runCatching { YouTubeMusic.searchSongs(q, 5).let { r -> r.firstOrNull { it.song.id == id } ?: r.first() }.song.thumbnailUrl }.getOrNull() }

private suspend fun mouse(w: java.awt.Window, x: Int, y: Int, kind: String) {
    val root = (w as javax.swing.JFrame).contentPane; val t = javax.swing.SwingUtilities.getDeepestComponentAt(root, x, y); val p = javax.swing.SwingUtilities.convertPoint(root, x, y, t)
    val b = if (kind == "derecho") java.awt.event.MouseEvent.BUTTON3 else java.awt.event.MouseEvent.BUTTON1
    val mask = if (kind == "derecho") java.awt.event.InputEvent.BUTTON3_DOWN_MASK else java.awt.event.InputEvent.BUTTON1_DOWN_MASK
    fun send(id: Int, m: Int, btn: Int) = t.dispatchEvent(java.awt.event.MouseEvent(t, id, System.currentTimeMillis(), m, p.x, p.y, 1, false, btn))
    send(java.awt.event.MouseEvent.MOUSE_MOVED, 0, 0); delay(60)
    if (kind != "raton") { send(java.awt.event.MouseEvent.MOUSE_PRESSED, mask, b); delay(60); send(java.awt.event.MouseEvent.MOUSE_RELEASED, 0, b) }
}
