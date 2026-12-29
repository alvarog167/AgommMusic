package com.example.mussicbrave

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Lee la cuenta de Spotify del usuario (sus listas, también las privadas, y sus «Me gusta») igual
 * que lo hace el reproductor web open.spotify.com, como hace ytm-rs (GPL-3.0).
 *
 * Al iniciar sesión en Spotify dentro de la app se guarda la cookie `sp_dc` de esa sesión. Con ella
 * se pide un token como el reproductor web (con un código TOTP), un «client token» y las consultas
 * GraphQL que usa la web (sus hashes se buscan en el código de la web, y se guardan).
 * No hace falta Premium ni ninguna app de desarrollador.
 */
object SpotifyAccount {

    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
    private const val SECRETS_URL = "https://code.thetadev.de/ThetaDev/spotify-secrets/raw/branch/main/secrets/secretDict.json"
    /** Por si no se puede leer la lista de secretos (versión 61). */
    private const val FALLBACK_VERSION = 61
    private val FALLBACK_SECRET = intArrayOf(44, 55, 47, 42, 70, 40, 34, 114, 76, 74, 50, 111, 120, 97, 75, 76, 94, 102, 43, 69, 49, 120, 118, 80, 64, 78)
    private const val CDN = "https://open.spotifycdn.com/cdn/build/web-player/"
    private const val PLAYLIST_PAGE = 343
    private const val LIBRARY_PAGE = 50
    private val OPERATIONS = listOf("fetchPlaylist", "fetchLibraryTracks", "libraryV3", "profileAttributes")
    private const val PREFS = "spotify_account"

    /** Una lista de la biblioteca. [id] null = «Me gusta». */
    data class Entry(val id: String?, val name: String, val owner: String, val count: Int?, val art: String?)

    data class Account(val name: String, val library: List<Entry>)

    class SignedOut : Exception(tr("La sesión de Spotify ha caducado: vuelve a entrar"))

    // ------------------------------------------------------------------ Sesión guardada

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isSignedIn(context: Context) = kept(prefs(context))

    // Con esta cookie se entra en la cuenta de Spotify: cifrada con una llave del almacén seguro de Android, y fuera de la copia de Google
    internal fun kept(p: android.content.SharedPreferences) = p.contains("session") || p.contains("sp_dc")

    /** La sesión, o null si no hay o no se puede abrir. Hasta la 3.15 se guardaba sin cifrar: se cifra al leerla. */
    internal fun read(p: android.content.SharedPreferences): String? {
        p.getString("session", null)?.let { return KeyVault.open(it) }
        return p.getString("sp_dc", null)?.also { write(p, it) }
    }

    internal fun write(p: android.content.SharedPreferences, spDc: String?) {
        val sealed = spDc?.let { KeyVault.seal(it) }
        p.edit().remove("sp_dc").remove("session").apply {
            if (sealed != null) putString("session", sealed) else if (spDc != null) putString("sp_dc", spDc) // sin almacén seguro (rarísimo), como antes
        }.apply()
    }

    fun saveSignIn(context: Context, spDc: String) {
        write(prefs(context), spDc)
        session = null
    }

    fun signOut(context: Context) {
        write(prefs(context), null)
        session = null
        // Que el próximo inicio de sesión empiece de cero
        val cookies = android.webkit.CookieManager.getInstance()
        for (host in listOf("https://open.spotify.com", "https://accounts.spotify.com", "https://www.spotify.com")) {
            cookies.getCookie(host)?.split(";")?.map { it.substringBefore("=").trim() }?.filter { it.isNotEmpty() }?.forEach { name ->
                cookies.setCookie(host, "$name=; Max-Age=0; Domain=.spotify.com; Path=/")
                cookies.setCookie(host, "$name=; Max-Age=0; Path=/")
            }
        }
        cookies.flush()
    }

    /** La cookie `sp_dc` de la WebView de inicio de sesión, si ya se ha entrado. */
    fun spDcFromWebView(): String? =
        android.webkit.CookieManager.getInstance().getCookie("https://open.spotify.com")
            ?.split(";")?.map { it.trim() }?.firstOrNull { it.startsWith("sp_dc=") }
            ?.removePrefix("sp_dc=")?.takeIf { it.isNotBlank() }

    // ------------------------------------------------------------------ Lo que se lee

