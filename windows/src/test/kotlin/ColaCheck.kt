import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** La cola: a continuación, aleatorio, repetir, guardarla y quedarse sin internet. Muda y con datos aparte (ver LimpiaCheck.kt). */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    fun until(ms: Long = 25_000, yes: () -> Boolean): Boolean { val t = System.currentTimeMillis(); while (System.currentTimeMillis() - t < ms) { var r = false; invokeAndWait { r = yes() }; if (r) return true; Thread.sleep(40) }; return false }
    fun ui(f: () -> Unit) = invokeAndWait(f)
    fun ids() = Player.queue.map { it.id }
    var net = true; val real = Online.probe
    fun song(i: String) = Song(i, i, "Prueba", "")
    File(AppDirs.data, "queue.json").delete(); File(AppDirs.data, "order.json").delete()

    // Cuentas, sin sonido
    val abc = ('a'..'j').map { song(it.toString()) }
    repeat(100) { val (q, at) = QueueRules.shuffled(abc, 4, emptySet()); check(at == 0 && q[0].id == "e" && q.toSet() == abc.toSet()) }
    QueueRules.shuffled(abc, 3, setOf("a", "b", "d")).let { (q, at) -> ok("lo escuchado queda detrás", at == 2 && q.take(3).map { it.id } == listOf("a", "b", "d") && q.toSet() == abc.toSet()) }
    val mixed = listOf("c", "a", "X", "d", "Y", "Z", "b").map(::song)
    QueueRules.unshuffled(mixed, 1, listOf("a", "b", "c", "d", "e").map(::song), setOf("Z")).let { (q, at) -> ok("quitar el aleatorio no pierde lo añadido", q.map { it.id } == listOf("a", "X", "Y", "b", "c", "d", "Z") && at == 0) }
    QueueRules.unshuffled(mixed, 2, listOf("a", "b", "c", "d", "e").map(::song), setOf("Z")).let { (q, at) -> ok("ni si la que suena es añadida", q.map { it.id } == listOf("a", "X", "Y", "b", "c", "d", "Z") && at == 1) }

    ui { Player.init(); Player.changeVolume(0f); Settings.changeAutoplay(false); Settings.changePrivate(true) }
    ui { Player.play(listOf(song("p_sf9DFRgBE"))) }
    ok("suena", until(40_000) { Player.isPlaying && !Player.isLoading && Player.positionMs > 0 })
    val f = File(AppDirs.audio, "p_sf9DFRgBE.m4a"); val local = (1..8).map { "cola%07d".format(it) }
    local.forEach { f.copyTo(File(AppDirs.audio, "$it.m4a"), true) }
    ui { Player.play(local.map(::song), 3) }; until { !Player.isLoading }
    ui { Player.playNext(song(local[1])) }
    ok("a continuación una que ya había sonado", Player.current?.id == local[3] && ids()[Player.index + 1] == local[1])
    ui { Player.next() }; ok("y suena esa", until { !Player.isLoading } && Player.current?.id == local[1])

    ui { Player.play(local.map(::song), 5); Player.toggleShuffle() }
    ok("aleatorio a mitad: suenan todas las demás", ids().drop(Player.index + 1).toSet() == local.toSet() - local[5])
    ui { Player.addToQueue(song("p_sf9DFRgBE")); Player.toggleShuffle() }
    ok("al quitarlo, lo añadido sigue", Player.current?.id == local[5] && ids()[Player.index + 1] == "p_sf9DFRgBE" && ids().size == 9)

    ui { Player.play(local.take(3).map(::song), 2); Player.cycleRepeat() }; until { !Player.isLoading }
    ui { Player.next() }; ok("repetir la cola: tras la última, la primera", Player.repeat == Player.Repeat.ALL && Player.index == 0 && Player.isPlaying)
    until { !Player.isLoading && Player.durationMs > 0 }
    ui { Player.cycleRepeat(); Player.seek(Player.durationMs - 1500) }; Thread.sleep(800)
    ok("repetir esta: vuelve a empezar", until(15_000) { Player.index == 0 && Player.isPlaying && !Player.isLoading && Player.positionMs in 1..30_000 })
    ui { Player.cycleRepeat() }; ok("sin repetir", Player.repeat == Player.Repeat.OFF)

    ui { Player.addToQueue(song(local[7])) }; Thread.sleep(5600)
    ok("la cola cambiada se guarda sola", File(AppDirs.data, "queue.json").readText().contains(local[7]))
    lateinit var undo: () -> Unit
    ui { undo = Player.clearUpcoming() }; ok("vaciar", ids().size == 1); ui { undo() }; ok("deshacer", ids() == local.take(3) + local[7])

    // Lo puesto a mano no se pierde al tocar otra lista
    ui { Player.play(local.take(3).map(::song)); Player.addToQueue(song(local[6])); Player.playNext(song(local[5])) }
    ui { com.agomm.music.ui.Nav.toast("") ; Player.play(local.drop(3).take(2).map(::song)) }
    ok("avisa de lo que había en la cola", com.agomm.music.ui.Nav.toast?.contains("2") == true)
    ui { com.agomm.music.ui.Nav.undo!!() }; ok("y lo recupera, a continuación", ids() == listOf(local[3], local[5], local[6], local[4]))
    ui { com.agomm.music.ui.Nav.toast(""); Player.play(listOf(local[5], local[6], local[0]).map(::song)) }; ok("si ya van en la lista nueva, no avisa", com.agomm.music.ui.Nav.toast == "")
    ui { Player.play(local.take(2).map(::song)) }; ok("ni si no había nada tuyo", com.agomm.music.ui.Nav.toast == "")

    Online.probe = { net }; net = false
    ui { Player.play(listOf(song(local[0]), song("noexiste001"), song("noexiste002"))) }; until { !Player.isLoading }
    ui { Player.next() }
    ok("sin internet espera", until { Player.waiting }); Thread.sleep(3500)
    ok("sin pasar a la siguiente", Player.index == 1 && Player.isPlaying)
    ui { Player.toggle() }; ok("y se puede parar", !Player.waiting && !Player.isPlaying)
    ui { Player.play(listOf(song(local[0]), song("noexiste001"), song(local[4]))) }; until { !Player.isLoading }
    ui { Player.next() }; ok("si hay otra guardada, suena esa", until { Player.index == 2 && !Player.isLoading && Player.isPlaying })
    ui { Player.play(listOf(song(local[0]), song("p_sf9DFRgBE"))) }; f.delete(); until { !Player.isLoading }
    ui { Player.next() }
    Thread.sleep(300); net = true; Online.probe = real
    ok("con internet sigue sola", until(40_000) { Player.index == 1 && !Player.isLoading && Player.isPlaying && Player.positionMs > 0 })
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
