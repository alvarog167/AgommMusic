import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * El asistente del PC, sin micrófono y en silencio: lo que hace con cada frase y, con archivos de voz (v0.wav «pon música de
 * Quevedo», v2.wav «siguiente canción», v3.wav «sube el volumen»), el camino entero. Uso: VozCheckKt <carpeta de los wav y los
 * PNG>, con AGOMM_TEST=1, LOCALAPPDATA temporal y -Djava.util.prefs.PreferencesFactory=MemoryPrefs. Necesita internet.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    val dir = args[0]; var bad = 0
    fun ok(name: String, yes: Boolean, more: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + "   " + more); if (!yes) bad++ }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true); putFloat("volume", 0f); putBoolean("voice", true); putBoolean("voice_talks", false) }
    fun put(name: String, v: Any) = Account::class.java.getDeclaredField(name).apply { isAccessible = true }.set(Account, v)
    put("token", "1".repeat(64))
    Account::class.java.methods.plus(Account::class.java.declaredMethods).first { it.name == "setEmail" }.apply { isAccessible = true }.invoke(Account, "prueba@test.es")
    YouTubeMusic.init(AppDirs.data)
    fun song(i: Int) = Song("cancion$i", "Canción $i", "Artista $i", "")
    invokeAndWait {
        Player.init()
        val gym = LibraryStore.createPlaylist("Tecno Gym"); LibraryStore.addManyToPlaylist(gym, (1..5).map(::song))
        LibraryStore.createPlaylist("Verano"); LibraryStore.toggleLike(Song("quedate00001", "Quédate", "Quevedo", ""))
    }
    fun say(vararg t: String) = runBlocking { withContext(Dispatchers.Main) { withTimeout(25_000) { VoiceOrders.obey(t.toList()) } } }
    fun names(p: String) = LibraryStore.playlists.first { it.name == p }.songs.map { it.title }

    say("pon la playlist techno gym").let { ok("una playlist tuya", Player.queueSource == "Tecno Gym" && Player.queue.size == 5, it.show) }
    say("guarda la cola en una playlist llamada Domingo").let { ok("guardar la cola", names("Domingo").size == 5, it.say) }
    say("deshaz eso").let { ok("y deshacerlo", LibraryStore.playlists.none { l -> l.name == "Domingo" }, it.show) }
    say("guarda mis más escuchadas").let { ok("sin escuchas, lo dice", LibraryStore.playlists.size == 2, it.say) }
    say("siguiente canción").let { ok("siguiente", Player.index == 1) }
    say("quién canta esto").let { ok("quién canta", "Artista 2" in it.say, it.say) }
    say("me gusta esta canción").let { ok("me gusta", LibraryStore.isLiked("cancion2"), it.show) }
    say("deshaz eso").let { ok("deshacer", !LibraryStore.isLiked("cancion2"), it.show) }
    say("añádela a Verano").let { ok("añadir a una playlist", names("Verano") == listOf("Canción 2"), it.say) }
    say("añádela a una playlist").let { ok("pregunta a cuál", it.again, it.say) }
    say("Fiesta en casa").let { ok("no la tienes: ofrece crearla", it.again && LibraryStore.playlists.size == 2, it.say) }
    say("sí").let { ok("y la crea", names("Fiesta en casa") == listOf("Canción 2"), it.say) }
    say("borra la playlist Fiesta en casa").let { ok("antes de borrar, pregunta", it.again && LibraryStore.playlists.size == 3, it.say) }
    say("no").let { ok("y con «no», se queda", LibraryStore.playlists.size == 3, it.show) }
    say("quítala de Verano").let { ok("quitar de una playlist", names("Verano").isEmpty(), it.say) }
    say("para la música en 20 minutos").let { ok("temporizador", SleepTimer.active, it.say) }
    say("quita el temporizador").let { ok("sin temporizador", !SleepTimer.active, it.say) }
    say("baja el volumen al veinte por ciento").let { ok("volumen", Math.round(Player.volume * 100) == 20, it.show) }; Player.changeVolume(0f)
    say("repite esta canción").let { ok("repetir", Player.repeat == Player.Repeat.ONE, it.show) }; say("quita la repetición")
    say("Bajar el volumen", "sube el volumen").let { ok("volumen a cero no baja más", Player.volume == 0f, it.show) }
    say("pon una alarma a las ocho").let { ok("lo que no sabe, lo dice", !it.ok, it.say) }
    say("abre la cola").let { ok("abrir la cola", Nav.side == SidePanel.Queue) }; Nav.side = SidePanel.None
    say("pon Quédate").let { ok("una canción tuya", Player.current?.id == "quedate00001", it.show) }
    say("pon música de Estopa").let { ok("un artista de fuera", Player.queue.size > 3 && "Estopa" in Player.current!!.artist, it.show) }
    say("pon algo tranquilo para estudiar").let { ok("música para un momento", it.ok && Player.queue.size > 5, "${it.show} ${it.say} · ${Voice.orders("pon algo tranquilo para estudiar")[0].ask}") }
    say("pon el disco Motomami de Rosalía").let { ok("un disco", Player.queueSource.uppercase().startsWith("MOTOMAMI"), it.show + " de " + runBlocking { YouTubeMusic.searchAlbums("motomami rosalia").map { r -> r.title to YouTubeMusic.albumArtists[r.browseId] } }) }

    say("pon a velocidad uno y medio").let { ok("la velocidad de una canción no es la de los pódcasts", it.ok && Podcasts.speed == 1f, it.say) }; say("velocidad normal")
    say("pon el pódcast La Ruina").let { ok("un pódcast", Podcasts.isEpisode(Player.current?.id), it.show + it.say) }
    say("pon la velocidad a uno y medio").let { ok("más rápido", Podcasts.speed == 1.5f, it.show + it.say) }
    fun at(): Long { var ms = 0L; invokeAndWait { ms = Player.positionMs }; return ms }
    val until = System.currentTimeMillis() + 25_000; while (System.currentTimeMillis() < until && at() < 600) Thread.sleep(100)
    val a0 = at(); val n0 = System.nanoTime(); Thread.sleep(6000); val x = (at() - a0) / ((System.nanoTime() - n0) / 1e6)
    ok("y suena más rápido", x in 1.35..1.65, "x%.2f".format(x)); say("deshaz eso").let { ok("deshacer la velocidad", Podcasts.speed == 1f, it.show) }

    // El camino entero, con la voz de los archivos
    fun speak(n: Int, until: () -> Boolean): Boolean {
        Assistant.wav = "$dir/v$n.wav"; invokeAndWait { Assistant.press() }
        val end = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < end) { var r = false; invokeAndWait { r = until() }; if (r) return true; Thread.sleep(20) }
        return false
    }
    ok("de viva voz: pon música de Quevedo", speak(0) { Assistant.state == Assistant.State.ANSWER && "Quevedo" in Player.queueSource }, Assistant.heard + " → " + Assistant.answer)
    val at = Player.index
    ok("de viva voz: siguiente canción", speak(2) { Player.index == at + 1 }, Assistant.heard)
    ok("de viva voz: sube el volumen", speak(3) { Player.volume > 0f }, Assistant.heard); Player.changeVolume(0f)
    Thread.sleep(4000)

    val t0 = System.nanoTime(); lateinit var scene: ImageComposeScene
    fun shot(name: String, ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(dir, "$name.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    invokeAndWait {
        Nav.go(Screen.Settings); Nav.settingsPage = SettingsPage.VOICE
        scene = ImageComposeScene(1200, 700, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    Assistant.wav = "$dir/v0.wav"; invokeAndWait { Assistant.press() }; shot("pc-voz", 2600)
    invokeAndWait { Assistant.quit(); if (Player.isPlaying) Player.toggle() }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
