import com.agomm.music.*
import kotlinx.coroutines.*
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La radio pedida por voz en el PC, escribiéndole las frases. Con internet de verdad y sin volumen. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, more: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + "   " + more); if (!yes) bad++ }
    YouTubeMusic.init(AppDirs.data); Stations.init(java.io.File(AppDirs.data, "radio.json"))
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); LibraryStore.createPlaylist("Verano") }
    fun say(t: String) = runBlocking { withContext(Dispatchers.Main) { withTimeout(30_000) { VoiceOrders.obey(listOf(t)) } } }.let { it.say.ifEmpty { it.show } }
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); if (f()) return true; Thread.sleep(20) }; return f() }
    fun ask(t: String, want: String) = say(t).let { ok(t, want in it, "→ $it") }
    fun on(name: String) = ok("suena $name", until(25) { Stations.known(Player.current?.id)?.name?.contains(name, true) == true && Player.isPlaying && !Player.isLoading }, Stations.known(Player.current?.id)?.name)
    ask("pon la radio", "¿Qué emisora quieres?"); ask("Cadena Dial", "Dial"); on("Dial")
    ask("pon la radio los cuarenta", "40"); on("40")
    // En los anuncios no lo dicen: se prueba con otra hasta que una lo diga
    for (n in listOf("", "Cadena 100", "KEXP", "SomaFM Groove Salad", "LOS40 Classic")) { if (n.isNotEmpty()) say("pon la emisora $n"); if (until(14) { Stations.now != null }) break }
    ok("dice qué suena", Stations.now != null, Stations.now?.text)
    val now = Stations.now
    if (now != null) {
        ask("qué canción es esta", now.title); ask("de quién es", now.artist.take(6))
        ask("me gusta esta canción", "Añadida a Tus me gusta"); ok("la canción, y no la emisora", LibraryStore.liked.size == 1 && !Stations.isOne(LibraryStore.liked[0].id), LibraryStore.liked.map { "${it.artist} – ${it.title}" })
        ask("está en mis me gusta", "Sí, está"); ask("añádela a la playlist Verano", "Verano"); ok("en la playlist", LibraryStore.playlists.first { it.name == "Verano" }.songs.size == 1)
        ok("y la radio sigue", Stations.isOne(Player.current?.id) && Player.isPlaying)
    }
    ask("más rápido", "en directo"); ask("repite esta canción", "en directo")
    ask("guarda esta emisora", "Guardada en tus emisoras"); ask("guarda esta emisora", "Ya estaba"); ok("una guardada", Stations.mine.size == 1, Stations.mine.map { it.name }); say("pon la radio Los 40"); on("40"); say("pon Cadena Dial"); on("Dial"); say("pon la radio los 40"); on("40")
    ask("pon Cadena Dial", "Dial"); on("Dial"); ask("siguiente emisora", ""); ok("cambia", until(25) { Stations.isOne(Player.current?.id) && "Dial" !in Player.current!!.title && Player.isPlaying && !Player.isLoading }, Player.current?.title); say("pon Cadena Dial"); on("Dial"); ask("pon la emisora de zzqqxxkk", "No he encontrado")
    ask("pon Radio Futura", "Radio Futura"); ok("Radio Futura es un grupo", until(25) { Player.isPlaying && !Player.isLoading } && !Stations.isOne(Player.current?.id), Player.current?.artist)
    ask("vuelve a lo que sonaba", "Radio en directo"); ok("vuelve la radio", until(25) { Stations.isOne(Player.current?.id) && Player.isPlaying && !Player.isLoading }, Player.current?.title)
    invokeAndWait { Player.toggle() }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(0)
}
