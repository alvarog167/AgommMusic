import com.agomm.music.Jam
import com.agomm.music.Relay
import com.agomm.music.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.File
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Un Jam de verdad entre dos procesos (cada uno es «un aparato»):
 *   JamCheckKt host <carpeta> <wifi|fuera> <sesión>   y   JamCheckKt guest <carpeta> <wifi|fuera> <sesión>
 * Servidor: wrangler dev en :8799 con la clave de pruebas.
 */
fun main(args: Array<String>) = runBlocking {
    val (role, dir, net, session) = args
    val share = File(dir, "codigo-$net.txt")
    var queue: List<Song>? = emptyList()
    Jam.platform = object : Jam.Platform {
        override val relay = "ws://127.0.0.1:8799"
        override fun headers(path: String): Map<String, String> {
            val ts = System.currentTimeMillis().toString()
            val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec((System.getenv("AGOMM_RELEASE_KEY") ?: "localtest").toByteArray(), "HmacSHA256")) }
            return mapOf("x-agomm" to ts + "." + mac.doFinal("$ts\n$path".toByteArray()).joinToString("") { "%02x".format(it) }, "Authorization" to "Bearer $session")
        }
        override fun seal(token: String, json: JSONObject) = Relay.seal(token, json)
        override fun open(token: String, text: String) = Relay.open(token, text)
        override fun queue(songs: List<Song>?) { queue = songs }
    }
    fun s(i: Int) = Song("prueba0000$i", "Canción $i ñ", "Artista $i", "https://i.ytimg.com/vi/prueba0000$i/hqdefault.jpg")
    var bad = 0
    fun check(name: String, limit: Long = 8_000, ok: () -> Boolean) {
        val end = System.currentTimeMillis() + limit
        while (!ok() && System.currentTimeMillis() < end) Thread.sleep(40)
        val r = ok(); if (!r) bad++
        println("$role/$net ${if (r) "OK  " else "MAL "} $name" + if (r) "" else "  sala=${Jam.room} aviso=${Jam.notice} cola=${queue?.map { it.title }}")
    }
    fun items() = Jam.room?.items.orEmpty()
    Jam.test = if (net == "wifi") 1 else 2
    if (role == "host") {
        Jam.create("Ana", outside = net == "fuera")
        Jam.playing(s(9), true)
        if (net == "fuera") Thread.sleep(1_500)
        share.writeText(Jam.code)
        Jam.add(s(1)); Jam.add(s(2))
        check("entra el invitado", 20_000) { Jam.room?.members?.any { it.name == "Beto" } == true }
        check("llega su canción") { items().any { it.song.id == s(3).id && it.byName == "Beto" } }
        check("su voto pone la 2 la primera") { queue?.firstOrNull()?.id == s(2).id && items().first().votes.size == 2 }
        check("llega su playlist, sin votos y detrás") { items().map { it.song.id }.takeLast(2) == listOf(s(4).id, s(5).id) && items().last().votes.isEmpty() && queue?.lastOrNull()?.id == s(5).id }
        check("y la quita") { items().size == 3 }
        Thread.sleep(1_500) // que al invitado le dé tiempo a ver el orden nuevo
        Jam.playing(s(2), true)
        check("al sonar, sale de la lista") { items().none { it.song.id == s(2).id } && Jam.room?.now?.id == s(2).id }
        check("el invitado quita la suya") { items().none { it.song.id == s(3).id } }
        check("no puede quitar la de otro") { items().any { it.song.id == s(1).id } }
        Thread.sleep(800) // que el invitado vea la lista final antes de que se cierre
        Jam.leave()
        check("al terminar suelta la cola") { queue == null && !Jam.active }
        Thread.sleep(1_500)
    } else {
        while (!share.exists() || share.length() < 8) Thread.sleep(50)
        val t = System.currentTimeMillis()
        val inside = Jam.join(" " + share.readText().lowercase() + " ", "Beto")
        println("$role/$net      tarda ${System.currentTimeMillis() - t} ms en entrar")
        check("entra") { inside && Jam.room?.host == "Ana" }
        check("por donde toca") { Jam.link == if (net == "wifi") Jam.Link.WIFI else Jam.Link.INTERNET }
        check("ve la lista y lo que suena") { items().size == 2 && Jam.room?.now?.id == s(9).id && Jam.room?.playing == true }
        Jam.add(s(3)); Jam.vote(s(2).id, true)
        check("la votada va primera") { items().firstOrNull()?.song?.id == s(2).id && items().any { it.song.id == s(3).id } }
        val n = Jam.addAll(listOf(s(1), s(4), s(5))); check("carga una playlist: solo las 2 nuevas") { n == 2 }
        check("y las ve detrás") { items().takeLast(2).map { it.song.id } == listOf(s(4).id, s(5).id) && items().last().votes.isEmpty() }
        Jam.remove(s(4).id); Jam.remove(s(5).id)
        check("ve el cambio de canción") { Jam.room?.now?.id == s(2).id }
        Jam.remove(s(3).id)
        Jam.remove(s(1).id) // es de Ana: el anfitrión no debe hacerle caso
        check("se entera de que termina", 12_000) { !Jam.active && Jam.notice == "El Jam ha terminado" }
        if (net == "fuera") { val again = Jam.join("ZZZZ2222", "Beto"); check("un código inventado no entra") { !again && Jam.notice?.startsWith("No encuentro") == true } }
    }
    println("$role/$net TOTAL ${if (bad == 0) "TODO BIEN" else "$bad MAL"}")
    System.exit(if (bad == 0) 0 else 1)
}
