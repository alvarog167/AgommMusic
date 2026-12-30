package com.example.mussicbrave

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tu biblioteca en la cuenta: la misma en todos tus dispositivos (móvil, PC, iPhone).
 *
 * Cada cambio que haces (me gusta, playlists, artistas, recientes) se apunta aquí y, una vez al día
 * (o al pulsar «Sincronizar ahora»), se manda al servidor y se reciben los de tus otros dispositivos.
 * La primera vez que entras con la cuenta, lo que ya tenías en el móvil se suma a la cuenta.
 * Protocolo: AgommRelease/SYNC.md.
 */
object AccountSync {
    /** Cuándo se sincronizó por última vez (0 = nunca). */
    var lastSync by mutableLongStateOf(0L)
        private set
    var syncing by mutableStateOf(false)
        private set
    /** Sube cuando llegan cambios de otros dispositivos (para refrescar la pantalla). */
    var version by mutableLongStateOf(0L)
        private set
    /** Cambios hechos aquí que aún no se han mandado. */
    var pendingCount by mutableStateOf(0)
        private set

    private const val DAY = 24 * 3600_000L
    private const val MAX_OPS = 10
    private val mutex = Mutex()
    private val lock = Any()
    private val muted = ThreadLocal<Boolean>()
    private var app: Context? = null
    private var pending = JSONArray()
    /** Ids de los cambios que se están mandando ahora mismo (a la cuenta o al PC). */
    private val sending = HashSet<String>()
    /** Última vez que se intercambió la biblioteca con el PC por la red de casa (0 = nunca). */
    var lanAt by mutableLongStateOf(0L)
        private set

    private fun prefs(c: Context) = c.getSharedPreferences("account_sync", Context.MODE_PRIVATE)

    fun init(c: Context) {
        if (app != null) return
        val a = c.applicationContext
        app = a
        val p = prefs(a)
        pending = runCatching { JSONArray(p.getString("pending", "[]")) }.getOrDefault(JSONArray())
        // Cambios de antes (sin id): se les pone uno (hace falta para pasarlos al PC por la red de casa)
        for (i in 0 until pending.length()) pending.optJSONObject(i)?.let { if (it.optString("type") != "merge" && it.optString("oid").isBlank()) it.put("oid", newOid()) }
        pendingCount = pending.length()
        lastSync = p.getLong("last", 0L)
        lanAt = p.getLong("lan_ok", 0L)
    }

    private fun newOid() = java.util.UUID.randomUUID().toString().replace("-", "")

    /** Id de este dispositivo en la cuenta (al azar, se crea una vez). */
    fun deviceId(c: Context): String {
        val p = prefs(c)
        p.getString("dev", null)?.let { return it }
        val id = java.util.UUID.randomUUID().toString()
        p.edit().putString("dev", id).apply()
        return id
    }

    fun songJson(s: Song): JSONObject = JSONObject().put("id", s.id).put("t", s.title).put("a", s.artist).put("th", s.thumbnailUrl)

