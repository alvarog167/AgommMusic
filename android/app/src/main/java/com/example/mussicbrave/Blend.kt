package com.example.mussicbrave

import android.content.Context
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Blend (como en Spotify): una playlist que mezcla tus gustos con los de un amigo y cambia cada día.
 * El servidor solo guarda quién está con quién; de cada uno da sus canciones más escuchadas (90 días)
 * y sus últimos «Me gusta». La mezcla y el % de coincidencia se calculan aquí.
 */
object Blend {
    data class Taste(val top: List<Pair<Song, Int>>, val likes: List<Song>) {
        val isEmpty get() = top.isEmpty() && likes.isEmpty()
    }
    data class Info(val id: String, val me: String, val friend: String, val mine: Taste, val theirs: Taste, val user: String = "")

    /** Quién aporta cada canción a la mezcla. */
    enum class From { ME, FRIEND, BOTH }
    data class Mix(val match: Int?, val songs: List<Song>, val from: Map<String, From>, val sharedArtists: List<String>)

    class BlendError(message: String) : Exception(message)

    private fun prefs(c: Context) = c.getSharedPreferences("blend", Context.MODE_PRIVATE)
    /** El de tu cuenta; si no has elegido ninguno, el que escribiste en este móvil. */
    fun myName(c: Context): String = Names.shown.ifBlank { prefs(c).getString("name", "").orEmpty() }
    fun setMyName(c: Context, name: String) = prefs(c).edit().putString("name", name.trim().take(40)).apply()

    private fun call(path: String, body: JSONObject = JSONObject()): JSONObject {
        if (CloudAccount.email == null) throw BlendError(tr("Inicia sesión para usar Blend"))
        val (code, r) = runCatching { CloudAccount.authed(path, body) }.getOrElse { throw BlendError(tr("No se ha podido conectar con el servidor")) }
        if (code == 200 && r != null) return r
        throw BlendError(
            when (r?.optString("error")) {
                "none" -> tr("Ese código no existe o ya se ha usado")
                "self" -> tr("Ese código es tuyo: mándaselo a tu amigo")
                "full" -> tr("Ya tenéis el máximo de Blends")
                "slow" -> tr("Demasiados intentos. Espera un poco")
                "bad" -> tr("El código tiene que tener 8 letras o números")
                "auth" -> tr("La sesión ha caducado: vuelve a iniciar sesión")
                else -> tr("No se ha podido conectar con el servidor ({0})", code)
            }
        )
    }

