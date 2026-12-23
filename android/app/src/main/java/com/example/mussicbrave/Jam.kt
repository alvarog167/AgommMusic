package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Jam: tus amigos añaden canciones a la cola y votan la siguiente. La música suena donde se crea el Jam.
 *
 * ESTE ARCHIVO ES EL MISMO en el PC y en Android (solo cambia la cabecera): cambia los dos.
 *
 * La sala la lleva el aparato del anfitrión:
 *  - los de su misma Wi-Fi lo buscan por la red y se conectan directamente a él, sin servidor;
 *  - los que están fuera pasan por el servidor, que solo reenvía mensajes (worker.js, JamRoom).
 * Todo va cifrado con una clave que sale del código del Jam. El código no llega nunca al servidor.
 */
object Jam {
    data class Item(val song: Song, val by: String, val byName: String, val votes: Set<String>, val at: Long)
    data class Member(val id: String, val name: String)
    /** [lists]: el anfitrión sabe recibir playlists enteras (desde la 3.12). */
    data class Room(val host: String, val members: List<Member>, val items: List<Item>, val now: Song?, val playing: Boolean, val lists: Boolean = true)
    enum class Link { CONNECTING, WIFI, INTERNET, LOST }

    /** Lo que pone cada app: la dirección del servidor, la sesión, el cifrado y su cola de música. */
    interface Platform {
        val relay: String
        fun headers(path: String): Map<String, String>?
        fun seal(token: String, json: JSONObject): String
        fun open(token: String, text: String): JSONObject?
        /** Las siguientes canciones, en orden. null = el Jam ha terminado. */
        fun queue(songs: List<Song>?)
        /** Android necesita pedir permiso para oír las búsquedas de la Wi-Fi. */
        fun listenWifi(on: Boolean) {}
    }

    lateinit var platform: Platform

    var room by mutableStateOf<Room?>(null)
        private set
    var code by mutableStateOf("")
        private set
    var hosting by mutableStateOf(false)
        private set
    var link by mutableStateOf(Link.CONNECTING)
        private set
    /** Por qué no se ha podido entrar o por qué ha terminado. */
    var notice by mutableStateOf<String?>(null)
    val active: Boolean get() = code.isNotEmpty()

    /** Yo, en este Jam: un código al azar que no dice quién soy. */
    val me: String = hex(ByteArray(8).also { SecureRandom().nextBytes(it) })
    private var myName = ""

    private const val ABC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789" // sin 0/O ni 1/I, que se confunden
    private const val PORT = 47113
    private const val MAX_ITEMS = 300
    const val MAX_EACH = 200
    private const val OLD_EACH = 25 // lo que admite un anfitrión con la 3.11
    private const val MAX_PEOPLE = 30
    private const val MAX_LINE = 100_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { OkHttpClient.Builder().pingInterval(25, TimeUnit.SECONDS).connectTimeout(10, TimeUnit.SECONDS).build() }
    private var token = ""
    private var roomId = ""
    private var session = 0

