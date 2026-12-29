import com.agomm.music.*
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** Lo que Windows cuenta de lo que suena, y sus botones. Muda y con datos aparte. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    val songs = listOf(Song("dQw4w9WgXcQ", "Primera ñ", "Alguien", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"), Song("9bZkp7q19f0", "Segunda", "Otra", "https://i.ytimg.com/vi/9bZkp7q19f0/hqdefault.jpg"))
    lateinit var w: javax.swing.JFrame; var on = false
    invokeAndWait { Player.init(); Player.changeVolume(0f); Settings.changePrivate(true); Settings.changeAutoplay(false); w = javax.swing.JFrame("prueba"); w.setBounds(-3000, -3000, 200, 100); w.isVisible = true; on = WindowsControls.start(w) }
    // En la app lo hace Compose: avisar de lo que ha cambiado
    javax.swing.Timer(50) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications() }.start()
    ok("Windows los acepta", on)
    /** Lo que ve Windows de esta app: título, artista, estado, duración y si hay portada; o pulsa un botón. */
    fun windows(act: String = ""): String {
        val ps = """
${'$'}ErrorActionPreference='Stop'; Add-Type -AssemblyName System.Runtime.WindowsRuntime
${'$'}as=([System.WindowsRuntimeSystemExtensions].GetMethods()|?{${'$'}_.Name -eq 'AsTask' -and ${'$'}_.GetParameters().Count -eq 1 -and ${'$'}_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1'})[0]
function W(${'$'}t,${'$'}r){${'$'}x=${'$'}as.MakeGenericMethod(${'$'}r).Invoke(${'$'}null,@(${'$'}t));${'$'}x.Wait();${'$'}x.Result}
[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime]|Out-Null
${'$'}m=W ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])
foreach(${'$'}s in ${'$'}m.GetSessions()){ ${'$'}p=W (${'$'}s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])
 if(${'$'}p.Title -in 'Primera ñ','Segunda'){ $act; ${'$'}t=${'$'}s.GetTimelineProperties(); "${'$'}(${'$'}p.Title)|${'$'}(${'$'}p.Artist)|${'$'}(${'$'}s.GetPlaybackInfo().PlaybackStatus)|${'$'}([int]${'$'}t.EndTime.TotalSeconds)|${'$'}(${'$'}p.Thumbnail -ne ${'$'}null)|${'$'}(${'$'}s.SourceAppUserModelId)" } }
"""
        val enc = java.util.Base64.getEncoder().encodeToString(("${'$'}ProgressPreference='SilentlyContinue';[Console]::OutputEncoding=[Text.Encoding]::UTF8;" + ps).toByteArray(Charsets.UTF_16LE))
        val p = ProcessBuilder("powershell", "-NoProfile", "-NonInteractive", "-EncodedCommand", enc).redirectErrorStream(true).start()
        return p.inputStream.readBytes().decodeToString().trim().also { if (System.getenv("VER") != null) println("[$it]") }
    }
    if (System.getenv("VER") != null) { windows() }
    invokeAndWait { Player.play(songs) }
    val end = System.currentTimeMillis() + 20_000; var ready = false
    while (System.currentTimeMillis() < end && !ready) { Thread.sleep(200); invokeAndWait { ready = Player.durationMs > 0 && !Player.isLoading } }
    ok("suena", ready); Thread.sleep(1500)
    val a = windows(); ok("título, artista y sonando", a.startsWith("Primera ñ|Alguien|Playing"), a); ok("con su portada y lo que dura", a.split("|").let { it.size > 4 && it[3].toInt() > 100 && it[4] == "True" })
    fun send(what: String) { windows("W (${'$'}s.$what) ([bool]) | Out-Null"); Thread.sleep(700) }
    send("TryPauseAsync()"); ok("pausa desde Windows", !Player.isPlaying)
    send("TryPlayAsync()"); ok("sigue desde Windows", Player.isPlaying)
    send("TryChangePlaybackPositionAsync(600000000)"); var pos = 0L; invokeAndWait { pos = Player.positionMs }; ok("mover la barra a 1:00", pos in 58_000..75_000, pos)
    send("TrySkipNextAsync()"); Thread.sleep(2500); ok("siguiente desde Windows", Player.current?.id == songs[1].id); val b = windows(); ok("y cambia lo que enseña", b.startsWith("Segunda|Otra"), b)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
