package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Las playlists y los Me gusta de una cuenta de YouTube Music. Se entra en la web de Google; la sesión es la de toda la
 * cuenta de Google, así que se guarda CIFRADA y solo en este aparato (ver [Store]), y solo viaja a music.youtube.com.
 * Igual en el PC y en el móvil.
 */
object YtMusicAccount {
    const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?ltmpl=music&service=youtube&passive=true&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3Dhttps%253A%252F%252Fmusic.youtube.com%252F"
    private const val SITE = "https://music.youtube.com"
    private const val MAX_SONGS = 20_000

    class SignedOut : Exception(tr("La sesión de YouTube Music ha caducado: vuelve a entrar"))

    /** Dónde queda la sesión entre una vez y otra: siempre cifrada; si no se puede cifrar, no se guarda. */
    interface Store { fun read(): String?; fun write(session: String?) }
    private var store: Store? = null
    @Volatile private var cookies: String? = null

    /** Recupera la sesión guardada, si la hay. */
    @Synchronized fun open(s: Store) {
        if (store != null) return
        store = s
        if (cookies == null) cookies = s.read()?.takeIf { key(it) != null }
    }
    val isSignedIn: Boolean get() = cookies != null

    /** Las cookies de music.youtube.com («a=1; b=2»), si ya hay sesión en ellas. */
    fun start(raw: String?): Boolean {
        if (raw == null || key(raw) == null || !raw.contains("SID=")) return false
        keep(raw); return true
    }
    /** Cerrar la sesión: se borra también lo guardado. */
    fun forget() = keep(null)
    @Synchronized private fun keep(raw: String?) { cookies = raw; store?.write(raw) }

    /** Google va cambiando algunas cookies: con las nuevas, la sesión guardada dura mucho más. */
    fun renew(raw: String, fresh: List<String>): String {
        val all = LinkedHashMap<String, String>()
        raw.split(";").map { it.trim() }.filter { "=" in it }.forEach { all[it.substringBefore("=")] = it.substringAfter("=") }
        for (f in fresh) {
            val (name, value) = f.substringBefore(";").let { it.substringBefore("=").trim() to it.substringAfter("=", "").trim() }
            // Solo se cambian las que ya había; un borrado no es una renovación
            if (name in all && value.isNotEmpty() && value != "EXPIRED" && !f.contains("Max-Age=0", true)) all[name] = value
        }
        return all.entries.joinToString("; ") { it.key + "=" + it.value }
    }

    private fun key(raw: String): String? {
        val all = raw.split(";").map { it.trim() }
        return listOf("SAPISID=", "__Secure-3PAPISID=").firstNotNullOfOrNull { n -> all.firstOrNull { it.startsWith(n) }?.removePrefix(n)?.takeIf { it.isNotBlank() } }
    }

    suspend fun account(): SpotifyAccount.Account {
        val menu = post("account/account_menu", JSONObject(), login = true)
        val name = menu.all("activeAccountHeaderRenderer").firstOrNull()?.optJSONObject("accountName").words()
        val first = post("browse", JSONObject().put("browseId", "FEmusic_liked_playlists"), login = true)
        if (name.isBlank() && first.all("musicTwoRowItemRenderer").isEmpty()) throw SignedOut()
        val lists = LinkedHashMap<String, SpotifyAccount.Entry>()
        var page: JSONObject? = first
        var turns = 0
        while (page != null && turns++ < 40) {
            entries(page).forEach { lists.putIfAbsent(it.id!!, it) }
            page = next(page)?.let { more(it, true) }
        }
        return SpotifyAccount.Account(name, listOf(SpotifyAccount.Entry(null, tr("Me gusta"), "", null, null)) + lists.values)
    }

    /** Las listas de una página de la biblioteca (sin «Nueva playlist», los Me gusta ni los episodios). */
    fun entries(page: JSONObject): List<SpotifyAccount.Entry> = page.all("musicTwoRowItemRenderer").mapNotNull { r ->
        val id = r.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId").orEmpty()
        if (!id.startsWith("VL") || id == "VLLM" || id == "VLSE") return@mapNotNull null
        val parts = r.optJSONObject("subtitle").words().split("•").map { it.trim() }.filter { it.isNotEmpty() }
        val count = parts.firstNotNullOfOrNull { p -> Regex("""^([\d.,\u00A0 ]+)\s*\p{L}+$""").find(p)?.groupValues?.get(1)?.filter { it.isDigit() }?.toIntOrNull() }
        val owner = parts.firstOrNull { p -> p.none { it.isDigit() } || parts.size == 1 && count == null }.orEmpty()
        SpotifyAccount.Entry(id.removePrefix("VL"), r.optJSONObject("title").words(), owner, count, r.art())
    }

