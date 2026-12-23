import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/** Importar de YouTube Music: la firma, las listas de la biblioteca (con una página de mentira) y una playlist pública de verdad. */
fun main() {
    var bad = 0
    fun ok(n: String, v: Boolean) { println((if (v) "ok    " else "MAL   ") + n); if (!v) bad++ }
    ok("firma", YtMusicAccount.stamp(1, "k") == "1_" + java.security.MessageDigest.getInstance("SHA-1").digest("1 k https://music.youtube.com".toByteArray()).joinToString("") { "%02x".format(it) })
    ok("sin sesión no entra", !YtMusicAccount.start("VISITOR=1; YSC=2") && !YtMusicAccount.isSignedIn)
    ok("con sesión sí", YtMusicAccount.start("SID=a; SAPISID=b") && YtMusicAccount.isSignedIn); YtMusicAccount.forget(); ok("se olvida", !YtMusicAccount.isSignedIn)
    fun two(id: String, t: String, s: String) = """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$t"}]},"subtitle":{"runs":[{"text":"$s"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"}}}}"""
    val e = YtMusicAccount.entries(JSONObject("""{"a":{"gridRenderer":{"items":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Nueva playlist"}]}}},${two("VLLM", "Música que te gusta", "Auto")},${two("VLPLabc", "Gym", "Ana • 1.234 canciones")},${two("VLPLdef", "Años 80", "YouTube Music • 50 songs")},${two("VLSE", "Episodios", "Auto")}]}}}"""))
    ok("listas: $e", e.map { it.id } == listOf("PLabc", "PLdef") && e[0].owner == "Ana" && e[0].count == 1234 && e[1].count == 50)
    val (songs, gone) = runBlocking { YtMusicAccount.songs(System.getenv("LISTA") ?: "PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", login = false) }
    println("      ${songs.size} canciones, $gone no disponibles; " + songs.take(3).joinToString { it.title + " / " + it.artist })
    ok("playlist larga entera", songs.size > 100 && songs.all { it.title.isNotBlank() && it.artist.isNotBlank() })
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); kotlin.system.exitProcess(bad)
}
