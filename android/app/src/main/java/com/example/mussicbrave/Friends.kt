package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Tus amigos: solicitudes por @usuario, qué está escuchando cada uno (solo si lo activa) y lo que os mandáis: canciones,
 * playlists e invitaciones a una Jam o a un Blend. Igual en el móvil y en el PC (servidor: AgommRelease/friends.js).
 */
object Friends {
    open class Person(val id: Long, val user: String, val name: String) {
        /** Su nombre visible; si no tiene, su @usuario. */
        val shown: String get() = name.ifBlank { user }.ifBlank { tr("Alguien") }
    }
    class Friend(id: Long, user: String, name: String, val song: Song?, val heard: Long) : Person(id, user, name) {
        /** Lo está escuchando ahora (o hace nada). */
        val live: Boolean get() = song != null && System.currentTimeMillis() - heard < 10 * 60_000
    }
    enum class Kind { SONG, LIST, JAM, BLEND, LIKE }
    /** Algo que te ha mandado un amigo. [code]: el de la Jam, el del Blend o el de la playlist; [key]: para colaborar en ella. */
    class Gift(id: Long, user: String, name: String, val at: Long, val kind: Kind, val song: Song?, val code: String, val key: String, val title: String, val count: Int) : Person(id, user, name)

    var list by mutableStateOf<List<Friend>>(emptyList()); private set
    /** Quieren ser amigos tuyos. */
    var asks by mutableStateOf<List<Person>>(emptyList()); private set
    /** Se lo has pedido tú y aún no han contestado. */
    var sent by mutableStateOf<List<Person>>(emptyList()); private set
    var box by mutableStateOf<List<Gift>>(emptyList()); private set
    var blocked by mutableStateOf<List<Person>>(emptyList()); private set
    /** Tus amigos ven lo que escuchas. */
    var share by mutableStateOf(false); private set
    /** Ya se ha preguntado al servidor (antes no se sabe si no tienes amigos o si aún no se han cargado). */
    var loaded by mutableStateOf(false); private set
    private var seen by mutableLongStateOf(0L)
    /** Lo que aún no has visto: solicitudes y lo último que te han mandado. */
    val fresh: Int get() = asks.size + box.count { it.id > seen }
    /** Un aviso para enseñarlo una vez («Ana te ha mandado una canción»). */
    var news by mutableStateOf<String?>(null)

    private var file: File? = null
    private var signed: () -> Boolean = { false }
    private var call: (String, JSONObject) -> Pair<Int, JSONObject?> = { _, _ -> 0 to null }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var told = 0L // hasta aquí ya se ha avisado
    private var toldAsks = emptySet<Long>()

    fun init(f: File, signed: () -> Boolean, call: (String, JSONObject) -> Pair<Int, JSONObject?>) {
        file = f; this.signed = signed; this.call = call
        runCatching { JSONObject(f.readText()) }.getOrNull()?.let {
            seen = it.optLong("seen"); told = maxOf(seen, it.optLong("told"))
            toldAsks = it.optJSONArray("asks").let { a -> (0 until (a?.length() ?: 0)).map { i -> a!!.optLong(i) }.toSet() }
            it.optJSONObject("all")?.let(::take); loaded = false
        }
    }

    @Synchronized private fun keep(all: JSONObject? = last) {
        last = all
        runCatching { file?.writeText(JSONObject().put("seen", seen).put("told", told).put("asks", JSONArray(toldAsks.toList())).put("all", all ?: JSONObject()).toString()) }
    }
    private var last: JSONObject? = null

