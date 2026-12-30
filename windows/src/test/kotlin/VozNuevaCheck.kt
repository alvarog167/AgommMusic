import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Lo nuevo del asistente del PC, escribiéndole las frases: momentos, trozos, velocidad y preguntas de tu biblioteca. Con música de verdad, sin volumen. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, more: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + "   " + more); if (!yes) bad++ }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true); putBoolean("voice", true); putBoolean("voice_talks", false) }
    YouTubeMusic.init(AppDirs.data)
    val rick = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", ""); val aha = Song("djV11Xbc914", "Take On Me", "a-ha", "")
    val now = System.currentTimeMillis(); val day = 86_400_000L
    File(AppDirs.data, "plays.jsonl").apply { parentFile.mkdirs() }.writeText(listOf(rick to 400 * day, rick to 40 * day, rick to 9 * day, aha to 3 * day, aha to 2 * day, aha to 3_600_000L, aha to 1_800_000L).joinToString("") { (s, ago) -> s.toJson().put("at", now - ago).put("ms", 200_000).put("dur", 210_000).toString() + "\n" })
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); val p = LibraryStore.createPlaylist("Ochenteras"); LibraryStore.addManyToPlaylist(p, listOf(rick, aha)); LibraryStore.createPlaylist("Verano"); LibraryStore.toggleLike(aha) }
    fun say(t: String) = runBlocking { withContext(Dispatchers.Main) { withTimeout(20_000) { VoiceOrders.obey(listOf(t)) } } }.let { it.say.ifEmpty { it.show } }
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    fun ask(t: String, want: String) = say(t).let { ok(t, want in it, "→ $it") }
    ask("cuántas veces he escuchado esta canción", "no suena nada")
    ask("cuántas playlists tengo", "Tienes 2 playlists: «"); ask("cuántos me gusta tengo", "Tienes una canción")
    ask("cuál es mi canción más escuchada", "«Take On Me», de a-ha"); ask("cuál es el artista que más he escuchado este año", "a-ha"); ask("cuántos minutos he escuchado", "min de música en total")
    ask("cuántas veces he escuchado a Rick Astley", "3 veces")
    invokeAndWait { Player.play(listOf(rick, aha), 0, "Ochenteras") }
    ok("suena", until(30) { Player.isPlaying && !Player.isLoading && Player.positionMs > 300 })
    ask("cuántas veces he escuchado esta canción", "3 veces"); ask("cuándo la escuché por primera vez", "por primera vez el"); ask("cuánto hace que no la escucho", "La última vez fue el")
    ask("está en mis me gusta", "No, no está"); ask("en qué playlist está", "«Ochenteras»"); ask("cuántas canciones quedan en la cola", "Queda una"); ask("cuánto dura la playlist Ochenteras", ", dura "); ask("de qué disco es", "disco «"); ask("de qué año es", "Es de 19")
    ask("guarda este álbum", "Guardado: «"); ok("el álbum", Discs.all.singleOrNull().let { it != null && !it.isList && it.cover != null }, Discs.all); ask("guárdame el disco", "ya estaba")
    invokeAndWait { Player.seek(60_000) }; until(5) { Player.positionMs > 60_500 }
    ask("guarda este momento", "Momento guardado"); ok("queda guardado", Moments.of(rick.id).singleOrNull()?.ms in 60_000L..64_000L, Moments.all().map { it.ms })
    ask("qué nota tiene", "No has apuntado"); ask("apunta que me la enseñó Marcos y me encantó", "Apuntado"); ok("la nota", Notes.of(rick.id) == "Me la enseñó Marcos y me encantó", Notes.of(rick.id))
    ask("léeme la nota", "Marcos"); ask("quita la nota", "Nota quitada"); ok("sin nota", Notes.of(rick.id) == null); ask("súbele el tono", "en el móvil")
    ask("repite los últimos 10 segundos", "Se repite este trozo"); ok("el trozo", Practice.state.value.let { it != null && it.to - it.from == 10_000L }, Practice.state.value)
    ok("vuelve al principio del trozo", until(4) { Player.positionMs in 49_000L..56_000L }, Player.positionMs)
    ask("deja de repetir", "Ya no se repite"); ok("y se quita", !Practice.looping)
    ask("ponla más lenta", "0,75"); ok("va más lenta", Practice.speedOf(rick.id) == .75f); ask("velocidad normal", "1"); ok("y normal", Practice.state.value == null)
    ask("siguiente", ""); ok("suena la otra", until(20) { Player.current?.id == aha.id && Player.isPlaying && !Player.isLoading })
    ask("está en mis me gusta", "Sí, está"); ask("pon mi momento de Never Gonna Give You Up", "Never Gonna"); ok("suena desde ahí", until(20) { Player.current?.id == rick.id && !Player.isLoading && Player.positionMs in 60_000L..66_000L }, Player.positionMs)
    ask("vuelve a lo que sonaba", "Ochenteras"); ok("vuelve", until(20) { Player.current?.id == aha.id && Player.queue.size == 2 }, Player.queueSource)
    ask("pon solo los estribillos de Ochenteras", "estribillo"); ok("solo estribillos", until(20) { Best.on && Player.current?.id == rick.id && Player.isPlaying && !Player.isLoading && Player.positionMs > 20_000 }, Player.positionMs)
    invokeAndWait { Player.seek(5_000) }; until(5) { Player.positionMs in 4_900L..9_000L }
    ask("que suenen enteras", "enteras"); ok("y enteras", !Best.on); ask("ve al estribillo", "Por el estribillo"); ok("va al estribillo", until(8) { Player.positionMs > 20_000 }, Player.positionMs)
    runBlocking { LyricsRepository.lyricsFor(aha, 226f) }; ask("pon la que dice today is another day to find you", "Take On Me")
    say("enséñame mis momentos"); ok("abre los momentos", Nav.moments); say("abre el historial"); ok("abre el historial", Nav.screen == Screen.History)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
