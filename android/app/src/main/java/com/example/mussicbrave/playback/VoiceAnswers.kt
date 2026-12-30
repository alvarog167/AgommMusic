package com.example.mussicbrave.playback

import android.content.Context
import android.media.AudioManager
import android.text.format.DateFormat
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Lengths
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Song
import com.example.mussicbrave.SongStory
import com.example.mussicbrave.recommend.Taste
import com.example.mussicbrave.ui.heard
import com.example.mussicbrave.Voice
import com.example.mussicbrave.recommend.TasteEngine
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Date
import kotlin.math.roundToInt

/** Lo que contesta cuando se le pregunta algo: qué suena, de qué disco es, cuánto queda, lo que más escuchas… */
@OptIn(UnstableApi::class)
internal class VoiceAnswers(private val context: Context, private val db: PlaylistDatabaseHelper, private val finder: VoiceFinder) {
    private val player get() = PlaybackService.live
    /** La que dice la radio, si la pregunta es sobre ella. */
    var onAir: Song? = null
    private val song: Song? get() = onAir ?: CarQueue.current()

    /** null: no suena nada de lo que hablar. */
    suspend fun to(a: Ask): String? = when (a.what) {
        "time" -> { val now = System.currentTimeMillis(); clock(now).let { if (it.startsWith("la ")) tr("Es {0}", it) else tr("Son {0}", it) } }
        "date" -> tr("Hoy es {0}", format("EEEEdMMMM", System.currentTimeMillis()))
        "volume" -> tr("El volumen está al {0} %", (loudness(context) * 100).roundToInt())
        "likes" -> withContext(Dispatchers.IO) { db.getLikedSongs().size }.let { n -> if (n == 0) tr("Todavía no tienes canciones en Tus me gusta") else if (n == 1) tr("Tienes una canción en Tus me gusta") else tr("Tienes {0} canciones en Tus me gusta", n) }
        "downloads" -> OfflineDownloads.music.size.let { n -> if (n == 0) tr("No tienes canciones descargadas") else if (n == 1) tr("Tienes una canción descargada") else tr("Tienes {0} canciones descargadas", n) }
        "lists" -> lists()
        "count" -> finder.playlist(a.by)?.let { p -> if (p.songsCount == 0) tr("«{0}» está vacía", p.name) else if (p.songsCount == 1) tr("«{0}» tiene una canción", p.name) else tr("«{0}» tiene {1} canciones", p.name, p.songsCount) + Lengths.told(withContext(Dispatchers.IO) { db.getSongsForPlaylist(p.id) }) } ?: tr("No tienes ninguna playlist que se llame «{0}»", Voice.written(a.by, a.by))
        "queue" -> CarQueue.upcoming().let { l -> val n = l.size; if (n == 0) tr("No hay nada más en la cola") else if (n == 1) tr("Queda una canción en la cola") else tr("Quedan {0} canciones en la cola", n) + (player?.takeIf { it.repeatMode == androidx.media3.common.Player.REPEAT_MODE_OFF && it.duration > 0 }?.let { Lengths.told(l, (it.duration - it.currentPosition).coerceAtLeast(0)) } ?: "") }
        "next" -> if (player == null) null else CarQueue.upcoming().firstOrNull()?.let { tr("Después viene «{0}», de {1}", title(it), by(it)) } ?: tr("No hay nada más en la cola")
        "coming" -> CarQueue.upcoming().take(3).let { all -> if (all.size < 2) to(a.copy(what = "next")) else tr("Después vienen {0}", both(all.map { quoted(title(it)) })) }
        "prev" -> before()?.let { tr("Antes ha sonado «{0}», de {1}", title(it), by(it)) } ?: tr("No me consta que haya sonado nada antes")
        "alarm" -> MusicAlarm.next(context)?.let { tr("Tu próxima alarma es {0}", day(it.second)) } ?: tr("No tienes ninguna alarma puesta")
        "topsong", "topartist", "minutes" -> listened(a.what, a.by)
        "times" -> times(a.by)
        "fan" -> withContext(Dispatchers.IO) { com.example.mussicbrave.Fan.told(a.by, db.heard(0, 200_000), com.example.mussicbrave.recommend.Taste::trackKey) }
        "first", "last" -> song?.let { s ->
            val now = System.currentTimeMillis() - (player?.currentPosition ?: 0) - 60_000
            val story = withContext(Dispatchers.IO) { SongStory.of(s, db.heard().filter { it.at < now }, Taste::trackKey) }
            SongStory.since(story, a.what == "last")
        }
        "liked" -> song?.let { if (db.isSongLiked(it.id)) tr("Sí, está en Tus me gusta") else tr("No, no está en Tus me gusta") }
        "kept" -> song?.let { if (OfflineDownloads.isDownloaded(it.id)) tr("Sí, la tienes descargada") else tr("No, no la tienes descargada") }
        "where" -> song?.let { s ->
            val all = withContext(Dispatchers.IO) { db.getAllPlaylists().filter { p -> db.getSongsForPlaylist(p.id).any { it.id == s.id } } }.map { it.name }
            if (all.isEmpty()) tr("No está en ninguna playlist") else tr("Está en {0}", both(all.take(5).map(::quoted)))
        }
        else -> song?.let { about(it, a.what) }
    }

