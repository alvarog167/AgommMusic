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
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.prefs.Preferences

/**
 * «Escuchando AgommMusic» en tu perfil de Discord, con la portada y por dónde va. Habla con el programa de Discord de este
 * PC (no manda nada por internet) y solo si lo activas. No sale con la sesión privada.
 */
object Discord {
    private val prefs = Preferences.userRoot().node("agommmusic")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** El número de AgommMusic en Discord (es público). Llega con las actualizaciones; sin él, el ajuste no se enseña. */
    var app by mutableStateOf(prefs.get("discord_app", ""))
        private set
    var enabled by mutableStateOf(prefs.getBoolean("discord", false))
        private set

    fun know(id: String) {
        if (id.isBlank() || id == app || !id.all { it.isDigit() }) return
        scope.launch { app = id; prefs.put("discord_app", id); start() }
    }

    fun change(v: Boolean) { enabled = v; prefs.putBoolean("discord", v); start() }

    fun start() {
        job?.cancel()
        if (!enabled || app.isBlank()) return
        job = scope.launch {
            var pipe: Pipe? = null; var shown: String? = null; var began = 0L
            try {
                while (isActive) {
                    val s = Player.current
                    val on = s != null && Player.isPlaying && !Player.isLoading && Player.durationMs > 0 && !Settings.privateSession
                    // El momento en que habría empezado: solo cambia al saltar o parar
                    val start = System.currentTimeMillis() - Player.positionMs
                    val key = if (on) s!!.id else ""
                    if (key != shown || on && kotlin.math.abs(start - began) > 2_500) {
                        if (pipe == null && on) pipe = withContext(Dispatchers.IO) { Pipe.open(app) }
                        val p = pipe
                        if (p != null) {
                            val what = if (on) activity(s!!, start, start + Player.durationMs) else null
                            if (withContext(Dispatchers.IO) { p.show(what) }) { shown = key; began = start } else { p.close(); pipe = null; shown = null }
                        }
                    }
                    delay(if (pipe == null && on) 15_000 else 2_000) // Discord cerrado: se vuelve a mirar de vez en cuando
                }
            } finally {
                pipe?.let { p -> Thread { p.show(null); p.close() }.start() }
            }
        }
    }

    fun activity(s: Song, start: Long, end: Long): JSONObject {
        fun fit(t: String) = t.trim().take(120).let { if (it.length < 2) "$it " .padEnd(2) else it }
        val cover = s.thumbnailUrl.orEmpty()
        return JSONObject().put("type", 2).put("details", fit(s.title)).put("state", fit(s.artist))
            .put("timestamps", JSONObject().put("start", start).put("end", end))
            .put("assets", JSONObject().apply { if (cover.startsWith("https://")) put("large_image", cover) }.put("large_text", "AgommMusic"))
            .apply { if (!LocalMusic.isOne(s.id)) put("buttons", JSONArray().put(JSONObject().put("label", tr("Escuchar en AgommMusic")).put("url", SongLink.of(s)))) }
    }

    /** El canal con el programa de Discord. Se pregunta y se espera la respuesta, siempre por turnos. */
    class Pipe(private val file: RandomAccessFile) {
        fun send(kind: Int, o: JSONObject) {
            val b = o.toString().toByteArray()
            file.write(ByteBuffer.allocate(8 + b.size).order(ByteOrder.LITTLE_ENDIAN).putInt(kind).putInt(b.size).put(b).array())
        }

        fun read(): Pair<Int, JSONObject> {
            val h = ByteArray(8); file.readFully(h)
            val n = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN); val kind = n.getInt(); val size = n.getInt()
            check(size in 0..1_000_000)
            val b = ByteArray(size); file.readFully(b)
            return kind to JSONObject(String(b))
        }

        /** [what] null: quitarlo. false si se ha cortado. */
        fun show(what: JSONObject?): Boolean = runCatching {
            val nonce = UUID.randomUUID().toString()
            send(1, JSONObject().put("cmd", "SET_ACTIVITY").put("nonce", nonce).put("args", JSONObject().put("pid", ProcessHandle.current().pid()).apply { if (what != null) put("activity", what) }))
            while (true) {
                val (kind, o) = read()
                if (kind == 2) return false
                if (kind == 3) { send(4, o); continue }
                if (o.optString("nonce") == nonce) { if (o.optString("evt") == "ERROR") System.err.println("Discord: " + o.optJSONObject("data")?.optString("message")); return true }
            }
            @Suppress("UNREACHABLE_CODE") true
        }.getOrDefault(false)

        fun close() { runCatching { file.close() } }

        companion object {
            fun open(app: String, prefix: String = "discord-ipc-"): Pipe? {
                for (i in 0..9) {
                    val f = runCatching { RandomAccessFile("\\\\.\\pipe\\$prefix$i", "rw") }.getOrNull() ?: continue
                    val p = Pipe(f)
                    if (runCatching { p.send(0, JSONObject().put("v", 1).put("client_id", app)); p.read().first == 1 }.getOrDefault(false)) return p
                    p.close()
                }
                return null
            }
        }
    }
}
