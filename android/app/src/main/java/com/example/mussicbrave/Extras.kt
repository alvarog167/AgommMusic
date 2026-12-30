package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Lo que tus aparatos comparten además de la biblioteca: lo que no quieres que te recomienden, los pódcasts que sigues,
 * por dónde vas en cada episodio y las carpetas. Cada cosa lleva la hora en que cambió y gana la última, así que da
 * igual en qué orden lleguen o si se mandan dos veces. Protocolo: AgommRelease/SYNC.md (/acc/x).
 */
object Extras {
    const val HIDE = "hide"
    const val SHOW = "pod"
    const val EPISODE = "ep"
    const val FOLDER = "dir"
    const val PLACED = "pld"
    const val PIN = "pin"
    const val COVER = "cov"
    const val MOMENT = "mom"
    const val CUT = "cut"
    const val NOTE = "note"
    const val STATION = "fm"
    const val SMART = "auto"
    const val DISC = "disc"
    private const val ALL = "*"
    /** Lo que entiende un servidor que no dice qué entiende: lo demás espera aquí hasta que lo diga. */
    private val FIRST = setOf(HIDE, SHOW, EPISODE, FOLDER, PLACED)

    /** [v] null: se quitó. */
    data class Item(val k: String, val id: String, val at: Long, val v: JSONObject?, val sent: Boolean = false)

    /** Lo que vive en otro sitio (los pódcasts): [here] dice qué hay ahora en este aparato y [arrived] recibe lo de los demás. */
    class Side(val here: () -> List<Item>, val arrived: (Item) -> Unit)

    /** Cambia con cada cosa nueva: quien pinte algo de aquí tiene que leerlo. */
    var version by mutableStateOf(0L)
        private set

