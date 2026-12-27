package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import java.io.File
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * Vinculación con el móvil (en casa por la Wi-Fi; fuera, por internet con [Relay]).
 *
 * El PC escucha en un puerto solo para la red de casa (no se abre nada hacia internet). El móvil de
 * tu cuenta se vincula solo ([AccountLink]): cada uno pone su clave pública en la cuenta y los dos
 * calculan la misma clave secreta, que nunca viaja. En casa también pasa por aquí la biblioteca
 * ([LanSync]); fuera de casa la biblioteca va por la cuenta.
 */
object LinkServer {
    private val file = File(AppDirs.data, "link.json")

    /** Clave de la vinculación actual (solo la conocen este PC y el móvil vinculado). */
    @Volatile var token: String = ""
        private set

    var port by mutableStateOf(0)
        private set
    var deviceName by mutableStateOf<String?>(null)
        private set
    var lastSync by mutableStateOf(0L)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** "Continuar en el móvil": se entrega en la próxima sincronización del móvil con la app abierta. */
    @Volatile var pendingHandoff: JSONObject? = null

    fun handOffToPhone(): Boolean {
        val cur = Player.current ?: return false
        val songs = Player.queue.drop(Player.index).take(300)
        pendingHandoff = JSONObject().put("songs", songs.toJsonArray()).put("pos", Player.positionMs)
            .put("source", Player.queueSource).put("at", System.currentTimeMillis())
        if (Player.isPlaying) Player.toggle()
        Relay.nudge()
        return cur.id.isNotEmpty()
    }
    var focusRequests by mutableStateOf(0)

    /** Si ya hay una AgommMusic abierta, la traemos al frente y devolvemos true. */
    /** Enlace de playlist compartida que hay que abrir (de otra copia de la app o al arrancar). */
    var openRequest by mutableStateOf<String?>(null)