    /** Nombre del usuario y sus listas, «Me gusta» la primera. */
    suspend fun account(context: Context): Account = withContext(Dispatchers.IO) {
        val s = session(context)
        coroutineScope {
            val profile = async { runCatching { query(s, "profileAttributes", JSONObject()) }.getOrNull() }
            val library = library(s)
            val name = profile.await()?.optJSONObject("data")?.optJSONObject("me")?.optJSONObject("profile")?.optString("name").orEmpty()
            val list = library.toMutableList()
            if (list.none { it.id == null }) {
                val count = runCatching {
                    query(s, "fetchLibraryTracks", JSONObject().put("offset", 0).put("limit", 1))
                        .optJSONObject("data")?.optJSONObject("me")?.optJSONObject("library")?.optJSONObject("tracks")?.optInt("totalCount")
                }.getOrNull()
                list.add(0, Entry(null, tr("Me gusta"), "", count, null))
            }
            Account(name, list)
        }
    }

    /** Canciones de una lista de la biblioteca (o de «Me gusta»). */
    internal suspend fun tracks(context: Context, entry: Entry, onProgress: (Int, Int) -> Unit): List<SpotifyImporter.SpotifyTrack> =
        withContext(Dispatchers.IO) {
            val s = session(context)
            if (entry.id == null) liked(s, onProgress) else playlist(s, entry.id, onProgress)
        }