    private fun <T> JSONArray?.each(read: (JSONObject) -> T?): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(read) }
    private fun song(o: JSONObject?): Song? = o?.optString("id")?.takeIf { it.isNotBlank() }?.let { Song(it, o.optString("t"), o.optString("a"), o.optString("th")) }
    private fun json(s: Song) = JSONObject().put("id", s.id).put("t", s.title.take(200)).put("a", s.artist.take(200)).put("th", s.thumbnailUrl.take(490))
    private fun person(o: JSONObject) = Person(o.optLong("id"), o.optString("user"), o.optString("name"))

    private fun take(o: JSONObject) {
        // Primero los que están escuchando algo, y detrás por orden alfabético
        list = o.optJSONArray("friends").each { Friend(it.optLong("id"), it.optString("user"), it.optString("name"), song(it.optJSONObject("song")), it.optLong("heard")) }
            .sortedWith(compareByDescending<Friend> { it.live }.thenBy { it.shown.lowercase() })
        asks = o.optJSONArray("asks").each(::person); sent = o.optJSONArray("sent").each(::person); blocked = o.optJSONArray("blocked").each(::person)
        box = o.optJSONArray("box").each { g ->
            val kind = Kind.entries.firstOrNull { it.name.equals(g.optString("kind"), true) } ?: return@each null
            val d = g.optJSONObject("data") ?: return@each null
            Gift(g.optLong("id"), g.optString("user"), g.optString("name"), g.optLong("at"), kind, if (kind == Kind.SONG || kind == Kind.LIKE) song(d) ?: return@each null else null,
                d.optString("code").ifEmpty { d.optString("id") }, d.optString("c"), d.optString("name"), d.optInt("n"))
        }
        share = o.optBoolean("share"); loaded = true; last = o
    }

    /** Otra cuenta, o ninguna. */
    fun forget() { take(JSONObject()); loaded = false; seen = 0; told = 0; toldAsks = emptySet(); news = null; last = null; asked = 0; full = 0; said = 0; file?.delete() }

    private fun ask(path: String, o: JSONObject = JSONObject()): Pair<Int, JSONObject?> = runCatching { call("/acc/friends$path", o) }.getOrElse { 0 to null }

    /** Trae todo. Fuera de la pantalla. Devuelve qué ha fallado, o null. */
    fun refresh(): String? {
        if (!signed()) return null
        asked = System.currentTimeMillis(); full = asked
        val (code, o) = ask("")
        if (code != 200 || o == null) return if (code == 404) null else problem(code, o)
        if (signed()) { take(o); tell(); keep() }
        return null
    }

    /** El botón de ponerlo al día: pulsarlo muchas veces seguidas no pregunta cada vez. */
    fun again(): String? = if (loaded && System.currentTimeMillis() - full < 10_000) null else refresh()

    /** ¿Hay algo nuevo? Barato: solo trae todo si lo hay. */
    fun look() {
        if (!signed()) return
        asked = System.currentTimeMillis()
        val (code, o) = ask("/new")
        if (code == 200 && o != null && (!loaded || o.optLong("box") > (box.maxOfOrNull { it.id } ?: 0) || o.optInt("asks") != asks.size)) refresh()
    }

    // Cada pregunta le cuesta al servidor: se hacen pocas, y ninguna si no se está mirando la app
    /** Con la app a la vista, cada cuánto se mira si hay algo nuevo. */
    internal var calm = 10 * 60_000L
    /** Y en la pantalla de Amigos, cada cuánto se trae todo. */
    internal var close = 2 * 60_000L
    /** Lo que suena se dice, como mucho, cada tanto: tus amigos ven «escuchando ahora» diez minutos. */
    internal var speak = 5 * 60_000L
    private var asked = 0L; private var full = 0L

    /** Se llama solo mientras la app está a la vista; al dejar de estarlo se corta, y al volver no pregunta si hace poco que lo hizo. */
    suspend fun watch(screen: Boolean, failed: (String?) -> Unit = {}) {
        while (true) {
            val now = System.currentTimeMillis()
            val left = if (screen) full + (if (loaded) close else close / 4) - now else asked + calm - now
            if (left in 1..maxOf(calm, close)) { delay(left); continue }
            withContext(Dispatchers.IO) {
                if (screen || !loaded) { val e = refresh(); failed(e.takeIf { !loaded || it == null }) }
                // Sin amigos ni solicitudes no hace falta preguntar
                else if (list.isNotEmpty() || sent.isNotEmpty()) look() else asked = System.currentTimeMillis()
            }
            if (!signed()) delay(calm)
        }
    }

    private fun tell() {
        val gift = box.filter { it.id > told }.maxByOrNull { it.id }; val new = asks.firstOrNull { it.id !in toldAsks }
        if (new != null) news = tr("{0} quiere que seáis amigos", new.shown)
        else if (gift != null) news = what(gift)
        told = maxOf(told, box.maxOfOrNull { it.id } ?: 0); toldAsks = asks.map { it.id }.toSet()
    }

    /** «Ana te ha mandado una canción». */
    fun what(g: Gift): String = when (g.kind) {
        Kind.SONG -> tr("{0} te ha mandado una canción", g.shown)
        Kind.LIST -> tr("{0} te ha mandado una playlist", g.shown)
        Kind.JAM -> tr("{0} te invita a su Jam", g.shown)
        Kind.BLEND -> tr("{0} te invita a un Blend", g.shown)
        Kind.LIKE -> tr("A {0} le gusta lo que escuchas", g.shown)
    }

    /** Has abierto la pantalla: lo de hasta ahora ya está visto. */
    fun saw() { val m = box.maxOfOrNull { it.id } ?: return; if (m > seen) { seen = m; keep() } }

    // ------------------------------------------------------------------ Lo que haces tú (fuera de la pantalla; devuelven qué ha fallado, o null)

    /** Pide ser amigos. [done] dice si ya lo sois (te lo había pedido antes) o si queda esperar. */
    fun add(user: String, done: (friends: Boolean) -> Unit): String? {
        val u = codeFrom(user) ?: Names.login(user) ?: return tr("Escribe su @usuario")
        val (code, o) = ask("/add", JSONObject().put("user", u))
        if (code != 200 || o == null) return problem(code, o)
        refresh(); done(o.optString("state") == "friends"); return null
    }

    private fun change(path: String, o: JSONObject): String? {
        val (code, r) = ask(path, o)
        if (code == 200 && r != null) { take(r); keep(); return null }
        if (code == 404) refresh() // ya no estaba: se pone al día
        return if (code == 404) null else problem(code, r)
    }
    fun answer(p: Person, yes: Boolean, block: Boolean = false) = change("/answer", JSONObject().put("id", p.id).put("yes", yes).put("block", block))
    /** Dejar de ser amigos, o retirar una solicitud tuya. */
    fun remove(p: Person, block: Boolean = false) = change("/remove", JSONObject().put("id", p.id).put("block", block))
    fun unblock(p: Person) = change("/unblock", JSONObject().put("user", p.user))

    fun setShare(on: Boolean): String? {
        val (code, o) = ask("/share", JSONObject().put("on", on))
        if (code != 200) return problem(code, o)
        share = on; keep(last?.put("share", on)); if (on) current?.let { playing(it, 0) }
        return null
    }

    /** Quitar algo de lo que te han mandado. */
    fun done(g: Gift) { box = box.filter { it.id != g.id }; ask("/done", JSONObject().put("id", g.id)); refresh() }

    private fun send(to: Collection<Person>, kind: Kind, data: JSONObject): String? {
        val (code, o) = ask("/send", JSONObject().put("ids", JSONArray(to.map { it.id })).put("kind", kind.name.lowercase()).put("data", data))
        return if (code == 200) null else problem(code, o)
    }
    fun sendSong(to: Collection<Person>, s: Song) = send(to, Kind.SONG, json(s))
    fun sendLike(to: Person, s: Song) = send(listOf(to), Kind.LIKE, json(s))
    fun sendJam(to: Collection<Person>, code: String) = send(to, Kind.JAM, JSONObject().put("code", code))
    fun sendBlend(to: Collection<Person>, code: String) = send(to, Kind.BLEND, JSONObject().put("code", code))
    /** [url]: su enlace (…/p/<código>), con ?c=<clave> si es para colaborar. */
    fun sendList(to: Collection<Person>, name: String, count: Int, url: String): String? {
        val m = Regex("""/p/([0-9A-Za-z]{10})(?:\?c=([0-9A-Za-z]{16}))?""").find(url) ?: return tr("No se ha podido mandar")
        return send(to, Kind.LIST, JSONObject().put("id", m.groupValues[1]).put("c", m.groupValues[2]).put("name", name).put("n", count))
    }

    private fun problem(code: Int, r: JSONObject?): String = when (r?.optString("error")) {
        "none" -> tr("No hay nadie con ese @usuario")
        "self" -> tr("Ese eres tú")
        "already" -> tr("Ya sois amigos")
        "noname" -> tr("Elige antes tu @usuario")
        "full" -> tr("Tienes ya el máximo de amigos")
        "bad" -> tr("Escribe su @usuario")
        "slow" -> tr("Demasiadas veces seguidas. Prueba más tarde")
        "off" -> tr("Los amigos están en pausa ahora mismo")
        "auth" -> tr("La sesión ha caducado: vuelve a iniciar sesión")
        else -> if (code == 0) tr("No se ha podido conectar. Revisa tu conexión") else tr("No se ha podido conectar con el servidor ({0})", code)
    }

    // ------------------------------------------------------------------ Lo que estás escuchando

    private var current: Song? = null
    private var telling: Job? = null
    private var said = 0L
    /** Suena [s] (null = nada, o sesión privada). Se dice a los quince segundos, para no contar las que se pasan. */
    fun playing(s: Song?, wait: Long = 15_000) {
        if (s?.id == current?.id && wait > 0) return
        current = s; telling?.cancel()
        if (s == null || !share || !signed()) return
        val rest = if (wait > 0) (said + speak - System.currentTimeMillis()).coerceIn(0, speak) else 0
        telling = scope.launch { delay(maxOf(wait, rest)); if (share) { said = System.currentTimeMillis(); ask("/now", JSONObject().put("song", json(s))) } }
    }

    // ------------------------------------------------------------------ Tu enlace

    private val linkRe = Regex("""(?:https?://[A-Za-z0-9.:-]+|agomm:/)/u/([0-9A-Za-z._]{3,20})""")
    fun link(user: String = Names.user) = "https://music.gomezcloud.es/u/$user"
    /** El @usuario de un enlace de amigo, o null. */
    fun codeFrom(text: String?): String? = text?.let { linkRe.find(it)?.groupValues?.get(1)?.trimEnd('.')?.lowercase()?.takeIf(Names::valid) }
    fun shareText() = tr("Añádeme en AgommMusic: soy @{0}\n{1}", Names.user, link())

    /** Hace cuánto, en corto («hace 3 h»). */
    fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
        val m = ((now - at) / 60_000).coerceAtLeast(0)
        return when { m < 1 -> tr("ahora"); m < 60 -> tr("hace {0} min", m); m < 1440 -> tr("hace {0} h", m / 60); else -> tr("hace {0} d", m / 1440) }
    }

    private val TINTS = longArrayOf(0xFFF573A0, 0xFF7FD1FF, 0xFFFFC46B, 0xFF9BE58A, 0xFFC7A6FF, 0xFFFF9B7A, 0xFF6FE0C8, 0xFFFFE07A)
    /** El color de su círculo: siempre el mismo para el mismo @usuario. */
    fun tint(user: String): Long = TINTS[Math.floorMod(user.fold(7) { h, c -> h * 31 + c.code }, TINTS.size)]
    /** Su inicial. */
    fun letter(text: String): String = (text.firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase()
}
