package com.example.mussicbrave.recommend

import com.example.mussicbrave.es
import com.example.mussicbrave.tr
import com.example.mussicbrave.Song
import com.example.mussicbrave.primaryArtist
import com.example.mussicbrave.splitArtists
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

// Este archivo es el mismo en el PC y en el móvil: así las dos apps aciertan igual.

/** Una escucha, hecha en el PC o en el móvil. [duration] = 0 si no se sabe. */
class Listen(val song: Song, val at: Long, val ms: Long, val duration: Long = 0, val skipped: Boolean = false)

/** Una mezcla: sus artistas, la canción que le da la portada y todas las canciones. */
class TasteMix(val artists: List<String>, val cover: Song, val songs: List<Song>)

/** La parte del día: cambia lo que apetece oír. */
enum class Moment(private val name1: String, private val text1: String) {
    Night(es("Para la madrugada"), es("Lo que sueles poner a estas horas")),
    Morning(es("Para empezar el día"), es("Lo que sueles poner por la mañana")),
    Afternoon(es("Para esta tarde"), es("Lo que sueles poner por la tarde")),
    Evening(es("Para esta noche"), es("Lo que sueles poner por la noche"));

    val title: String get() = tr(name1)
    val text: String get() = tr(text1)

    companion object { fun at(hour: Int) = when (hour) { in 0..5 -> Night; in 6..12 -> Morning; in 13..19 -> Afternoon; else -> Evening } }
}

/**
 * Tus gustos, sacados solo de lo que escuchas:
 *  - Cada escucha suma según cuánto oyes de la canción; saltarla a los pocos segundos resta.
 *  - Se mezclan lo de siempre (pesa dos meses) y lo de ahora (pesa cinco días): si te da por un
 *    artista, se nota al momento, y si lo dejas, se va apagando.
 *  - Se aprende a qué hora pones a cada artista, y si es de diario o de fin de semana.
 *  - Los artistas que oyes en el mismo rato van juntos, aunque no se parezcan.
 *  - La misma canción en dos versiones (vídeo, remasterizada, directo…) cuenta como una.
 *  - Lo que se te propone varios días y no pones va perdiendo sitio ([shown]).
 */