    /** La de antes: la última escuchada que no es la que suena, o la que va delante en la lista. */
    private suspend fun before(): Song? = withContext(Dispatchers.IO) { db.getRecentHistory(3) }.firstOrNull { it.id != song?.id }
        ?: player?.takeIf { it.hasPreviousMediaItem() }?.let { it.getMediaItemAt(it.previousMediaItemIndex).toSong() }

    private suspend fun about(s: Song, which: String): String {
        val end = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0 }
        val show = Podcasts.showOf(s.id)?.name
        return when (which) {
            "who" -> tr("Es {0}, con «{1}»", by(s), title(s))
            "long" -> end?.let { tr("Dura {0}", lasts(it / 1000)) } ?: tr("No lo sé")
            "left" -> end?.let { tr("Se acaba en {0}", lasts(((it - (player?.currentPosition ?: 0)) / 1000).coerceAtLeast(1))) } ?: tr("No lo sé")
            "album" -> if (show != null) tr("Es un episodio de «{0}»", show) else YouTubeMusic.about(s).let { r ->
                val name = r?.album.orEmpty()
                when {
                    name.isEmpty() -> tr("No sé de qué disco es")
                    Voice.plain(name) == Voice.plain(title(s)) -> if (r?.year == null) tr("Es un sencillo") else tr("Es un sencillo de {0}", r.year)
                    r?.year == null -> tr("Es del disco «{0}»", name)
                    else -> tr("Es del disco «{0}», de {1}", name, r.year)
                }
            }
            "writer" -> com.example.mussicbrave.Credits.writers(if (show == null && !com.example.mussicbrave.SoundCloud.isOne(s.id)) YouTubeMusic.credits(s) else null).let { n -> if (n.isEmpty()) tr("No sé quién la escribió") else if (n.size == 1) tr("La escribió {0}", n[0]) else tr("La escribieron {0}", both(n)) }
            "producer" -> com.example.mussicbrave.Credits.producers(if (show == null && !com.example.mussicbrave.SoundCloud.isOne(s.id)) YouTubeMusic.credits(s) else null).let { n -> if (n.isEmpty()) tr("No sé quién la produjo") else if (n.size == 1) tr("La produjo {0}", n[0]) else tr("La produjeron {0}", both(n)) }
            "year" -> (if (show == null) YouTubeMusic.about(s)?.year else null)?.let { tr("Es de {0}", it) } ?: tr("No sé de qué año es")
            else -> tr("Suena «{0}», de {1}", title(s), by(s))
        }
    }

    /** Cuántas veces has oído una canción o a un artista; sin decir cuál, la que suena. null: no suena nada. */
    private suspend fun times(what: String): String? {
        val now = if (what.isEmpty()) song ?: return null else null
        val heard = withContext(Dispatchers.IO) { db.heard(0, 200_000) }.map { it.song }
        val w = Voice.sound(what); val name = Voice.plain(now?.let(::title).orEmpty())
        if (now == null) heard.count { s -> s.artist.split(", ").any { Voice.sound(it) == w } }.let { n -> if (n > 0) return if (n == 1) tr("Has escuchado una canción de {0}", artist(heard, w)) else tr("Has escuchado canciones de {0} {1} veces", artist(heard, w), n) }
        val same = heard.filter { s -> if (now != null) s.id == now.id || Voice.plain(title(s)) == name && s.artist == now.artist else Voice.sound(title(s)) == w }
        val which = now?.let(::title) ?: same.firstOrNull()?.let(::title) ?: return tr("Todavía no has escuchado «{0}»", what.replaceFirstChar { it.uppercase() })
        return if (same.isEmpty()) tr("Es la primera vez que la escuchas") else if (same.size == 1) tr("Has escuchado «{0}» una vez", which) else tr("Has escuchado «{0}» {1} veces", which, same.size)
    }
    private fun artist(heard: List<Song>, sound: String) = heard.firstNotNullOf { s -> s.artist.split(", ").firstOrNull { Voice.sound(it) == sound } }

    /** Quién es, en una o dos frases. null: no se sabe nada. */
    suspend fun bio(name: String, channel: String): String? {
        shorten(YouTubeMusic.bio(channel)?.text.orEmpty())?.let { return tr("Según Wikipedia, {0}", it) }
        // No tiene página: por lo que ha hecho
        val top = YouTubeMusic.artistTop(channel).firstOrNull()?.song; val r = YouTubeMusic.artistReleases(channel)
        val last = (r?.albums?.ifEmpty { null } ?: r?.singles)?.filter { it.year != null }?.maxByOrNull { it.year!! }
        return listOfNotNull(top?.let { tr("Lo más escuchado de {0} es «{1}».", name, title(it)) }, last?.let { tr("Lo último que ha sacado es «{0}», de {1}.", it.title, it.year!!) }).joinToString(" ").ifEmpty { null }
    }

    private fun by(s: Song) = Podcasts.showOf(s.id)?.name ?: both(s.artist.split(", "))

    private suspend fun lists(): String {
        val all = withContext(Dispatchers.IO) { db.getAllPlaylists() }.map { quoted(it.name) }
        return when (all.size) {
            0 -> tr("No tienes ninguna playlist")
            1 -> tr("Tienes una playlist: {0}", all[0])
            in 2..5 -> tr("Tienes {0} playlists: {1}", all.size, both(all))
            else -> tr("Tienes {0} playlists, entre ellas {1}", all.size, both(all.take(4)))
        }
    }

    /** Lo que has escuchado, según lo que guarda el móvil para el resumen del año. */
    private suspend fun listened(which: String, period: String): String = withContext(Dispatchers.IO) {
        val today = LocalDate.now()
        val (since, name) = when (period) {
            "day" -> today to tr("hoy"); "yesterday" -> today.minusDays(1) to tr("ayer"); "week" -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) to tr("esta semana")
            "month" -> today.withDayOfMonth(1) to tr("este mes"); "year" -> today.withDayOfYear(1) to tr("este año"); else -> null to ""
        }
        fun ms(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val until = if (period == "yesterday") ms(today) else Long.MAX_VALUE
        val stats = TasteEngine.recapOf(today.year, db.getPlayEvents(since?.let(::ms) ?: 0, 200_000).filter { it.timestamp < until && !Podcasts.isEpisode(it.song.id) }).stats
        val top = stats.topSongs.firstOrNull() ?: return@withContext if (name.isEmpty()) tr("Todavía no has escuchado nada") else tr("No has escuchado nada {0}", name)
        when (which) {
            "topsong" -> tr("La canción que más has escuchado {0} es «{1}», de {2}", name, title(top.song), both(top.song.artist.split(", ")))
            "topartist" -> tr("A quien más has escuchado {0} es a {1}", name, stats.topArtists.firstOrNull()?.name ?: top.song.artist)
            else -> tr("Has escuchado {0} de música {1}", lasts(stats.minutes.coerceAtLeast(1) * 60L), name.ifEmpty { tr("en total") })
        }.replace("  ", " ")
    }

    companion object {
        /** Un nombre entre comillas, que en inglés son otras. */
        fun quoted(s: String) = if (Lang.en) "“$s”" else "«$s»"
        /** Sin «(Official Video)» y parecidos, que dicho en voz alta sobra. */
        fun title(s: Song) = s.title.replace(Regex("""\s*[(\[][^)\]]*(?:official|oficial|video|lyric|letra|audio)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")

        /** Las primeras frases de lo que dice Wikipedia de alguien, sin paréntesis. null: no viene de ahí. */
        fun shorten(text: String): String? {
            if ("ikipedia" !in text) return null
            val t = text.substringBefore('\n').replace(Regex("[\\u200B-\\u200D\\uFEFF]"), "").replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").replace(Regex("\\s+"), " ").replace(" ,", ",").trim()
            val parts = t.split(Regex("(?<=[\\p{Ll}\\d»\"”][.!?]) (?=[\\p{Lu}¿¡«\"“])"))
            var out = parts.first()
            for (p in parts.drop(1)) if (out.length + p.length < 230) out += " $p" else break
            if (out.length > 330) out = out.take(330).substringBeforeLast(", ").trimEnd(',') + "."
            return out.takeIf { it.length > 40 }
        }

        /** «A», «A y B» o «A, B y C». */
        fun both(all: List<String>) = if (all.size < 2) all.joinToString() else tr("{0} y {1}", all.dropLast(1).joinToString(", "), all.last())

        /** «3 minutos y 20 segundos». Con horas, sin los segundos. */
        fun lasts(seconds: Long): String {
            val h = seconds / 3600; val m = seconds % 3600 / 60; val s = seconds % 60
            return both(listOfNotNull(
                if (h == 0L) null else if (h == 1L) tr("1 hora") else tr("{0} horas", h), if (m == 0L) null else if (m == 1L) tr("1 minuto") else tr("{0} minutos", m),
                if (s == 0L && seconds > 0 || h > 0) null else if (s == 1L) tr("1 segundo") else tr("{0} segundos", s)
            ))
        }

        /** Lo fuerte que suena la música, de 0 a 1. */
        fun loudness(c: Context): Float = if (Casting.active) Casting.volume.value else c.getSystemService(AudioManager::class.java).let { it.getStreamVolume(AudioManager.STREAM_MUSIC) / it.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat() }

        private fun format(parts: String, at: Long) = SimpleDateFormat(DateFormat.getBestDateTimePattern(Lang.locale, parts), Lang.locale).format(Date(at))
    }

    /** La hora, como la lleve el móvil y con su artículo: «las 8:05», «la 1:30». */
    fun clock(at: Long): String {
        val t = SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "H:mm" else "h:mm a", Lang.locale).format(Date(at))
        return if (Lang.en) t else if (t.startsWith("1:")) "la $t" else "las $t"
    }

    /** «Hoy a las 20:00», «mañana a las 8:00», «el lunes a las 7:30». */
    fun day(at: Long): String {
        val d = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate(); val t = clock(at)
        return when (val days = ChronoUnit.DAYS.between(LocalDate.now(), d)) {
            0L -> tr("hoy a {0}", t); 1L -> tr("mañana a {0}", t)
            else -> tr("el {0} a {1}", format(if (days < 7) "EEEE" else "dMMMM", at), t)
        }
    }
}
