package com.example.mussicbrave

import android.content.Context
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.mussicbrave.ui.LibraryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Vinculación con AgommMusic para Windows.
 *
 * El PC enseña un QR (agomm://link?h=IPs&p=puerto&t=clave&n=nombre). Al escanearlo guardamos esos
 * datos y, mientras la app está abierta, mandamos al PC la biblioteca cuando cambia (playlists,
 * me gusta y recientes) y aplicamos aquí lo que se haya cambiado allí. Todo por la Wi-Fi de casa.
 */
object PcLink {
    private const val PREFS = "pc_link"

    data class Link(val hosts: List<String>, val port: Int, val token: String, val name: String)

    /** Estado para la interfaz. */
    var linkedName by mutableStateOf<String?>(null)
        private set
    var lastSync by mutableLongStateOf(0L)
        private set
    var online by mutableStateOf(false)
        private set
    /** Lo que suena ahora en el PC (título · artista) o null si no suena nada. */
    var pcNowPlaying by mutableStateOf<String?>(null)
        private set
    /** Sube cuando el PC cambia los artistas que sigues (para refrescar la pantalla). */
    var followedVersion by mutableLongStateOf(0L)
        private set


    /** La última conexión con el PC fue por el relevo de internet (fuera de casa): se pregunta menos a menudo. */
    var viaRelay by mutableStateOf(false)
        private set

    /** Lo que el PC nos pasa para seguir escuchando aquí (lo pone la pantalla principal). */
    var onHandoff: ((songs: List<Song>, positionMs: Long, source: String) -> Unit)? = null

    private val changes = MutableStateFlow(0L)
    private val major = MutableStateFlow(0L)
    @Volatile private var syncedMajor = 0L
    private val mutex = Mutex()

    fun init(context: Context) {
        // Vinculaciones de versiones anteriores (clave sin proteger): fuera; se vincula solo con la cuenta
        if (prefs(context).contains("token")) unlink(context)
        val l = current(context)
        linkedName = l?.name
        if (l != null) PcSyncJob.schedule(context)
        lastSync = prefs(context).getLong("last_sync", 0)
    }

    @Volatile private var cached: Link? = null

    fun current(context: Context): Link? {
        cached?.let { return it }
        val p = prefs(context)
        val token = p.getString("key", null)?.let { KeyVault.open(it) } ?: return null
        return Link(
            p.getString("hosts", "").orEmpty().split(",").filter { it.isNotBlank() },
            p.getInt("port", 0), token, p.getString("name", "PC").orEmpty()
        ).also { cached = it }
    }

    /** Clave de vinculación (ECDH + HMAC): la misma que calcula el PC con nuestra clave pública. */
    private fun derive(mine: java.security.PrivateKey, minePub: String, pcPub: String, label: String): String? = runCatching {
        val other = java.security.KeyFactory.getInstance("EC")
            .generatePublic(java.security.spec.X509EncodedKeySpec(android.util.Base64.decode(pcPub, android.util.Base64.DEFAULT)))
        val shared = javax.crypto.KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(other, true); generateSecret() }
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(label.toByteArray(), "HmacSHA256"))
        mac.update("agomm-pair-v3".toByteArray())
        mac.update(shared)
        mac.update(minePub.toByteArray())
        mac.update(pcPub.toByteArray())
        mac.doFinal().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    // ------------------------------------------------------------------ Vincular con la cuenta (sin QR)

    private const val ACCOUNT_LABEL = "agomm-account-v1"

    /** Clave ECDH fija de este móvil para la cuenta (la privada, guardada con el llavero de Android). */
    private fun accountKeys(context: Context): Pair<String, java.security.PrivateKey>? = runCatching {
        val p = context.getSharedPreferences("account_link", Context.MODE_PRIVATE)
        val kf = java.security.KeyFactory.getInstance("EC")
        val pub = p.getString("pub", null)
        val priv = p.getString("priv", null)?.let { KeyVault.open(it) }
        if (pub != null && priv != null)
            return@runCatching pub to kf.generatePrivate(java.security.spec.PKCS8EncodedKeySpec(android.util.Base64.decode(priv, android.util.Base64.NO_WRAP)))
        val kp = java.security.KeyPairGenerator.getInstance("EC").apply { initialize(java.security.spec.ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val newPub = android.util.Base64.encodeToString(kp.public.encoded, android.util.Base64.NO_WRAP)
        val sealed = KeyVault.seal(android.util.Base64.encodeToString(kp.private.encoded, android.util.Base64.NO_WRAP)) ?: return null
        p.edit().putString("pub", newPub).putString("priv", sealed).commit()
        newPub to kp.private
    }.getOrNull()

    /**
     * Dice a tu cuenta «este móvil está aquí» y, si en tu cuenta hay un PC, se vincula con él solo: sin
     * QR. El PC hace lo mismo con nuestra clave pública y los dos llegan a la misma clave sin que viaje.
     */
    suspend fun linkWithAccount(context: Context, force: Boolean = false) = withContext(Dispatchers.IO) {
        if (CloudAccount.email == null || CloudAccount.mustChange) return@withContext
        val ap = context.getSharedPreferences("account_link", Context.MODE_PRIVATE)
        if (ap.getBoolean("off", false)) { if (force) ap.edit().putBoolean("off", false).apply() else return@withContext }
        val (pub, priv) = accountKeys(context) ?: return@withContext
        val body = JSONObject().put("dev", AccountSync.deviceId(context)).put("kind", "android").put("name", deviceName(context)).put("pub", pub).put("addr", "")
        val (code, r) = runCatching { CloudAccount.authed("/acc/devices", body) }.getOrNull() ?: return@withContext
        if (code == 401) return@withContext CloudAccount.sessionExpired(context)
        val list = r?.optJSONArray("devices") ?: return@withContext
        // El PC usado más recientemente (vienen ordenados)
        val pc = (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .firstOrNull { it.optString("kind") == "windows" && it.optString("pub").isNotBlank() && it.optString("addr").isNotBlank() } ?: return@withContext
        val addrs = pc.optString("addr").split(",").mapNotNull { a ->
            val i = a.lastIndexOf(':')
            val port = a.substring(i + 1).toIntOrNull()
            if (i <= 0 || port == null || port !in 1024..65535 || !isPrivateHost(a.substring(0, i))) null else a.substring(0, i) to port
        }
        if (addrs.isEmpty()) return@withContext
        val secret = derive(priv, pub, pc.optString("pub"), ACCOUNT_LABEL) ?: return@withContext
        val link = Link(addrs.map { it.first }.distinct().take(8), addrs.first().second, secret, pc.optString("name").take(40).ifBlank { "PC" })
        if (current(context) != link) save(context, link)
    }

    /** Al cerrar sesión: este móvil sale de la cuenta y deja de mandar en el PC. */
    fun forgetAccount(context: Context) {
        runCatching { CloudAccount.authed("/acc/devices", JSONObject().put("dev", AccountSync.deviceId(context)).put("kind", "android").put("bye", true)) }
        unlink(context)
    }

    private fun save(context: Context, link: Link): Boolean {
        val key = KeyVault.seal(link.token) ?: return false
        prefs(context).edit().clear()
            .putString("hosts", link.hosts.joinToString(","))
            .putInt("port", link.port)
            .putString("key", key)
            .putString("name", link.name)
            .commit()
        cached = null
        linkedName = link.name
        online = false
        PcSyncJob.schedule(context)
        restartLive(context)
        return true
    }

    /** Una petición directa y cifrada; null si no contesta el PC de verdad. */
    private fun direct(host: String, port: Int, sealed: String, token: String, id: String, readTimeoutMs: Int = 15_000): JSONObject? {
        val c = URL("http://$host:$port/x").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.instanceFollowRedirects = false
        c.connectTimeout = 2500
        c.readTimeout = readTimeoutMs
        c.setRequestProperty("Content-Type", "text/plain")
        c.outputStream.use { it.write(sealed.toByteArray(Charsets.UTF_8)) }
        if (c.responseCode !in 200..299) return null
        return PcRelay.answer(token, c.inputStream.bufferedReader().use { it.readText() }, id)
    }

    /** [manual]: lo has pedido tú, así que no se vuelve a vincular solo con la cuenta hasta que lo pidas. */
    fun unlink(context: Context, manual: Boolean = false) {
        prefs(context).edit().clear().apply()
        context.getSharedPreferences("account_link", Context.MODE_PRIVATE).edit().putBoolean("off", manual).apply()
        cached = null
        PcSyncJob.cancel(context)
        linkedName = null
        online = false
        lastSync = 0
    }

    /** La biblioteca ha cambiado: sincronizar en cuanto se pueda. */
    fun notifyChanged(minor: Boolean = false) {
        // Lo que solo cambia el historial no merece gastar un mensaje fuera de casa; lo demás va enseguida
        if (!minor) major.value = major.value + 1
        changes.value = changes.value + 1
    }

    /**
     * Bucle mientras la app está en pantalla: sincroniza al entrar, al cambiar algo (con un pequeño
     * margen para juntar cambios seguidos) y cada 20 s para recoger lo que se haga en el PC.
     */
    suspend fun runWhileVisible(context: Context, library: LibraryState) {
        while (true) {
            if (current(context) != null) {
                // Por el relevo: si has cambiado algo, enseguida; si no, cada 10 min
                sync(context, library, if (major.value != syncedMajor) 15_000L else 10 * 60_000L)
                // ¿Suena algo en el PC? (para el acceso directo de Inicio)
                val st = if (online && !viaRelay) remote(context, relayGapMs = NO_RELAY) else null
                pcNowPlaying = st?.takeIf { it.optBoolean("playing") }?.optJSONObject("song")?.let { it.optString("t") + " · " + it.optString("a") }
            }
            val seen = changes.value
            withTimeoutOrNull(if (viaRelay && major.value == syncedMajor) 90_000 else 20_000) { changes.first { it != seen } }
            kotlinx.coroutines.delay(1200)
        }
    }

    // ------------------------------------------------------------------ Cambios del PC al momento

    /** Sube cuando se aplican cambios del PC fuera del bucle de la pantalla (para refrescarla). */
    var libraryVersion by mutableLongStateOf(0L)
        private set

    private val liveOwners = java.util.Collections.synchronizedSet(HashSet<String>())
    private val liveScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
    /** La app está en pantalla o sonando. */
    val inUse get() = liveOwners.isNotEmpty()
    private var liveJob: kotlinx.coroutines.Job? = null

    /** Escuchar los cambios del PC mientras [owner] esté activo (la app en pantalla o la música sonando). */
    @Synchronized
    fun live(context: Context, owner: String, on: Boolean) {
        if (on) liveOwners.add(owner) else liveOwners.remove(owner)
        Presence.active(context, liveOwners.isNotEmpty())
        if (liveOwners.isEmpty()) {
            liveJob?.cancel()
            liveJob = null
            // Al salir con algo sin mandar (p. ej. un me gusta justo antes): se manda ya, con la app cerrada
            if (!on && major.value != syncedMajor && current(context) != null) PcSyncJob.scheduleSoon(context.applicationContext)
        } else if (liveJob?.isActive != true) {
            val app = context.applicationContext
            liveJob = liveScope.launch {
                // Cambios hechos aquí sin la app en pantalla (botones de la notificación, widgets…)
                launch {
                    val db = PlaylistDatabaseHelper(app)
                    major.collect {
                        if ("ui" !in liveOwners && it != syncedMajor) {
                            kotlinx.coroutines.delay(1_200)
                            runCatching { sync(app, db, 15_000L) }
                        }
                    }
                }
                liveLoop(app)
            }
        }
    }

    /** Vinculación nueva: dejamos de escuchar la anterior ya. */
    @Synchronized
    private fun restartLive(context: Context) {
        val owners = liveOwners.toList()
        if (owners.isEmpty()) return
        liveJob?.cancel()
        liveJob = null
        live(context, owners.first(), true)
    }

    /**
     * En casa el móvil deja una petición abierta y el PC la contesta en cuanto cambia algo. Fuera,
     * escucha su buzón (escuchar no gasta mensajes) por si el PC deja un aviso.
     */
    private suspend fun liveLoop(context: Context) {
        val db = PlaylistDatabaseHelper(context)
        while (true) {
            kotlinx.coroutines.currentCoroutineContext().let { kotlinx.coroutines.yield() }
            val link = current(context)
            if (link == null) { kotlinx.coroutines.delay(5_000); continue }
            val body = JSONObject().put("ack", prefs(context).getLong("ack", 0)).put("foreground", onHandoff != null).put("pcPlays", 0)
                .put("lan", AccountSync.lanAck(context))
            val started = System.currentTimeMillis()
            val r = post(context, link, body, "/wait", NO_RELAY, 30_000)
            val changed = when {
                r != null -> r.optBoolean("changed")
                else -> kotlinx.coroutines.runInterruptible { PcRelay.waitNudge(link.token, 75_000) }
            }
            if (changed) runCatching { sync(context, db) { libraryVersion = System.currentTimeMillis() } }
            // Nunca más de una vuelta por segundo y pico, pase lo que pase
            kotlinx.coroutines.delay(if (System.currentTimeMillis() - started < 1_500) 3_000 else 300)
        }
    }

    /** Devuelve true si el PC respondió. */
    suspend fun sync(context: Context, library: LibraryState, relayGapMs: Long = 0): Boolean =
        sync(context, library.db, relayGapMs) { library.refresh() }

    /**
     * Sincroniza con el PC usando directamente la base de datos (sirve también sin la app abierta).
     * [onChanged] se llama si se aplicaron cambios hechos en el PC (para refrescar la pantalla).
     */
    suspend fun sync(context: Context, db: PlaylistDatabaseHelper, relayGapMs: Long = 0, onChanged: suspend () -> Unit = {}): Boolean = mutex.withLock {
        val link = current(context) ?: return false
        val before = major.value
        val p = prefs(context)
        var ack = p.getLong("ack", 0)
        val device = deviceName(context)
        // Con cuenta, la biblioteca y las escuchas van por la cuenta: aquí solo mando, «pasar» y direcciones
        if (CloudAccount.email != null) {
            val r = post(context, link, JSONObject().put("device", device).put("account", true).put("foreground", onHandoff != null), relayGapMs = relayGapMs)
            online = r != null
            if (r != null) afterSync(context, link, r, before)
            // En casa: la biblioteca de la cuenta va directa con el PC, sin gastar base de datos
            if (r != null && !viaRelay && lanExchange(context, link) == true) withContext(Dispatchers.Main) { onChanged() }
            return r != null
        }
        val (libJson, hash) = withContext(Dispatchers.IO) { buildLibrary(context, db) }

        // Resumen común: mandamos lo escuchado aquí que el PC no tiene y pedimos lo escuchado allí
        val (plays, pcPlays) = withContext(Dispatchers.IO) {
            JSONArray().also { a -> db.getOwnPlaysAfter(p.getLong("plays_known", 0), 400).forEach { e -> a.put(songJson(e.song).put("at", e.timestamp).put("ms", e.listenedMs)) } } to db.lastPcPlay()
        }
        fun JSONObject.withPlays() = apply { put("pcPlays", pcPlays); if (plays.length() > 0) put("plays", plays) }

        var response = post(context, link, JSONObject().put("device", device).put("hash", hash).put("ack", ack).put("foreground", onHandoff != null).withPlays(), relayGapMs = relayGapMs)
        if (response == null) {
            // Si solo nos hemos ahorrado el mensaje, sigue valiendo la última respuesta un rato
            online = relaySkipped && viaRelay && System.currentTimeMillis() - p.getLong("relay_ok", 0) < 30 * 60_000L
            return false
        }
        val known = response.optLong("playsKnown", -1)
        val knownBefore = p.getLong("plays_known", 0)
        if (known >= 0) p.edit().putLong("plays_known", known).apply()
        response.optJSONArray("plays")?.let { a ->
            val list = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
                safeSong(o)?.let { PlayEvent(it, o.optLong("at"), o.optLong("ms").coerceIn(0, 6 * 3600_000L), 0L, false) }
            }.filter { it.timestamp > pcPlays && it.timestamp <= System.currentTimeMillis() + 10 * 60_000L }
            if (list.isNotEmpty()) withContext(Dispatchers.IO) {
                db.addPcPlays(list)
                com.example.mussicbrave.recommend.TasteEngine.invalidateProfile()
            }
        }
        // Si quedan muchas por mandar (la primera vez), otra tanda enseguida
        if (plays.length() >= 400 && !viaRelay && known > knownBefore) notifyChanged(minor = true)
        val ops = response.optJSONArray("ops") ?: JSONArray()
        if (ops.length() > 0) {
            // Cambios hechos en el PC: los aplicamos y mandamos la biblioteca ya actualizada
            ack = withContext(Dispatchers.IO) { applyOps(context, db, ops, ack) }
            p.edit().putLong("ack", ack).apply()
            withContext(Dispatchers.Main) { onChanged() }
            val (lib2, hash2) = withContext(Dispatchers.IO) { buildLibrary(context, db) }
            response = post(context, link, JSONObject().put("device", device).put("hash", hash2).put("ack", ack).put("library", lib2))
        } else if (response.optBoolean("needLibrary")) {
            response = post(context, link, JSONObject().put("device", device).put("hash", hash).put("ack", ack).put("library", libJson))
        }
        online = response != null
        if (response != null) afterSync(context, link, response, before)
        response != null
    }

    /**
     * Biblioteca de la cuenta con el PC por la red de casa (nunca por el relevo): le entrega los cambios
     * de aquí y recibe los del PC (AccountSync / LanSync.kt en el PC). null = no se ha podido; si no,
     * si ha cambiado algo aquí.
     */
    private suspend fun lanExchange(context: Context, link: Link): Boolean? {
        if (CloudAccount.email == null) return null
        val req = withContext(Dispatchers.IO) { AccountSync.lanRequest(context) } ?: return null
        val r = runCatching { post(context, link, req, "/acc/lan", NO_RELAY, 30_000) }.getOrNull()
        if (r == null || viaRelay) { AccountSync.lanFailed(req); return null }
        if (r.has("err")) { AccountSync.lanFailed(req); return null }
        return withContext(Dispatchers.IO) { AccountSync.lanApply(context, req, r) }
    }

    /** Lo mismo, desde fuera (al abrir la app): true si el PC ha contestado por la red de casa. */
    suspend fun lanSync(context: Context): Boolean = mutex.withLock {
        val link = current(context) ?: return false
        val changed = lanExchange(context, link) ?: return false
        if (changed) libraryVersion = System.currentTimeMillis()
        online = true
        true
    }

    /** Lo común a toda respuesta del PC: «continuar en el móvil», sus direcciones y su nombre. */
    private suspend fun afterSync(context: Context, link: Link, response: JSONObject, before: Long) {
        val p = prefs(context)
        run {
            lastSync = System.currentTimeMillis()
            syncedMajor = before
            // "Continuar en el móvil" desde el PC
            response.optJSONObject("handoff")?.let { h ->
                val arr = h.optJSONArray("songs")
                val songs = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
                    safeSong(o)
                }
                if (songs.isNotEmpty()) withContext(Dispatchers.Main) { onHandoff?.invoke(songs, h.optLong("pos"), h.optString("source")) }
            }
            // El PC nos dice sus direcciones actuales (para la próxima vez)
            response.optJSONArray("hosts")?.let { a ->
                val hosts = (0 until a.length()).map { a.optString(it) }.filter { isPrivateHost(it) }.take(8)
                if (hosts.isNotEmpty() && hosts != link.hosts) {
                    p.edit().putString("hosts", hosts.joinToString(",")).apply()
                    cached = null
                }
            }
            response.optString("pc").takeIf { it.isNotBlank() && it != link.name }?.let { name ->
                p.edit().putString("name", name.take(40)).apply()
                cached = null
                linkedName = name
            }
            p.edit().putLong("last_sync", lastSync).apply()
        }
    }

    // ------------------------------------------------------------------ Mando a distancia del PC

    /**
     * Manda una orden al PC (toggle, next, prev, seek, volume, play…) y devuelve lo que suena allí.
     * Sin orden, solo pregunta qué suena. null = el PC no responde.
     */
    suspend fun remote(context: Context, cmd: String? = null, relayGapMs: Long = 0, extra: JSONObject.() -> Unit = {}): JSONObject? {
        val link = current(context) ?: return null
        val body = JSONObject().apply { if (cmd != null) put("cmd", cmd); extra() }
        return post(context, link, body, "/remote/cmd", relayGapMs)?.also { online = true }
    }

    /** Pone en el PC estas canciones empezando por [index]. */
    suspend fun playOnPc(context: Context, songs: List<Song>, index: Int, source: String, positionMs: Long = 0): Boolean =
        if (songs.any { LocalMusic.isOne(it.id) }) false else remote(context, "play") {
            put("pos", positionMs)
            put("songs", JSONArray().also { a -> songs.take(300).forEach { a.put(songJson(it)) } })
            put("index", index.coerceIn(0, (songs.size - 1).coerceAtLeast(0)).coerceAtMost(299))
            put("source", source)
        } != null

    // ------------------------------------------------------------------ Biblioteca → JSON

    private val idRegex = Regex("[A-Za-z0-9_-]{6,64}")

    /** Canción que llega del PC: se comprueba antes de usarla (el id acaba siendo nombre de archivo). */
    private fun safeSong(o: JSONObject): Song? {
        val id = o.optString("id")
        if (!idRegex.matches(id)) return null
        val th = o.optString("th")
        return Song(id, o.optString("t").take(300), o.optString("a").take(300), if (th.startsWith("https://")) th else "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }

    private fun songJson(s: Song) = JSONObject().put("id", s.id).put("t", s.title).put("a", s.artist).put("th", s.thumbnailUrl)

    private fun buildLibrary(context: Context, db: PlaylistDatabaseHelper): Pair<JSONObject, String> {
        val playlists = JSONArray()
        db.getAllPlaylists().forEach { pl ->
            playlists.put(
                JSONObject().put("id", pl.id).put("name", pl.name)
                    .put("songs", JSONArray().also { a -> db.getSongsForPlaylist(pl.id).forEach { a.put(songJson(it)) } })
            )
        }
        val lib = JSONObject()
            .put("playlists", playlists)
            .put("liked", JSONArray().also { a -> db.getLikedSongs().forEach { a.put(songJson(it)) } })
            .put("history", JSONArray().also { a -> db.getRecentHistory(50).forEach { a.put(songJson(it)) } })
            // Artistas que sigues (mismo formato que guarda la app)
            .put("followed", runCatching { JSONArray(context.getSharedPreferences("followed_artists", Context.MODE_PRIVATE).getString("artists", "[]")) }.getOrDefault(JSONArray()))
        val digest = MessageDigest.getInstance("SHA-1").digest(lib.toString().toByteArray())
        return lib to digest.joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------------ Cambios del PC

    private fun applyOps(context: Context, db: PlaylistDatabaseHelper, ops: JSONArray, startAck: Long): Long {
        val p = prefs(context)
        // Playlists creadas en el PC: su id provisional (negativo) → id real aquí
        val temp = runCatching { JSONObject(p.getString("temp_ids", "{}")!!) }.getOrDefault(JSONObject())
        fun realId(id: Long): Long = if (id < 0) temp.optLong(id.toString(), Long.MIN_VALUE) else id
        var ack = startAck
        for (i in 0 until ops.length()) {
            val op = ops.optJSONObject(i) ?: continue
            val opId = op.optLong("id")
            if (opId <= ack) continue
            runCatching {
                val song = op.optJSONObject("song")?.let { safeSong(it) }
                val pid = realId(op.optLong("playlist"))
                when (op.optString("type")) {
                    "like" -> if (song != null && !db.isSongLiked(song.id)) db.toggleLikeSong(song)
                    "unlike" -> if (song != null && db.isSongLiked(song.id)) db.toggleLikeSong(song)
                    "add" -> if (song != null && pid != Long.MIN_VALUE && db.getSongsForPlaylist(pid).none { it.id == song.id }) db.addSongToPlaylist(pid, song)
                    "remove" -> if (pid != Long.MIN_VALUE) db.removeSongFromPlaylist(pid, op.optString("songId"))
                    "create" -> {
                        val id = db.createPlaylist(op.optString("name").ifBlank { tr("Playlist del PC") })
                        temp.put(op.optLong("playlist").toString(), id)
                    }
                    "rename" -> if (pid != Long.MIN_VALUE) db.renamePlaylist(pid, op.optString("name"))
                    "delete" -> if (pid != Long.MIN_VALUE) { db.toTrash(pid); db.deletePlaylist(pid) }
                    "played" -> if (song != null) db.addToHistory(song)
                    "follow", "unfollow" -> {
                        val fp = context.getSharedPreferences("followed_artists", Context.MODE_PRIVATE)
                        val arr = runCatching { JSONArray(fp.getString("artists", "[]")) }.getOrDefault(JSONArray())
                        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.toMutableList()
                        val id = op.optString("artistId")
                        list.removeAll { it.optString("id") == id }
                        if (op.optString("type") == "follow") {
                            list.add(0, JSONObject().put("name", op.optString("name")).put("id", id).put("avatar", op.optString("avatar")))
                        }
                        fp.edit().putString("artists", JSONArray(list).toString()).commit()
                        followedVersion = System.currentTimeMillis()
                    }
                    "reorder" -> if (pid != Long.MIN_VALUE) {
                        val order = op.optJSONArray("ids")?.let { a -> (0 until a.length()).map { a.optString(it) } }.orEmpty()
                        val current = db.getSongsForPlaylist(pid)
                        val byId = current.associateBy { it.id }
                        val sorted = order.mapNotNull { byId[it] } + current.filter { it.id !in order }
                        if (sorted.size == current.size) db.reorderPlaylist(pid, sorted)
                    }
                }
            }
            ack = opId
        }
        p.edit().putString("temp_ids", temp.toString()).apply()
        return ack
    }

    // ------------------------------------------------------------------ Red

    /** No usar el relevo en esta petición. */
    private const val NO_RELAY = -1L

    /** La última petición no llegó directa y no se probó el relevo para no gastar mensajes. */
    @Volatile var relaySkipped = false
        private set

    /** El servicio del relevo ha dicho que por hoy no hay más mensajes gratis. */
    @Volatile var relayQuota = false
        private set

    /**
     * Manda una petición al PC, siempre cifrada (AES-GCM con la clave del QR): directa si se puede y,
     * si no, por el relevo. [relayGapMs]: tiempo mínimo desde el último uso del relevo (0 = lo ha
     * pedido el usuario, se usa ya). El relevo da 250 mensajes al día, por eso se racionan.
     */
    private suspend fun post(context: Context, link: Link, body: JSONObject, path: String = "/sync", relayGapMs: Long = 0, readTimeoutMs: Int = 15_000): JSONObject? = withContext(Dispatchers.IO) {
        val p = prefs(context)
        relaySkipped = false
        body.put("v", 2)
        // El mismo id en todos los intentos: si uno llegó pero se perdió la respuesta, el PC no lo repite
        val id = java.util.UUID.randomUUID().toString()
        val sealed = PcRelay.seal(link.token, JSONObject().put("id", id).put("ts", System.currentTimeMillis()).put("path", path).put("body", body))
        val good = p.getString("good_host", null)
        val hosts = (listOfNotNull(good) + link.hosts).distinct()
        // Primero el puerto del QR; si el PC tuvo que usar otro (estaba ocupado), los siguientes
        val goodPort = p.getInt("good_port", link.port)
        val tries = (listOf(goodPort, link.port) + (link.port + 1..link.port + 2)).distinct()
            .flatMap { port -> hosts.map { it to port } }
            .filter { (h, _) -> isPrivateHost(h) }
        // Sin Wi-Fi no tiene sentido probar las direcciones de casa
        val onWifi = runCatching {
            val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
            cm.getNetworkCapabilities(cm.activeNetwork)?.let {
                it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) || it.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
            } ?: false
        }.getOrDefault(true)
        val dead = HashSet<String>()
        for ((host, port) in tries) {
            if (host in dead || !onWifi) continue
            val result = runCatching { direct(host, port, sealed, link.token, id, readTimeoutMs) }
            val json = result.getOrNull()
            if (json != null) {
                viaRelay = false
                relayQuota = false
                if (host != good || port != goodPort) p.edit().putString("good_host", host).putInt("good_port", port).apply()
                return@withContext json
            }
            // Si ahí no hay nadie (no es que el puerto esté cerrado), no probamos sus otros puertos
            result.exceptionOrNull()?.let { if (it !is java.net.ConnectException || it.message?.contains("ECONNREFUSED") != true) dead += host }
        }
        // Sin camino directo: por el relevo, sin pasarse
        val now = System.currentTimeMillis()
        val failures = p.getInt("relay_fails", 0)
        val backoff = if (failures == 0) 0L else (5 * 60_000L shl (failures - 1).coerceAtMost(4))
        val last = p.getLong("relay_last", 0)
        val allowed = when {
            relayGapMs == NO_RELAY || now < p.getLong("relay_hold", 0) -> false
            relayGapMs == 0L -> true
            else -> now - last >= maxOf(relayGapMs, backoff) || now < last
        }
        if (!allowed) {
            relaySkipped = true
            return@withContext null
        }
        p.edit().putLong("relay_last", now).apply()
        val answer = PcRelay.request(link.token, id, sealed)
        viaRelay = answer.body != null
        relayQuota = answer.quota
        p.edit().putInt("relay_fails", if (answer.body != null) 0 else failures + 1)
            .putLong("relay_ok", if (answer.body != null) now else p.getLong("relay_ok", 0))
            .putLong("relay_hold", if (answer.quota) now + 60 * 60_000L else 0L).apply()
        answer.body
    }

    private fun isPrivateHost(h: String): Boolean {
        if (h.startsWith("[")) return false
        val p = h.split(".").mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) || (p[0] == 172 && p[1] in 16..31) || (p[0] == 169 && p[1] == 254)
    }

    private fun deviceName(context: Context): String =
        runCatching { android.provider.Settings.Global.getString(context.contentResolver, "device_name") }.getOrNull()
            ?.ifBlank { null } ?: (Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * Sincronización con el PC sin abrir la app: cada ~15 min con Wi-Fi y, además, nada más conectarte
 * a una Wi-Fi (por ejemplo al llegar a casa). Si el PC no está, no pasa nada: se reintenta luego.
 */
class PcSyncJob : android.app.job.JobService() {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        if (PcLink.current(this) == null) return false
        scope.launch {
            val soon = params.jobId == SOON_ID
            // Fuera de casa, como mucho una vez por hora (el relevo da 250 mensajes al día)
            runCatching { PcLink.sync(applicationContext, PlaylistDatabaseHelper(applicationContext), relayGapMs = if (soon) 15_000L else 60 * 60_000L) }
            // El de "al conectarte a la Wi-Fi" es de un solo uso: lo volvemos a dejar preparado
            if (params.jobId == ON_WIFI_ID) scheduleOnWifi(applicationContext, delayMs = 10 * 60_000L)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: android.app.job.JobParameters): Boolean = true

    companion object {
        private const val PERIODIC_ID = 7302
        private const val SOON_ID = 7304
        private const val ON_WIFI_ID = 7303

        fun schedule(context: Context) {
            val js = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            val cn = android.content.ComponentName(context, PcSyncJob::class.java)
            // v2: también con datos móviles (fuera de casa el PC se alcanza por internet)
            val pending = js.getPendingJob(PERIODIC_ID)
            if (pending == null || pending.networkType != android.app.job.JobInfo.NETWORK_TYPE_ANY) {
                js.schedule(
                    android.app.job.JobInfo.Builder(PERIODIC_ID, cn)
                        .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                        .setPersisted(true)
                        .setPeriodic(15 * 60_000L)
                        .build()
                )
            }
            if (js.getPendingJob(ON_WIFI_ID) == null) scheduleOnWifi(context, 0)
        }

        /** Hay cambios sin mandar y la app se cierra. */
        fun scheduleSoon(context: Context) {
            val js = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            js.schedule(
                android.app.job.JobInfo.Builder(SOON_ID, android.content.ComponentName(context, PcSyncJob::class.java))
                    .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(500).setOverrideDeadline(5_000).build()
            )
        }

        private fun scheduleOnWifi(context: Context, delayMs: Long) {
            val js = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            js.schedule(
                android.app.job.JobInfo.Builder(ON_WIFI_ID, android.content.ComponentName(context, PcSyncJob::class.java))
                    .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_UNMETERED)
                    .setMinimumLatency(delayMs)
                    .setPersisted(true)
                    .build()
            )
        }

        fun cancel(context: Context) {
            val js = context.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            js.cancel(PERIODIC_ID)
            js.cancel(ON_WIFI_ID)
        }
    }
}

/**
 * Relevo por internet (igual que Relay.kt en el PC): cuando el móvil no llega al PC directamente
 * (fuera de casa y el router no deja entrar), la petición va cifrada de extremo a extremo
 * (AES-256-GCM con la clave del QR) a un buzón secreto de ntfy.sh, el PC la recoge y deja la
 * respuesta en otro buzón. ntfy.sh solo ve datos ilegibles. No hay que instalar nada.
 */
internal object PcRelay {
    private const val SERVER = "https://ntfy.sh"

    fun topic(token: String, side: String): String {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(token.toByteArray(), "HmacSHA256"))
        return "agm" + mac.doFinal("agomm-relay-topic".toByteArray()).joinToString("") { "%02x".format(it) }.take(28) + side
    }

    private fun key(token: String) = javax.crypto.spec.SecretKeySpec(
        java.security.MessageDigest.getInstance("SHA-256").digest(("agomm-relay-key:" + token).toByteArray()), "AES"
    )

    fun seal(token: String, json: JSONObject): String {
        val zipped = java.io.ByteArrayOutputStream().also { o -> java.util.zip.GZIPOutputStream(o).use { it.write(json.toString().toByteArray(Charsets.UTF_8)) } }.toByteArray()
        val iv = ByteArray(12).also { java.security.SecureRandom().nextBytes(it) }
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key(token), javax.crypto.spec.GCMParameterSpec(128, iv))
        return "A1:" + android.util.Base64.encodeToString(iv + cipher.doFinal(zipped), android.util.Base64.NO_WRAP)
    }

    fun open(token: String, text: String): JSONObject? = runCatching {
        if (!text.startsWith("A1:")) return null
        val raw = android.util.Base64.decode(text.removePrefix("A1:").trim(), android.util.Base64.DEFAULT)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key(token), javax.crypto.spec.GCMParameterSpec(128, raw, 0, 12))
        val plain = cipher.doFinal(raw, 12, raw.size - 12)
        JSONObject(java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(plain)).readBytes().toString(Charsets.UTF_8))
    }.getOrNull()

    /** Cuerpo de la respuesta a la petición [id]. Una petición nuestra devuelta tal cual (lleva "path") no vale. */
    fun answer(token: String, text: String, id: String): JSONObject? =
        open(token, text)?.takeIf { it.optString("id") == id && !it.has("path") }?.optJSONObject("body")

    /** Escucha el buzón hasta que el PC deje un aviso de que hay cambios (true) o pase el tiempo. */
    fun waitNudge(token: String, maxMs: Long): Boolean {
        val c = URL("$SERVER/${topic(token, "m")}/json").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 60_000
        c.setRequestProperty("User-Agent", "AgommMusic")
        val end = System.currentTimeMillis() + maxMs
        try {
            val reader = c.inputStream.bufferedReader()
            while (System.currentTimeMillis() < end && !Thread.interrupted()) {
                val ev = runCatching { JSONObject(reader.readLine() ?: return false) }.getOrNull() ?: continue
                if (ev.optString("event") != "message") continue
                val m = open(token, ev.optString("message")) ?: continue
                if (m.optBoolean("nudge") && kotlin.math.abs(System.currentTimeMillis() - m.optLong("ts")) < 5 * 60_000L) return true
            }
        } catch (e: Exception) {
            runCatching { Thread.sleep(5_000) }
        } finally {
            c.disconnect()
        }
        return false
    }

    class Answer(val body: JSONObject?, val quota: Boolean = false)

    /** Deja la petición (ya cifrada) en el buzón del PC y espera su respuesta. */
    fun request(token: String, id: String, sealed: String, timeoutMs: Int = 14_000): Answer {
        // Primero escuchamos el buzón de respuestas, luego dejamos la petición
        val sub = URL("$SERVER/${topic(token, "m")}/json").openConnection() as HttpURLConnection
        sub.connectTimeout = 8_000
        sub.readTimeout = timeoutMs
        sub.setRequestProperty("User-Agent", "AgommMusic")
        try {
            val reader = sub.inputStream.bufferedReader()
            val deadline = System.currentTimeMillis() + timeoutMs
            reader.readLine() // evento "open": ya estamos escuchando
            val pub = URL("$SERVER/${topic(token, "p")}").openConnection() as HttpURLConnection
            pub.connectTimeout = 8_000
            pub.readTimeout = 15_000
            pub.requestMethod = "POST"
            pub.doOutput = true
            pub.setRequestProperty("User-Agent", "AgommMusic")
            pub.setRequestProperty("Firebase", "no")
            pub.outputStream.use { it.write(sealed.toByteArray()) }
            if (pub.responseCode == 429) return Answer(null, quota = true)
            if (pub.responseCode !in 200..299) return Answer(null)
            pub.inputStream.close()
            while (System.currentTimeMillis() < deadline) {
                val line = reader.readLine() ?: return Answer(null)
                val ev = runCatching { JSONObject(line) }.getOrNull() ?: continue
                if (ev.optString("event") != "message") continue
                val url = ev.optJSONObject("attachment")?.optString("url")
                if (url != null && !url.startsWith("$SERVER/file/")) continue
                val text = if (url == null) ev.optString("message") else runCatching {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.connectTimeout = 8_000
                    c.readTimeout = 15_000
                    c.inputStream.bufferedReader().use { it.readText() }
                }.getOrNull() ?: continue
                answer(token, text, id)?.let { return Answer(it) }
            }
            return Answer(null)
        } catch (e: Exception) {
            return Answer(null, quota = runCatching { sub.responseCode == 429 }.getOrDefault(false))
        } finally {
            sub.disconnect()
        }
    }
}

/** Guarda la clave del PC cifrada con una llave del almacén seguro de Android (no se puede sacar del móvil). */
internal object KeyVault {
    private const val ALIAS = "agomm_pc_link"

    private fun key(): javax.crypto.SecretKey {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(
            ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return javax.crypto.KeyGenerator.getInstance("AES", "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    @Synchronized
    fun seal(text: String): String? = runCatching {
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
        android.util.Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), android.util.Base64.NO_WRAP)
    }.getOrNull()

    @Synchronized
    fun open(b64: String): String? = runCatching {
        val raw = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
        val c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        c.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12))
    }.getOrNull()
}
