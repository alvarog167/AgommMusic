package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.IsoFields
import kotlin.random.Random

/** Lista calculada para ti (mix, descubrimiento…). */
data class Curated(
    val key: String,
    val title: String,
    val subtitle: String,
    val songs: List<Song>,
    val label: String,
    val color: Long,
    val cover: String?
)

/**
 * Recomendaciones en el PC, con lo que hay en tu biblioteca (me gusta, playlists y lo escuchado
 * aquí y en el móvil) y YouTube Music (radios y "también te puede gustar"):
 *  - Tus mixes: uno por cada artista que más escuchas, con sus canciones y otras parecidas.
 *  - Descubrimiento semanal: canciones nuevas para ti; cambia cada lunes.
 *  - Porque escuchaste…: parecidas a lo último que sonó.
 *  - Artistas que te pueden gustar.
 */
object Recommender {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    var mixes by mutableStateOf<List<Curated>>(emptyList())
        private set
    var discovery by mutableStateOf<Curated?>(null)
        private set
    var because by mutableStateOf<Pair<Song, List<Song>>?>(null)
        private set
    var artists by mutableStateOf<List<RelatedArtist>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    /** Lo último de los artistas que sigues: (disco, artista). */
    var newReleases by mutableStateOf<List<Pair<Release, String>>>(emptyList())
        private set
    private var releasesFor = ""

    /** Sencillos y discos recientes de los artistas que sigues (los más nuevos primero). */
    private suspend fun refreshReleases() {
        val followed = Followed.artists.take(10)
        val key = followed.joinToString { it.channelId }
        if (key == releasesFor || followed.isEmpty()) return
        releasesFor = key
        val all = kotlinx.coroutines.coroutineScope {
            followed.map { a -> async { YouTubeMusic.artistReleases(a.channelId)?.let { r -> (r.singles + r.albums).map { it to a.name } }.orEmpty() } }.awaitAll()
        }.flatten()
        // Los más nuevos primero, alternando artistas (que no salgan todos del mismo seguidos)
        val recent = all.filter { (it.first.year ?: 0) >= java.time.LocalDate.now().year - 1 }.distinctBy { it.first.browseId }
        val byArtist = recent.groupBy { it.second }.mapValues { e -> e.value.sortedByDescending { it.first.year ?: 0 }.toMutableList() }
        val mixed = ArrayList<Pair<Release, String>>()
        while (byArtist.values.any { it.isNotEmpty() } && mixed.size < 16) {
            byArtist.values.sortedByDescending { it.firstOrNull()?.first?.year ?: 0 }.forEach { l -> if (l.isNotEmpty()) mixed += l.removeAt(0) }
        }
        newReleases = mixed.take(16)
    }

    private var lastSignature = ""
    private val colors = listOf(0xFFE8115BL, 0xFF1E3264L, 0xFF148A08L, 0xFFBA5D07L, 0xFF7358FFL, 0xFF477D95L)

    fun get(key: String): Curated? = (mixes + listOfNotNull(discovery)).firstOrNull { it.key == key }

    /** Recalcula al arrancar, cuando cambia mucho la biblioteca y cada pocas horas. */
    fun start() {
        scope.launch {
            while (true) {
                runCatching { refreshReleases() }
                refreshIfNeeded()
                delay(60_000)
            }
        }
    }

    private var lastRun = 0L

