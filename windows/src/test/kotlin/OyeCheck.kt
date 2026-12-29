import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * «Oye Melodía» en el PC, sin micrófono: el camino entero con archivos de voz. Uso: OyeCheckKt <carpeta con s1.wav «Oye Melodía»,
 * s6.wav «Oye Melodía, siguiente canción», n1…n5.wav (otras cosas) y v2.wav «siguiente canción»> <carpeta para el PNG>.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    val (dir, out) = args; var bad = 0
    fun ok(name: String, yes: Boolean, more: Any? = "") { println((if (yes) "ok   " else "MAL  ") + name + "   " + more); if (!yes) bad++ }
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true); putFloat("volume", 0f); putBoolean("voice", true); putBoolean("voice_talks", false) }
    YouTubeMusic.init(AppDirs.data)
    invokeAndWait { Player.init(); Player.play((1..9).map { Song("cancion$it", "Canción $it", "Artista $it", "") }, 0, "Prueba") }
    fun until(ms: Long, f: () -> Boolean): Long? { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { if (f()) return System.currentTimeMillis() - t; Thread.sleep(30) }; return null }
    fun ears() = ProcessHandle.current().children().filter { p -> "AgommMusicVoz" in p.info().command().orElse("") }.count()

    ok("apagado de fábrica: ni micrófono ni programa", !Settings.voiceCall && ears() == 0L && !Assistant.waiting)
    Assistant::class.java.declaredMethods.first { it.name.startsWith("chimeSound") && it.parameterCount == 1 }.apply { isAccessible = true }.let { m ->
        fun peak(v: Float) = (m.invoke(Assistant, v) as ByteArray).let { b -> val s = java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer(); (0 until s.limit()).maxOf { kotlin.math.abs(s[it].toInt()) } to s[s.limit() - 1] }
        ok("el toque es flojo, sin saturar ni chasquido al final", peak(1f).first in 2_000..12_000 && peak(0f).first < peak(1f).first && peak(1f).second.toInt() in -40..40, "${peak(1f)} ${peak(0f)}")
    }
    // El atajo desde cualquier programa: solo mientras el asistente está encendido
    fun taken() = com.sun.jna.platform.win32.User32.INSTANCE.let { u -> !u.RegisterHotKey(null, 77, 0x4003, 0x4A).also { if (it) u.UnregisterHotKey(null, 77) } }
    AssistantKey.set(false); Thread.sleep(300); val free = !taken()
    AssistantKey.set(true); ok("Ctrl + Alt + J es de la app", free && AssistantKey.mine && taken())
    AssistantKey.set(false); Thread.sleep(300); ok("y al apagarlo queda libre", !taken() && !AssistantKey.mine)
    // Llamada y orden en la misma frase
    Assistant.callWav = "$dir/s6.wav"; val at = Player.index
    val t0 = System.currentTimeMillis(); invokeAndWait { Settings.changeVoiceCall(true) }
    ok("se pone a esperar", until(9_000) { Assistant.waiting || Assistant.state != Assistant.State.OFF } != null, "${System.currentTimeMillis() - t0} ms")
    Assistant.callWav = "$dir/n2.wav" // a partir de ahí, lo que oye es otra cosa
    ok("«Oye Melodía, siguiente canción»", until(12_000) { Player.index == at + 1 } != null, Assistant.heard)
    ok("y vuelve a esperar sola", until(12_000) { Assistant.state == Assistant.State.OFF && Assistant.waiting } != null)
    val e = ears(); Thread.sleep(4_000); ok("sin abrir más programas", e == 1L && ears() == 1L, "${ears()}")
    // Solo la llamada: se queda escuchando y luego llega la orden
    val now = Player.index
    Assistant.wav = "$dir/v2.wav"; Assistant.callWav = "$dir/s1.wav"
    until(12_000) { Assistant.state == Assistant.State.LISTENING && Assistant.heard.isEmpty() }
    ok("«Oye Melodía» … «siguiente canción»", until(20_000) { Player.index > now && Assistant.heard.startsWith("siguiente") } != null, Assistant.heard)
    Assistant.callWav = "$dir/n2.wav"; until(12_000) { Assistant.state == Assistant.State.OFF && Assistant.waiting }
    // Hablando de otra cosa no despierta
    for (n in listOf(1, 2, 4, 5)) { Assistant.callWav = "$dir/n$n.wav"; invokeAndWait { Assistant.quit(); Assistant.standby() }; until(6_000) { Assistant.waiting }; ok("otra conversación ($n) no la despierta", until(9_000) { Assistant.state != Assistant.State.OFF } == null) }
    @OptIn(ExperimentalComposeUiApi::class)
    ImageComposeScene(900, 620, Density(1f)) { AgommTheme(Green) { Column(Modifier.fillMaxSize().background(Color(0xFF121212)).padding(20.dp)) { VoiceSettings() } } }.use { s ->
        var img = s.render(0); for (i in 1..20) img = s.render(i * 50_000_000L)
        File(out, "pc_oye.png").writeBytes(img.encodeToData()!!.bytes)
    }
    // Enseñarle tu voz: leccion.wav lleva el nombre varias veces y otra cosa por medio
    File(dir, "leccion.wav").takeIf { it.exists() }?.let { f ->
        fun shot(name: String) = @OptIn(ExperimentalComposeUiApi::class) ImageComposeScene(900, 620, Density(1f)) { AgommTheme(Green) { LessonHost() } }.use { s ->
            var img = s.render(0); for (i in 1..20) img = s.render(i * 50_000_000L); File(out, name).writeBytes(img.encodeToData()!!.bytes)
        }
        ok("no conoce ninguna voz", !Assistant.knows)
        val on = Player.isPlaying
        Assistant.lessonWav = File(dir, "nada.wav").takeIf { it.exists() }?.path ?: f.path; invokeAndWait { Assistant.learn() }; shot("pc_leccion_1.png")
        ok("mientras aprende no espera ni suena nada", !Assistant.waiting && !Player.isPlaying && Assistant.lesson != null)
        invokeAndWait { Assistant.press() }; ok("ni se le puede hablar", Assistant.state == Assistant.State.OFF)
        invokeAndWait { Assistant.lessonOver() }; ok("al dejarlo vuelve a esperar y sigue la música", until(9_000) { Assistant.waiting } != null && Player.isPlaying == on)
        Assistant.lessonWav = f.path; invokeAndWait { Assistant.learn() }
        ok("aprende tu voz", until(20_000) { Assistant.lesson?.done == true } != null, "${Assistant.lesson}"); shot("pc_leccion_2.png")
        val file = File(AppDirs.data, "asistente-es.bin"); ok("guarda solo números, no la grabación", file.exists() && file.length() < 40_000, "${file.length()} bytes")
        Assistant.callWav = "$dir/n1.wav"; invokeAndWait { Assistant.lessonOver() }; ok("y se pone a esperar otra vez", until(9_000) { Assistant.waiting } != null && Assistant.knows)
        ok("con tu voz aprendida tampoco salta con otra cosa", until(6_000) { Assistant.state != Assistant.State.OFF } == null)
        invokeAndWait { Assistant.forget() }; ok("la olvida", !file.exists() && !Assistant.knows && until(9_000) { Assistant.waiting } != null)
    }
    invokeAndWait { Settings.changeVoiceCall(false) }
    ok("al apagarlo deja de esperar", until(2_000) { !Assistant.waiting } != null)
    // Con el atajo, desde otro programa
    invokeAndWait { Player.play((1..9).map { Song("cancion$it", "Canción $it", "Artista $it", "") }, 0, "Prueba"); if (Player.isPlaying) Player.toggle() }
    AssistantKey.set(true); Assistant.wav = "$dir/v2.wav"; AssistantKey.fake()
    ok("con el atajo escucha y obedece", until(12_000) { Player.index >= 1 && Assistant.heard.isNotEmpty() } != null, Assistant.heard)
    AssistantKey.set(false); until(12_000) { Assistant.state == Assistant.State.OFF }
    // Con música que no se acaba no se queda escuchando para siempre
    File(dir, "musica.wav").takeIf { it.exists() }?.let { f ->
        Assistant.wav = f.path; val t = System.currentTimeMillis(); invokeAndWait { Assistant.press() }; until(8_000) { Assistant.state == Assistant.State.LISTENING }
        ok("con música sin fin también acaba", until(19_000) { Assistant.state != Assistant.State.LISTENING } != null, "${System.currentTimeMillis() - t} ms"); until(25_000) { Assistant.state == Assistant.State.OFF }
    }
    Assistant.wav = "$dir/no-existe.wav"; invokeAndWait { Assistant.press() }; Thread.sleep(500)
    ok("si el micrófono falla, avisa y sigue vivo", until(4_000) { Assistant.state == Assistant.State.OFF } != null && ears() == 1L, "${Nav.toast}")
    // Se cierra el programa a medias
    Assistant.wav = File(dir, "musica.wav").path; invokeAndWait { Assistant.press() }; until(8_000) { Assistant.state == Assistant.State.LISTENING }
    ProcessHandle.current().children().filter { p -> "AgommMusicVoz" in p.info().command().orElse("") }.forEach { it.destroyForcibly() }
    ok("si el programa se cierra, no se queda escuchando", until(4_000) { Assistant.state == Assistant.State.OFF } != null)
    invokeAndWait { Assistant.quit() }; ok("y se cierra el programa", until(3_000) { ears() == 0L } != null)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(if (bad == 0) 0 else 1)
}