    private val idRegex = Regex("[A-Za-z0-9_-]{6,64}")
    private fun song(o: JSONObject?): Song? {
        o ?: return null
        val id = o.optString("id")
        if (!idRegex.matches(id)) return null
        val th = o.optString("th")
        return Song(id, o.optString("t").take(300), o.optString("a").take(300), if (th.startsWith("https://")) th else "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }
    private fun songs(a: JSONArray?): List<Song> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { song(a.optJSONObject(it)) }

    // ------------------------------------------------------------------ Cambios hechos aquí

    /** Apunta un cambio de la biblioteca (no se apuntan los que llegan de otros dispositivos). */
    fun emit(build: () -> JSONObject) {
        if (muted.get() == true || CloudAccount.email == null) return
        val c = app ?: return
        val op = runCatching(build).getOrNull() ?: return
        op.put("oid", newOid())
        synchronized(lock) {
            val last = if (pending.length() > 0) pending.optJSONObject(pending.length() - 1) else null
            // No se tocan las escuchas ya entregadas al PC o que se están mandando ahora (se perderían las nuevas)
            if (op.optString("type") == "played" && last?.optString("type") == "played" && !last.has("h") && last.optString("oid") !in sending) {
                // Las escuchas del día van juntas en un solo cambio (las 100 últimas, sin repetir)
                val list = last.optJSONArray("songs") ?: JSONArray()
                val s = op.optJSONObject("song") ?: return
                val kept = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.filter { it.optString("id") != s.optString("id") }.takeLast(99)
                last.put("songs", JSONArray(kept).put(s))
            } else {
                if (op.optString("type") == "played") op.put("songs", JSONArray().put(op.remove("song")))
                pending.put(op)
            }
            savePending(c)
        }
        // En una playlist compartida los cambios se mandan enseguida (los demás los ven antes)
        if (isShared(op.optString("pl"))) syncSoon(c)
    }

    /** Hay escuchas nuevas: se suben en la próxima sincronización. */
    fun playsChanged() {}

    private fun savePending(c: Context) {
        pendingCount = pending.length()
        prefs(c).edit().putString("pending", pending.toString()).apply()
    }

    private inline fun <T> quiet(block: () -> T): T {
        muted.set(true)
        try { return block() } finally { muted.set(false) }
    }

    // ------------------------------------------------------------------ Sincronizar

    /** Al abrir la app: si toca (una vez al día) o si este dispositivo aún no ha subido lo suyo. */
    suspend fun syncIfDue(c: Context) {
        init(c)
        if (CloudAccount.email == null) return
        val p = prefs(c)
        if (!p.getBoolean("merged", false)) { runCatching { firstSync(c) }; return }
        Extras.soon(1000)
        val sinceCloud = System.currentTimeMillis() - p.getLong("last", 0L)
        if (sinceCloud >= DAY) {
            // En casa con el PC: el PC hace de puente con la cuenta y aquí no se gasta base de datos
            // (como mucho una semana seguida, y siempre que no quede nada que solo pueda subir el móvil)
            val viaPc = sinceCloud < LAN_MAX_SKIP && runCatching { PcLink.lanSync(c) }.getOrDefault(false) && !hasCloudWork()
            if (!viaPc) runCatching { sync(c) }
        }
        // Cada vez que abres la app: dónde está tu PC (vincularse solo, sin QR)
        runCatching { PcLink.linkWithAccount(c) }
    }

    /**
     * Justo después de entrar con la cuenta: lo que había en este móvil se suma a la cuenta y luego se
     * pone aquí la biblioteca completa de la cuenta.
     */
    suspend fun firstSync(c: Context): String {
        init(c)
        withContext(Dispatchers.IO) {
            val db = PlaylistDatabaseHelper(c)
            val lib = quiet { localLibrary(c, db) }
            synchronized(lock) {
                pending = JSONArray().put(JSONObject().put("type", "merge").put("library", lib))
                savePending(c)
            }
            prefs(c).edit().putLong("since", 0).putLong("psince", 0).putLong("playrow", 0).apply()
        }
        val r = sync(c)
        prefs(c).edit().putBoolean("merged", true).apply()
        withContext(Dispatchers.IO) { runCatching { Extras.sync() } }
        runCatching { PcLink.linkWithAccount(c) }
        return r
    }

    /**
     * Borra la biblioteca entera: playlists, me gusta, artistas seguidos y recientes, aquí, en la cuenta y en tus
     * otros dispositivos. Primero la cuenta: sin conexión no se borra nada (si no, volvería todo al sincronizar).
     * Devuelve null si ha ido bien, o el problema para enseñarlo.
     */
    suspend fun clearLibrary(c: Context): String? {
        init(c)
        val db = PlaylistDatabaseHelper(c)
        if (CloudAccount.email == null) {
            withContext(Dispatchers.IO) { quiet { emptyHere(c, db) } }
            version = System.currentTimeMillis()
            return null
        }
        val offline = tr("No se ha borrado nada: hace falta conexión para borrarla también en tu cuenta")
        // Antes, lo pendiente: si luego algo falla, la cuenta tiene la biblioteca al día y no se pierde nada
        if (sync(c, full = false) != tr("Sincronizado")) return offline
        val before = synchronized(lock) {
            pending.also { pending = JSONArray().put(JSONObject().put("type", "clear").put("oid", newOid())); savePending(c) }
        }
        val said = sync(c, full = true)
        // El servidor contesta con la biblioteca que queda: tiene que estar vacía
        val sent = synchronized(lock) { (0 until pending.length()).none { pending.optJSONObject(it)?.optString("type") == "clear" } }
        if (sent && said == tr("Sincronizado")) {
            val left = withContext(Dispatchers.IO) { db.getAllPlaylists().size + db.getLikedSongs().size }
            if (left > 0) return tr("No se ha podido borrar. Inténtalo más tarde")
            // Lo que el PC nos había pasado y ya no pinta nada
            prefs(c).edit().putString("lan_in", "[]").apply()
            Podcasts.clear(); wipeExtras()
            return null
        }
        // No ha llegado: todo se queda como estaba, con lo que se haya cambiado mientras tanto
        synchronized(lock) {
            val all = JSONArray(before.toString())
            for (i in 0 until pending.length()) pending.optJSONObject(i)?.takeIf { it.optString("type") != "clear" }?.let { all.put(it) }
            pending = all
            savePending(c)
        }
        return offline
    }

    private fun emptyHere(c: Context, db: PlaylistDatabaseHelper) {
        db.replaceFromCloud(emptyList(), emptyList(), emptyList())
        c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).edit().putString("artists", "[]").commit()
        Podcasts.clear()
        wipeExtras()
    }

    private fun wipeExtras() = Extras.wipe(Extras.SHOW, Extras.EPISODE, Extras.FOLDER, Extras.PLACED, Extras.PIN, Extras.COVER, Extras.MOMENT, Extras.CUT, Extras.NOTE, Extras.STATION, Extras.SMART, Extras.DISC).also { Trash.clear() }

    /** Lo que hay ahora en el móvil, en el formato de la cuenta. */
    private fun localLibrary(c: Context, db: PlaylistDatabaseHelper): JSONObject {
        val playlists = JSONArray()
        db.getAllPlaylists().reversed().forEach { pl ->
            playlists.put(JSONObject().put("id", db.uidOf(pl.id)).put("name", pl.name)
                .put("songs", JSONArray().also { a -> db.getSongsForPlaylist(pl.id).forEach { a.put(songJson(it)) } }))
        }
        return JSONObject()
            .put("playlists", playlists)
            .put("liked", JSONArray().also { a -> db.getLikedSongs().forEach { a.put(songJson(it)) } })
            .put("history", JSONArray().also { a -> db.getRecentHistory(100).forEach { a.put(songJson(it)) } })
            .put("followed", runCatching { JSONArray(c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).getString("artists", "[]")) }.getOrDefault(JSONArray()))
    }