    /** Las canciones de una lista ([id] null: los Me gusta), en su orden. */
    suspend fun songs(id: String?, login: Boolean = true, onProgress: (Int) -> Unit = {}): Pair<List<Song>, Int> {
        val out = ArrayList<Song>()
        var gone = 0
        val first = post("browse", JSONObject().put("browseId", "VL" + (id ?: "LM")), login)
        // Solo la lista: debajo pueden venir sugerencias
        var part: Any? = first.all("musicPlaylistShelfRenderer").firstOrNull()
        while (part != null && out.size < MAX_SONGS) {
            for (r in part.all("musicResponsiveListItemRenderer")) song(r)?.let { out += it } ?: gone++
            onProgress(out.size)
            val page = next(part)?.let { more(it, login) } ?: break
            part = page.optJSONObject("continuationContents") ?: page.optJSONArray("onResponseReceivedActions") ?: break
        }
        return out.distinctBy { it.id } to gone
    }

    fun song(r: JSONObject): Song? {
        val id = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.length == 11 } ?: return null
        val cols = r.optJSONArray("flexColumns") ?: return null
        fun runs(i: Int) = cols.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs").items()
        val title = runs(0).joinToString("") { it.optString("text") }.trim().ifBlank { return null }
        val by = runs(1)
        val artists = by.filter { it.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.startsWith("UC") == true }
        val artist = if (artists.isNotEmpty()) artists.joinToString(", ") { it.optString("text").trim() } else by.joinToString("") { it.optString("text") }.substringBefore("•").trim()
        return Song(id, title, artist, r.art() ?: "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    }

    // ------------------------------------------------------------------ Red

    private suspend fun more(token: String, login: Boolean) = post("browse", JSONObject().put("continuation", token), login)

    private fun next(part: Any): String? =
        part.all("continuationItemRenderer").firstNotNullOfOrNull { c -> c.all("continuationCommand").firstOrNull()?.optString("token")?.takeIf { it.isNotBlank() } }
            ?: part.all("nextContinuationData").firstOrNull()?.optString("continuation")?.takeIf { it.isNotBlank() }

    private suspend fun post(path: String, body: JSONObject, login: Boolean): JSONObject = withContext(Dispatchers.IO) {
        val raw = cookies
        if (login && raw == null) throw SignedOut()
        body.put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20261130.01.00").put("hl", if (Lang.en) "en" else "es")))
        var last = 0
        for (turn in 0 until 3) {
            if (turn > 0) delay(1_500L * turn)
            try {
                val c = URL("$SITE/youtubei/v1/$path?prettyPrint=false").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 20_000
                c.instanceFollowRedirects = false // la sesión solo viaja a music.youtube.com
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36")
                c.setRequestProperty("Origin", SITE); c.setRequestProperty("X-Origin", SITE)
                if (login) {
                    val at = System.currentTimeMillis() / 1000
                    c.setRequestProperty("Cookie", raw)
                    c.setRequestProperty("X-Goog-AuthUser", "0")
                    c.setRequestProperty("Authorization", "SAPISIDHASH " + stamp(at, key(raw!!).orEmpty()))
                }
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                last = c.responseCode
                if (last == 200) {
                    val answer = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                    if (login) {
                        val now = renew(raw!!, c.headerFields.entries.filter { it.key.equals("Set-Cookie", true) }.flatMap { it.value })
                        synchronized(this@YtMusicAccount) { if (cookies == raw && now != raw) keep(now) }
                    }
                    return@withContext answer
                }
                if (last == 401) throw SignedOut()
            } catch (e: java.io.IOException) { last = -1 }
        }
        throw Exception(if (last == -1) tr("No se ha podido conectar. Comprueba tu conexión") else tr("YouTube Music no responde ahora. Prueba en un minuto"))
    }

    /** La firma que pide Google: la hora y el SHA-1 de «hora clave web». */
    fun stamp(at: Long, key: String) = "${at}_" + MessageDigest.getInstance("SHA-1").digest("$at $key $SITE".toByteArray()).joinToString("") { "%02x".format(it) }

    // ------------------------------------------------------------------ JSON

    /** Todos los objetos que cuelgan de [name], en orden, estén donde estén. */
    private fun Any?.all(name: String, out: ArrayList<JSONObject> = ArrayList()): List<JSONObject> {
        when (this) {
            is JSONObject -> for (k in keys()) { val v = opt(k); if (k == name && v is JSONObject) out += v else v.all(name, out) }
            is JSONArray -> for (i in 0 until length()) opt(i).all(name, out)
        }
        return out
    }
    private fun JSONArray?.items(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject?.words() = this?.optJSONArray("runs").items().joinToString("") { it.optString("text") }.trim()
    private fun JSONObject.art(): String? = all("musicThumbnailRenderer").firstOrNull()?.optJSONObject("thumbnail")?.optJSONArray("thumbnails").items().lastOrNull()?.optString("url")?.takeIf { it.startsWith("https://") }
}