    /** Tus Blends. Antes sube tus escuchas pendientes para que tu amigo vea lo último. */
    suspend fun list(c: Context): List<Info> = withContext(Dispatchers.IO) {
        runCatching { AccountSync.sync(c, full = false) }
        val a = call("/acc/blend/list").optJSONArray("blends") ?: JSONArray()
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            Info(o.optString("id"), o.optString("me"), o.optString("friend").ifBlank { tr("Tu amigo") }, taste(o.optJSONObject("mine")), taste(o.optJSONObject("theirs")), o.optString("user"))
        }
    }

    /** Invitación para un amigo: (código, enlace). */
    suspend fun invite(c: Context): Pair<String, String> = withContext(Dispatchers.IO) {
        val r = call("/acc/blend/invite", JSONObject().put("name", myName(c)))
        r.optString("code") to r.optString("url")
    }

    suspend fun join(c: Context, code: String): String = withContext(Dispatchers.IO) {
        call("/acc/blend/join", JSONObject().put("code", normalizeCode(code)).put("name", myName(c))).optString("id")
    }

    suspend fun leave(id: String) = withContext(Dispatchers.IO) { call("/acc/blend/leave", JSONObject().put("id", id)); Unit }

    fun normalizeCode(text: String) = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    private val linkCode = Regex("""(?:https?://[A-Za-z0-9.:-]+|agomm:/)/b/([0-9A-Za-z]{8})\b""")
    /** Código de un enlace de invitación (https://music.gomezcloud.es/b/XXXX o agomm://b/XXXX). */
    fun codeFromLink(text: String?): String? = text?.let { linkCode.find(it)?.groupValues?.get(1)?.uppercase() }

    fun shareText(code: String, url: String) =
        tr("🎧 Hagamos un Blend en AgommMusic: una playlist con los gustos de los dos que cambia cada día.\n\n") +
            tr("Toca el enlace con la app instalada, o en AgommMusic ve a Inicio → Blend → «Tengo un código» y escribe {0}\n\n{1}", code, url)

    private fun taste(o: JSONObject?): Taste {
        fun song(j: JSONObject?) = j?.optString("id")?.takeIf { it.isNotBlank() }?.let { Song(it, j.optString("t"), j.optString("a"), j.optString("th")) }
        val top = o?.optJSONArray("top")?.let { a -> (0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { j -> song(j)?.let { it to j.optInt("n", 1) } } } }.orEmpty()
        val likes = o?.optJSONArray("likes")?.let { a -> (0 until a.length()).mapNotNull { song(a.optJSONObject(it)) } }.orEmpty()
        return Taste(top, likes)
    }

    /** Peso de cada artista en los gustos de alguien (escuchas + «Me gusta»). */
    private fun artistWeights(t: Taste): Map<String, Double> {
        val w = HashMap<String, Double>()
        t.top.forEach { (s, n) -> TasteEngine.artistKey(s.artist).takeIf { it.isNotBlank() }?.let { w[it] = (w[it] ?: 0.0) + n } }
        t.likes.forEach { s -> TasteEngine.artistKey(s.artist).takeIf { it.isNotBlank() }?.let { w[it] = (w[it] ?: 0.0) + 2.0 } }
        return w
    }

    /**
     * La mezcla del día: primero lo que os gusta a los dos, luego canciones de artistas en común y
     * después alternando una tuya y una suya. Cambia cada día.
     * [extra]: canciones parecidas a lo común (de la radio), para descubrir algo nuevo juntos.
     */
    fun mix(b: Info, extra: List<Song> = emptyList(), day: Long = System.currentTimeMillis() / 86_400_000L): Mix {
        val wa = artistWeights(b.mine)
        val wb = artistWeights(b.theirs)
        val match = if (wa.isEmpty() || wb.isEmpty()) null else {
            val dot = wa.entries.sumOf { (k, v) -> v * (wb[k] ?: 0.0) }
            val na = sqrt(wa.values.sumOf { it * it })
            val nb = sqrt(wb.values.sumOf { it * it })
            val cos = if (na == 0.0 || nb == 0.0) 0.0 else dot / (na * nb)
            // La raíz hace el número más «humano» (dos personas rara vez coinciden en todo)
            (sqrt(cos) * 100).toInt().coerceIn(1, 99)
        }
        val shared = wa.keys.intersect(wb.keys).sortedByDescending { (wa[it] ?: 0.0) * (wb[it] ?: 0.0) }

        // Semilla del día + id del Blend: cambia cada día
        val rnd = Random(day * 31 + b.id.hashCode())
        val mine = (b.mine.top.map { it.first } + b.mine.likes).distinctBy { it.id }
        val theirs = (b.theirs.top.map { it.first } + b.theirs.likes).distinctBy { it.id }
        val theirIds = theirs.map { it.id }.toSet()
        val from = HashMap<String, From>()
        val out = ArrayList<Song>()
        fun add(s: Song, f: From) { if (from.putIfAbsent(s.id, f) == null) out += s }

        mine.filter { it.id in theirIds }.shuffled(rnd).forEach { add(it, From.BOTH) }
        val sharedSet = shared.toSet()
        val bySharedA = mine.filter { TasteEngine.artistKey(it.artist) in sharedSet }.shuffled(rnd).take(8)
        val bySharedB = theirs.filter { TasteEngine.artistKey(it.artist) in sharedSet }.shuffled(rnd).take(8)
        interleave(bySharedA, bySharedB).forEach { add(it, if (it.id in theirIds) From.FRIEND else From.ME) }
        // Del resto, las más escuchadas tienen más papeletas de salir
        // La puntuación al azar se saca una vez por canción: si cambia mientras se ordena, la app se cierra
        fun lucky(songs: List<Song>, top: List<Song>): List<Song> = songs.map { s ->
            val i = top.indexOfFirst { it.id == s.id }
            s to rnd.nextDouble() + (if (i < 0) 0.0 else 1.0 - i / 60.0)
        }.sortedByDescending { it.second }.take(24).map { it.first }
        val restA = lucky(mine, b.mine.top.map { it.first })
        val restB = lucky(theirs, b.theirs.top.map { it.first })
        interleave(restA, restB).forEach { add(it, if (it.id in theirIds) From.FRIEND else From.ME) }
        // Un toque de descubrimiento, repartido por la lista
        extra.filter { it.id !in from }.take(8).forEachIndexed { i, s ->
            if (from.putIfAbsent(s.id, From.BOTH) == null) out.add((6 + i * 5).coerceAtMost(out.size), s)
        }
        val songs = out.take(50)
        return Mix(match, songs, from.filterKeys { k -> songs.any { it.id == k } }, shared.take(5).map { key -> prettyArtist(b, key) })
    }

    /** Canciones parecidas a lo que tenéis en común (radio de YouTube Music de una canción compartida). */
    suspend fun discovery(c: Context, b: Info): List<Song> = withContext(Dispatchers.IO) {
        val m = mix(b)
        val seed = m.songs.firstOrNull { m.from[it.id] == From.BOTH } ?: m.songs.firstOrNull() ?: return@withContext emptyList()
        YouTubeMusic.init(c)
        runCatching { YouTubeMusic.radio(seed.id).drop(1).map { it.song } }.getOrDefault(emptyList())
            .filter { s -> s.id !in m.from }
            .shuffled(Random(System.currentTimeMillis() / 86_400_000L + b.id.hashCode()))
            .take(8)
    }

    private fun prettyArtist(b: Info, key: String): String =
        (b.mine.top.map { it.first } + b.mine.likes + b.theirs.top.map { it.first } + b.theirs.likes)
            .firstOrNull { TasteEngine.artistKey(it.artist) == key }?.artist?.split(", ")?.first() ?: key

    private fun interleave(a: List<Song>, b: List<Song>): List<Song> {
        val out = ArrayList<Song>(a.size + b.size)
        for (i in 0 until maxOf(a.size, b.size)) { a.getOrNull(i)?.let(out::add); b.getOrNull(i)?.let(out::add) }
        return out
    }
}
