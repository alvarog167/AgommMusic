package com.example.mussicbrave

import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Importa playlists y discos públicos de Spotify.
 *
 * Spotify no da el audio, así que leemos la lista de canciones (título, artista y duración) de su
 * página pública de "embed" y buscamos cada canción en YouTube Music (rápido y con el audio oficial),
 * y si no aparece, en YouTube normal.
 *
 * Sin límite: las playlists se leen enteras por páginas de 100 con el mismo acceso anónimo que usa
 * el reproductor "embed" de Spotify. Si eso fallase, se usan las 100 del embed y, como siempre, se
 * puede pegar la lista copiada desde Spotify del PC (Ctrl+A y Ctrl+C) o importar el archivo de Exportify.
 */
object SpotifyImporter {

    /** Spotify solo muestra este número de canciones de una playlist sin iniciar sesión. */
    const val MAX_TRACKS = 100

    /** Búsquedas a la vez: rápido sin saturar a YouTube. */
    private const val PARALLEL = 8

    /** Lectura de canciones sueltas en Spotify: algo menos, que Spotify frena si se le pide muy rápido. */
    private const val READ_PARALLEL = 6

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"

    private val linkRegex = Regex("""(?:open\.spotify\.com/(?:intl-[a-z]+/)?|spotify:)(playlist|album)[/:]([A-Za-z0-9]{10,})""")
    private val trackRegex = Regex("""(?:open\.spotify\.com/(?:intl-[a-z]+/)?|spotify:)track[/:]([A-Za-z0-9]{22})""")
    private val shortLinkRegex = Regex("""https?://spotify\.link/[A-Za-z0-9]+""")
    private val nextDataRegex = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    internal data class SpotifyTrack(val title: String, val artist: String, val durationSec: Int)

    fun isSpotifyLink(text: String) =
        linkRegex.containsMatchIn(text) || shortLinkRegex.containsMatchIn(text) || trackRegex.containsMatchIn(text)

    /** Se muestra en la pantalla de importar. */
    val FULL_IMPORT_HINT: String get() =
        tr("Las playlists se importan enteras, tengan las canciones que tengan. También puedes pegar canciones copiadas desde Spotify (Ctrl+A y Ctrl+C) o importar el archivo de Exportify.")