    fun focusExisting(open: String? = null): Boolean = runCatching {
        val q = open?.let { "?open=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        val c = java.net.URL("http://127.0.0.1:47821/focus$q").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 700
        c.readTimeout = 1500
        c.responseCode == 200
    }.getOrDefault(false)

    val pcName: String = System.getenv("COMPUTERNAME")?.lowercase()?.replaceFirstChar(Char::uppercase) ?: "PC"
    val isLinked get() = deviceName != null

    private var server: HttpServer? = null

    fun start() {
        load()
        Relay.started() // lo anterior a este arranque no se acepta (ver Relay.answer)
        // Conexiones lentas o a medias: se cortan solas para que nadie pueda atascar el PC
        System.setProperty("sun.net.httpserver.maxReqTime", "20")
        System.setProperty("sun.net.httpserver.maxRspTime", "45")
        System.setProperty("jdk.httpserver.maxConnections", "40")
        for (p in 47821..47830) {
            try {
                val s = HttpServer.create(InetSocketAddress(p), 0)
                // La única puerta para el móvil: todo cifrado
                s.createContext("/x") { ex -> handleSealed(ex) }
                // Otra copia de la app pide que esta ventana pase al frente
                s.createContext("/focus") { ex ->
                    if (ex.remoteAddress.address.isLoopbackAddress) {
                        focusRequests++
                        ex.requestURI.rawQuery?.split("&")?.firstOrNull { it.startsWith("open=") }
                            ?.let { runCatching { java.net.URLDecoder.decode(it.removePrefix("open="), "UTF-8") }.getOrNull() }
                            ?.takeIf { AppLinks.ours(it) }?.let { openRequest = it }
                    }
                    reply(ex, 200, JSONObject())
                }
                s.executor = Executors.newFixedThreadPool(8)
                s.start()
                server = s
                port = p
                // Para que el móvil llegue también desde fuera de casa (sin apps extra)
                if (System.getenv("AGOMM_TEST") == null || System.getenv("AGOMM_TEST_RELAY") != null) Relay.start()
                return
            } catch (_: Exception) {
            }
        }
        error = tr("No se ha podido abrir la conexión con el móvil")
    }

    fun stop() { server?.stop(0) }

    /** Desvincula: nueva clave (el móvil ya no puede conectarse). Las playlists y demás se quedan en el PC. */
    fun unlink() {
        token = newToken()
        deviceName = null
        lastSync = 0
        save()
        Relay.start()
    }

    private const val MAX_BODY = 8 * 1024 * 1024

    private fun readBody(ex: HttpExchange): ByteArray? =
        runCatching { ex.requestBody.readNBytes(MAX_BODY + 1) }.getOrNull()?.takeIf { it.size <= MAX_BODY }

    private fun handleSealed(ex: HttpExchange) {
        val addr = ex.remoteAddress.address
        try {
            if (ex.requestMethod != "POST" || !RemoteAccess.isLan(addr) || RemoteAccess.blocked(addr)) return reply(ex, 404, JSONObject())
            val raw = readBody(ex) ?: return reply(ex, 413, JSONObject())
            val text = String(raw, Charsets.UTF_8)
            val answer = (if (isLinked) Relay.answer(token, text) else null) ?: AccountLink.answer(text)
            if (answer == null) { RemoteAccess.failed(addr); return reply(ex, 404, JSONObject()) }
            RemoteAccess.succeeded(addr)
            val bytes = answer.toByteArray()
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        } catch (e: Exception) {
            e.printStackTrace()
            runCatching { reply(ex, 500, JSONObject()) }
        }
    }

    /** Vinculación con un móvil de tu cuenta (sin QR): ver [AccountLink]. */
    @Synchronized
    fun adoptAccountLink(secret: String, name: String) {
        if (secret == token && deviceName != null) return
        val first = deviceName == null
        token = secret
        deviceName = name.take(60)
        lastSync = 0
        save()
        Relay.start()
        if (first) com.agomm.music.ui.Nav.toast(tr("Vinculado con {0}", deviceName))
    }

    /** Respuesta a una sincronización (por la red de casa o por el relevo de internet). */
    internal fun syncReply(body: JSONObject): JSONObject {
            // La biblioteca y el resumen ya van por la cuenta (AccountSync): aquí solo mando y «seguir escuchando»
            val newDevice = body.optString("device").take(60).ifBlank { tr("Tu móvil") }
            if (deviceName != newDevice) {
                deviceName = newDevice
                save()
            }
            lastSync = System.currentTimeMillis()
            return JSONObject()
                    .put("pc", pcName)
                    .put("needLibrary", false)
                    // Direcciones actuales del PC en casa: el móvil las guarda
                    .put("hosts", org.json.JSONArray(localIps()))
                    .also { r ->
                        val h = pendingHandoff
                        // Solo a la app abierta (no al trabajo en segundo plano) y si es reciente
                        if (h != null && body.optBoolean("foreground") && System.currentTimeMillis() - h.optLong("at") < 30 * 60_000L) {
                            r.put("handoff", h)
                            pendingHandoff = null
                        }
                    }
                    .put("port", port)
                    .put("ops", org.json.JSONArray())
                    .put("relay", Relay.active)
    }

    private fun remoteState(): JSONObject {
        val s = Player.current
        return JSONObject()
            .put("pc", pcName)
            .put("playing", Player.isPlaying)
            .put("pos", Player.positionMs)
            .put("dur", Player.durationMs)
            .put("volume", Player.volume.toDouble())
            .put("shuffle", Player.shuffle)
            .put("repeat", Player.repeat.name)
            .put("song", s?.toJson())
            .put("next", Player.queue.getOrNull(Player.index + 1)?.toJson())
            .put("upNext", Player.queue.drop(Player.index + 1).take(5).toJsonArray())
            .put("sleepMs", if (SleepTimer.endsAt > 0) (SleepTimer.endsAt - System.currentTimeMillis()).coerceAtLeast(0) else if (SleepTimer.endOfSong) -1 else 0)
    }

    /** Atiende una petición ya descifrada (de casa o del buzón). */
    internal fun dispatch(path: String, body: JSONObject): JSONObject? = when (path) {
        "/sync" -> syncReply(body)
        "/remote/state" -> remoteState()
        "/remote/cmd" -> remoteReply(body)
        "/wait" -> waitReply(body)
        // Biblioteca de la cuenta por la red de casa (el relevo no la deja pasar)
        "/acc/lan" -> LanSync.reply(body)
        else -> null
    }

    /** Móviles esperando cambios ahora mismo por la red de casa. */
    private val waiting = java.util.concurrent.atomic.AtomicInteger()
    val someoneWaiting get() = waiting.get() > 0

    /** El móvil espera aquí (hasta 20 s): se le contesta en cuanto hay un cambio, sin que tenga que preguntar. */
    private fun waitReply(body: JSONObject): JSONObject {
        val foreground = body.optBoolean("foreground")
        val end = System.currentTimeMillis() + 20_000
        val lan = body.optString("lan")
        // También en cuanto hay cambios de la biblioteca para el móvil (LanSync)
        fun changed() = (foreground && pendingHandoff != null) || LanSync.changedSince(lan)
        if (waiting.incrementAndGet() > 3) { waiting.decrementAndGet(); return JSONObject().put("changed", false).put("busy", true) }
        try {
            lastSync = System.currentTimeMillis()
            while (System.currentTimeMillis() < end && !changed()) Thread.sleep(200)
            return JSONObject().put("changed", changed())
        } finally {
            waiting.decrementAndGet()
        }
    }

    private fun remoteReply(body: JSONObject): JSONObject {
        val done = java.util.concurrent.CountDownLatch(1)
        javax.swing.SwingUtilities.invokeLater {
            runCatching {
                when (body.optString("cmd")) {
                    "toggle" -> Player.toggle()
                    "next" -> Player.next()
                    "prev" -> Player.previous()
                    "shuffle" -> Player.cycleShuffle()
                    "repeat" -> Player.cycleRepeat()
                    "seek" -> Player.seek(body.optLong("value"))
                    "volume" -> Player.changeVolume(body.optDouble("value", 0.7).toFloat())
                    "play" -> {
                        val songs = body.optJSONArray("songs").songs()
                        if (songs.isNotEmpty()) {
                            Player.play(songs, body.optInt("index", 0), source = body.optString("source", tr("Desde el móvil")), startMs = body.optLong("pos", 0))
                            com.agomm.music.ui.Nav.toast(tr("▶ Siguiendo desde ") + (deviceName ?: tr("el móvil")))
                        }
                    }
                    "queue" -> body.optJSONArray("songs").songs().forEach { Player.addToQueue(it) }
                    "handoff" -> handOffToPhone()
                    "jump" -> Player.jumpTo(Player.index + body.optInt("value", 1))
                    "sleep" -> when (val m = body.optInt("value", 0)) {
                        0 -> SleepTimer.cancel()
                        -1 -> SleepTimer.startEndOfSong()
                        else -> SleepTimer.start(m)
                    }
                    // Abrir una pantalla (también lo usa el mando: "ver en grande en el PC")
                    "ui" -> when (val v = body.optString("value")) {
                        "nowplaying" -> { com.agomm.music.ui.Nav.nowPlayingTab = body.optInt("tab", com.agomm.music.ui.Nav.nowPlayingTab); com.agomm.music.ui.Nav.nowPlaying = true }
                        "close" -> { com.agomm.music.ui.Nav.nowPlaying = false; com.agomm.music.ui.Nav.showShortcuts = false; com.agomm.music.ui.Nav.showEqualizer = false; com.agomm.music.ui.Nav.showSwitcher = false; com.agomm.music.ui.Nav.showImport = false }
                        "home" -> { com.agomm.music.ui.Nav.nowPlaying = false; com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.Home) }
                        "stats" -> com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.Stats)
                        "playlist" -> { com.agomm.music.ui.Nav.nowPlaying = false; com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.PlaylistView(body.optLong("id"))) }
                        "liked" -> { com.agomm.music.ui.Nav.nowPlaying = false; com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.Liked) }
                        "settings" -> com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.Settings)
                        "eq" -> com.agomm.music.ui.Nav.showEqualizer = true
                        "accent" -> com.agomm.music.ui.Accent.choose(body.optString("q", "Verde"))
                        "switcher" -> { com.agomm.music.ui.Nav.switcherQuery = body.optString("q"); com.agomm.music.ui.Nav.showSwitcher = true }
                        "import" -> { com.agomm.music.ui.Nav.importLink = body.optString("q").ifBlank { null }; com.agomm.music.ui.Nav.showImport = true }
                        "search" -> { com.agomm.music.ui.Nav.searchQuery = body.optString("q"); com.agomm.music.ui.Nav.go(com.agomm.music.ui.Screen.Search) }
                        "artist" -> com.agomm.music.ui.openArtist(body.optString("q"))
                        else -> Unit
                    }
                }
            }
            done.countDown()
        }
        done.await(3, java.util.concurrent.TimeUnit.SECONDS)
        return remoteState()
    }

    private fun reply(ex: HttpExchange, code: Int, json: JSONObject) {
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    /** IPs de este PC en la red local (primero las típicas de casa: 192.168.x.x). */
    fun localIps(): List<String> = lanIps()

    private fun lanIps(): List<String> {
        val skip = Regex("virtual|vethernet|vmware|hyper-v|wsl|loopback|bluetooth|tailscale|zerotier|vpn|hamachi", RegexOption.IGNORE_CASE)
        return runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback && !skip.containsMatchIn(it.displayName + " " + it.name) }
                .flatMap { nif -> nif.inetAddresses.toList().filterIsInstance<Inet4Address>().filter { it.isSiteLocalAddress } }
                .map { it.hostAddress }
                .distinct()
                .sortedBy { if (it.startsWith("192.168.")) 0 else if (it.startsWith("10.")) 1 else 2 }
        }.getOrDefault(emptyList())
    }

    private fun newToken(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
        val r = SecureRandom()
        return (1..20).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }

    private fun load() {
        val o = runCatching { JSONObject(file.readText()) }.getOrNull()
        val key = o?.optString("key")?.ifBlank { null }?.let { WinVault.unprotect(it) }
        // Vinculaciones de versiones anteriores (clave sin proteger): hay que volver a escanear el QR
        token = key ?: newToken()
        deviceName = if (key != null) o.optString("device").ifBlank { null } else null
        save()
    }

    private fun save() {
        runCatching { file.writeText(JSONObject().put("v", 3).put("key", WinVault.protect(token) ?: "").put("device", deviceName ?: "").toString()) }
    }
}