    private suspend fun refreshIfNeeded() {
        val sig = LibraryStore.liked.size.toString() + "/" + LibraryStore.playlists.sumOf { it.songs.size } + "/" +
            LibraryStore.history.take(3).joinToString { it.id }
        // Cada pocas horas y, sobre todo, al cambiar de día: los mixes son los de ese día
        val stale = System.currentTimeMillis() - lastRun > 6 * 60 * 60_000L ||
            (lastRun > 0 && LocalDate.now() != java.time.Instant.ofEpochMilli(lastRun).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
        // Lo de "Porque escuchaste" sigue a la última canción; lo demás solo si cambió bastante
        if (sig != lastSignature || stale) {
            val firstTime = lastSignature.isEmpty() || stale || LibraryStore.liked.size.toString() != lastSignature.substringBefore('/')
            lastSignature = sig
            lastRun = System.currentTimeMillis()
            refresh(full = firstTime || mixes.isEmpty())
        }
    }

    private suspend fun refresh(full: Boolean) {
        val liked = LibraryStore.liked
        val history = LibraryStore.history
        val inPlaylists = LibraryStore.playlists.flatMap { it.songs }
        val known = (liked + history + inPlaylists).map { it.id }.toHashSet()
        if (known.isEmpty()) return
        loading = true
        try {
            // "Porque escuchaste…"
            history.firstOrNull()?.let { seed ->
                if (because?.first?.id != seed.id) {
                    val similar = YouTubeMusic.radio(seed.id).map { it.song }.filter { it.id != seed.id }.take(20)
                    if (similar.isNotEmpty()) because = seed to similar
                }
            }
            if (!full) return

            // Peso de cada artista: me gusta ×3, escuchado ×2, en playlists ×1
            val weight = HashMap<String, Double>()
            val byArtist = HashMap<String, MutableList<Song>>()
            fun count(list: List<Song>, w: Double) = list.forEach { s ->
                val a = primaryArtist(s.artist).trim()
                if (a.isBlank() || a.equals("Desconocido", true)) return@forEach
                val k = a.lowercase()
                weight[k] = (weight[k] ?: 0.0) + w
                byArtist.getOrPut(k) { mutableListOf() }.add(s)
            }
            count(liked, 3.0)
            count(history, 2.0)
            count(inPlaylists, 1.0)
            // Tus mixes: cambian cada día (como los Daily Mix). Los 3 artistas que más escuchas siempre
            // tienen el suyo y los otros 2 se turnan; cada día parten de otra de tus canciones (otra radio)
            // y lo que salió ayer queda para el final.
            val day = LocalDate.now().toEpochDay()
            val dayRnd = Random(day * 7919 + 17)
            val yesterday = MixMemory.yesterday(day)
            val ranked = weight.entries.sortedByDescending { it.value }.map { it.key }
            val top = ranked.take(3) + ranked.drop(3).take(10).shuffled(dayRnd).take(2)
            val picks = top.associateWith { k ->
                val own = byArtist[k].orEmpty().distinctBy { it.id }
                own to own.take(8).random(dayRnd)
            }
            val newMixes = kotlinx.coroutines.coroutineScope {
                top.mapIndexed { i, k ->
                    async {
                        val (own, seed) = picks.getValue(k)
                        val mixRnd = Random(day * 31 + k.hashCode())
                        val radio = YouTubeMusic.radio(seed.id).map { it.song }.filter { it.id !in known }.distinctBy { it.id }
                        fun List<Song>.freshFirst() = shuffled(mixRnd).sortedBy { it.id in yesterday }
                        val songs = interleave(own.freshFirst().take(12), radio.freshFirst().take(28))
                            .distinctBy { it.id }
                        if (songs.size < 8) return@async null
                        val name = primaryArtist(seed.artist)
                        val others = songs.map { primaryArtist(it.artist) }.distinct().filter { !it.equals(name, true) }.take(3)
                        Curated(
                            key = "mix-$k", title = "Mix de $name",
                            subtitle = (listOf(name) + others).joinToString(", ") + " y más",
                            songs = songs, label = "Mix ${i + 1}", color = colors[i % colors.size], cover = seed.thumbnailUrl
                        )
                    }
                }.awaitAll().filterNotNull()
            }
            if (newMixes.isNotEmpty()) {
                mixes = newMixes
                MixMemory.save(day, newMixes.flatMap { m -> m.songs.map { it.id } })
            }

            // Descubrimiento semanal: "también te puede gustar" de varias canciones tuyas, sin repetir lo que ya conoces
            val week = LocalDate.now().get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) + LocalDate.now().year * 100
            val rnd = Random(week)
            val seeds = (liked.take(30) + history.take(20)).distinctBy { it.id }.shuffled(rnd).take(6)
            val related = kotlinx.coroutines.coroutineScope {
                seeds.map { s -> async { YouTubeMusic.related(s.id) } }.awaitAll()
            }
            val fresh = related.flatMap { it.first.map { t -> t.song } }.filter { it.id !in known }.distinctBy { it.id }.shuffled(rnd).take(30)
            if (fresh.size >= 8) {
                discovery = Curated(
                    "discovery", "Descubrimiento semanal", "Canciones nuevas para ti. Cambia cada lunes.",
                    fresh, "Descubrimiento", 0xFF5038A0L, fresh.first().thumbnailUrl
                )
            }
            val knownArtists = weight.keys
            artists = related.flatMap { it.second }.distinctBy { it.channelId }
                .filter { it.name.lowercase() !in knownArtists }.take(12)
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            loading = false
        }
    }

    private fun interleave(a: List<Song>, b: List<Song>): List<Song> {
        val out = ArrayList<Song>()
        var i = 0
        var j = 0
        while (i < a.size || j < b.size) {
            if (i < a.size) out += a[i++]
            repeat(2) { if (j < b.size) out += b[j++] }
        }
        return out
    }
}

/** Recuerda qué salió en los mixes de ayer para que hoy no sean los mismos (sobrevive a cerrar la app). */
private object MixMemory {
    private val file = java.io.File(AppDirs.data, "mixes_day.json")
    private fun read() = runCatching { org.json.JSONObject(file.readText()) }.getOrNull()
    private fun ids(o: org.json.JSONObject?, k: String) =
        o?.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()

    fun yesterday(day: Long): Set<String> {
        val o = read() ?: return emptySet()
        return if (o.optLong("day") < day) ids(o, "ids") else ids(o, "prev")
    }

    fun save(day: Long, today: List<String>) {
        val prev = yesterday(day)
        runCatching {
            file.writeText(org.json.JSONObject().put("day", day).put("ids", org.json.JSONArray(today.distinct()))
                .put("prev", org.json.JSONArray(prev.toList())).toString())
        }
    }
}