    suspend fun import(
        link: String,
        onProgress: (done: Int, total: Int, readingSpotify: Boolean) -> Unit
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        val trackIds = trackRegex.findAll(link).map { it.groupValues[1] }.distinct().toList()
        val pastedList = trackIds.size >= 2 || (trackIds.isNotEmpty() && !linkRegex.containsMatchIn(link))
        var name: String
        // Cada canción es o bien ya conocida (enlace de playlist) o un id que hay que leer de Spotify
        val sources: List<Pair<SpotifyTrack?, String?>>
        var truncated = false
        var expected = 0
        if (pastedList) {
            // Lista de canciones pegada: sin límite
            sources = trackIds.map { null to it }
            name = tr("Playlist de Spotify")
        } else {
            val (type, id) = resolveLink(link)
                ?: return@withContext PlaylistImportResult.Failure(tr("Ese enlace no parece de una playlist o disco de Spotify"))
            val html = spotifyGet("https://open.spotify.com/embed/$type/$id")
            val entity = html?.let { parseEntity(it) }
                ?: return@withContext PlaylistImportResult.Failure(tr("La playlist es privada o no existe"))
            name = entity.optString("name").ifBlank { entity.optString("title") }.ifBlank { tr("Playlist de Spotify") }
            val albumArtist = entity.optString("subtitle")
            val list = entity.optJSONArray("trackList")
                ?: return@withContext PlaylistImportResult.Failure(tr("No se han encontrado canciones en ese enlace"))
            val tracks = (0 until list.length()).mapNotNull { i ->
                val t = list.optJSONObject(i) ?: return@mapNotNull null
                val title = t.optString("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                SpotifyTrack(title, t.optString("subtitle").ifBlank { albumArtist }, (t.optLong("duration") / 1000).toInt())
            }
            // Más de 100: la leemos entera por páginas
            val full = if (type == "playlist" && tracks.size >= MAX_TRACKS) {
                onProgress(0, tracks.size, true)
                runCatching { fullPlaylist(id, html) }.getOrNull()
            } else null
            val all = if (full != null && full.first.size >= tracks.size) full.first else tracks
            truncated = type == "playlist" && tracks.size >= MAX_TRACKS && full?.second != true
            expected = full?.third ?: 0
            sources = all.map { it to null }
        }
        finish(name, sources, pastedList, truncated, expected, onProgress)
    }

    /**
     * Importa el archivo CSV que descarga Exportify (exportify.app): una fila por canción con
     * «Track Name», «Artist Name(s)» y «Duration (ms)». Sin límite de canciones y sin usar Spotify.
     */
    suspend fun importCsv(
        text: String,
        fileName: String,
        onProgress: (done: Int, total: Int, readingSpotify: Boolean) -> Unit
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        val rows = parseCsv(text.removePrefix("\uFEFF"))
        if (rows.size < 2) return@withContext PlaylistImportResult.Failure(tr("El archivo está vacío o no es de Exportify"))
        val head = rows[0].map { it.trim().lowercase() }
        fun col(vararg names: String) = head.indexOfFirst { h -> names.any { h == it } }
        val titleCol = col("track name", "name", "title", "nombre de la canción")
        val artistCol = col("artist name(s)", "artist name", "artists", "artist", tr("artista"))
        val durationCol = col("duration (ms)", "duration_ms")
        val uriCol = col("track uri", "spotify uri", "uri")
        if (titleCol < 0 && uriCol < 0) return@withContext PlaylistImportResult.Failure(tr("No parece un archivo de Exportify: falta la columna «Track Name»"))
        // Un archivo hecho por la propia app: las mismas canciones, sin buscarlas
        val linkCol = col(ListFile.LINK); val coverCol = col(ListFile.COVER)
        if (linkCol >= 0 && titleCol >= 0) {
            val own = rows.drop(1).map { r -> ListFile.song(r.getOrNull(linkCol), r.getOrNull(titleCol).orEmpty().trim(), r.getOrNull(artistCol).orEmpty().trim(), r.getOrNull(coverCol)) }
            if (own.all { it != null && it.title.isNotEmpty() }) return@withContext PlaylistImportResult.Success(fileName.substringBeforeLast('.').trim().ifBlank { "Playlist" }, own.filterNotNull().distinctBy { it.id })
        }
        val sources = rows.drop(1).mapNotNull { r ->
            val title = r.getOrNull(titleCol)?.trim().orEmpty()
            val id = r.getOrNull(uriCol)?.let { Regex("track[:/]([A-Za-z0-9]{22})").find(it)?.groupValues?.get(1) }
            when {
                title.isNotBlank() -> SpotifyTrack(
                    title,
                    r.getOrNull(artistCol).orEmpty().split(';', ',').map(String::trim).filter(String::isNotBlank).joinToString(", "),
                    ((r.getOrNull(durationCol)?.trim()?.toLongOrNull() ?: 0L) / 1000).toInt()
                ) to null
                id != null -> null to id
                else -> null
            }
        }
        val name = fileName.substringBeforeLast('.').replace('_', ' ').trim().ifBlank { tr("Playlist de Spotify") }
        finish(name, sources, false, false, 0, onProgress)
    }

    /** Lee un CSV con comillas (los títulos pueden llevar comas, comillas y saltos de línea). */
    private fun parseCsv(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { cell.append('"'); i++ } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                ',' -> { row.add(cell.toString()); cell.setLength(0) }
                '\r' -> {}
                '\n' -> { row.add(cell.toString()); cell.setLength(0); if (row.any { it.isNotBlank() }) rows.add(row); row = ArrayList() }
                else -> cell.append(c)
            }
            i++
        }
        row.add(cell.toString())
        if (row.any { it.isNotBlank() }) rows.add(row)
        return rows
    }

    /** Canciones ya leídas (de la cuenta de Spotify): solo hay que buscarlas en YouTube. */
    internal suspend fun importTracks(
        name: String,
        tracks: List<SpotifyTrack>,
        onProgress: (done: Int, total: Int, readingSpotify: Boolean) -> Unit
    ): PlaylistImportResult = withContext(Dispatchers.IO) {
        finish(name, tracks.map { it to null }, pastedList = false, truncated = false, expected = 0, onProgress = onProgress)
    }

    /** Lee de Spotify lo que falte y busca cada canción en YouTube Music, a la vez y en cadena. */
    private suspend fun finish(
        name0: String,
        sources: List<Pair<SpotifyTrack?, String?>>,
        pastedList: Boolean,
        truncated: Boolean,
        expected: Int,
        onProgress: (done: Int, total: Int, readingSpotify: Boolean) -> Unit
    ): PlaylistImportResult {
        var name = name0
        if (sources.isEmpty()) return PlaylistImportResult.Failure(tr("La playlist está vacía"))

        // En cadena y a la vez: en cuanto una canción se lee de Spotify, ya se busca en YouTube
        // (sin esperar a leer todas). Así importar tarda casi lo mismo que solo leerlas.
        val total = sources.size
        val done = AtomicInteger(0)
        onProgress(0, total, false)
        val readLimiter = Semaphore(READ_PARALLEL)
        val searchLimiter = Semaphore(PARALLEL)
        val matches = coroutineScope {
            sources.map { (known, id) ->
                async {
                    val track = known ?: id?.let { readLimiter.withPermit { readTrack(it) } }
                    val song = track?.let { searchLimiter.withPermit { findSong(it) } }
                    onProgress(done.incrementAndGet(), total, false)
                    song
                }
            }.awaitAll()
        }

        val songs = matches.filterNotNull().distinctBy { it.id }
        // Lista pegada (sin nombre): la bautizamos con los artistas que más salen
        if (pastedList && songs.isNotEmpty()) {
            val top = songs.groupingBy { primaryArtist(it.artist) }.eachCount()
                .entries.sortedByDescending { it.value }.map { it.key }.filter { it.isNotBlank() }.take(2)
            if (top.isNotEmpty()) name = "Spotify · " + top.joinToString(", ") + if (songs.size > 2) tr(" y más") else ""
        }
        val missing = total - matches.count { it != null }
        if (songs.isEmpty()) {
            return PlaylistImportResult.Failure(tr("No se ha encontrado ninguna de las canciones en YouTube"))
        }
        val notes = buildList {
            if (missing > 0) add(tr("{0} no encontradas", missing))
            if (truncated) add((if (expected > total) tr("Spotify solo ha dado {0} de {1} canciones", total, expected) else tr("Spotify solo ha dado {0} canciones", total)) + tr("; vuelve a probar, pega la lista copiada desde el PC o importa el archivo de Exportify"))
        }
        return PlaylistImportResult.Success(name, songs, notes.joinToString(" · ").ifBlank { null })
    }

    /** El id si el texto es el enlace de una sola canción (no una lista copiada). */
    internal fun oneTrack(text: String): String? =
        if (linkRegex.containsMatchIn(text)) null else trackRegex.findAll(text).map { it.groupValues[1] }.distinct().toList().singleOrNull()
    internal suspend fun findOne(id: String): Song? = readTrack(id)?.let { findOne(it) }
    internal suspend fun findOne(track: SpotifyTrack): Song? = if (track.title.isBlank()) null else findSong(track)

    /** Datos de una canción suelta desde su página pública de embed. */
    private suspend fun readTrack(id: String): SpotifyTrack? {
        readCache[id]?.let { return it }
        return readTrackUncached(id)?.also { readCache[id] = it }
    }

    /** Canciones ya leídas de Spotify: volver a importar (o actualizar) la misma lista es instantáneo. */
    private val readCache = java.util.concurrent.ConcurrentHashMap<String, SpotifyTrack>()

    private suspend fun readTrackUncached(id: String): SpotifyTrack? {
        // Si Spotify nos frena (429) el ritmo común baja solo y reintentamos: no se pierde ninguna canción
        repeat(12) {
            val entity = embedEntity("track/$id")
            if (entity != null) {
                val title = entity.optString("name").ifBlank { entity.optString("title") }.takeIf { it.isNotBlank() } ?: return null
                val artists = entity.optJSONArray("artists")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }
                }.orEmpty().joinToString(", ").ifBlank { entity.optString("subtitle") }
                return SpotifyTrack(title, artists, (entity.optLong("duration") / 1000).toInt())
            }
        }
        // Último recurso: el oEmbed público solo da el título, pero mejor eso que perder la canción
        val title = spotifyGet("https://open.spotify.com/oembed?url=https://open.spotify.com/track/$id")
            ?.let { runCatching { JSONObject(it).optString("title") }.getOrNull() }
            ?.takeIf { it.isNotBlank() } ?: return null
        return SpotifyTrack(title, "", 0)
    }

    // ------------------------------------------------------------------ Ritmo de peticiones a Spotify

    private val paceLock = kotlinx.coroutines.sync.Mutex()
    private var nextSlot = 0L
    @Volatile private var interval = 0L

    /**
     * Todas las peticiones a Spotify pasan por aquí: si Spotify dice "demasiadas" (429), todas
     * esperan un poco y se espacian más; cuando vuelve a responder bien, se acelera otra vez.
     */
    private suspend fun spotifyGet(url: String): String? {
        val wait = paceLock.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            val slot = maxOf(now, nextSlot)
            nextSlot = slot + interval
            slot - now
        }
        if (wait > 0) delay(wait)
        val (code, body) = fetchWithCode(url)
        paceLock.withLock {
            if (code == 429) {
                interval = (interval * 2).coerceIn(250L, 3_000L)
                nextSlot = maxOf(nextSlot, android.os.SystemClock.elapsedRealtime() + 1_500L) // pausa de todos
            } else if (code in 200..299) {
                interval = (interval * 9 / 10).let { if (it < 60) 0L else it }
            }
        }
        return body
    }

    // ------------------------------------------------------------------ Playlists enteras

    /** Consulta del reproductor web de Spotify para leer una playlist (se actualiza sola si cambia). */
    @Volatile private var playlistQueryHash = "21ea11a6ac75a5f3e01fd365d29c18e0a4a8b7dc09f89bbb5d73910190c6acaf"
    @Volatile private var hashChecked = false
    private val tokenRegex = Regex(""""accessToken":"([^"]+)"""")
    private val hashRegex = Regex(""""fetchPlaylist","query","([0-9a-f]{64})"""")
    private val playerJsRegex = Regex("""https://open\.spotifycdn\.com/cdn/build/web-player/web-player\.[0-9a-f]+\.js""")

    /** Canciones de una playlist de 100 en 100, si están todas y cuántas dice Spotify que hay. Null si no deja. */
    private suspend fun fullPlaylist(id: String, embedHtml: String): Triple<List<SpotifyTrack>, Boolean, Int>? {
        val token = tokenRegex.find(embedHtml)?.groupValues?.get(1) ?: return null
        val out = ArrayList<SpotifyTrack>()
        var offset = 0
        var total = Int.MAX_VALUE
        var refreshedHash = false
        while (offset < total && offset < 10_000) {
            val page = playlistPage(id, token, offset)
            if (page == null) {
                // Puede que Spotify haya cambiado la consulta: la buscamos en su web una vez y reintentamos
                if (!refreshedHash && !hashChecked) { refreshedHash = true; refreshHash(id); continue }
                return if (out.isEmpty()) null else Triple(out, false, total)
            }
            total = page.first
            out += page.second
            offset += 100
        }
        return Triple(out, offset >= total, total)
    }

    private suspend fun playlistPage(id: String, token: String, offset: Int): Pair<Int, List<SpotifyTrack>>? {
        val body = JSONObject()
            .put("variables", JSONObject().put("uri", "spotify:playlist:$id").put("offset", offset).put("limit", 100).put("enableWatchFeedEntrypoint", false))
            .put("operationName", "fetchPlaylist")
            .put("extensions", JSONObject().put("persistedQuery", JSONObject().put("version", 1).put("sha256Hash", playlistQueryHash)))
        repeat(4) { attempt ->
            val (code, text) = withContext(Dispatchers.IO) { postJson("https://api-partner.spotify.com/pathfinder/v2/query", token, body.toString()) }
            if (code == 429) { delay(1_500L * (attempt + 1)); return@repeat }
            val content = text?.let { runCatching { JSONObject(it) }.getOrNull() }
                ?.optJSONObject("data")?.optJSONObject("playlistV2")?.optJSONObject("content") ?: return null
            val items = content.optJSONArray("items") ?: return null
            val tracks = (0 until items.length()).mapNotNull { i ->
                val t = items.optJSONObject(i)?.optJSONObject("itemV2")?.optJSONObject("data") ?: return@mapNotNull null
                val name = t.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val artists = t.optJSONObject("artists")?.optJSONArray("items")?.let { a ->
                    (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optJSONObject("profile")?.optString("name")?.takeIf(String::isNotBlank) }
                }.orEmpty().joinToString(", ")
                SpotifyTrack(name, artists, (t.optJSONObject("trackDuration")?.optLong("totalMilliseconds") ?: 0L).div(1000).toInt())
            }
            return content.optInt("totalCount", tracks.size) to tracks
        }
        return null
    }

    private suspend fun refreshHash(id: String) {
        hashChecked = true
        val page = spotifyGet("https://open.spotify.com/playlist/$id") ?: return
        val js = playerJsRegex.find(page)?.value ?: return
        val code = withContext(Dispatchers.IO) { fetchWithCode(js).second } ?: return
        hashRegex.find(code)?.groupValues?.get(1)?.let { playlistQueryHash = it }
    }

    private fun postJson(url: String, token: String, json: String): Pair<Int, String?> = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 20_000
        connection.requestMethod = "POST"
        connection.doOutput = true
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Authorization", "Bearer $token")
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("app-platform", "WebPlayer")
        connection.outputStream.use { it.write(json.toByteArray()) }
        val code = connection.responseCode
        if (code !in 200..299) code to null else code to connection.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        0 to null
    }

    private suspend fun embedEntity(path: String): JSONObject? {
        val html = spotifyGet("https://open.spotify.com/embed/$path") ?: return null
        return parseEntity(html)
    }

    private fun parseEntity(html: String): JSONObject? {
        return try {
            nextDataRegex.find(html)?.groupValues?.get(1)?.let { JSONObject(it) }
                ?.optJSONObject("props")?.optJSONObject("pageProps")?.optJSONObject("state")
                ?.optJSONObject("data")?.optJSONObject("entity")
        } catch (e: Exception) {
            null
        }
    }

    /** Primero YouTube Music (rápido y fiable); si no encaja nada, YouTube normal. */
    /** Solo si es esa seguro: para el historial, mejor ninguna que otra parecida. */
    suspend fun findSure(title: String, artist: String): Song? = findSong(SpotifyTrack(title, artist, 0), sure = true)

    private suspend fun findSong(track: SpotifyTrack, sure: Boolean = false): Song? {
        val primary = primaryArtist(track.artist)
        val query = "$primary ${track.title}".trim()
        val nTitle = normalize(track.title.substringBefore(" - ").substringBefore(" ("))
        val nArtist = normalize(primary)
        val unwanted = listOf("live", "en vivo", "directo", "cover", "karaoke", "remix", "sped up", "slowed", "8d", "reaction", "instrumental")
            .filterNot { track.title.contains(it, ignoreCase = true) }

        fun score(index: Int, title: String, artist: String, durationSec: Int): Double {
            var score = 0.0
            if (nTitle.isNotBlank() && normalize(title).contains(nTitle.take(24))) score += 3
            if (nArtist.isNotBlank() && normalize("$title $artist").contains(nArtist)) score += 2
            if (durationSec > 0 && track.durationSec > 0) {
                val diff = abs(durationSec - track.durationSec)
                score += when {
                    diff <= 4 -> 2.5
                    diff <= 15 -> 1.0
                    diff > 60 -> -2.0
                    else -> 0.0
                }
            }
            if (unwanted.any { title.contains(it, ignoreCase = true) }) score -= 3
            return score - index * 0.15 // a igualdad, preferimos lo que sale primero
        }

        val music = YouTubeMusic.searchSongs(query)
        music.mapIndexed { i, t -> t to score(i, t.song.title, t.song.artist, t.durationSec) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= 4.0 }
            ?.let { return it.first.song.copy(title = track.title, artist = track.artist.ifBlank { it.first.song.artist }) }

        if (sure) return null
        // Plan B: YouTube normal (versiones que no están en YouTube Music)
        var candidates = YouTubeRepository.searchCandidates(query)
        var attempt = 0
        while (candidates.isEmpty() && attempt < 2) {
            attempt++
            delay(700L * attempt)
            candidates = YouTubeRepository.searchCandidates(query)
        }
        val best = candidates.mapIndexed { i, c -> c to score(i, c.rawTitle, c.song.artist, c.durationSec) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second >= 2.0 }
        if (best == null) {
            // Nada claro en YouTube: nos quedamos con lo primero de YouTube Music si lo había
            return music.firstOrNull()?.song?.let { it.copy(title = track.title, artist = track.artist.ifBlank { it.artist }) }
        }
        // Guardamos los datos limpios de Spotify con el audio de YouTube
        return best.first.song.copy(title = track.title, artist = track.artist.ifBlank { best.first.song.artist })
    }

    private fun resolveLink(link: String): Pair<String, String>? {
        linkRegex.find(link)?.let { return it.groupValues[1] to it.groupValues[2] }
        // Enlaces cortos (spotify.link/…): seguimos la redirección para obtener el enlace completo
        val short = shortLinkRegex.find(link)?.value ?: return null
        return try {
            val connection = URL(short).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val finalUrl = connection.url.toString()
            (linkRegex.find(finalUrl) ?: linkRegex.find(body))?.let { it.groupValues[1] to it.groupValues[2] }
        } catch (e: Exception) {
            null
        }
    }

    /** Petición GET: devuelve el código HTTP (0 si falló la conexión) y el cuerpo si fue bien. */
    private fun fetchWithCode(url: String): Pair<Int, String?> = try {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept-Language", "es-ES,es;q=0.9")
        val code = connection.responseCode
        if (code !in 200..299) {
            if (code != 429) android.util.Log.w("SpotifyImport", "HTTP $code en $url")
            code to null
        } else code to connection.inputStream.bufferedReader().use { it.readText() }
    } catch (e: Exception) {
        android.util.Log.w("SpotifyImport", "Fallo en $url: $e")
        0 to null
    }

    private fun normalize(value: String) = value.lowercase().filter { it.isLetterOrDigit() }
}
