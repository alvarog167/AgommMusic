package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.text.Normalizer
import java.util.concurrent.TimeUnit

/**
 * Limpiar la biblioteca: encuentra las canciones repetidas dentro de una misma lista (el mismo tema subido dos veces) y
 * las que YouTube ya no tiene, con otra versión que sí suena. Aquí solo se mira: los cambios los elige la persona.
 */
object LibraryCleaner {
    /** Una lista: sus canciones y su número ([id] nulo = «Tus me gusta»). */
    class Shelf(val id: Long?, val name: String, val songs: List<Song>)
    class Repeated(val shelf: Shelf, val extra: Song, val kept: Song)
    /** [other]: la que la sustituye, o null si no se ha encontrado. */
    class Gone(val song: Song, val other: Song?)
    /** [unchecked]: las que no se han podido mirar (sin conexión, o YouTube no contesta). */
    class Report(val repeated: List<Repeated>, val gone: List<Gone>, val unchecked: Int)

    private const val GROUP = 50
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    /**
     * [offline]: las descargadas suenan aunque ya no estén en YouTube y no se tocan. [progress]: miradas y total.
     * [search] busca una canción por su nombre.
     */
    suspend fun look(shelves: List<Shelf>, offline: (String) -> Boolean, liked: (String) -> Boolean, search: suspend (String) -> List<Song>, progress: (Int, Int) -> Unit): Report = withContext(Dispatchers.IO) {
        val songs = shelves.flatMap { it.songs }.distinctBy { it.id }.filter { it.id.matches(videoId) && !offline(it.id) }
        val gone = ArrayList<Song>(); var unchecked = 0; var seen = 0; var bad = 0
        progress(0, songs.size)
        for (group in songs.chunked(GROUP)) {
            currentCoroutineContext().ensureActive()
            if (bad >= 3) unchecked += group.size // no contesta: no se insiste
            else try { gone += missing(group); bad = 0 } catch (e: IOException) { unchecked += group.size; bad++ }
            seen += group.size
            progress(seen, songs.size)
        }
        val lost = gone.map { it.id }.toSet()
        val replaced = gone.map { g ->
            currentCoroutineContext().ensureActive()
            Gone(g, runCatching { search(primaryArtist(g.artist) + " " + g.title) }.getOrDefault(emptyList()).firstOrNull { it.id !in lost && key(it) == key(g) })
        }
        Report(repeated(shelves.map { s -> Shelf(s.id, s.name, s.songs.filter { it.id !in lost }) }, offline, liked), replaced, unchecked)
    }

    /** Las repetidas de cada lista. Se queda la descargada, si no la que gusta y, si no, la primera. */
    fun repeated(shelves: List<Shelf>, offline: (String) -> Boolean, liked: (String) -> Boolean): List<Repeated> = shelves.flatMap { shelf ->
        shelf.songs.distinctBy { it.id }.groupBy(::key).filter { (k, same) -> same.size > 1 && !k.startsWith("|") && !k.endsWith("|") }.values.flatMap { same ->
            val kept = same.firstOrNull { offline(it.id) } ?: same.firstOrNull { liked(it.id) } ?: same.first()
            same.filter { it.id != kept.id }.map { Repeated(shelf, it, kept) }
        }
    }

    /** La lista sin [old]: en su sitio queda [new], si no estaba ya. */
    fun swapped(songs: List<Song>, old: String, new: Song?): List<Song> =
        if (new == null || songs.any { it.id == new.id }) songs.filter { it.id != old } else songs.map { if (it.id == old) new else it }

    /** El mismo tema: título y artista, sin «(Official Video)» y parecidos. Un directo o un remix es otra canción. */
    internal fun key(s: Song): String {
        val who = plain(primaryArtist(s.artist).removeSuffix(" - Topic"))
        val title = s.title.replace(noise, "").let { t -> t.split(" - ", limit = 2).let { if (it.size == 2 && plain(it[0]).let { a -> a == who || who.isNotEmpty() && a.startsWith(who) }) it[1] else t } }
        return who + "|" + plain(title)
    }

    private fun plain(t: String) = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(marks, "").filter { it.isLetterOrDigit() }
    private val marks = Regex("\\p{M}+")
    private val noise = Regex("""\s*[(\[][^)\]]*\b(official|oficial|video ?clip|audio|visuali[sz]er|lyrics?|letra|feat|ft|hd|4k)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val videoId = Regex("[0-9A-Za-z_-]{11}")

    // ------------------------------------------------------------------ YouTube

    /**
     * Las de [songs] que ya no existen. YouTube Music falla el grupo entero si falta alguna: entonces se parte por la
     * mitad hasta dar con ella, y el reproductor tiene que confirmarlo.
     */
    private suspend fun missing(songs: List<Song>): List<Song> {
        currentCoroutineContext().ensureActive()
        if (post("music/get_queue", JSONObject().put("videoIds", JSONArray(songs.map { it.id }))) != null) return emptyList()
        if (songs.size == 1) return if (confirmed(songs[0].id)) songs else emptyList()
        val half = songs.size / 2
        return missing(songs.take(half)) + missing(songs.drop(half))
    }

    private suspend fun confirmed(id: String): Boolean {
        val s = post("player", JSONObject().put("videoId", id))?.optJSONObject("playabilityStatus") ?: return false
        return s.optString("status") == "ERROR" || s.optString("status") == "LOGIN_REQUIRED" && "privad" in s.optString("reason").lowercase()
    }

    /** null: «no existe». Cualquier otro fallo es una excepción: no dice nada de las canciones. */
    private suspend fun post(endpoint: String, body: JSONObject): JSONObject? {
        body.put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20241023.01.00").put("hl", "es").put("gl", "ES")))
        repeat(3) { turn ->
            client.newCall(Request.Builder().url("https://music.youtube.com/youtubei/v1/$endpoint?prettyPrint=false").header("Origin", "https://music.youtube.com")
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)").post(body.toString().toRequestBody("application/json".toMediaType())).build()).execute().use { r ->
                if (r.code == 404) return null
                if (r.isSuccessful) return runCatching { JSONObject(r.body!!.string()) }.getOrElse { throw IOException("respuesta rara") }
                if (r.code != 429 && r.code < 500) throw IOException("HTTP ${r.code}")
            }
            delay(1500L * (turn + 1))
        }
        throw IOException("no contesta")
    }
}
