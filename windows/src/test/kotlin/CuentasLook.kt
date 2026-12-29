import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/**
 * Las sesiones de Spotify y YouTube Music: se guardan cifradas y se desvinculan. Y sus Ajustes, en PNG.
 * Uso: CuentasLookKt <carpeta>, con AGOMM_TEST=1, LOCALAPPDATA temporal y -Djava.util.prefs.PreferencesFactory=MemoryPrefs.
 */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") != null) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    val spoty = Preferences.userRoot().node("agommmusic").node("spotify")
    fun read() = SpotifyAccount::class.java.getDeclaredMethod("read").apply { isAccessible = true }.invoke(SpotifyAccount)
    spoty.put("sp_dc", "la-de-antes")
    ok("la de antes vale", SpotifyAccount.isSignedIn() && read() == "la-de-antes")
    ok("y queda cifrada", spoty.get("sp_dc", null) == null && "la-de-antes" !in spoty.get("session", "") && read() == "la-de-antes")
    val file = File(AppDirs.data, "ytmusic.dat")
    YtMusicAccount.open(YtMusicStore); YtMusicAccount.start("SID=a; SAPISID=de-mentira")
    ok("YouTube Music vinculada y cifrada", YtMusicAccount.isSignedIn && file.exists() && "de-mentira" !in file.readText())

    fun put(name: String, v: Any) = Account::class.java.getDeclaredField(name).apply { isAccessible = true }.set(Account, v)
    put("token", "1".repeat(64))
    Account::class.java.methods.plus(Account::class.java.declaredMethods).first { it.name == "setEmail" }.apply { isAccessible = true }.invoke(Account, "prueba@test.es")
    Preferences.userRoot().node("agommmusic").apply { putInt("whats_new", 1_000_000); putBoolean("spotify_offer_shown", true) }
    val t0 = System.nanoTime()
    lateinit var scene: ImageComposeScene
    fun shot(name: String, ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { invokeAndWait { scene.render(System.nanoTime() - t0) }; Thread.sleep(25) }
        invokeAndWait { File(args[0], "$name.png").writeBytes(scene.render(System.nanoTime() - t0).encodeToData()!!.bytes) }
    }
    invokeAndWait {
        Nav.go(Screen.Settings); Nav.settingsPage = SettingsPage.IMPORT
        scene = ImageComposeScene(1200, 700, Density(1f)) { AgommTheme(Green) { AmbientBackground { Column(Modifier.fillMaxSize()) { WindowTitleBar(true); Box(Modifier.weight(1f)) { App() } } } } }
    }
    shot("pc-importar", 1500)
    invokeAndWait { Nav.settingsPage = SettingsPage.STORAGE }; shot("pc-descargas", 700)
    YtMusicAccount.forget(); SpotifyAccount.signOut()
    ok("desvinculadas", !YtMusicAccount.isSignedIn && !file.exists() && !SpotifyAccount.isSignedIn())
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
