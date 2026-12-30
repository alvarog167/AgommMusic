import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences

/** «Volver a lo de antes»: una canción suelta recién puesta no cuenta aunque la app le haya puesto parecidas detrás, tampoco al reabrir. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    fun ui(f: () -> Unit) = javax.swing.SwingUtilities.invokeAndWait(f)
    fun until(s: Int, f: () -> Boolean): Boolean { repeat(s * 50) { if (f()) return true; Thread.sleep(20) }; return f() }
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/mqdefault.jpg")
    val list = listOf(s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), s("djV11Xbc914", "Take On Me", "a-ha"), s("9jK-NcRmVcw", "The Final Countdown", "Europe"))
    val one = s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi")
    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(true); Settings.changePrivate(true); Player.play(listOf(one), source = "Búsqueda") }
    ok("la app pone parecidas detrás", until(40) { Player.queue.size > 1 }, Player.queue.size)
    val auto = File(AppDirs.data, "auto.json")
    ok("se guarda cuáles son", until(12) { auto.exists() && org.json.JSONArray(auto.readText()).length() == Player.queue.size - 1 })
    // Como al cerrar y abrir: nada en memoria, todo del disco
    @Suppress("UNCHECKED_CAST")
    ui {
        (Player::class.java.getDeclaredField("autoAdded").apply { isAccessible = true }.get(Player) as HashSet<String>).clear()
        Player::class.java.getDeclaredMethod("restoreSession").apply { isAccessible = true }.invoke(Player)
        if (Player.isPlaying) Player.toggle()
    }
    ok("la recupera sin empezar", Player.positionMs < 30_000, Player.positionMs)
    ui { Player.play(list, 1, "Ochenteras") }
    ok("la suelta no cuenta", Player.was == null, Player.was?.source ?: "")
    ui { Player.play(listOf(one), source = "Búsqueda") }
    ok("la lista sí", Player.was?.source == "Ochenteras")
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); System.exit(bad)
}
