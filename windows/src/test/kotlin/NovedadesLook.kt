import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import com.agomm.music.Lang
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences

/** «Novedades», tal como sale al abrir la app recién actualizada. Uso: NovedadesLookKt <carpeta>, con MemoryPrefs. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    Preferences.userRoot().node("agommmusic").putBoolean("spotify_offer_shown", true)
    val scene = ImageComposeScene(900, 760, Density(1f)) { Box(Modifier.fillMaxSize().background(Color(0xFF121212))) { WhatsNewDialog() } }
    var t = 0L
    repeat(40) { scene.render(t); t += 25_000_000; Thread.sleep(15) }
    File(args[0], "novedades-${if (Lang.en) "en" else "es"}.png").writeBytes(scene.render(t).encodeToData()!!.bytes)
    scene.close(); println("ok"); System.exit(0)
}
