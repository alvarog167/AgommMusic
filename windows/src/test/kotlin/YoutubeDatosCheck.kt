import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File

/** Los datos de YouTube del servidor (con uno de mentira), la letra que se guarda al descargar y el aviso de «no suenan». Con AGOMM_TEST=1. */
fun main() {
    check(System.getenv("AGOMM_TEST") != null) { "Con AGOMM_TEST=1" }
    // De verdad, con los datos de serie
    val song = Song("QlZNGcVfeF0", "", "", "")
    println("dura ${VideoStreams.seconds(song.id)} s")
    val real = Song("4NRXx6U8ABQ", "Blinding Lights", "The Weeknd", "")
    val secs = VideoStreams.seconds(real.id); check(secs in 190..280) { "duración rara: $secs" }
    File(AppDirs.base, "lyrics/${real.id}.json").delete()
    check(runBlocking { LyricsRepository.keep(real, secs.toFloat()) }) { "no ha guardado la letra" }
    println("letra guardada: ${File(AppDirs.base, "lyrics/${real.id}.json").length()} bytes")
    // El servidor de mentira
    val f = File.createTempFile("youtube", ".json").apply { delete() }
    val q = JSONObject().put("name", "VISIONOS").put("number", "101").put("version", "9.99").put("ua", "Prueba").put("make", "Apple").put("model", "R").put("os", "visionOS").put("osVersion", "27")
    val good = JSONObject().put("kind", "youtube").put("at", System.currentTimeMillis() + 86400_000L).put("quick", q).put("music", "1.9").toString()
    var asked = 0; var told = 0
    YtSetup.init(f, { asked++; good }, { JSONObject(it) }) { told++ }
    Thread.sleep(700)
    check(YtSetup.quick.version == "9.99" && YtSetup.music == "1.9" && told == 1 && f.isFile) { "no los ha cogido" }
    repeat(5) { YtSetup.broken() }; Thread.sleep(400)
    check(asked == 1) { "pregunta demasiado: $asked" }
    f.delete()
    val (title, text) = CrashReport.silence(java.io.IOException("El vídeo abc123 no va", java.io.IOException("HTTP 403 en player")))
    check(title == "No suenan las canciones: HTTP 403" && "abc123" !in text) { title }
    println("TODO BIEN"); System.exit(0)
}