    private val items = LinkedHashMap<String, Item>()
    private val sides = HashMap<String, Side>()
    private var since = 0L
    private var known = FIRST
    private var file: File? = null
    private var post: ((JSONObject) -> Pair<Int, JSONObject?>)? = null
    private var ready: () -> Boolean = { false }
    private val net = Any()
    private val worker = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "extras").apply { isDaemon = true } }
    private var waiting: ScheduledFuture<*>? = null
    private var saving: ScheduledFuture<*>? = null
    @Volatile private var lastTry = 0L

    private fun key(k: String, id: String) = "$k $id"

    @Synchronized
    fun init(f: File, ready: () -> Boolean, post: (JSONObject) -> Pair<Int, JSONObject?>) {
        if (file != null) return
        file = f; this.ready = ready; this.post = post
        val o = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return
        since = o.optLong("since")
        o.optJSONArray("items").each { x -> read(x)?.let { items[key(it.k, it.id)] = it.copy(sent = x.optBoolean("sent")) } }
        known = o.optJSONArray("kinds")?.let { a -> (0 until a.length()).map(a::getString).toSet() } ?: FIRST
        // Si se dieron por enviadas a un servidor que aún no las entendía, van otra vez (repetirlas da igual)
        if (!o.has("kinds")) items.replaceAll { _, x -> if (x.k in FIRST) x else x.copy(sent = false) }
        version++
    }

    @Synchronized
    fun side(k: String, s: Side) { sides[k] = s }

    // ------------------------------------------------------------------ Aquí

    /** Lo que hay ahora de ese tipo, lo último primero. */
    @Synchronized
    fun of(k: String): List<Item> = items.values.filter { it.k == k && it.v != null }.sortedByDescending { it.at }
    @Synchronized
    fun get(k: String, id: String): JSONObject? = items[key(k, id)]?.v

    /** Lo de esos tipos, para la copia de seguridad: {tipo: {id: valor}}. */
    fun pack(vararg kinds: String): JSONObject = JSONObject().apply { kinds.forEach { k -> put(k, JSONObject().apply { of(k).forEach { put(it.id, it.v) } }) } }

    /** Cuántas cosas de [pack] no están aquí; con [add], las pone. Lo que ya hay se queda como está. */
    fun unpack(o: JSONObject, add: Boolean, vararg kinds: String): Int = kinds.sumOf { k ->
        val saved = o.optJSONObject(k) ?: return@sumOf 0
        val new = saved.keys().asSequence().filter { it != ALL && it.length in 1..100 && saved.optJSONObject(it) != null && get(k, it) == null }.toList()
        if (add) new.forEach { put(k, it, saved.getJSONObject(it)) }
        new.size
    }

    fun put(k: String, id: String, v: JSONObject) = set(Item(k, id, System.currentTimeMillis(), v))
    fun remove(k: String, id: String) = set(Item(k, id, System.currentTimeMillis(), null))

    private fun set(x: Item) {
        synchronized(this) {
            // Dos cambios seguidos en el mismo milisegundo, o el reloj hacia atrás: el nuevo sigue ganando
            val old = items[key(x.k, x.id)]
            items[key(x.k, x.id)] = if (old != null && old.at >= x.at) x.copy(at = old.at + 1) else x
        }
        changed(); soon()
    }

    /** Fuera todo lo de esos tipos, también en los demás aparatos («Borrar toda la biblioteca»). */
    fun wipe(vararg kinds: String) {
        synchronized(this) { kinds.forEach { k -> val at = System.currentTimeMillis(); items.values.removeAll { it.k == k }; items[key(k, ALL)] = Item(k, ALL, at, null) } }
        changed(); soon()
    }

    /** Al cerrar sesión: fuera de este aparato (en la cuenta se queda). */
    fun forget() {
        synchronized(this) { items.clear(); since = 0; waiting?.cancel(false) }
        lastTry = 0
        changed()
    }

    // ------------------------------------------------------------------ Con la cuenta

    /** Lo manda dentro de un momento, junto con lo que cambie mientras tanto. */
    @Synchronized
    fun soon(ms: Long = 4000) {
        if (!ready()) return
        waiting?.cancel(false)
        waiting = worker.schedule({ runCatching { sync() } }, ms, TimeUnit.MILLISECONDS)
    }

    /** Trae lo de los demás aparatos si hace más de [ms] que no se mira. */
    fun refresh(ms: Long = 60_000) { if (System.currentTimeMillis() - lastTry > ms) { lastTry = System.currentTimeMillis(); soon(0) } }

    /** Lo de este aparato que aún no está apuntado (lo de antes de tener cuenta, los episodios que se han ido oyendo…). */
    @Synchronized
    private fun gather() {
        val now = System.currentTimeMillis()
        sides.forEach { (k, side) ->
            val star = items[key(k, ALL)]?.at ?: 0
            for (x in side.here()) {
                val old = items[key(k, x.id)]
                val at = when {
                    old == null -> x.at.takeIf { it > 0 } ?: now
                    old.v == null -> now
                    x.at > old.at -> x.at
                    else -> continue
                }
                if (at > star) items[key(k, x.id)] = x.copy(at = at, sent = false)
            }
        }
    }

    /** Manda lo nuevo y recibe lo de los demás. false: no se ha podido (se queda apuntado para la próxima). */
    fun sync(): Boolean = synchronized(net) {
        val post = post ?: return false
        if (!ready()) return false
        lastTry = System.currentTimeMillis()
        gather()
        repeat(60) {
            val out = synchronized(this) { items.values.filter { !it.sent && it.k in known }.sortedBy { it.id != ALL }.take(200) }
            val asked = since
            val (code, r) = runCatching { post(JSONObject().put("since", asked).put("items", JSONArray(out.map(::json)))) }.getOrNull() ?: return false
            if (code != 200 || r == null) return false
            val new = ArrayList<Item>()
            synchronized(this) {
                if (since != asked) return false // se ha cerrado la sesión mientras tanto
                known = r.optJSONArray("kinds")?.let { a -> (0 until a.length()).map(a::getString).toSet() } ?: FIRST
                out.forEach { x -> val k = key(x.k, x.id); if (items[k] === x) items[k] = x.copy(sent = true) }
                r.optJSONArray("items").each { o ->
                    val x = read(o)?.copy(sent = true) ?: return@each
                    val old = items[key(x.k, x.id)]
                    if (old != null && old.at >= x.at) return@each
                    if (x.id == ALL) items.values.removeAll { it.k == x.k && it.at <= x.at }
                    items[key(x.k, x.id)] = x
                    new += x
                }
                since = r.optLong("seq", since)
            }
            new.forEach { x -> synchronized(this) { sides[x.k] }?.let { runCatching { it.arrived(x) } } }
            changed(seen = new.isNotEmpty())
            if (!r.optBoolean("more") && synchronized(this) { items.values.all { it.sent || it.k !in known } }) return true
        }
        false
    }

    // ------------------------------------------------------------------ Disco

    private fun changed(seen: Boolean = true) {
        if (seen) version++
        synchronized(this) { if (saving?.isDone != false) saving = worker.schedule({ runCatching { save() } }, 1, TimeUnit.SECONDS) }
    }

    /** Se guarda un segundo después del último cambio; al cerrar la app hay que llamarla. */
    fun save() {
        val f = file ?: return
        val text = synchronized(this) {
            // De los episodios, los últimos: son los que se pueden retomar
            val old = items.values.filter { it.k == EPISODE && it.sent && it.id != ALL }.sortedByDescending { it.at }.drop(600).toSet()
            if (old.isNotEmpty()) items.values.removeAll { it in old }
            JSONObject().put("since", since).apply { if (known != FIRST) put("kinds", JSONArray(known.toList())) }.put("items", JSONArray(items.values.map { json(it).put("sent", it.sent) })).toString()
        }
        synchronized(f) {
            val tmp = File(f.path + ".tmp"); tmp.writeText(text)
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }

    private fun json(x: Item) = JSONObject().put("k", x.k).put("id", x.id).put("at", x.at).put("v", x.v ?: JSONObject.NULL)
    private fun read(o: JSONObject): Item? = o.optString("id").ifEmpty { null }?.let { Item(o.optString("k"), it, o.optLong("at"), o.optJSONObject("v")) }
    private inline fun JSONArray?.each(f: (JSONObject) -> Unit) { if (this != null) for (i in 0 until length()) optJSONObject(i)?.let(f) }
}
