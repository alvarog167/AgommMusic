package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.mussicbrave.ui.components.hiResThumbnail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import kotlin.math.abs

data class CastDevice(val id: String, val name: String, val model: String, val host: String, val port: Int)

/**
 * La música en un Chromecast, una tele o un altavoz con Google Cast. El reproductor del móvil sigue mandando (cola, letra,
 * notificación, coche…) pero callado, y el aparato va detrás: cada canción, pausa y salto se le manda, y el móvil se pone
 * a su compás. El audio se lo da el propio móvil por la Wi-Fi, así que también valen las descargas.
 */
@OptIn(UnstableApi::class)
object Casting {
    private val _devices = MutableStateFlow<List<CastDevice>>(emptyList())
    val devices: StateFlow<List<CastDevice>> = _devices
    /** Donde suena ahora, o null: en el móvil. */
    private val _current = MutableStateFlow<CastDevice?>(null)
    val current: StateFlow<CastDevice?> = _current
    private val _connecting = MutableStateFlow<String?>(null)
    val connecting: StateFlow<String?> = _connecting
    private val _volume = MutableStateFlow(0.5f)
    val volume: StateFlow<Float> = _volume
    /** Algo que contar («No se ha podido conectar…»); quien lo enseña lo borra. */
    val notice = MutableStateFlow<String?>(null)

    @Volatile var active = false
        private set

    private lateinit var app: Context
    private var player: ExoPlayer? = null
    private var scope: CoroutineScope? = null
    private var link: CastLink? = null
    private var server: AudioServer? = null
    private var poll: Job? = null
    /** La que está cargada en el aparato, y si ya ha empezado a sonar allí. */
    private var loaded: String? = null
    private var started = false
    private var ownSeek = false
    /** Hasta entonces lo que diga el aparato puede ser de antes de la última orden. */
    private var settle = 0L

    fun attach(context: Context, p: ExoPlayer, s: CoroutineScope) { app = context.applicationContext; player = p; scope = s; p.addListener(listener) }
    fun detach() { disconnect(); player?.removeListener(listener); player = null; scope = null }

    // ------------------------------------------------------------------ Buscar aparatos

    private var search: NsdManager.DiscoveryListener? = null