    /**
     * Manda lo pendiente y recibe lo de tus otros dispositivos. [full]: pide también la biblioteca
     * entera (así cualquier desajuste se arregla solo). Devuelve un texto para enseñar.
     */
    suspend fun sync(c: Context, full: Boolean = true): String = mutex.withLock {
        init(c)
        if (CloudAccount.email == null) return tr("Inicia sesión primero")
        syncing = true
        try {
            withContext(Dispatchers.IO) { runSync(c, full) }
        } catch (e: CloudAccount.CloudError) {
            e.message ?: tr("No se ha podido sincronizar")
        } catch (e: Exception) {
            tr("No se ha podido conectar con el servidor")
        } finally {
            syncing = false
        }
    }

    private fun runSync(c: Context, fullFirst: Boolean): String {
        val p = prefs(c)
        val db = PlaylistDatabaseHelper(c)
        val dev = deviceId(c)
        var askFull = fullFirst
        var changed = false
        var rounds = 0
        while (rounds++ < 300) {
            // Lo que se manda en esta vuelta: hasta 10 cambios (la fusión inicial va sola). Los ya
            // entregados al PC por la red de casa no: los sube el PC (LanSync)
            val sentOps = ArrayList<JSONObject>()
            val batch = synchronized(lock) {
                val out = JSONArray()
                for (i in 0 until pending.length()) {
                    val op = pending.optJSONObject(i) ?: continue
                    if (op.has("h")) continue
                    if (op.optString("type") == "merge" && out.length() > 0) break
                    out.put(JSONObject(op.toString()).apply { remove("oid"); remove("nl") }.put("cid", i))
                    sentOps += op
                    op.optString("oid").takeIf { it.isNotBlank() }?.let { sending += it }
                    if (op.optString("type") == "merge" || out.length() >= MAX_OPS) break
                }
                out
            }
            val playRow = p.getLong("playrow", 0)
            val own = db.ownPlaysAfterRow(playRow, 500)
            val plays = JSONArray().also { a ->
                own.forEach { (row, e) -> a.put(JSONObject().put("id", "$dev-$row").put("at", e.timestamp).put("ms", e.listenedMs).put("song", songJson(e.song))) }
            }
            val body = JSONObject().put("dev", dev).put("since", p.getLong("since", 0)).put("psince", p.getLong("psince", 0))
                .put("full", askFull).put("ops", batch).put("plays", plays)
            val (code, r) = try {
                CloudAccount.authed("/acc/lib", body)
            } finally {
                synchronized(lock) { sentOps.forEach { sending.remove(it.optString("oid")) } }
            }
            if (code == 401) { CloudAccount.sessionExpired(c); throw CloudAccount.CloudError(tr("La sesión ha caducado: vuelve a iniciar sesión")) }
            if (code != 200 || r == null) throw CloudAccount.CloudError(tr("No se ha podido sincronizar (") + code + ")")
            askFull = false

            // Mandados: fuera de la lista
            if (sentOps.isNotEmpty()) synchronized(lock) {
                val rest = JSONArray()
                for (i in 0 until pending.length()) pending.optJSONObject(i)?.let { op -> if (sentOps.none { it === op }) rest.put(op) }
                pending = rest
                savePending(c)
            }
            if (own.isNotEmpty()) p.edit().putLong("playrow", own.last().first).apply()

            var needFull = false
            r.optJSONObject("snapshot")?.let { snap ->
                quiet { applySnapshot(c, db, snap) }
                changed = true
            }
            r.optJSONArray("ops")?.let { ops ->
                if (ops.length() > 0) changed = true
                quiet { for (i in 0 until ops.length()) if (applyOp(c, db, ops.optJSONObject(i) ?: continue)) needFull = true }
            }
            r.optJSONArray("plays")?.let { a ->
                val list = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
                    song(o.optJSONObject("song"))?.let { PlayEvent(it, o.optLong("at"), o.optLong("ms").coerceIn(0, 6 * 3600_000L), 0L, false) }
                }
                if (list.isNotEmpty()) {
                    db.addCloudPlays(list)
                    runCatching { com.example.mussicbrave.recommend.TasteEngine.invalidateProfile() }
                }
            }
            p.edit().putLong("since", r.optLong("seq", p.getLong("since", 0))).putLong("psince", r.optLong("pseq", p.getLong("psince", 0))).apply()

            val more = r.optBoolean("more") || r.optBoolean("pmore") || own.size >= 500 || (sentOps.isNotEmpty() && hasCloudWork())
            if (needFull) askFull = true
            if (!more && !needFull) break
        }
        lastSync = System.currentTimeMillis()
        p.edit().putLong("last", lastSync).apply()
        if (changed) version = System.currentTimeMillis()
        return tr("Sincronizado")
    }

    /** Pone aquí la biblioteca de la cuenta y vuelve a aplicar encima lo que se haya hecho mientras tanto. */
    private fun applySnapshot(c: Context, db: PlaylistDatabaseHelper, snap: JSONObject) {
        val pls = snap.optJSONArray("playlists") ?: JSONArray()
        val list = (0 until pls.length()).mapNotNull { pls.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Triple(id, o.optString("name").ifBlank { "Playlist" }, songs(o.optJSONArray("songs")))
        }
        db.replaceFromCloud(list, songs(snap.optJSONArray("liked")), songs(snap.optJSONArray("history")))
        val fol = snap.optJSONArray("followed") ?: JSONArray()
        val arr = JSONArray()
        for (i in 0 until fol.length()) fol.optJSONObject(i)?.let { arr.put(JSONObject().put("name", it.optString("name")).put("id", it.optString("id")).put("avatar", it.optString("avatar"))) }
        c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).edit().putString("artists", arr.toString()).commit()
        // Cuáles son compartidas (id del enlace, si es tuya y cuántas personas)
        val sh = JSONObject()
        for (i in 0 until pls.length()) pls.optJSONObject(i)?.let { o -> o.optJSONObject("sh")?.let { sh.put(o.optString("id"), it) } }
        prefs(c).edit().putString("shared", sh.toString()).apply()
        shared = sh
        // Lo hecho aquí que aún no ha llegado al servidor (se mandará en la próxima vuelta)
        val still = synchronized(lock) { JSONArray(pending.toString()) }
        for (i in 0 until still.length()) still.optJSONObject(i)?.takeIf { it.optString("type") != "merge" }?.let { applyOp(c, db, it, again = true) }
        // Y lo que llegó del PC por la red de casa y el PC aún no ha subido a la cuenta
        val fromPc = lanIn(c)
        for (i in 0 until fromPc.length()) fromPc.optJSONObject(i)?.let { applyOp(c, db, it, again = true) }
    }

    /** Aplica un cambio que llega de otro dispositivo. Devuelve true si hay que pedir la biblioteca entera. */
    private fun applyOp(c: Context, db: PlaylistDatabaseHelper, op: JSONObject, /** Ya se aplicó una vez. */ again: Boolean = false): Boolean {
        runCatching {
            val uid = op.optString("pl")
            val pid = if (uid.isNotBlank()) db.localIdOf(uid) else null
            when (op.optString("type")) {
                "refresh" -> return true
                "create" -> if (pid == null && uid.isNotBlank()) db.createFromCloud(uid, op.optString("name").ifBlank { "Playlist" })
                "rename" -> if (pid != null) db.renamePlaylist(pid, op.optString("name").ifBlank { "Playlist" })
                "delete" -> if (pid != null) { if (!again) db.toTrash(pid); db.deletePlaylist(pid) }
                "add" -> if (pid != null) {
                    val have = db.getSongsForPlaylist(pid).map { it.id }.toHashSet()
                    val add = (songs(op.optJSONArray("songs")) + listOfNotNull(song(op.optJSONObject("song")))).filter { have.add(it.id) }
                    if (add.isNotEmpty()) db.addSongsToPlaylist(pid, add)
                }
                "remove" -> if (pid != null) db.removeSongFromPlaylist(pid, op.optString("songId"))
                "reorder" -> if (pid != null) {
                    val order = op.optJSONArray("ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                    val current = db.getSongsForPlaylist(pid)
                    val byId = current.associateBy { it.id }
                    val sorted = order.mapNotNull { byId[it] }.distinctBy { it.id } + current.filter { it.id !in order }
                    if (sorted.map { it.id } != current.map { it.id }) db.reorderPlaylist(pid, sorted)
                }
                "like" -> song(op.optJSONObject("song"))?.let { db.setLiked(it, true) }
                "unlike" -> db.getLikedSongs().firstOrNull { it.id == op.optString("songId") }?.let { db.setLiked(it, false) }
                "played" -> (songs(op.optJSONArray("songs")) + listOfNotNull(song(op.optJSONObject("song")))).forEach { db.addToHistory(it) }
                "clearhistory" -> db.clearHistory()
                "follow", "unfollow" -> {
                    val fp = c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE)
                    val arr = runCatching { JSONArray(fp.getString("artists", "[]")) }.getOrDefault(JSONArray())
                    val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.toMutableList()
                    val id = op.optString("artistId")
                    list.removeAll { it.optString("id") == id }
                    if (op.optString("type") == "follow") list.add(0, JSONObject().put("name", op.optString("name")).put("id", id).put("avatar", op.optString("avatar")))
                    fp.edit().putString("artists", JSONArray(list).toString()).commit()
                }
            }
        }
        return false
    }

    // ------------------------------------------------------------------ Con el PC por la red de casa

    /*
     * Con el móvil y el PC en la misma Wi-Fi, la biblioteca va directa entre los dos (PcLink, ruta
     * /acc/lan; el PC lo atiende en LanSync.kt) y no por el servidor:
     * - Los cambios de aquí se entregan al PC, que los sube a la cuenta con los suyos. Mientras tanto
     *   siguen en «pendientes» marcados "h" (no se suben desde aquí y se vuelven a aplicar si llega la
     *   biblioteca entera de la cuenta). Cuando el PC dice que ya están en la cuenta, se quitan; si dice
     *   que los ha perdido, o pasa una semana, los sube el móvil ("nl": ya no se le entregan al PC).
     * - Los cambios del PC (y los que le llegan de la cuenta) se aplican aquí; los propios del PC se
     *   guardan en "lan_in" hasta que el PC los sube, por si antes llega la biblioteca de la cuenta.
     * Las playlists compartidas siguen yendo directas a la cuenta (las ven otras personas).
     */
    private const val HAND_MAX_AGE = 7 * DAY
    private const val LAN_MAX_SKIP = 7 * DAY
    private const val MAX_LAN_IN = 2000

    fun lanAck(c: Context): String = prefs(c).getString("lan_ack", "") ?: ""

    /** Huella de la cuenta (el PC solo acepta si tiene la misma cuenta; el correo no viaja). */
    private fun lanAccountKey(email: String?): String? {
        val e = email?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: return null
        val d = java.security.MessageDigest.getInstance("SHA-256").digest(("agomm-lan:" + e).toByteArray())
        return d.joinToString("") { "%02x".format(it) }
    }

    /** ¿Queda algo que solo puede subir el móvil a la cuenta? */
    private fun hasCloudWork(): Boolean = synchronized(lock) {
        (0 until pending.length()).any { i -> pending.optJSONObject(i)?.has("h") == false }
    }

    private fun lanIn(c: Context): JSONArray = runCatching { JSONArray(prefs(c).getString("lan_in", "[]")) }.getOrDefault(JSONArray())

    /** Lo que se manda al PC: los cambios aún no entregados y los entregados que faltan por confirmar. Null = no toca. */
    fun lanRequest(c: Context): JSONObject? {
        init(c)
        val key = lanAccountKey(CloudAccount.email) ?: return null
        val p = prefs(c)
        if (!p.getBoolean("merged", false)) return null
        val now = System.currentTimeMillis()
        val ops = JSONArray()
        val wait = JSONArray()
        synchronized(lock) {
            var touched = false
            for (i in 0 until pending.length()) {
                val op = pending.optJSONObject(i) ?: continue
                if (op.optString("type") == "merge") continue
                val oid = op.optString("oid").ifBlank { newOid().also { op.put("oid", it); touched = true } }
                if (op.has("h")) {
                    if (now - op.optLong("ht") < HAND_MAX_AGE) { wait.put(oid); continue }
                    // Una semana sin que el PC lo suba: lo sube el móvil
                    op.remove("h"); op.remove("ht"); op.put("nl", 1); touched = true
                }
                // Lo que ahora mismo se está subiendo a la cuenta tampoco (iría dos veces)
                if (op.has("nl") || oid in sending || isShared(op.optString("pl")) || ops.length() >= 300) continue
                ops.put(JSONObject(op.toString()))
                sending += oid
            }
            if (touched) savePending(c)
        }
        val fromPc = lanIn(c)
        for (i in 0 until fromPc.length()) fromPc.optJSONObject(i)?.optString("oid")?.takeIf { it.isNotBlank() }?.let { wait.put(it) }
        return JSONObject().put("acct", key).put("since", p.getLong("since", 0)).put("ack", lanAck(c)).put("ops", ops).put("wait", wait)
    }

    /** La petición al PC no ha llegado: lo que se iba a entregar sigue como estaba. */
    fun lanFailed(request: JSONObject) {
        val ops = request.optJSONArray("ops") ?: return
        synchronized(lock) { for (i in 0 until ops.length()) ops.optJSONObject(i)?.optString("oid")?.let { sending.remove(it) } }
    }

    /** Respuesta del PC. Devuelve true si ha cambiado algo de la biblioteca de aquí. */
    fun lanApply(c: Context, request: JSONObject, r: JSONObject): Boolean {
        lanFailed(request)
        if (r.has("err")) return false
        val p = prefs(c)
        val db = PlaylistDatabaseHelper(c)
        fun set(name: String) = r.optJSONArray(name)?.let { a -> (0 until a.length()).map { a.optString(it) }.toHashSet() } ?: hashSetOf()
        val took = set("took")
        val done = set("done")
        val lost = set("lost")
        val now = System.currentTimeMillis()
        // Mis cambios: entregados, ya en la cuenta o perdidos por el PC
        synchronized(lock) {
            val rest = JSONArray()
            for (i in 0 until pending.length()) {
                val op = pending.optJSONObject(i) ?: continue
                val oid = op.optString("oid")
                when {
                    oid.isBlank() -> {}
                    oid in done -> continue
                    op.has("h") && oid in lost -> { op.remove("h"); op.remove("ht"); op.put("nl", 1) }
                    !op.has("h") && !op.has("nl") && oid in took -> { op.put("h", 1); op.put("ht", now) }
                }
                rest.put(op)
            }
            pending = rest
            savePending(c)
        }
        var changed = false
        // Lo del PC
        val keep = ArrayList<JSONObject>()
        val old = lanIn(c)
        for (i in 0 until old.length()) old.optJSONObject(i)?.let { o -> if (o.optString("oid") !in done && o.optString("oid") !in lost && now - o.optLong("at", now) < HAND_MAX_AGE) keep += o }
        quiet {
            r.optJSONObject("library")?.let { lib ->
                applyPcLibrary(c, db, lib)
                val pcSince = r.optLong("since", 0)
                if (pcSince > p.getLong("since", 0)) p.edit().putLong("since", pcSince).apply()
                changed = true
            }
            r.optJSONArray("ops")?.let { ops ->
                for (i in 0 until ops.length()) {
                    val op = ops.optJSONObject(i) ?: continue
                    applyOp(c, db, op)
                    changed = true
                    // Los del propio PC: hasta que estén en la cuenta (los de la cuenta ya lo están)
                    if (!op.has("c") && op.optString("oid").isNotBlank()) keep += JSONObject(op.toString()).put("at", now)
                }
            }
        }
        val e = p.edit().putString("lan_in", JSONArray(keep.takeLast(MAX_LAN_IN)).toString()).putLong("lan_ok", now)
        r.optString("ack").takeIf { it.isNotBlank() }?.let { e.putString("lan_ack", it) }
        e.apply()
        lanAt = now
        if (changed) version = now
        return changed
    }

    /** La biblioteca entera del PC (igual que la de la cuenta, pero por la red de casa). */
    private fun applyPcLibrary(c: Context, db: PlaylistDatabaseHelper, lib: JSONObject) {
        val pls = lib.optJSONArray("playlists") ?: JSONArray()
        val list = (0 until pls.length()).mapNotNull { pls.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            Triple(id, o.optString("name").ifBlank { "Playlist" }, songs(o.optJSONArray("songs")))
        }
        db.replaceFromCloud(list, songs(lib.optJSONArray("liked")), songs(lib.optJSONArray("history")))
        val fol = lib.optJSONArray("followed") ?: JSONArray()
        val arr = JSONArray()
        for (i in 0 until fol.length()) fol.optJSONObject(i)?.let { arr.put(JSONObject().put("name", it.optString("name")).put("id", it.optString("id")).put("avatar", it.optString("avatar"))) }
        c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).edit().putString("artists", arr.toString()).commit()
        // Encima, lo de aquí que el PC aún no tiene (lo entregado y lo del PC ya viene dentro)
        val still = synchronized(lock) { JSONArray(pending.toString()) }
        for (i in 0 until still.length()) still.optJSONObject(i)?.takeIf { it.optString("type") != "merge" && !it.has("h") }?.let { applyOp(c, db, it, again = true) }
    }

    // ------------------------------------------------------------------ Playlists compartidas

    data class ShareInfo(val id: String, val own: Boolean, val people: Int)
    data class ShareLinks(val url: String, val collabUrl: String?)

    private var shared: JSONObject? = null
    private fun sharedMap(): JSONObject = shared ?: runCatching { JSONObject(app?.let { prefs(it).getString("shared", "{}") } ?: "{}") }.getOrDefault(JSONObject()).also { shared = it }

    /** Si la playlist (id de la cuenta) es compartida: su enlace, si es tuya y cuántas personas la tienen. */
    fun shareInfo(uid: String?): ShareInfo? {
        val o = uid?.takeIf { it.isNotBlank() }?.let { sharedMap().optJSONObject(it) } ?: return null
        return ShareInfo(o.optString("id"), o.optBoolean("own"), o.optInt("n", 1))
    }
    fun shareInfo(c: Context, localId: Long): ShareInfo? = shareInfo(uidOf(c, localId))
    private fun isShared(uid: String?) = shareInfo(uid) != null
    fun uidOf(c: Context, localId: Long): String? = runCatching { PlaylistDatabaseHelper(c).uidOf(localId) }.getOrNull()

    private val soonScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    private var soonJob: kotlinx.coroutines.Job? = null
    private var lastShared = 0L

    /** Manda lo pendiente dentro de unos segundos (juntando los cambios seguidos). */
    private fun syncSoon(c: Context) {
        soonJob?.cancel()
        soonJob = soonScope.launch { kotlinx.coroutines.delay(4000); runCatching { sync(c, full = false) } }
    }

    /** Al abrir una playlist compartida: trae lo que hayan añadido los demás (como mucho cada 20 s). */
    suspend fun refreshShared(c: Context, localId: Long) {
        if (shareInfo(c, localId) == null || System.currentTimeMillis() - lastShared < 20_000) return
        lastShared = System.currentTimeMillis()
        runCatching { sync(c, full = false) }
    }

    /** Enlaces para compartir una playlist tuya (la primera vez se convierte en compartida). Null si no se puede. */
    suspend fun shareLinks(c: Context, localId: Long): ShareLinks? {
        if (CloudAccount.email == null) return null
        val uid = uidOf(c, localId) ?: return null
        // Primero lo pendiente: la playlist tiene que existir ya en la cuenta
        if (sync(c, full = false) != tr("Sincronizado")) return null
        val (code, r) = withContext(Dispatchers.IO) { runCatching { CloudAccount.authed("/acc/share", JSONObject().put("pl", uid)) }.getOrNull() } ?: return null
        if (code != 200 || r == null) return null
        if (!isShared(uid)) sync(c, full = true) // ahora sale como compartida en todos tus dispositivos
        return ShareLinks(r.optString("url"), r.optString("curl").takeIf { it.startsWith("http") })
    }

    /** Enlace de una lista que no es una playlist tuya (un mix, un álbum…): queda como una foto fija. */
    suspend fun shareList(name: String, songs: List<Song>): ShareLinks? {
        if (CloudAccount.email == null || songs.isEmpty()) return null
        val list = JSONArray().apply { songs.distinctBy { it.id }.take(500).forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("th", it.thumbnailUrl)) } }
        val (code, r) = withContext(Dispatchers.IO) { runCatching { CloudAccount.authed("/acc/share/list", JSONObject().put("name", name).put("songs", list)) }.getOrNull() } ?: return null
        return if (code == 200 && r != null) ShareLinks(r.optString("url"), null) else null
    }

    /** La imagen que enseña WhatsApp al mandar el enlace. */
    suspend fun sharePreview(url: String, jpeg: ByteArray) {
        val id = SharedPlaylist.parseShareLink(url)?.shareId ?: return
        withContext(Dispatchers.IO) { runCatching { CloudAccount.authed("/acc/share/img", JSONObject().put("id", id).put("jpg", android.util.Base64.encodeToString(jpeg, android.util.Base64.NO_WRAP))) } }
    }

    /** Unirse a una playlist colaborativa. Devuelve null si ha ido bien o el problema para enseñarlo. */
    suspend fun joinShared(c: Context, id: String, key: String): String? {
        if (CloudAccount.email == null) return tr("Inicia sesión para colaborar")
        val (code, r) = withContext(Dispatchers.IO) { runCatching { CloudAccount.authed("/acc/share/join", JSONObject().put("id", id).put("c", key)) }.getOrNull() } ?: return tr("No se ha podido conectar con el servidor")
        when (code) {
            200 -> {}
            403 -> return tr("Ese enlace para colaborar ya no vale: pide uno nuevo")
            404 -> return tr("Esta playlist ya no está compartida")
            409 -> return tr("Esta playlist ya tiene el máximo de personas")
            401 -> return tr("La sesión ha caducado: vuelve a iniciar sesión")
            else -> return tr("No se ha podido unir (") + code + ")"
        }
        if (r == null) return tr("No se ha podido unir")
        sync(c, full = true)
        return null
    }

    /** La playlist de un enlace (para verla antes de guardarla o unirte). */
    class SharedList(val name: String, val songs: List<Song>, val by: String)
    suspend fun fetchShared(id: String): SharedList? = withContext(Dispatchers.IO) {
        runCatching {
            val (code, o) = CloudAccount.publicGet("/p/$id.json")
            if (code != 200 || o == null) null else SharedList(o.optString("name").ifBlank { tr("Playlist compartida") }, songs(o.optJSONArray("songs")), o.optString("by"))
        }.getOrNull()
    }

    // ------------------------------------------------------------------ Cerrar sesión

    /**
     * Al cerrar sesión: primero se manda lo pendiente; luego la biblioteca de este móvil se vacía
     * (está a salvo en la cuenta) para que otra cuenta no se la lleve.
     */
    suspend fun beforeLogout(c: Context): Boolean {
        init(c)
        // Lo entregado al PC por la red de casa lo sube ahora el propio móvil (repetido no hace daño)
        synchronized(lock) {
            for (i in 0 until pending.length()) pending.optJSONObject(i)?.let { if (it.has("h")) { it.remove("h"); it.remove("ht"); it.put("nl", 1) } }
            savePending(c)
        }
        val ok = sync(c, full = false) == tr("Sincronizado")
        if (!ok) return false
        withContext(Dispatchers.IO) {
            val db = PlaylistDatabaseHelper(c)
            quiet { db.replaceFromCloud(emptyList(), emptyList(), emptyList()) }
            c.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).edit().putString("artists", "[]").commit()
            Extras.sync()
            Podcasts.clear()
            Extras.forget(); Trash.clear()
            synchronized(lock) { pending = JSONArray(); savePending(c) }
            prefs(c).edit().remove("merged").remove("since").remove("psince").remove("last").remove("shared")
                .remove("lan_ack").remove("lan_in").remove("lan_ok").apply()
            lanAt = 0L
            shared = null
        }
        lastSync = 0L
        version = System.currentTimeMillis()
        return true
    }
}