class Taste(
    listens: List<Listen>,
    liked: List<Song>,
    playlists: List<Song>,
    hiddenSongs: Set<String> = emptySet(),
    hiddenArtists: Set<String> = emptySet(),
    private val shown: Map<String, Int> = emptyMap(),
    val now: Long = System.currentTimeMillis()
) {
    private class S(val song: Song) {
        var long = 0.0; var short = 0.0; var plays = 0; var plays30 = 0; var recent = 0; var skips = 0; var last = 0L; var liked = false; var listed = false
        var score = 0.0
    }
    private class A {
        val names = HashMap<String, Int>(); var score = 0.0; var plays = 0; var skips = 0; var recentSkips = 0
        val hours = DoubleArray(48); var mass = 0.0; val sessions = HashSet<Int>()
        /** De 0,3 (sueles saltarlo) a 1. */
        val quality get() = ((plays + 3.0) / (plays + 1.5 * skips + 3.0)).coerceIn(0.3, 1.0)
        val name get() = names.maxByOrNull { (n, c) -> c + if (n != n.uppercase()) 0.5 else 0.0 }?.key.orEmpty()
    }

    private val tracks = HashMap<String, S>()
    private val artists = HashMap<String, A>()
    private val base = DoubleArray(48)
    private var baseMass = 0.0
    private var sessions = 0
    private val hidden = hiddenSongs
    private val hiddenA = hiddenArtists.map { plain(it) }.toSet()
    private val ids = HashSet<String>()

    init {
        val events = listens.filter { it.at <= now }.sortedBy { it.at }
        // Si no se sabe cuánto dura, lo máximo que se ha oído de ella
        val longest = HashMap<String, Long>()
        events.forEach { e -> val k = trackKey(e.song); longest[k] = maxOf(longest[k] ?: 0L, e.duration, e.ms) }
        var session = 0; var before = 0L // un rato de música: hasta que pasa media hora larga sin poner nada
        events.forEach { e ->
            if (e.at - before > 35 * MIN) session++
            before = e.at + e.ms
            val k = trackKey(e.song); val s = track(e.song, k)
            val ratio = (e.ms.toDouble() / (longest[k] ?: 1L).coerceAtLeast(60_000L)).coerceIn(0.0, 1.0)
            val skip = e.skipped || (e.ms < 30_000 && ratio < 0.4)
            val age = (now - e.at) / DAY.toDouble()
            val v = if (skip) -0.8 else 0.3 + 0.7 * ratio
            s.long += v * 0.5.pow(age / LONG); s.short += v * 0.5.pow(age / SHORT); s.last = maxOf(s.last, e.at)
            if (skip) s.skips++ else { s.plays++; if (age < 30) s.plays30++; if (age < 1.5) s.recent++ }
            val slot = slot(e.at)
            credits(e.song).forEachIndexed { i, (key, name) ->
                val a = artists.getOrPut(key) { A() }
                a.names.merge(name, 1, Int::plus)
                if (skip) { if (i == 0) { a.skips++; if (now - e.at < 45 * MIN) a.recentSkips++ } }
                else {
                    val w = (if (i == 0) 1.0 else 0.4) * 0.5.pow(age / LONG)
                    a.plays++; a.sessions += session; spread(a.hours, slot, w); a.mass += w
                    if (i == 0) { spread(base, slot, w); baseMass += w }
                }
            }
        }
        sessions = session
        liked.forEach { track(it, trackKey(it)).liked = true }
        playlists.forEach { track(it, trackKey(it)).listed = true }
        tracks.values.forEach { s ->
            // Escuchas por día, a la larga y ahora, más lo que has guardado tú
            s.score = 0.5 * s.long * LN2 / LONG + 0.5 * s.short * LN2 / SHORT + (if (s.liked) 0.05 else 0.0) + (if (s.listed) 0.018 else 0.0)
            credits(s.song).forEachIndexed { i, (key, name) ->
                val a = artists.getOrPut(key) { A() }; if (a.names.isEmpty()) a.names[name] = 1
                a.score += s.score * if (i == 0) 1.0 else 0.3
            }
        }
        artists.values.forEach { it.score *= it.quality }
    }

    private fun track(song: Song, key: String): S { ids += song.id; return tracks.getOrPut(key) { S(song) } }
    private val top = artists.values.maxOfOrNull { it.score }?.takeIf { it > 0 } ?: 1.0

    val isEmpty get() = tracks.isEmpty()

    /** Artistas que más te van, el mejor primero: (clave, nombre). */
    val ranked: List<Pair<String, String>> = artists.entries.filter { it.value.score > 0 && it.key !in hiddenA }.sortedByDescending { it.value.score }.map { it.key to it.value.name }

    fun known(song: Song) = song.id in ids || trackKey(song) in tracks
    fun score(song: Song) = tracks[trackKey(song)]?.score ?: 0.0
    /** Tu canción favorita de un artista. */
    fun best(artist: String): Song? = tracks.values.filter { artistKey(it.song.artist) == artist && allowed(it.song) }.maxByOrNull { it.score }?.song
    fun isHidden(artist: String) = artistKey(artist) in hiddenA
    fun scoreOf(artist: String) = artists[artist]?.score ?: 0.0
    /** Cuánto te va un artista, de 0 a 1. */
    fun affinity(song: Song): Double = credits(song).maxOfOrNull { (k, _) -> sqrt(((artists[k]?.score ?: 0.0) / top).coerceIn(0.0, 1.0)) } ?: 0.0
    fun playedWithin(song: Song, ms: Long) = (tracks[trackKey(song)]?.last ?: 0L) > now - ms

    /** Ni lo que has pedido no ver, ni lo que sueles saltar. */
    fun allowed(song: Song): Boolean {
        if (song.id in hidden || credits(song).any { it.first in hiddenA }) return false
        val s = tracks[trackKey(song)] ?: return !forDjs(song.title)
        return s.skips < 2 || s.skips <= s.plays
    }

    /** Si [hour] es hora de este artista: 1 = como cualquier otra; 3 = es justo su hora; 0,2 = nunca lo pones entonces. */
    fun fits(song: Song, hour: Int, weekend: Boolean): Double {
        if (baseMass <= 0) return 1.0
        val a = artists[artistKey(song.artist)] ?: return 1.0
        val at = hour + if (weekend) 24 else 0
        val p = (base[at] + 0.02 * baseMass / 48) / baseMass
        return ((a.hours[at] + PRIOR * p) / ((a.mass + PRIOR) * p)).coerceIn(0.2, 4.0)
    }

    /** Lo juntos que van dos artistas en tus ratos de música, de 0 a 1, quitando lo que coincidirían por casualidad. */
    private fun together(a: String, b: String): Double {
        val x = artists[a]?.sessions.orEmpty(); val y = artists[b]?.sessions.orEmpty()
        if (x.size < 2 || y.size < 2) return 0.0
        val both = if (x.size < y.size) x.count { it in y } else y.count { it in x }
        val mean = sqrt(x.size.toDouble() * y.size)
        return both / mean - mean / sessions.coerceAtLeast(1)
    }

    // ------------------------------------------------------------------ De dónde salen las propuestas

    /**
     * Canciones tuyas de las que tirar, una por artista. La mitad son siempre tus favoritos y el
     * resto se turnan cada día, y de cada uno se parte cada día de otra canción. Con [hour], las que
     * pegan a esa hora.
     */
    fun seeds(count: Int, day: Long, hour: Int = -1, weekend: Boolean = false): List<Song> {
        val r = Random(day * 7919 + 17)
        fun value(s: S) = s.score * if (hour >= 0) fits(s.song, hour, weekend).pow(1.4) else 1.0
        val good = tracks.values.filter { it.score > 0 && allowed(it.song) }
        val inTime = if (hour < 0) good else good.filter { fits(it.song, hour, weekend) >= 0.9 }
        val by = (if (inTime.map { artistKey(it.song.artist) }.distinct().size >= 3) inTime else good).groupBy { artistKey(it.song.artist) }
        val order = by.entries.map { e -> e.key to e.value.sortedByDescending(::value).take(8).sumOf(::value) }.sortedByDescending { it.second }.map { it.first }
        val fixed = order.take((count + 1) / 2); val rest = order.drop(fixed.size).take(count * 2).shuffled(r).take(count - fixed.size)
        return (fixed + rest).map { k -> by.getValue(k).sortedByDescending(::value).take(5)
            // Un directo o una versión llevan a más directos y versiones: mejor partir de la canción normal
            .maxBy { value(it) * (0.4 + r.nextDouble()) * if (extra.containsMatchIn(it.song.title) || tail.containsMatchIn(it.song.title)) 0.5 else 1.0 }.song }
    }

    /**
     * Ordena lo que proponen las radios de [seeds]: cuenta más lo que sale arriba, lo que sale en
     * varias a la vez, los artistas que te van y lo que aún no se te ha propuesto.
     */
    fun rank(radios: List<Pair<Song, List<MusicTrack>>>, new: Boolean = true, novelty: Double = 0.0, random: Random? = null): List<Song> {
        class C(val song: Song) { var score = 0.0; var hits = 0 }
        val pool = LinkedHashMap<String, C>()
        val best = radios.maxOfOrNull { affinity(it.first) }?.takeIf { it > 0 } ?: 1.0
        radios.forEach { (seed, tracks) ->
            val w = 0.45 + 0.55 * affinity(seed) / best
            val own = trackKey(seed)
            tracks.filter { it.durationSec == 0 || it.durationSec in 60..900 }.distinctBy { trackKey(it.song) }.forEachIndexed { i, t ->
                val k = trackKey(t.song)
                if (k == own || t.song.id == seed.id || !allowed(t.song) || (new && known(t.song))) return@forEachIndexed
                val c = pool.getOrPut(k) { C(t.song) }
                c.score += w / (1 + i / 14.0); c.hits++
            }
        }
        return pool.entries.map { (k, c) ->
            val a = affinity(c.song); val q = artists[artistKey(c.song.artist)]?.quality ?: 0.9
            // Descubrir es, sobre todo, dar con artistas que aún no tienes
            val taste = if (novelty > 0) 1 - novelty * a else 1 + 0.5 * a
            c.song to c.score * (1 + 0.35 * ln(c.hits.toDouble())) * taste * q * 0.82.pow(shown[k] ?: 0) * (if (random == null) 1.0 else 0.8 + 0.4 * random.nextDouble())
        }.sortedByDescending { it.second }.map { it.first }
    }

    // ------------------------------------------------------------------ Listas

    /** Lo que apetece ahora: tus canciones de esta hora y otras del mismo estilo ([radios], de `seeds(hora)`). */
    fun forNow(radios: List<Pair<Song, List<MusicTrack>>>, hour: Int, weekend: Boolean, day: Long): TasteMix? {
        val r = Random(day * 31 + hour / 6)
        val good = tracks.values.filter { it.score > 0 && allowed(it.song) }
        // Solo artistas de esta hora, salvo que haya tan pocos que no dé para una lista
        val own = good.filter { fits(it.song, hour, weekend) >= 0.9 }.ifTooFew(12, good)
            .map { it.song to it.score.pow(0.7) * fits(it.song, hour, weekend).pow(1.4) * 0.6.pow(it.recent) * (0.6 + 0.8 * r.nextDouble()) }
            .sortedByDescending { it.second }.map { it.first }.spread(7).take(22)
        val songs = weave(own, rank(radios, random = r).spread(3).take(22)).apart()
        if (songs.size < 10) return null
        return TasteMix(names(own), own.firstOrNull() ?: songs.first(), songs)
    }

    /**
     * Tus mezclas del día: cada una con artistas que van juntos, y ninguna canción en dos. [yesterday]: lo que ya salió
     * ayer. Con pocas escuchas salen menos de [count]: mejor eso que repetir.
     */
    fun mixes(radios: List<Pair<Song, List<MusicTrack>>>, day: Long, yesterday: Set<String> = emptySet(), count: Int = MIXES): List<TasteMix> {
        val by = radios.associateBy { artistKey(it.first.artist) }
        val near = by.mapValues { (_, r) -> r.second.groupingBy { artistKey(it.song.artist) }.eachCount() }
        val used = HashSet<String>(); val given = HashSet<String>(); val out = ArrayList<TasteMix>()
        val heads = radios.map { artistKey(it.first.artist) }.distinct()
        val pool = ranked.take(40).map { it.first }
        for ((seed, _) in radios) {
            if (out.size >= count) break
            val anchor = artistKey(seed.artist); if (anchor in used) continue
            // Los que tienen su propia mezcla pendiente solo se juntan aquí si sobran
            val waiting = heads.filter { it != anchor && it !in used }; var spare = waiting.size - (count - out.size - 1)
            // Pegan si los pones juntos o si uno sale varias veces en la radio del otro (una suelta no dice nada)
            val mates = pool.filter { it != anchor && it !in used }
                .map { o -> o to together(anchor, o) + 0.15 * ((near[anchor]?.get(o) ?: 0) + (near[o]?.get(anchor) ?: 0)).coerceAtMost(4) }
                .filter { it.second >= 0.25 }.sortedByDescending { (o, v) -> v * (artists[o]?.score ?: 0.0).pow(0.35) }.map { it.first }.filter { it !in waiting || spare-- > 0 }.take(3)
            val group = listOf(anchor) + mates
            val r = Random(day * 31 + anchor.hashCode())
            val own = tracks.values.filter { it.score > 0 && artistKey(it.song.artist) in group && allowed(it.song) && trackKey(it.song) !in given }
                .map { it.song to it.score.pow(0.6) * 0.75.pow(it.recent) * (if (it.song.id in yesterday) 0.4 else 1.0) * (0.35 + r.nextDouble()) }
                .sortedByDescending { it.second }.map { it.first }.take(22)
            val fresh = rank(group.mapNotNull { by[it] }, random = r).filter { trackKey(it) !in given }.sortedBy { it.id in yesterday }.spread(4).take(28)
            val songs = weave(own, fresh).spread(9).apart().take(50)
            if (songs.size < 8) continue
            used += group; songs.mapTo(given) { trackKey(it) }
            // El que más te va da el nombre y la portada
            val order = group.sortedByDescending { artists[it]?.score ?: 0.0 }
            out += TasteMix(order.shortNames(), own.firstOrNull { artistKey(it.artist) == order.first() } ?: seed, songs)
        }
        return out
    }

    /** Descubrimiento: nada que ya conozcas, y casi todo de artistas que aún no escuchas. */
    fun discover(radios: List<Pair<Song, List<MusicTrack>>>, week: Long, count: Int = 30): List<Song> = rank(radios, novelty = 0.75, random = Random(week * 101 + 7)).spread(1).take(count)

    /** Parecidas a [seed], sin lo que acabas de oír. */
    fun because(seed: Song, radio: List<MusicTrack>, count: Int = 20): List<Song> =
        rank(listOf(seed to radio), new = false).filter { !playedWithin(it, 2 * DAY) }.spread(2).take(count)

    /** Las que más pones este mes, dando más peso a lo último. */
    fun onRepeat(): List<Song> = tracks.values.filter { it.plays30 >= 2 && allowed(it.song) }.sortedByDescending { it.plays30 * 0.4 + it.short }.map { it.song }.take(30)

    /** Las que ponías mucho y llevan más de un mes sin sonar. */
    fun forgotten(): List<Song> = tracks.values.filter { it.plays >= 3 && it.last in 1 until now - 30 * DAY && allowed(it.song) }.sortedByDescending { it.plays }.map { it.song }.spread(6).take(30)

    /**
     * Lo que sigue cuando se acaba la cola: parecidas a lo último que ha sonado ([radios], la actual
     * primero), sin repetir y sin insistir con quien acabas de saltar.
     */
    fun next(radios: List<Pair<Song, List<MusicTrack>>>, queue: List<Song>, count: Int = 25): List<Song> {
        val heard = queue.map { trackKey(it) }.toSet(); val ids = queue.map { it.id }.toSet(); val same = credits(radios.first().first).map { it.first }.toSet()
        val order = radios.flatMapIndexed { n, (_, l) -> l.filter { it.durationSec == 0 || it.durationSec in 60..900 }.mapIndexed { i, t -> t.song to (if (n == 0) 1.0 else 0.45) / (1 + i / 18.0) } }
            .groupBy { trackKey(it.first) }.filter { (k, l) -> k !in heard && l.none { it.first.id in ids } }
            .map { (k, l) ->
                val s = l.first().first; val a = artists[artistKey(s.artist)]
                s to l.sumOf { it.second } * (1 + 0.5 * affinity(s)) * (if (credits(s).any { it.first in same }) 1.3 else 1.0) * (a?.quality ?: 0.9) *
                    0.3.pow(a?.recentSkips ?: 0) * 0.6.pow(tracks[k]?.recent ?: 0)
            }
        return order.filter { allowed(it.first) && !playedWithin(it.first, 3 * 60 * MIN) }.sortedByDescending { it.second }.map { it.first }.spread(5).apart().take(count)
    }

    /** Lo elegido es una canción suelta o todo de un mismo artista: lo que siga tiene que ser su radio. */
    fun isOneThing(chosen: List<Song>): Boolean {
        val main = chosen.lastOrNull()?.let { artistKey(it.artist) } ?: return false
        return chosen.size == 1 || chosen.count { s -> credits(s).any { it.first == main } } >= chosen.size * 0.8
    }

    /**
     * La radio de lo que has puesto (al buscar una canción o un artista): una de cada tres es del mismo artista
     * ([mine], las suyas) y las demás, de su radio. [radios]: la de lo elegido primero, y luego la de lo que suena, de
     * la que solo valen artistas que también salen en la primera: así no se va alejando tanda a tanda.
     */
    fun follow(radios: List<Pair<Song, List<MusicTrack>>>, mine: List<Song>, queue: List<Song>, count: Int = 25): List<Song> {
        val (anchor, radio) = radios.first(); val same = credits(anchor).map { it.first }.toSet()
        val heard = queue.mapTo(HashSet()) { trackKey(it) }; val ids = queue.mapTo(HashSet()) { it.id }
        fun ok(s: Song) = trackKey(s) !in heard && s.id !in ids && allowed(s) && !playedWithin(s, 3 * 60 * MIN)
        fun his(s: Song) = credits(s).any { it.first in same }
        fun songs(l: List<MusicTrack>) = l.filter { it.durationSec == 0 || it.durationSec in 60..900 }.map { it.song }
        val near = songs(radio); val circle = near.flatMapTo(HashSet()) { s -> credits(s).map { it.first } }
        val own = (near.filter(::his) + mine.filter(::his)).filter(::ok).distinctBy { trackKey(it) }
        val points = LinkedHashMap<String, Pair<Song, Double>>()
        radios.forEachIndexed { n, (_, l) ->
            songs(l).forEachIndexed { i, s ->
                if (his(s) || !ok(s) || (n > 0 && near.isNotEmpty() && credits(s).none { it.first in circle })) return@forEachIndexed
                val a = artists[artistKey(s.artist)]
                val v = (if (n == 0) 1.0 else 0.4) / (1 + i / 12.0) * (1 + 0.2 * affinity(s)) * 0.3.pow(a?.recentSkips ?: 0) * 0.6.pow(tracks[trackKey(s)]?.recent ?: 0)
                points.merge(trackKey(s), s to v) { x, y -> x.first to x.second + y.second }
            }
        }
        val close = points.values.sortedByDescending { it.second }.map { it.first }.spread(4).apart()
        val out = ArrayList<Song>(); var o = 0; var c = 0
        while (out.size < count && (o < own.size || c < close.size)) {
            if (out.size % 3 == 0 && o < own.size || c >= close.size) out += own[o++] else out += close[c++]
        }
        return out
    }

    /** Los artistas que proponen varios de los tuyos, primero. */
    fun <T> newArtists(suggested: List<List<T>>, name: (T) -> String): List<T> = suggested.flatMap { l -> l.mapIndexed { i, a -> a to 1.0 / (1 + i / 6.0) } }
        .groupBy { artistKey(name(it.first)) }.filterKeys { it !in hiddenA && (artists[it]?.plays ?: 0) < 3 }.values.sortedByDescending { l -> l.sumOf { it.second } }.map { it.first().first }

    private fun List<S>.ifTooFew(n: Int, other: List<S>) = if (size >= n) this else other

    private fun names(l: List<Song>) = l.map { artistKey(it.artist) }.distinct().shortNames().take(3)
    /** «Aitana» y «Aitana Ocaña» son la misma persona: solo la primera. */
    private fun List<String>.shortNames() = filterIndexed { i, k -> take(i).none { k.startsWith(it) || it.startsWith(k) } }.mapNotNull { artists[it]?.name?.ifBlank { null } }

    // ------------------------------------------------------------------ Tiempo

    private fun slot(at: Long): Int = hourOf(at) + if (weekendAt(at)) 24 else 0

    /** Una escucha a las 9 también dice algo de las 8 y las 10, y un sábado, algo del resto de días. */
    private fun spread(into: DoubleArray, slot: Int, w: Double) {
        val h = slot % 24; val day = slot / 24
        for (d in -4..4) { val k = exp(-d * d / 5.0) * w; val at = (h + d + 24) % 24; into[at + 24 * day] += k * 0.65 / KERNEL; into[at + 24 * (1 - day)] += k * 0.35 / KERNEL }
    }

    companion object {
        private const val MIN = 60_000L
        const val DAY = 24 * 60 * MIN
        /** Mezclas al día, y de cuántas canciones tuyas se parte para que salgan. */
        const val MIXES = 10
        const val MIX_SEEDS = 16
        private const val LONG = 60.0
        private const val SHORT = 5.0
        private const val PRIOR = 5.0
        private val LN2 = ln(2.0)
        private val KERNEL = (-4..4).sumOf { exp(-it * it / 5.0) }

        fun hourOf(at: Long): Int = (((at + java.util.TimeZone.getDefault().getOffset(at)) / (60 * MIN)) % 24).toInt()
        /** De viernes por la tarde a domingo. */
        fun weekendAt(at: Long): Boolean {
            val d = ((at + java.util.TimeZone.getDefault().getOffset(at)) / DAY + 3) % 7 // 0 = lunes
            return d >= 5 || (d == 4L && hourOf(at) >= 17)
        }

        private fun plain(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }
        private val channel = listOf("vevo", "oficial", "official", "tv", "music", "musica", "topic")

        /** «Bad Bunny ft. X», «BAD BUNNY» y «BadBunnyVEVO» son el mismo. */
        fun artistKey(artist: String): String {
            val key = plain(primaryArtist(artist).split(" y ", " & ").first())
            return key.removeSuffix(channel.firstOrNull { key.endsWith(it) && key.length - it.length >= 3 } ?: return key)
        }

        private fun credits(song: Song): List<Pair<String, String>> {
            val main = artistKey(song.artist)
            if (main.isBlank() || main == "desconocido") return emptyList()
            return (listOf(main to primaryArtist(song.artist).trim()) + splitArtists(song.artist).drop(1).map { artistKey(it) to it }).distinctBy { it.first }.filter { it.first.isNotBlank() }.take(5)
        }

        private val extra = Regex("""[(\[][^)\]]*\b(remaster\w*|versi[oó]n|official|oficial|v[ií]deo\w*|audio|lyrics?|letra|live|directo|en vivo|visuali[sz]er|feat|ft|con|with|prod)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
        private val tail = Regex("""\s[-–|]\s.*\b(remaster\w*|versi[oó]n|live|directo|en vivo|radio edit|official|oficial)\b.*$""", RegexOption.IGNORE_CASE)
        private val dj = Regex("""^\[\d{2,3}( ?bpm)?]|\b(intro|outro)\s*[-–/]?\s*(clean|dirty)\b|\b(clean|dirty)\s*[-–/]?\s*(intro|outro|edit)\b|\b\d{2,3} ?bpm\b""", RegexOption.IGNORE_CASE)
        /** «[126] BON JOVI - … (INTRO - CLEAN)»: versiones para pinchar, con un golpe de caja un minuto delante. No se recomiendan. */
        fun forDjs(title: String) = dj.containsMatchIn(title)
        private val feat = Regex("""\s(feat\.?|ft\.?)\s.*$""", RegexOption.IGNORE_CASE)

        /** La misma canción aunque cambie el vídeo o la edición (los remixes sí son otra). */
        fun trackKey(song: Song): String = keys.getOrPut(song.title + "\n" + song.artist) { if (keys.size > 20_000) keys.clear(); keyOf(song) }
        private val keys = java.util.concurrent.ConcurrentHashMap<String, String>()
        private fun keyOf(song: Song): String = plain(song.title.replace(extra, " ").replace(tail, "").replace(feat, "")).ifBlank { plain(song.title) } + "|" + artistKey(song.artist)

        /** Como mucho [perArtist] de cada artista. */
        fun List<Song>.spread(perArtist: Int): List<Song> { val n = HashMap<String, Int>(); return filter { n.merge(artistKey(it.artist), 1, Int::plus)!! <= perArtist } }

        /** Que no suenen dos seguidas del mismo artista: la segunda espera un poco. */
        fun List<Song>.apart(): List<Song> {
            val left = ArrayDeque(this); val out = ArrayList<Song>(size)
            while (left.isNotEmpty()) { val last = out.lastOrNull()?.let { artistKey(it.artist) }; out += left.removeAt(left.indexOfFirst { artistKey(it.artist) != last }.coerceAtLeast(0)) }
            return out
        }

        /** Una tuya, una nueva. */
        fun weave(a: List<Song>, b: List<Song>): List<Song> = (0 until maxOf(a.size, b.size)).flatMap { listOfNotNull(a.getOrNull(it), b.getOrNull(it)) }.distinctBy { trackKey(it) }
    }
}

/** Cuántos días se te ha propuesto cada canción nueva, para no insistir con lo que no te llama. */
class ShownMemory(private val file: java.io.File) {
    private val seen = HashMap<String, Pair<Int, Long>>() // veces, último día
    init { runCatching { file.forEachLine { l -> l.split('\t').takeIf { it.size == 3 }?.let { seen[it[0]] = it[1].toInt() to it[2].toLong() } } } }

    @Synchronized fun counts(): Map<String, Int> = seen.mapValues { it.value.first }

    @Synchronized fun add(songs: List<Song>, day: Long) {
        songs.map { Taste.trackKey(it) }.distinct().forEach { k -> val (n, d) = seen[k] ?: (0 to 0L); if (d != day) seen[k] = n + 1 to day }
        // A los dos meses se olvida: puede que entonces sí apetezca
        seen.values.removeAll { day - it.second > 60 }
        runCatching { file.writeText(seen.entries.joinToString("\n") { "${it.key}\t${it.value.first}\t${it.value.second}" }) }
    }
}