    fun find(context: Context) {
        if (search != null) return
        val nsd = context.applicationContext.getSystemService(NsdManager::class.java) ?: return
        val queue = ArrayDeque<NsdServiceInfo>(); var busy = false
        // Android solo sabe preguntar los datos de uno en uno
        fun next() {
            val s = synchronized(queue) { if (busy) return; queue.removeFirstOrNull()?.also { busy = true } } ?: return
            fun done() { synchronized(queue) { busy = false }; next() }
            @Suppress("DEPRECATION")
            runCatching {
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) = done()
                    override fun onServiceResolved(i: NsdServiceInfo) {
                        val host = i.host?.hostAddress
                        fun text(k: String) = i.attributes[k]?.let { String(it) }.orEmpty()
                        if (host != null) {
                            val d = CastDevice(text("id").ifBlank { i.serviceName }, text("fn").ifBlank { i.serviceName }, text("md"), host, i.port)
                            _devices.update { l -> (l.filter { it.id != d.id } + d).sortedBy { it.name.lowercase() } }
                        }
                        done()
                    }
                })
            }.onFailure { done() }
        }
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, code: Int) { search = null }
            override fun onStopDiscoveryFailed(type: String, code: Int) = Unit
            override fun onServiceFound(s: NsdServiceInfo) { synchronized(queue) { queue += s }; next() }
            override fun onServiceLost(s: NsdServiceInfo) = Unit
        }
        search = l
        runCatching { nsd.discoverServices("_googlecast._tcp", NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { search = null }
    }

    fun stopFinding(context: Context) {
        search?.let { l -> runCatching { context.applicationContext.getSystemService(NsdManager::class.java)?.stopServiceDiscovery(l) } }
        search = null
    }

    // ------------------------------------------------------------------ Conectar

    /** [from]: por dónde llega el aparato al móvil; vacío, la dirección de la Wi-Fi (en las pruebas, otra). */
    fun connect(d: CastDevice, from: String = "") {
        val s = scope ?: return
        if (_connecting.value != null || _current.value?.id == d.id) return
        disconnect()
        _connecting.value = d.id
        s.launch(Dispatchers.IO) {
            val audio = runCatching { AudioServer(app) }.getOrNull()
            var l: CastLink? = null
            val ok = runCatching {
                checkNotNull(audio)
                l = CastLink(d.host, d.port, Events { l })
                l!!.open { s.launch { repeat(50) { if (link == null) delay(20) }; if (link === l) begin(d) } }
                true
            }.getOrDefault(false)
            launch(Dispatchers.Main) {
                if (!ok) { audio?.close(); l?.close(); _connecting.value = null; notice.value = tr("No se ha podido conectar con ") + d.name; return@launch }
                link = l; server = audio; base = "http://" + from.ifBlank { l!!.address + ":" + audio!!.port }
                delay(12_000)
                if (link === l && _connecting.value == d.id) { disconnect(); notice.value = d.name + tr(" no responde") }
            }
        }
    }

    private var base = ""

    private fun begin(d: CastDevice) {
        val p = player ?: return
        active = true
        _connecting.value = null; _current.value = d
        p.volume = 0f
        load(p.currentMediaItem, p.currentPosition)
        poll = scope?.launch { while (isActive) { delay(5_000); link?.ask() } }
    }

    /** Vuelve a sonar en el móvil. */
    fun disconnect() {
        val was = active
        active = false
        poll?.cancel(); link?.close(); server?.close()
        link = null; server = null; loaded = null; started = false
        _current.value = null; _connecting.value = null
        if (was) player?.volume = 1f
    }

    fun changeVolume(v: Float) { _volume.value = v.coerceIn(0f, 1f); link?.volume(_volume.value) }

    // ------------------------------------------------------------------ El móvil manda…

    private fun load(item: MediaItem?, atMs: Long) {
        val l = link ?: return; val a = server ?: return
        val id = item?.mediaId ?: return
        loaded = id; started = false; settle = now() + 1500
        val m = item.mediaMetadata; val play = player?.playWhenReady == true
        scope?.launch(Dispatchers.IO) {
            val fm = com.example.mussicbrave.Stations.known(id)
            val mime = if (fm == null) a.mime(id) else if (fm.hls) "application/x-mpegURL" else "audio/mpeg"
            if (loaded == id && link === l) l.load(id, fm?.url ?: (base + a.path(id)), mime, m.title?.toString().orEmpty(), m.artist?.toString().orEmpty(), m.artworkUri?.let { hiResThumbnail(ArtworkProvider.original(it)) }?.takeIf { it.startsWith("http") }.orEmpty(), atMs / 1000.0, play)
        }
    }

    private fun now() = android.os.SystemClock.elapsedRealtime()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) { if (active && (item?.mediaId != loaded || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)) load(item, player?.currentPosition ?: 0) }

        override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
            if (!active) return
            settle = now() + 1500
            if (play) link?.play() else link?.pause()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (!active || reason != Player.DISCONTINUITY_REASON_SEEK || old.mediaItemIndex != new.mediaItemIndex) return
            if (ownSeek) { ownSeek = false; return }
            settle = now() + 1500
            link?.seek(new.positionMs / 1000.0)
        }

        // El fundido, el temporizador… suben el volumen a su aire: aquí, siempre callado
        override fun onVolumeChanged(v: Float) { if (active && v > 0f) player?.volume = 0f }
    }

    // ------------------------------------------------------------------ …y se pone a su compás

    private class Events(private val who: () -> CastLink?) : CastLink.Events {
        private fun main(what: () -> Unit) { scope?.launch { if (link != null && link === who()) what() } }
        override fun onVolume(level: Float) = main { _volume.value = level }
        override fun onGone() = main {
            val name = _current.value?.name
            player?.pause() // que no se ponga a sonar de golpe en el móvil
            disconnect()
            if (name != null) notice.value = tr("Ya no suena en {0}", name)
        }
        override fun onMedia(state: String, idle: String, id: String, seconds: Double) = main { heard(state, idle, id, seconds) }
    }

    private fun heard(state: String, idle: String, id: String, seconds: Double) {
        val p = player ?: return
        if (!active || id.isNotEmpty() && id != loaded) return
        when (state) {
            "PLAYING" -> {
                val drift = p.currentPosition - (seconds * 1000).toLong()
                if (!started || abs(drift) > 700 && now() > settle) { started = true; if (abs(drift) > 150) { ownSeek = true; p.seekTo((seconds * 1000).toLong()) } }
                if (!p.playWhenReady && now() > settle) p.play()
            }
            // Pausado desde la tele, el altavoz o su mando
            "PAUSED" -> if (started && p.playWhenReady && now() > settle) p.pause()
            "IDLE" -> when (idle) {
                "FINISHED" -> if (started && p.repeatMode == Player.REPEAT_MODE_ONE) load(p.currentMediaItem, 0) // Van a la par: al móvil le queda un suspiro y pasa él solo
                    else if (started && p.duration - p.currentPosition > 3_000 && p.hasNextMediaItem()) p.seekToNextMediaItem()
                "ERROR", "LOAD_FAILED" -> { notice.value = tr("Esa canción no se puede poner en ") + _current.value?.name; loaded = null; if (p.hasNextMediaItem()) p.seekToNextMediaItem() else p.pause() }
            }
        }
    }
}