    /** Cuántas canciones tiene una lista (la biblioteca no lo dice). Null si no se puede saber. */
    suspend fun playlistCount(context: Context, id: String): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val variables = JSONObject().put("uri", "spotify:playlist:$id").put("offset", 0).put("limit", 1)
                .put("enableWatchFeedEntrypoint", false)
            query(session(context), "fetchPlaylist", variables).optJSONObject("data")?.optJSONObject("playlistV2")
                ?.optJSONObject("content")?.optInt("totalCount", -1)?.takeIf { it >= 0 }
        }.getOrNull()
    }

    private suspend fun library(s: Session): List<Entry> {
        suspend fun page(offset: Int): JSONObject {
            val variables = JSONObject()
                .put("filters", JSONArray().put("Playlists"))
                .put("order", JSONObject.NULL)
                .put("textFilter", JSONObject.NULL)
                .put("features", JSONArray().put("LIKED_SONGS"))
                .put("limit", LIBRARY_PAGE)
                .put("offset", offset)
                .put("flatten", true)
                .put("folderUri", JSONObject.NULL)
                .put("includeFoldersWhenFlattening", true)
            return query(s, "libraryV3", variables).optJSONObject("data")?.optJSONObject("me")?.optJSONObject("libraryV3")
                ?: throw SignedOut()
        }
        val first = page(0)
        val total = first.optInt("totalCount")
        val items = ArrayList<JSONObject>()
        items += first.optJSONArray("items").objects()
        var offset = LIBRARY_PAGE
        while (offset < total) {
            items += page(offset).optJSONArray("items").objects()
            offset += LIBRARY_PAGE
        }
        return items.mapNotNull { it.optJSONObject("item")?.let(::libraryEntry) }
    }

    private fun libraryEntry(item: JSONObject): Entry? {
        val data = item.optJSONObject("data") ?: item
        return when (data.optString("__typename")) {
            "PseudoPlaylist" -> if (data.optString("uri").endsWith(":collection") || data.optString("name") == "Liked Songs")
                Entry(null, tr("Me gusta"), "", data.optInt("count", -1).takeIf { it >= 0 }, null) else null
            "Playlist" -> {
                val id = data.optString("uri").removePrefix("spotify:playlist:").takeIf { it.isNotBlank() && it != data.optString("uri") } ?: return null
                val name = data.optString("name").trim().takeIf { it.isNotEmpty() } ?: return null
                val owner = data.optJSONObject("ownerV2")?.optJSONObject("data")?.optString("name").orEmpty()
                val art = data.optJSONObject("images")?.optJSONArray("items")?.optJSONObject(0)?.optJSONArray("sources")?.let(::art)
                Entry(id, name, owner, null, art)
            }
            else -> null
        }
    }

    /** La imagen más pequeña de al menos 60 px (Spotify da 64, 300 y 640). */
    private fun art(sources: JSONArray): String? {
        val list = sources.objects()
        return (list.filter { it.optInt("width") >= 60 }.minByOrNull { it.optInt("width") } ?: list.firstOrNull())
            ?.optString("url")?.takeIf { it.isNotBlank() }
    }

    private suspend fun liked(s: Session, onProgress: (Int, Int) -> Unit): List<SpotifyImporter.SpotifyTrack> {
        suspend fun page(offset: Int): JSONObject =
            query(s, "fetchLibraryTracks", JSONObject().put("offset", offset).put("limit", LIBRARY_PAGE))
                .optJSONObject("data")?.optJSONObject("me")?.optJSONObject("library")?.optJSONObject("tracks")
                ?: throw SignedOut()
        val first = page(0)
        val firstItems = first.optJSONArray("items").objects()
        val total = maxOf(first.optInt("totalCount"), firstItems.size)
        return pages(firstItems, total, LIBRARY_PAGE, onProgress) { offset -> page(offset).optJSONArray("items").objects() }
    }

    private suspend fun playlist(s: Session, id: String, onProgress: (Int, Int) -> Unit): List<SpotifyImporter.SpotifyTrack> {
        suspend fun page(offset: Int): JSONObject {
            val variables = JSONObject().put("uri", "spotify:playlist:$id").put("offset", offset).put("limit", PLAYLIST_PAGE)
                .put("enableWatchFeedEntrypoint", false)
            val playlist = query(s, "fetchPlaylist", variables).optJSONObject("data")?.optJSONObject("playlistV2")
            if (playlist == null || playlist.optString("__typename") == "NotFound") throw Exception(tr("Esa lista ya no existe o no es tuya"))
            return playlist
        }
        val first = page(0)
        val content = first.optJSONObject("content")
        val firstItems = content?.optJSONArray("items").objects()
        val total = maxOf(content?.optInt("totalCount") ?: 0, firstItems.size)
        return pages(firstItems, total, PLAYLIST_PAGE, onProgress) { offset -> page(offset).optJSONObject("content")?.optJSONArray("items").objects() }
    }

    /** El resto de páginas a la vez (unas pocas), en orden. */
    private suspend fun pages(
        first: List<JSONObject>,
        total: Int,
        size: Int,
        onProgress: (Int, Int) -> Unit,
        page: suspend (Int) -> List<JSONObject>
    ): List<SpotifyImporter.SpotifyTrack> = coroutineScope {
        val done = AtomicInteger(first.size)
        onProgress(first.size, total)
        val limiter = Semaphore(4)
        val rest = (size until total step size).map { offset ->
            async {
                limiter.withPermit { page(offset) }.also { onProgress(done.addAndGet(it.size), total) }
            }
        }.awaitAll()
        (first + rest.flatten()).mapNotNull(::parseTrack)
    }

    private fun parseTrack(item: JSONObject): SpotifyImporter.SpotifyTrack? {
        var track = listOf("itemV2", "item", "track").firstNotNullOfOrNull { item.optJSONObject(it) } ?: item
        track.optJSONObject("data")?.let { track = it }
        val name = track.optString("name").trim().takeIf { it.isNotEmpty() } ?: return null
        if (track.optString("__typename") == "LocalTrack") {
            return SpotifyImporter.SpotifyTrack(name, track.optString("artistName"), 0)
        }
        val artistList = track.optJSONObject("artists")?.optJSONArray("items") ?: track.optJSONArray("artists") ?: return null
        val artists = artistList.objects().mapNotNull { a ->
            (a.optJSONObject("profile")?.optString("name") ?: a.optString("name")).trim().takeIf { it.isNotEmpty() }
        }
        if (artists.isEmpty()) return null
        val ms = track.optJSONObject("trackDuration")?.optLong("totalMilliseconds")
            ?: track.optJSONObject("duration")?.optLong("totalMilliseconds")
            ?: track.optLong("duration_ms")
        return SpotifyImporter.SpotifyTrack(name, artists.joinToString(", "), ((ms + 500) / 1000).toInt())
    }

    // ------------------------------------------------------------------ Conexión como la web

    private class Session(val spDc: String, val accessToken: String, val clientToken: String, val clientVersion: String, val hashes: Map<String, String>)

    @Volatile private var session: Session? = null
    private val sessionLock = Mutex()

    private suspend fun session(context: Context): Session = sessionLock.withLock {
        val spDc = read(prefs(context)) ?: throw SignedOut()
        session?.takeIf { it.spDc == spDc }?.let { return it }
        connect(context, spDc).also { session = it }
    }

    private suspend fun connect(context: Context, spDc: String): Session {
        val home = http("https://open.spotify.com")
        if (home.code !in 200..299 || home.body == null) throw Exception(tr("No se ha podido abrir Spotify ({0})", home.code))
        val deviceId = home.cookies.firstNotNullOfOrNull { c -> c.takeIf { it.startsWith("sp_t=") }?.removePrefix("sp_t=")?.substringBefore(";") }.orEmpty()
        val html = home.body
        val configText = html.substringAfter("""<script id="appServerConfig" type="text/plain">""", "").substringBefore("</script>").trim()
        val clientVersion = runCatching { JSONObject(String(Base64.decode(configText, Base64.DEFAULT))).optString("clientVersion") }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: throw Exception(tr("Spotify ha cambiado su web: no se encuentra su versión"))
        val bundle = Regex("""<script[^>]*src="([^"]*web-player/web-player[^"]*\.js)"""").find(html)?.groupValues?.get(1)
            ?: throw Exception(tr("Spotify ha cambiado su web: no se encuentra su código"))
        val (token, clientId) = accessToken(spDc, deviceId)
        val hashes = queryHashes(context, bundle)
        val clientToken = clientToken(clientVersion, clientId, deviceId)
        return Session(spDc, token, clientToken, clientVersion, hashes)
    }

    private suspend fun accessToken(spDc: String, deviceId: String): Pair<String, String> {
        val (version, secret) = totpSecret()
        val now = serverTime()
        val code = totp(secret, now)
        val url = "https://open.spotify.com/api/token?reason=init&productType=web-player&totp=$code&totpServer=$code&totpVer=$version"
        val res = http(url, mapOf("Cookie" to "sp_t=$deviceId; sp_dc=$spDc"))
        if (res.code == 401 || res.code == 403) throw SignedOut()
        val json = res.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: throw Exception(tr("Spotify no ha dado acceso ({0})", res.code))
        if (json.optBoolean("isAnonymous", true)) throw SignedOut()
        val token = json.optString("accessToken").takeIf { it.isNotBlank() } ?: throw Exception(tr("Spotify no ha dado acceso"))
        return token to json.optString("clientId")
    }

    private fun serverTime(): Long =
        http("https://open.spotify.com/api/server-time").body?.let { runCatching { JSONObject(it).optLong("serverTime") }.getOrNull() }
            ?.takeIf { it > 0 } ?: (System.currentTimeMillis() / 1000)

    /** El secreto más nuevo del código TOTP del reproductor web; si no se puede leer, uno conocido. */
    private fun totpSecret(): Pair<Int, IntArray> = runCatching {
        val json = JSONObject(http(SECRETS_URL).body!!)
        val newest = json.keys().asSequence().mapNotNull { k -> k.toIntOrNull()?.let { it to k } }.maxByOrNull { it.first }!!
        val list = json.getJSONArray(newest.second)
        newest.first to IntArray(list.length()) { list.getInt(it) }
    }.getOrElse { FALLBACK_VERSION to FALLBACK_SECRET }

    /** TOTP (RFC 6238: SHA-1, 30 s, 6 cifras) sobre el secreto ofuscado de Spotify. */
    private fun totp(secret: IntArray, unixSeconds: Long): String {
        val key = secret.mapIndexed { i, b -> (b xor (i % 33 + 9)).toString() }.joinToString("")
        val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key.toByteArray(), "HmacSHA1")) }
        val counter = unixSeconds / 30
        val hash = mac.doFinal(ByteArray(8) { i -> (counter shr (8 * (7 - i))).toByte() })
        val offset = hash[19].toInt() and 0xf
        val value = ((hash[offset].toInt() and 0x7f) shl 24) or ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or (hash[offset + 3].toInt() and 0xff)
        return "%06d".format(value % 1_000_000)
    }

    private fun clientToken(clientVersion: String, clientId: String, deviceId: String): String {
        val body = JSONObject().put("client_data", JSONObject()
            .put("client_version", clientVersion)
            .put("client_id", clientId)
            .put("js_sdk_data", JSONObject()
                .put("device_brand", "unknown").put("device_model", "unknown").put("os", "windows")
                .put("os_version", "NT 10.0").put("device_id", deviceId).put("device_type", "computer")))
        val res = http("https://clienttoken.spotify.com/v1/clienttoken", mapOf("Accept" to "application/json", "Content-Type" to "application/json"), body.toString())
        val json = res.body?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (json?.optString("response_type") != "RESPONSE_GRANTED_TOKEN_RESPONSE") throw Exception(tr("Spotify no ha dado acceso (client token)"))
        return json.optJSONObject("granted_token")?.optString("token")?.takeIf { it.isNotBlank() } ?: throw Exception(tr("Spotify no ha dado acceso (client token)"))
    }

    /** Los hashes de las consultas de la web; se guardan mientras Spotify no cambie su código. */
    private suspend fun queryHashes(context: Context, bundle: String): Map<String, String> {
        val p = prefs(context)
        if (p.getString("hash_bundle", null) == bundle) {
            val cached = OPERATIONS.mapNotNull { op -> p.getString("hash_$op", null)?.let { op to it } }.toMap()
            if ("fetchPlaylist" in cached) return cached
        }
        val js = http(bundle).body ?: throw Exception(tr("No se ha podido leer el código de Spotify"))
        val ops = HashMap<String, String>()
        fun scan(text: String) = OPERATIONS.forEach { op -> if (op !in ops) findHash(text, op)?.let { ops[op] = it } }
        scan(js)
        if (ops.size < OPERATIONS.size) {
            // Versiones antiguas las tenían en trozos que se cargan aparte
            val limiter = Semaphore(8)
            coroutineScope {
                chunkUrls(js).map { url -> async { limiter.withPermit { if (ops.size < OPERATIONS.size) http(url).body else null } } }
                    .awaitAll().filterNotNull().forEach(::scan)
            }
        }
        if ("fetchPlaylist" !in ops) throw Exception(tr("Spotify ha cambiado su web: no se encuentran sus consultas"))
        p.edit().putString("hash_bundle", bundle).apply {
            OPERATIONS.forEach { op -> ops[op]?.let { putString("hash_$op", it) } ?: remove("hash_$op") }
        }.apply()
        return ops
    }

    private fun findHash(js: String, operation: String): String? {
        val marker = "\"$operation\",\"query\",\""
        val start = js.indexOf(marker).takeIf { it >= 0 }?.plus(marker.length) ?: return null
        val hash = js.substring(start, (start + 64).coerceAtMost(js.length))
        return hash.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' } }
    }

    /** Nombres de los trozos del código, de sus mapas `{id:"nombre"}` y `{id:"hash"}`. */
    private fun chunkUrls(js: String): List<String> {
        val maps = Regex("""\{(\d+:"[^"{}]+"(?:,\d+:"[^"{}]+")+)\}""").findAll(js).map { m ->
            m.groupValues[1].split(",").map { it.substringBefore(":") to it.substringAfter(":").trim('"') }
        }.toList()
        fun isHash(v: String) = v.length == 8 && v.all { it in '0'..'9' || it in 'a'..'f' }
        val hashMaps = maps.filter { m -> m.all { isHash(it.second) } }
        val urls = LinkedHashSet<String>()
        for (names in maps.filter { m -> m.any { !isHash(it.second) } }) for (hashes in hashMaps) for ((id, name) in names) {
            hashes.firstOrNull { it.first == id }?.let { urls += "$CDN$name.${it.second}.js" }
        }
        return urls.toList()
    }

    /** Una consulta GraphQL de la web, con reintentos si Spotify falla o frena. */
    private suspend fun query(s: Session, operation: String, variables: JSONObject): JSONObject {
        val hash = s.hashes[operation] ?: throw Exception(tr("Spotify ha cambiado su web: falta la consulta {0}", operation))
        val extensions = JSONObject().put("persistedQuery", JSONObject().put("version", 1).put("sha256Hash", hash))
        val url = "https://api-partner.spotify.com/pathfinder/v1/query?operationName=$operation" +
            "&variables=" + URLEncoder.encode(variables.toString(), "UTF-8") +
            "&extensions=" + URLEncoder.encode(extensions.toString(), "UTF-8")
        val headers = mapOf(
            "Authorization" to "Bearer ${s.accessToken}",
            "Client-Token" to s.clientToken,
            "Spotify-App-Version" to s.clientVersion,
            "App-Platform" to "WebPlayer",
            "Accept-Language" to "en"
        )
        repeat(4) { attempt ->
            val res = withContext(Dispatchers.IO) { http(url, headers) }
            when {
                res.code in 200..299 && res.body != null -> return JSONObject(res.body)
                res.code == 401 -> { session = null; throw SignedOut() }
                res.code == 429 || res.code >= 500 || res.code == 0 -> delay(700L * (attempt + 1))
                else -> throw Exception(tr("Spotify ha fallado ({0}: {1})", operation, res.code))
            }
        }
        throw Exception(tr("Spotify no responde; prueba en un rato"))
    }

    private class Response(val code: Int, val body: String?, val cookies: List<String>)

    private fun http(url: String, headers: Map<String, String> = emptyMap(), postBody: String? = null): Response = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", UA)
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        if (postBody != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.outputStream.use { it.write(postBody.toByteArray()) }
        }
        val code = c.responseCode
        val cookies = c.headerFields.entries.filter { it.key.equals("Set-Cookie", ignoreCase = true) }.flatMap { it.value }
        val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }
        Response(code, if (code in 200..299) body else null, cookies)
    } catch (e: Exception) {
        Response(0, null, emptyList())
    }

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}
