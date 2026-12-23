import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Cargar playlists enormes en un Jam: cuántas entran, en qué orden y si la sala cabe en un mensaje. */
fun main() = runBlocking {
    var bad = 0
    fun ok(c: Boolean, m: String) { if (!c) bad++; println((if (c) "OK   " else "MAL  ") + m) }
    var biggest = 0; var last = 0
    Jam.platform = object : Jam.Platform {
        override val relay = "ws://127.0.0.1:1"
        override fun headers(path: String): Map<String, String>? = null
        override fun seal(token: String, json: JSONObject) = Relay.seal(token, json).also { t -> json.optJSONObject("s")?.optJSONArray("it")?.let { last = t.length; biggest = maxOf(biggest, it.length()) } }
        override fun open(token: String, text: String) = Relay.open(token, text)
        override fun queue(songs: List<Song>?) {}
    }
    val abc = ('a'..'z') + ('A'..'Z') + ('0'..'9'); val r = java.util.Random(1)
    fun t(n: Int) = (1..n).map { abc[r.nextInt(abc.size)] }.joinToString("")
    fun songs(n: Int, title: Int) = List(n) { Song(t(11), t(title), t(12), "https://lh3.googleusercontent.com/" + t(100) + "=w544-h544-l90-rj") }
    fun room() = Jam.room!!
    Jam.create("Ana", outside = false)
    val mine = songs(1, 20)[0]; Jam.add(mine)
    val big = songs(500, 25)
    ok(Jam.load(big) == "Han entrado 199 canciones: no caben más", "de 500 entran 199")
    ok(room().items.first().song.id == mine.id && room().items[1].song.id == big[0].id, "la que ya había va antes, y la playlist en su orden")
    Jam.vote(big[90].id, true); ok(room().items[1].song.id == big[90].id, "una votada adelanta a la playlist")
    ok(Jam.load(listOf(big[0], mine)) == "Ya están todas en el Jam", "repetirla no la duplica")
    Thread.sleep(1500); ok(biggest == 200 && last < 98_000, "las 200 caben en un mensaje ($last letras)")
    Jam.leave(); Jam.create("Ana", outside = false); last = 0; biggest = 0
    Jam.load(songs(200, 200)); Thread.sleep(1500)
    ok(last in 1..98_000, "con títulos larguísimos tampoco se pasa ($last letras)")
    Jam.leave(); println("TOTAL ${if (bad == 0) "TODO BIEN" else "$bad MAL"}"); Runtime.getRuntime().halt(0)
}