/** Le da el audio al aparato por la Wi-Fi. Solo mientras suena allí, y solo a quien sepa la dirección (cambia cada vez). */
@OptIn(UnstableApi::class)
private class AudioServer(context: Context) {
    private val app = context.applicationContext
    private val secret = UUID.randomUUID().toString().replace("-", "")
    private val socket = ServerSocket(0, 20)
    private val factory = AudioCache.playbackFactory(app)
    private val kinds = java.util.concurrent.ConcurrentHashMap<String, String>()
    val port: Int get() = socket.localPort

    init {
        Thread({
            while (true) { val c = runCatching { socket.accept() }.getOrNull() ?: break; Thread({ runCatching { c.use { serve(it) } } }, "cast-audio").apply { isDaemon = true }.start() }
        }, "cast-server").apply { isDaemon = true }.start()
    }

    fun path(id: String) = "/$secret/$id"

    /** De dónde se lee [id] y cómo se pide: un archivo tuyo, de donde está; lo demás, de la caché. */
    private fun source(id: String) = if (com.example.mussicbrave.LocalMusic.isOne(id)) androidx.media3.datasource.DefaultDataSource(app, false) else factory.createDataSource()
    private fun ask(id: String) = if (com.example.mussicbrave.LocalMusic.isOne(id)) androidx.media3.datasource.DataSpec(com.example.mussicbrave.LocalMusic.uri(id) ?: throw java.io.FileNotFoundException(id)) else AudioCache.dataSpecFor(id)

    fun close() { runCatching { socket.close() } }

    /** Por cómo empieza el archivo: WebM (Opus) o MP4 (AAC). */
    fun mime(id: String): String = kinds.getOrPut(id) {
        if (com.example.mussicbrave.LocalMusic.isOne(id)) return@getOrPut com.example.mussicbrave.LocalMusic.uri(id)?.let(app.contentResolver::getType) ?: "audio/mpeg"
        val d = source(id); val b = ByteArray(4)
        val n = runCatching { d.open(ask(id).buildUpon().setLength(4).build()); d.read(b, 0, 4) }.getOrDefault(0)
        runCatching { d.close() }
        if (n <= 0) return "audio/mp4"
        if (b[0] == 0x1A.toByte() && n > 1 && b[1] == 0x45.toByte()) "audio/webm" else "audio/mp4"
    }

    private fun serve(c: Socket) {
        c.soTimeout = 15_000
        val lines = c.getInputStream().bufferedReader(Charsets.ISO_8859_1).let { r -> generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.take(60).toList() }
        val (method, path) = lines.firstOrNull()?.split(" ")?.takeIf { it.size >= 2 } ?: return
        val out = c.getOutputStream()
        val id = path.removePrefix("/$secret/")
        if (id == path || !Regex("[A-Za-z0-9_-]{6,20}").matches(id)) { out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); return }
        val range = lines.firstOrNull { it.startsWith("range:", true) }?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val from = range?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val to = range?.groupValues?.get(2)?.toLongOrNull()
        val d = source(id)
        try {
            val rest = d.open(ask(id).buildUpon().setPosition(from).build())
            val total = if (rest == C.LENGTH_UNSET.toLong()) -1L else from + rest
            val length = when { to != null -> to - from + 1; total >= 0 -> rest; else -> -1L }.let { if (total >= 0) minOf(it, rest) else it }
            out.write(buildString {
                append(if (range != null && length >= 0) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
                append("Content-Type: ${mime(id)}\r\nAccept-Ranges: bytes\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n")
                if (length >= 0) append("Content-Length: $length\r\n")
                if (range != null && length >= 0) append("Content-Range: bytes $from-${from + length - 1}/${if (total >= 0) total else "*"}\r\n")
                append("\r\n")
            }.toByteArray())
            if (method == "HEAD") return
            val b = ByteArray(32 * 1024); var left = if (length >= 0) length else Long.MAX_VALUE
            c.soTimeout = 0
            while (left > 0) { val n = d.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) break; out.write(b, 0, n); left -= n }
            out.flush()
        } finally { runCatching { d.close() } }
    }
}
