package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class CastDevice(val id: String, val name: String, val model: String, val host: String, val port: Int)

/**
 * La música en un Chromecast, una tele o un altavoz con Google Cast (igual que en el móvil). El reproductor del PC sigue
 * mandando, pero callado, y el aparato va detrás: cada canción, pausa y salto se le manda, y el PC se pone a su compás.
 */
object Casting {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var devices by mutableStateOf<List<CastDevice>>(emptyList())
        private set
    /** Donde suena ahora, o null: en el PC. */
    var current by mutableStateOf<CastDevice?>(null)
        private set
    var connecting by mutableStateOf<String?>(null)
        private set
    var volume by mutableStateOf(0.5f)
        private set
    val active: Boolean get() = current != null

    private var link: CastLink? = null
    private var server: AudioFiles? = null
    private var follow: Job? = null
    private var base = ""
    private var loaded: String? = null
    private var started = false
    private var settle = 0L
    /** Ya se ha probado con la dirección de internet de esta canción (el cortafuegos no deja entrar al aparato). */
    private var outside = false

    // ------------------------------------------------------------------ Buscar

    /** Pregunta por la red qué aparatos hay; llama mientras el menú esté abierto. */
    suspend fun find() = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { CastFinder.ask(2_500) { d -> scope.launch { devices = (devices.filter { it.id != d.id } + d).sortedBy { it.name.lowercase() } } } } }

    // ------------------------------------------------------------------ Conectar

    fun connect(d: CastDevice) {
        if (connecting != null || current?.id == d.id) return
        disconnect()
        connecting = d.id
        scope.launch(Dispatchers.IO) {
            var l: CastLink? = null
            val files = runCatching { AudioFiles() }.getOrNull()
            val ok = runCatching {
                checkNotNull(files)
                l = CastLink(d.host, d.port, Events { l })
                l!!.open { scope.launch { begin(d, l!!) } }
                true
            }.getOrDefault(false)
            scope.launch {
                if (!ok) { files?.close(); l?.close(); connecting = null; com.agomm.music.ui.Nav.toast(tr("No se ha podido conectar con ") + d.name); return@launch }
                link = l; server = files; base = "http://" + l!!.address + ":" + files!!.port
                delay(12_000)
                if (link === l && connecting == d.id) { disconnect(); com.agomm.music.ui.Nav.toast(d.name + tr(" no responde")) }
            }
        }
    }

    private suspend fun begin(d: CastDevice, l: CastLink) {
        repeat(50) { if (link == null) delay(20) }
        if (link !== l) return
        connecting = null; current = d
        Player.refreshVolume()
        follow = scope.launch {
            var player: Any? = null; var playing: Boolean? = null; var n = 0
            while (isActive) {
                val now = Player.playing()
                if (now != null && now.first !== player) { player = now.first; playing = Player.isPlaying; load(now.second, now.third, com.agomm.music.Stations.known(now.second)?.url) }
                else if (Player.isPlaying != playing) { playing = Player.isPlaying; settle = now() + 1500; if (playing == true) link?.play() else link?.pause() }
                if (++n % 30 == 0) link?.ask()
                delay(150)
            }
        }
    }

    /** Vuelve a sonar en el PC. */
    fun disconnect() {
        val was = active
        follow?.cancel(); link?.close(); server?.close()
        follow = null; link = null; server = null; loaded = null; started = false
        current = null; connecting = null
        if (was) Player.refreshVolume()
    }

    fun changeVolume(v: Float) { volume = v.coerceIn(0f, 1f); link?.volume(volume) }

    /** El usuario ha saltado a otro punto. */
    fun moved(ms: Long) { if (active) { settle = now() + 1500; link?.seek(ms / 1000.0) } }

    private fun now() = System.nanoTime() / 1_000_000

    /** Los tuyos pueden ser de otra clase; lo que baja la aplicación es siempre M4A. */
    internal fun mimeOf(f: File) = when (f.extension.lowercase()) { "mp3" -> "audio/mpeg"; "wav" -> "audio/wav"; "aif", "aiff" -> "audio/aiff"; else -> "audio/mp4" }

    private fun load(id: String, file: File, direct: String? = null) {
        val l = link ?: return; val s = server ?: return; val song = Player.current ?: return
        loaded = id; started = false; outside = direct != null; settle = now() + 1500
        l.load(id, direct ?: (base + s.path(id, file)), com.agomm.music.Stations.known(id)?.let { if (it.hls) "application/x-mpegURL" else "audio/mpeg" } ?: mimeOf(file), song.title, song.artist, song.thumbnailUrl.orEmpty().takeIf { it.startsWith("http") }.orEmpty().replace("hqdefault", "sddefault"), Player.positionMs / 1000.0, Player.isPlaying)
        // Si en unos segundos no ha venido a por ella, es que el cortafuegos no le deja: que la coja de internet
        if (direct == null) scope.launch { delay(6_000); if (link === l && loaded == id && !started && !s.asked(id)) fromOutside(id, file) }
    }

    private suspend fun fromOutside(id: String, file: File) {
        val url = kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { Player.streamUrlFor(id) }.getOrNull() }
        if (loaded == id && url != null) load(id, file, url)
    }

    private class Events(private val who: () -> CastLink?) : CastLink.Events {
        private fun main(what: suspend () -> Unit) { scope.launch { if (link != null && link === who()) what() } }
        override fun onVolume(level: Float) = main { volume = level }
        override fun onGone() = main {
            val name = current?.name
            if (Player.isPlaying) Player.toggle() // que no se ponga a sonar de golpe en el PC
            disconnect()
            if (name != null) com.agomm.music.ui.Nav.toast(tr("Ya no suena en {0}", name))
        }
        override fun onMedia(state: String, idle: String, id: String, seconds: Double) = main { heard(state, idle, id, seconds) }
    }

    private suspend fun heard(state: String, idle: String, id: String, seconds: Double) {
        if (!active || id.isNotEmpty() && id != loaded || Player.isLoading || com.agomm.music.Stations.isOne(loaded)) return // la radio va a su aire
        when (state) {
            "PLAYING" -> {
                val ms = (seconds * 1000).toLong(); val drift = Player.preciseMs.toLong() - ms
                if (!started || abs(drift) > 700 && now() > settle) { started = true; if (abs(drift) > 150) Player.seek(ms, tell = false) }
                if (!Player.isPlaying && now() > settle) Player.toggle()
            }
            // Pausado desde la tele, el altavoz o su mando
            "PAUSED" -> if (started && Player.isPlaying && now() > settle) Player.toggle()
            "IDLE" -> if (idle == "ERROR" || idle == "LOAD_FAILED") {
                val file = Player.playing()?.third
                if (!outside && file != null) fromOutside(loaded ?: return, file)
                else { com.agomm.music.ui.Nav.toast(tr("Esa canción no se puede poner en ") + current?.name); Player.next() }
            }
        }
    }
}

