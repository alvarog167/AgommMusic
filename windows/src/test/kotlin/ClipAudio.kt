import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.agomm.music.Player
import com.agomm.music.Song
import com.agomm.music.ui.Nav
import com.agomm.music.ui.VideoSurface
import kotlinx.coroutines.delay
import java.util.prefs.AbstractPreferences
import java.util.prefs.Preferences
import java.util.prefs.PreferencesFactory

/** Ajustes solo en memoria: la prueba no toca los de la app instalada. */
class MemoryPrefs : PreferencesFactory {
    private class Node(parent: AbstractPreferences?, name: String) : AbstractPreferences(parent, name) {
        private val values = HashMap<String, String>()
        override fun putSpi(k: String, v: String) { values[k] = v }
        override fun getSpi(k: String): String? = values[k]
        override fun removeSpi(k: String) { values.remove(k) }
        override fun removeNodeSpi() {}
        override fun keysSpi() = values.keys.toTypedArray()
        override fun childrenNamesSpi() = emptyArray<String>()
        override fun childSpi(name: String): AbstractPreferences = Node(this, name)
        override fun syncSpi() {}
        override fun flushSpi() {}
    }
    private val root = Node(null, "")
    override fun userRoot(): Preferences = root
    override fun systemRoot(): Preferences = root
}

/**
 * Cambio entre el audio de la canción y el del videoclip, con el reproductor de verdad y en silencio.
 * Lanzar con LOCALAPPDATA en una carpeta temporal y -Djava.util.prefs.PreferencesFactory=MemoryPrefs.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Player.init()
    Player.toggleMute()
    val songs = listOf(Song("p_sf9DFRgBE", "Columbia", "Quevedo", ""), Song("QguqESND8pk", "Como Camarón", "Estopa", ""),
        Song("dN3y8kVNplA", "DESPECHÁ", "ROSALÍA", ""), Song("d-4hcL6S57s", "Caminando por la vida", "Melendi", ""))
    application {
        Window(onCloseRequest = ::exitApplication, focusable = false,
            state = rememberWindowState(width = 960.dp, height = 580.dp, position = androidx.compose.ui.window.WindowPosition((-4000).dp, 100.dp)), title = "Prueba audio del videoclip") {
            val song = Player.current
            if (Nav.videoMode && song != null) VideoSurface(song, Modifier.fillMaxSize())
            LaunchedEffect(Unit) {
                val field = Player::class.java.getDeclaredField("player").apply { isAccessible = true }
                fun source() = (field.get(Player) as javafx.scene.media.MediaPlayer?)?.let { it.media.source.substringAfterLast('/') + " " + it.status }
                fun state(name: String) = println("$name: ${Player.current?.title} clip=${Player.clip} archivo=${source()} seg=${Player.positionMs / 1000.0} de ${Player.durationMs / 1000} sonando=${Player.isPlaying} cargando=${Player.isLoading} error=${Player.error}")
                suspend fun until(what: String, max: Long = 15_000, ok: () -> Boolean) {
                    val t = System.currentTimeMillis(); var last = Player.positionMs; var back = 0L
                    while (!ok() && System.currentTimeMillis() - t < max) { delay(20); if (Player.positionMs < last) back = maxOf(back, last - Player.positionMs); last = Player.positionMs }
                    println("  $what: ${if (ok()) "sí" else "NO"} en ${System.currentTimeMillis() - t} ms (mayor paso atrás $back ms)")
                }
                fun sound() = !Player.isLoading && Player.positionMs > 0
                Player.play(songs); until("suena la canción") { sound() }; delay(1500)
                Player.seek(60_000); delay(2500); state("canción en 1:00")
                Nav.videoMode = true; until("audio del videoclip") { Player.clip != null }; delay(2500); state("vídeo")
                Player.toggle(); delay(1200); state("en pausa")
                Nav.videoMode = false; Player.useSong(); until("vuelve la canción en pausa") { Player.clip == null }; delay(1000); state("canción en pausa")
                Player.toggle(); delay(1500); state("sigue")
                Nav.videoMode = true; until("otra vez vídeo") { Player.clip != null }; delay(5000); state("vídeo")
                Player.next(); until("siguiente ya con su videoclip") { sound() }; delay(2500); state("siguiente")
                Player.next(); until("siguiente de igual duración") { sound() }; delay(2500); state("igual duración")
                Player.next(); until("siguiente") { sound() }; delay(3500); state("videoclip más corto")
                Nav.videoMode = false; Player.useSong(); Nav.videoMode = true; delay(8000); state("quitar y poner deprisa")
                Player.seek(Player.durationMs - 6_000); delay(3000); state("casi al final")
                Nav.videoMode = false; delay(500); Player.seek(1000); delay(800); state("cerrado el reproductor (sigue el videoclip)")
                Player.useSong(); until("canción") { Player.clip == null }; state("fin")
                exitApplication()
            }
        }
    }
    System.exit(0)
}