    fun link(code: String = this.code) = "https://music.gomezcloud.es/j#$code"
    fun normalize(text: String) = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }
    private val linkRe = Regex("""(?:https?://[A-Za-z0-9.:-]+/j/?#|agomm://j/)([0-9A-Za-z]{8})\b""")
    fun codeFrom(text: String?): String? = text?.let { linkRe.find(it)?.groupValues?.get(1)?.uppercase() }

    // ------------------------------------------------------------------ Lo que hace cada uno

    /** Crea un Jam. [outside]: que también puedan entrar los que no están en esta Wi-Fi. */
    suspend fun create(name: String, outside: Boolean) {
        close(tell = true)
        val c = buildString { val r = SecureRandom(); repeat(8) { append(ABC[r.nextInt(ABC.length)]) } }
        begin(c, name)
        synchronized(lock) {
            members.clear(); items.clear(); now = null; playing = false
            members[me] = Seen(myName, Long.MAX_VALUE)
        }
        hosting = true
        link = Link.WIFI
        val s = session
        scope.launch { hostPublisher(s) }
        scope.launch { hostWifi(s) }
        scope.launch { hostSearch(s) }
        if (outside) scope.launch { hostRelay(s) }
        publish()
    }

    /** Entra en el Jam de otro. Vuelve cuando está dentro; si no se puede, lo dice en [notice]. */
    suspend fun join(theCode: String, name: String): Boolean {
        close(tell = true)
        begin(normalize(theCode), name)
        hosting = false
        link = Link.CONNECTING
        val inside = CompletableDeferred<Boolean>()
        val s = session
        scope.launch { guestLoop(s, inside) }
        return inside.await()
    }

    fun add(song: Song) = act("add", null, song)

    /** [addAll], y lo que hay que decirle a quien la carga. */
    fun load(songs: List<Song>): String {
        val r = room ?: return ""
        val there = r.items.mapTo(HashSet()) { it.song.id }.apply { r.now?.let { add(it.id) } }
        val new = songs.distinctBy { it.id }.count { it.id !in there }
        val n = addAll(songs)
        return when {
            new == 0 -> tr("Ya están todas en el Jam")
            n == 0 -> tr("No caben más canciones en el Jam")
            n < new -> tr("Han entrado {0}: no caben más", songsLabel(n))
            else -> tr("Añadidas {0}", songsLabel(n))
        }
    }

    /**
     * Una playlist entera. Entra sin votos: lo que alguien añada o vote suena antes, y la playlist rellena el resto.
     * Devuelve cuántas entran.
     */
    fun addAll(songs: List<Song>): Int {
        val r = room ?: return 0
        val there = r.items.mapTo(HashSet()) { it.song.id }.apply { r.now?.let { add(it.id) } }
        val space = minOf((if (r.lists) MAX_EACH else OLD_EACH) - r.items.count { it.by == me }, MAX_ITEMS - r.items.size)
        val l = songs.filter { okId.matches(it.id) && it.title.isNotBlank() }.distinctBy { it.id }.filter { it.id !in there }.take(maxOf(0, space))
        if (l.isEmpty()) return 0
        if (!r.lists) { l.forEach { add(it) }; return l.size }
        val o = command("list").put("l", JSONArray().apply { l.forEach { put(json(it)) } })
        if (hosting) onCommand(o) else { val text = platform.seal(token, o); scope.launch { wires.forEach { runCatching { it.send(text) } } } }
        return l.size
    }
    fun vote(id: String, on: Boolean) = act("vote", id, null, on)
    fun remove(id: String) = act("remove", id, null)
    fun canRemove(i: Item) = hosting || i.by == me

    /** Salir. Si eres el anfitrión, termina para todos (la música sigue sonando). */
    fun leave() { close(tell = true) }

    /** La app avisa de lo que suena (solo cuenta en el aparato del anfitrión). */
    fun playing(song: Song?, on: Boolean) {
        if (!hosting) return
        synchronized(lock) {
            if (song?.id == now?.id && on == playing) return
            // Al empezar una de la lista, sale de ella
            if (song != null && song.id != now?.id) items.removeAll { it.song.id == song.id }
            now = song
            playing = on
        }
        publish()
    }

    private suspend fun begin(c: String, name: String) {
        myName = clean(name)
        notice = null
        room = null
        // Lento a propósito: así nadie puede ir probando códigos
        val k = withContext(Dispatchers.Default) {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(PBEKeySpec(c.toCharArray(), "agomm-jam-v1".toByteArray(), 60_000, 48 * 8)).encoded
        }
        token = hex(k.copyOfRange(0, 32))
        roomId = hex(k.copyOfRange(32, 48))
        session++
        code = c
    }

    private fun close(tell: Boolean) {
        if (!active) return
        val wasHost = hosting
        if (tell) {
            val bye = if (wasHost) JSONObject().put("end", 1) else command("bye")
            val text = runCatching { platform.seal(token, bye) }.getOrNull()
            if (text != null) wires.forEach { w -> runCatching { w.send(text) } }
        }
        val old = wires.toList()
        wires.clear()
        session++
        code = ""
        hosting = false
        room = null
        scope.launch {
            delay(400) // que dé tiempo a que salga la despedida
            old.forEach { runCatching { it.close(if (wasHost) 4001 else 1000) } }
        }
        runCatching { server?.close() }
        runCatching { search?.close() }
        if (wasHost) { platform.listenWifi(false); platform.queue(null) }
    }

    private fun act(c: String, id: String?, song: Song?, on: Boolean = true) {
        if (!active) return
        val o = command(c)
        id?.let { o.put("id", it) }
        song?.let { o.put("s", json(it)) }
        if (c == "vote") o.put("on", on)
        if (hosting) { onCommand(o); return }
        // Se ve al momento, sin esperar a que conteste el anfitrión
        room = room?.let { r ->
            when (c) {
                "vote" -> r.copy(items = sorted(r.items.map { if (it.song.id == id) it.copy(votes = if (on) it.votes + me else it.votes - me) else it }))
                "remove" -> r.copy(items = r.items.filter { it.song.id != id })
                else -> r
            }
        }
        val text = platform.seal(token, o)
        scope.launch { wires.forEach { runCatching { it.send(text) } } }
    }

    private fun command(c: String) = JSONObject().put("c", c).put("m", me).put("n", myName)

    // ------------------------------------------------------------------ La sala (en el anfitrión)

    private class Seen(val name: String, var at: Long)
    private val lock = Any()
    private val members = LinkedHashMap<String, Seen>()
    private val items = ArrayList<Item>()
    private var now: Song? = null
    private var playing = false
    private val dirty = Channel<Unit>(Channel.CONFLATED)

    private fun sorted(l: List<Item>) = l.sortedWith(compareByDescending<Item> { it.votes.size }.thenBy { it.at })

    private fun onCommand(o: JSONObject) {
        val id = o.optString("m").take(32)
        if (id.isBlank()) return
        var changed = false
        var queue = false
        synchronized(lock) {
            val known = members[id]
            if (known == null && members.size >= MAX_PEOPLE) return
            val name = if (id == me) myName else clean(o.optString("n"))
            if (known == null || known.name != name) { members[id] = Seen(name, System.currentTimeMillis()); changed = true }
            else if (id != me) known.at = System.currentTimeMillis()
            val i = items.indexOfFirst { it.song.id == o.optString("id") }
            when (o.optString("c")) {
                "bye" -> if (id != me) { members.remove(id); changed = true }
                "add" -> song(o.optJSONObject("s"))?.let { s ->
                    val had = items.indexOfFirst { it.song.id == s.id }
                    if (had >= 0) items[had] = items[had].let { it.copy(votes = it.votes + id) } // ya estaba: cuenta como voto
                    else if (items.size < MAX_ITEMS && items.count { it.by == id } < MAX_EACH) items += Item(s, id, name, setOf(id), System.currentTimeMillis())
                    changed = true; queue = true
                }
                "list" -> o.optJSONArray("l")?.let { a ->
                    val at = System.currentTimeMillis()
                    val there = items.mapTo(HashSet()) { it.song.id }
                    var mine = items.count { it.by == id }
                    for (k in 0 until minOf(a.length(), MAX_EACH)) {
                        if (items.size >= MAX_ITEMS || mine >= MAX_EACH) break
                        val s = song(a.optJSONObject(k)) ?: continue
                        if (s.id != now?.id && there.add(s.id)) { items += Item(s, id, name, emptySet(), at + k); mine++ }
                    }
                    changed = true; queue = true
                }
                "vote" -> if (i >= 0) {
                    items[i] = items[i].let { it.copy(votes = if (o.optBoolean("on", true)) it.votes + id else it.votes - id) }
                    changed = true; queue = true
                }
                "remove" -> if (i >= 0 && (id == me || items[i].by == id)) { items.removeAt(i); changed = true; queue = true }
            }
        }
        if (changed) publish()
        if (queue) platform.queue(synchronized(lock) { sorted(items).map { it.song } })
    }

    private fun snapshot() = synchronized(lock) {
        Room(myName, members.map { Member(it.key, it.value.name) }, sorted(items), now, playing)
    }

    private fun publish() { if (hosting) { room = snapshot(); dirty.trySend(Unit) } }

    /** Manda la sala a todos: enseguida si cambia algo, y cada 15 s para que sepan que sigue viva. */
    private suspend fun hostPublisher(s: Int) {
        var last = 0L
        while (session == s) {
            val changed = kotlinx.coroutines.withTimeoutOrNull(5_000) { dirty.receive() } != null
            if (session != s) return
            val limit = System.currentTimeMillis() - 70_000
            if (synchronized(lock) { members.entries.removeAll { it.key != me && it.value.at < limit } }) room = snapshot()
            else if (!changed && System.currentTimeMillis() - last < 15_000) continue
            last = System.currentTimeMillis()
            var r = snapshot()
            var text = platform.seal(token, JSONObject().put("s", json(r)))
            // Una lista larguísima no cabe en un mensaje: se manda lo primero, que es lo que va a sonar
            while (text.length > MAX_LINE - 2_000 && r.items.size > 10) { r = r.copy(items = r.items.take(r.items.size * 3 / 4)); text = platform.seal(token, JSONObject().put("s", json(r))) }
            wires.forEach { runCatching { it.send(text) } }
            delay(400)
        }
    }

    // ------------------------------------------------------------------ Conexiones

    private interface Wire { fun send(text: String); fun close(code: Int) }
    private val wires = CopyOnWriteArrayList<Wire>()
    private var server: ServerSocket? = null
    private var search: DatagramSocket? = null

    /** Conexión directa por la Wi-Fi: una línea cifrada por mensaje. */
    private class Direct(val socket: Socket, latestOnly: Boolean) : Wire {
        // Al invitado le basta con la última versión de la sala; del invitado no se puede perder nada
        private val out = Channel<String>(if (latestOnly) Channel.CONFLATED else 64)
        private val writer: Job = scope.launch {
            runCatching { val o = socket.getOutputStream(); for (t in out) { o.write((t + "\n").toByteArray()); o.flush() } }
            runCatching { socket.close() }
        }
        override fun send(text: String) { out.trySend(text) }
        override fun close(code: Int) { out.close(); writer.invokeOnCompletion { runCatching { socket.close() } }; scope.launch { delay(500); runCatching { socket.close() } } }
    }

    private fun readLine(i: InputStream): String? {
        val b = java.io.ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return null
            if (c == '\n'.code) return b.toString("UTF-8")
            if (b.size() >= MAX_LINE) return null
            b.write(c)
        }
    }

    private suspend fun hostWifi(s: Int) {
        val ss = runCatching { ServerSocket(0, 40) }.getOrNull() ?: return
        server = ss
        while (session == s) {
            val c = runCatching { ss.accept() }.getOrNull() ?: break
            if (wires.size > MAX_PEOPLE + 5) { runCatching { c.close() }; continue }
            scope.launch {
                var w: Direct? = null
                runCatching {
                    c.tcpNoDelay = true
                    c.soTimeout = 8_000 // quien no sepa la clave, fuera enseguida
                    val i = c.getInputStream().buffered()
                    while (session == s) {
                        val o = platform.open(token, readLine(i) ?: break) ?: break
                        if (w == null) { w = Direct(c, latestOnly = true); wires += w!!; c.soTimeout = 70_000 }
                        onCommand(o)
                        dirty.trySend(Unit)
                    }
                }
                w?.let { wires -= it; it.close(1000) } ?: runCatching { c.close() }
            }
        }
        runCatching { ss.close() }
    }

    /** Contesta a los invitados de la Wi-Fi que preguntan dónde está este Jam. */
    private suspend fun hostSearch(s: Int) {
        platform.listenWifi(true)
        val d = runCatching { DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress(PORT)) } }.getOrNull() ?: return
        search = d
        val buf = ByteArray(200)
        while (session == s) {
            val p = DatagramPacket(buf, buf.size)
            if (runCatching { d.receive(p) }.isFailure) break
            val port = server?.localPort ?: continue
            if (String(p.data, 0, p.length) == "AGJAM? $roomId") runCatching { val r = "AGJAM! $roomId $port".toByteArray(); d.send(DatagramPacket(r, r.size, p.socketAddress)) }
        }
        runCatching { d.close() }
    }

    private suspend fun hostRelay(s: Int) {
        var wait = 2_000L
        while (session == s) {
            val at = System.currentTimeMillis()
            val end = relay(s, "host") { onCommand(it); dirty.trySend(Unit) }
            if (session != s || end == 409) return // 409: ese código ya es de otro; con la Wi-Fi sigue valiendo
            wait = if (System.currentTimeMillis() - at > 60_000) 2_000 else (wait * 2).coerceAtMost(30_000)
            delay(wait)
        }
    }

    /** Conexión por internet. Vuelve al cortarse, con el motivo (código HTTP o de cierre; 0 = sin red). */
    private suspend fun relay(s: Int, role: String, onOpen: () -> Unit = {}, got: (JSONObject) -> Unit): Int {
        val path = "/acc/jam/$roomId"
        val h = platform.headers(path) ?: return 401
        val done = CompletableDeferred<Int>()
        val rq = Request.Builder().url(platform.relay.trimEnd('/') + "$path?r=$role").apply { h.forEach { (k, v) -> header(k, v) } }.build()
        var wire: Wire? = null
        val ws = http.newWebSocket(rq, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (session != s) { webSocket.close(1000, null); return }
                wire = object : Wire {
                    override fun send(text: String) { webSocket.send(text) }
                    override fun close(code: Int) { webSocket.close(code, null) }
                }.also { wires += it }
                onOpen()
                dirty.trySend(Unit)
            }
            override fun onMessage(webSocket: WebSocket, text: String) { if (session == s) platform.open(token, text)?.let(got) }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); done.complete(code) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { done.complete(code) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { done.complete(response?.code ?: 0) }
        })
        try { return done.await() } finally { wire?.let { wires -= it }; if (!done.isCompleted) ws.cancel() }
    }

    // ------------------------------------------------------------------ El invitado

    private var heard = 0L

    private suspend fun guestLoop(s: Int, inside: CompletableDeferred<Boolean>) {
        var lostAt = 0L
        fun fail(text: String) {
            if (session != s) { inside.complete(false); return }
            notice = text
            close(tell = false)
            inside.complete(false)
        }
        val got: (JSONObject) -> Unit = { o ->
            heard = System.currentTimeMillis()
            if (o.has("end")) fail(tr("El Jam ha terminado"))
            else o.optJSONObject("s")?.let { r -> if (session == s) { room = room(r); inside.complete(true) } }
        }
        while (session == s) {
            val wifi = if (test == 2) null else findOnWifi()
            var end = -1
            if (session != s) break
            if (wifi != null) end = direct(s, wifi, got)
            if (session != s) break
            // Por internet solo si en la Wi-Fi no está
            if (end == -1) end = coroutineRelay(s, got)
            if (session != s) break
            if (room == null) {
                return fail(when (end) {
                    404 -> tr("No encuentro ese Jam. Mira que el código esté bien y que siga abierto")
                    409 -> tr("Este Jam ya está lleno")
                    401 -> tr("Inicia sesión para entrar en un Jam")
                    else -> tr("No se ha podido conectar. Comprueba tu conexión")
                })
            }
            if (end == 4001) return fail(tr("El Jam ha terminado"))
            if (link != Link.LOST) { link = Link.LOST; lostAt = System.currentTimeMillis() }
            if (System.currentTimeMillis() - lostAt > 3 * 60_000) return fail(tr("Se ha perdido la conexión con el Jam"))
            delay(3_000)
        }
        inside.complete(false)
    }

    private suspend fun coroutineRelay(s: Int, got: (JSONObject) -> Unit): Int {
        val beat = scope.launch { heartbeat(s) }
        return try { relay(s, "guest", onOpen = { link = Link.INTERNET; hello() }, got = got) } finally { beat.cancel() }
    }

    private fun hello() { val t = platform.seal(token, command("hi")); wires.forEach { runCatching { it.send(t) } } }

    /** «Sigo aquí» cada 15 s. Si el anfitrión lleva 50 s callado, se corta para volver a buscarlo. */
    private suspend fun heartbeat(s: Int) {
        heard = System.currentTimeMillis()
        while (session == s) {
            delay(15_000)
            if (System.currentTimeMillis() - heard > 50_000) { wires.forEach { it.close(1000) }; heard = System.currentTimeMillis() } else hello()
        }
    }

    /** Las direcciones de mi misma red de casa (como mucho 254 por red). */
    private fun neighbours(): List<InetAddress> = runCatching {
        NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback && !it.isPointToPoint }.flatMap { it.interfaceAddresses.asSequence() }
            .filter { it.address is java.net.Inet4Address && it.address.isSiteLocalAddress && it.networkPrefixLength >= 16 }.map { it.address.address }.distinctBy { it.take(3) }.take(3)
            .flatMap { mine -> (1..254).asSequence().filter { it.toByte() != mine[3] }.map { InetAddress.getByAddress(byteArrayOf(mine[0], mine[1], mine[2], it.toByte())) } }.toList()
    }.getOrDefault(emptyList())

    private suspend fun findOnWifi(): InetSocketAddress? = withContext(Dispatchers.IO) {
        runCatching {
            DatagramSocket().use { d ->
                d.broadcast = true
                d.soTimeout = 450
                val ask = "AGJAM? $roomId".toByteArray()
                val to = HashSet<InetAddress>().apply { add(InetAddress.getByName("255.255.255.255")) }
                runCatching {
                    NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp }.forEach { n -> n.interfaceAddresses.forEach { a -> a.broadcast?.let(to::add) } }
                }
                if (test == 1) to += InetAddress.getLoopbackAddress()
                val buf = ByteArray(200)
                repeat(4) { n ->
                    to.forEach { a -> runCatching { d.send(DatagramPacket(ask, ask.size, a, PORT)) } }
                    // Un iPhone no oye las preguntas al aire (Apple no lo deja): a la segunda se pregunta casa por casa
                    if (n == 1 || n == 2) neighbours().forEach { a -> runCatching { d.send(DatagramPacket(ask, ask.size, a, PORT)) } }
                    val p = DatagramPacket(buf, buf.size)
                    while (runCatching { d.receive(p) }.isSuccess) {
                        val w = String(p.data, 0, p.length).split(" ")
                        val port = w.getOrNull(2)?.toIntOrNull()
                        if (w[0] == "AGJAM!" && w.getOrNull(1) == roomId && port in 1..65535) return@runCatching InetSocketAddress(p.address, port!!)
                    }
                }
                null
            }
        }.getOrNull()
    }

    /** Solo en las pruebas: enseñar una sala inventada, sin conectarse a nada. */
    internal fun preview(r: Room?, theCode: String, host: Boolean) { room = r; code = theCode; hosting = host; link = Link.WIFI }

    /** Solo en las pruebas: 1 = buscar también en este mismo aparato, 2 = como si estuviera en otra red. */
    internal var test = 0

    /** Conectado directamente al anfitrión. -1 = no se ha podido; otro = se ha cortado. */
    private suspend fun direct(s: Int, to: InetSocketAddress, got: (JSONObject) -> Unit): Int = withContext(Dispatchers.IO) {
        val c = Socket()
        var first = true
        var beat: Job? = null
        var w: Direct? = null
        runCatching {
            c.connect(to, 2_500)
            c.tcpNoDelay = true
            c.soTimeout = 60_000
            w = Direct(c, latestOnly = false).also { wires += it }
            hello()
            beat = scope.launch { heartbeat(s) }
            val i = c.getInputStream().buffered()
            while (session == s) {
                val o = platform.open(token, readLine(i) ?: break) ?: break
                if (first) { first = false; link = Link.WIFI }
                got(o)
            }
        }
        beat?.cancel()
        w?.let { wires -= it; it.close(1000) } ?: runCatching { c.close() }
        if (first) -1 else 1000
    }

    // ------------------------------------------------------------------ Datos

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun clean(n: String) = n.filter { !it.isISOControl() }.trim().take(40).ifBlank { tr("Alguien") }

    private fun json(s: Song) = JSONObject().put("id", s.id).put("t", s.title.take(200)).put("a", s.artist.take(200)).put("th", s.thumbnailUrl)
    private val okId = Regex("[A-Za-z0-9_-]{6,64}")
    /** Lo que llega de fuera no se da por bueno: el id acaba siendo el nombre de un archivo. */
    private fun song(o: JSONObject?): Song? {
        val id = o?.optString("id")?.takeIf { okId.matches(it) } ?: return null
        val th = o.optString("th").takeIf { it.startsWith("https://") && it.length < 500 } ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        return Song(id, o.optString("t").take(200).ifBlank { return null }, o.optString("a").take(200), th)
    }

    private fun json(r: Room) = JSONObject().put("h", r.host).put("p", r.playing).put("l", 1)
        .put("now", r.now?.let { json(it) } ?: JSONObject.NULL)
        .put("mem", JSONArray().apply { r.members.forEach { put(JSONObject().put("i", it.id).put("n", it.name)) } })
        .put("it", JSONArray().apply { r.items.forEach { put(JSONObject().put("s", json(it.song)).put("b", it.by).put("bn", it.byName).put("v", JSONArray(it.votes.toList())).put("at", it.at)) } })

    private fun room(o: JSONObject): Room {
        fun JSONArray?.objs() = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
        return Room(clean(o.optString("h")), o.optJSONArray("mem").objs().take(MAX_PEOPLE).map { Member(it.optString("i"), clean(it.optString("n"))) },
            o.optJSONArray("it").objs().take(MAX_ITEMS).mapNotNull { x ->
                val v = x.optJSONArray("v")
                song(x.optJSONObject("s"))?.let { Item(it, x.optString("b"), clean(x.optString("bn")), if (v == null) emptySet() else (0 until v.length()).mapTo(HashSet()) { k -> v.optString(k) }, x.optLong("at")) }
            }, song(o.optJSONObject("now")), o.optBoolean("p"), o.optInt("l") > 0)
    }
}