/** Le da el audio al aparato por la red de casa. Solo lo que suena, y solo a quien sepa la dirección (cambia cada vez). */
private class AudioFiles {
    private val secret = UUID.randomUUID().toString().replace("-", "")
    private val socket = ServerSocket(0, 20)
    private val files = ConcurrentHashMap<String, File>()
    private val seen = ConcurrentHashMap.newKeySet<String>()
    val port: Int get() = socket.localPort

    init {
        Thread({
            while (true) { val c = runCatching { socket.accept() }.getOrNull() ?: break; Thread({ runCatching { c.use { serve(it) } } }, "cast-audio").apply { isDaemon = true }.start() }
        }, "cast-server").apply { isDaemon = true }.start()
    }

    fun path(id: String, file: File): String { seen -= id; files[id] = file; return "/$secret/$id" }
    fun asked(id: String) = id in seen
    fun close() { runCatching { socket.close() } }

    private fun serve(c: Socket) {
        c.soTimeout = 15_000
        val lines = c.getInputStream().bufferedReader(Charsets.ISO_8859_1).let { r -> generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.take(60).toList() }
        val (method, path) = lines.firstOrNull()?.split(" ")?.takeIf { it.size >= 2 } ?: return
        val out = c.getOutputStream()
        val id = path.removePrefix("/$secret/")
        val file = files[id]?.takeIf { id != path && it.exists() } ?: run { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
        seen += id
        val total = file.length()
        val range = lines.firstOrNull { it.startsWith("range:", true) }?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val from = (range?.groupValues?.get(1)?.toLongOrNull() ?: 0L)
        if (from >= total) { out.write("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */$total\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
        val to = minOf(range?.groupValues?.get(2)?.toLongOrNull() ?: (total - 1), total - 1)
        out.write(((if (range != null) "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $from-$to/$total\r\n" else "HTTP/1.1 200 OK\r\n") +
            "Content-Type: ${Casting.mimeOf(file)}\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\nContent-Length: ${to - from + 1}\r\n\r\n").toByteArray())
        if (method == "HEAD") return
        RandomAccessFile(file, "r").use { f ->
            f.seek(from)
            val b = ByteArray(32 * 1024); var left = to - from + 1
            while (left > 0) { val n = f.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; out.write(b, 0, n); left -= n }
        }
        out.flush()
    }
}

/** Pregunta en voz alta por la red (mDNS) quién es un Google Cast y lee las respuestas. */
object CastFinder {
    private const val SERVICE = "_googlecast._tcp.local"

    fun ask(ms: Int, found: (CastDevice) -> Unit) {
        val group = InetSocketAddress(InetAddress.getByName("224.0.0.251"), 5353)
        val q = question()
        // Una pregunta por cada red del PC (cable, Wi-Fi…); contestan a quien pregunta
        val sockets = LinkServer.localIps().mapNotNull { ip -> runCatching { DatagramSocket(InetSocketAddress(ip, 0)).apply { soTimeout = 300 } }.getOrNull() }
        try {
            val end = System.nanoTime() + ms * 1_000_000L; var again = 0L
            val b = ByteArray(9000)
            while (System.nanoTime() < end) {
                if (System.nanoTime() > again) { again = System.nanoTime() + 900_000_000L; sockets.forEach { runCatching { it.send(DatagramPacket(q, q.size, group)) } } }
                if (sockets.isEmpty()) return
                for (s in sockets) runCatching {
                    val p = DatagramPacket(b, b.size); s.receive(p)
                    read(b.copyOf(p.length), p.address.hostAddress)?.let(found)
                }
            }
        } finally { sockets.forEach { it.close() } }
    }

    fun question(): ByteArray = ByteArrayOutputStream().apply {
        write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0))
        SERVICE.split(".").forEach { write(it.length); write(it.toByteArray()) }
        write(byteArrayOf(0, 0, 12, 0x80.toByte(), 1)) // PTR, y que contesten solo a este PC
    }.toByteArray()

    /** El aparato que contesta desde [host], o null si la respuesta no es de un Cast. */
    fun read(b: ByteArray, host: String): CastDevice? = runCatching {
        var i = 12
        fun u8(at: Int) = b[at].toInt() and 0xFF
        fun u16(at: Int) = u8(at) shl 8 or u8(at + 1)
        fun name(start: Int): Pair<String, Int> {
            val out = StringBuilder(); var p = start; var after = -1; var hops = 0
            while (true) {
                val n = u8(p)
                if (n == 0) { if (after < 0) after = p + 1; break }
                if (n and 0xC0 == 0xC0) { if (after < 0) after = p + 2; p = (n and 0x3F shl 8) or u8(p + 1); check(++hops < 20); continue }
                if (out.isNotEmpty()) out.append('.')
                out.append(String(b, p + 1, n)); p += n + 1
            }
            return out.toString() to after
        }
        repeat(u16(4)) { i = name(i).second + 4 }
        var port = 0; val text = HashMap<String, String>(); var service = ""
        repeat(u16(6) + u16(8) + u16(10)) {
            val (n, at) = name(i); val type = u16(at); val size = u16(at + 8); val data = at + 10
            if (n.endsWith(SERVICE)) when (type) {
                33 -> { port = u16(data + 4); service = n.substringBefore(".") }
                16 -> { var p = data; while (p < data + size) { val l = u8(p); String(b, p + 1, l).split("=", limit = 2).let { if (it.size == 2) text[it[0]] = it[1] }; p += l + 1 } }
            }
            i = data + size
        }
        if (port == 0 || text.isEmpty()) null else CastDevice(text["id"] ?: service, text["fn"] ?: service, text["md"].orEmpty(), host, port)
    }.getOrNull()
}
