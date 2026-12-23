import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import java.io.*
import java.net.*

/** Importar de YouTube Music de principio a fin, con la pantalla de verdad y un YouTube Music de mentira. YtImportCheckKt <carpeta> */
fun main(args: Array<String>) {
    var bad = 0
    fun ok(c: Boolean, m: String) { if (!c) bad++; println((if (c) "OK   " else "MAL  ") + m) }
    fun row(i: Int) = """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"video%06d"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Canción $i"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Artista"}]}}}]}}""".format(i)
    var sent = ""; var songs = 40; var out = false
    fun answer(body: String) = when {
        out -> "{}"
        "account_menu" in body -> """{"activeAccountHeaderRenderer":{"accountName":{"runs":[{"text":"Eva"}]}}}"""
        "FEmusic_liked" in body -> """{"i":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Gym"}]},"subtitle":{"runs":[{"text":"Eva • 40 canciones"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPLgym"}}}}]}"""
        else -> """{"musicPlaylistShelfRenderer":{"contents":[${(1..songs).joinToString(",") { row(it) }}]}}"""
    }
    URL.setURLStreamHandlerFactory { p -> if (p != "https") null else object : URLStreamHandler() {
        override fun openConnection(u: URL) = object : HttpURLConnection(u) {
            val body = ByteArrayOutputStream()
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
            override fun getOutputStream() = body
            override fun setRequestProperty(k: String, v: String) { if (k == "Cookie") sent = v }
            override fun getResponseCode() = if (u.host == "music.youtube.com") { Thread.sleep(60); 200 } else 404
            override fun getInputStream() = ByteArrayInputStream(answer(u.path + body.toString()).toByteArray())
            override fun getHeaderFields() = mapOf("Set-Cookie" to listOf("SIDCC=nueva; Path=/; Secure", "OTRA=x; Path=/", "SID=EXPIRED; Max-Age=0"))
        }
    } }
    val file = File(AppDirs.data, "ytmusic.dat"); file.delete()
    YtMusicAccount.open(YtMusicStore)
    ok(YtMusicAccount.start("SID=secreta; SAPISID=b; SIDCC=vieja"), "entra")
    ok(file.exists() && "secreta" !in file.readText() && "SAPISID" !in file.readText(), "la sesión queda guardada y cifrada")

    var result: Triple<Int, Int, Int>? = null; val made = LinkedHashMap<String, List<Song>>()
    fun run(name: String) {
        result = null
        val scene = ImageComposeScene(1000, 800, Density(1f)) { AgommTheme(Green) {
            SpotifyAccountSheet(yt = true, importedNames = made.keys, onDismiss = {}, onLiked = { 0 }, onFinished = { a, b, c -> result = Triple(a, b, c) },
                onImported = { t, s -> val old = made[t].orEmpty(); val new = s.filter { n -> old.none { it.id == n.id } }; made[t] = old + new; new.size })
        } }
        var t = 0L
        fun wait(ms: Int) = repeat(ms / 25) { t += 25_000_000; scene.render(t); Thread.sleep(25) }
        fun shot(n: String) = File(args[0], "yt-$name-$n.png").writeBytes(scene.render(t).encodeToData()!!.bytes)
        fun click(x: Float, y: Float) { scene.sendPointerEvent(PointerEventType.Move, Offset(x, y)); scene.sendPointerEvent(PointerEventType.Press, Offset(x, y)); wait(50); scene.sendPointerEvent(PointerEventType.Release, Offset(x, y)); wait(200) }
        wait(1200); shot("1")
        val (px, py) = (System.getenv("FILA") ?: "500,350").split(",").map { it.toFloat() }; click(px, py); shot("2")
        val (bx, by) = (System.getenv("BOTON") ?: "500,725").split(",").map { it.toFloat() }; click(bx, by); wait(1200); shot("3"); click(bx, by); wait(200)
        scene.close()
    }
    run("a")
    ok(made["Gym"]?.size == 40, "la playlist se crea con sus canciones (${made["Gym"]?.size})")
    ok(result == Triple(1, 40, 0), "y dice que se ha importado: $result")
    ok("SIDCC=nueva" in sent && "SID=secreta" in sent && "OTRA" !in sent, "las cookies que renueva Google se aprovechan")
    ok(WinVault.unprotect(file.readText()).orEmpty().contains("SIDCC=nueva"), "y quedan guardadas")
    songs = 43; run("b")
    ok(made["Gym"]?.size == 43 && result == Triple(1, 3, 0), "otra vez, sin entrar: solo añade las 3 nuevas: $result")
    out = true
    ok(kotlinx.coroutines.runBlocking { runCatching { YtMusicAccount.account() }.exceptionOrNull() } is YtMusicAccount.SignedOut, "si Google la caduca, lo sabe")
    YtMusicAccount.forget(); ok(!file.exists() && !YtMusicAccount.isSignedIn, "al cerrar sesión se borra lo guardado")
    println("TOTAL ${if (bad == 0) "TODO BIEN" else "$bad MAL"}"); Runtime.getRuntime().halt(0)
}
