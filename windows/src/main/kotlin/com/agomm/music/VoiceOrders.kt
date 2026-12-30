package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.agomm.music.Ask.Kind
import com.agomm.music.ui.Nav
import com.agomm.music.ui.Screen
import com.agomm.music.ui.SidePanel
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** [say]: lo que se contesta en voz alta; [show]: lo que basta con enseñar, porque ya se oye; [again]: le falta algo por saber, que siga escuchando. */
class Reply(val ok: Boolean, val say: String = "", val show: String = "", val again: Boolean = false)

/** Cumple en el PC lo que se pide hablando (las frases las entiende [Voice], como en el móvil). */
object VoiceOrders {
    private var waiting: Ask? = null
    private var offer: (suspend () -> Reply)? = null
    private var asked = 0L
    private var undo: (() -> Unit)? = null
    private var last = ""
    private var more: List<Song> = emptyList()
    private val song get() = onAir ?: Player.current

    private val nothing get() = Reply(false, tr("Ahora no suena nada"))
    private val confused get() = Reply(false, tr("No te he entendido. Dilo otra vez"), again = true)
    private val empty get() = Reply(false, tr("Ahí no tienes nada todavía. Dime una canción o un artista"), again = true)
    private val notHere get() = Reply(false, tr("Eso en el PC todavía no sé hacerlo"))
    private fun done(text: String = "", back: (() -> Unit)? = null): Reply { if (back != null) undo = back; return Reply(true, show = text) }
    private fun ask(text: String, about: Ask? = null, yes: (suspend () -> Reply)? = null): Reply { waiting = about; offer = yes; asked = System.currentTimeMillis(); return Reply(true, text, again = true) }

    /** Olvida lo que se había quedado a medias. */
    fun forget() { waiting = null; offer = null }

    /** [said]: lo que se cree haber oído, lo más probable primero. */
    suspend fun obey(said: List<String>): Reply {
        fun orders(s: String) = Voice.orders(s, Lang.en)
        fun clear(s: String) = orders(s).let { it.size > 1 || it[0].ask.kind != Kind.FREE } || Voice.asks(s, Lang.en)
        val first = (said.firstOrNull { clear(it) } ?: said.firstOrNull())?.trim()?.ifEmpty { null } ?: return confused
        val fresh = System.currentTimeMillis() - asked < 60_000
        val yes = offer.takeIf { fresh }; val left = waiting.takeIf { fresh }; forget()
        if (yes != null) { val t = Voice.plain(first); if (YES.matches(t)) return yes(); if (NO.matches(t)) return done(tr("Vale")) }
        if (left != null) complete(left, first)?.let { return keep(act(it, first, listOf(first))) }
        val parts = orders(first)
        if (parts.size == 1) return keep(act(parts[0].ask, first, listOf(first) + said.filter { it != first }))
        val all = parts.map { act(it.ask, it.said, listOf(it.said)) }
        fun sum(l: List<String>) = l.filter { it.isNotEmpty() }.joinToString(". ")
        return keep(Reply(all.all { it.ok }, sum(all.map { it.say }), sum(all.map { it.show }), all.last().again))
    }
    private fun keep(r: Reply) = r.also { if (it.say.isNotEmpty() && !it.again) last = it.say }

    /** Lo que faltaba por decir. null: lo que dice es otra cosa. */
    private fun complete(w: Ask, first: String): Ask? {
        if (w.kind == Kind.TIMER) return Voice.span(first)?.let { Ask(Kind.TIMER, n = it) }
        if (Voice.parse(first, Lang.en, true).kind != Kind.FREE) return null
        val name = Voice.plain(first).replace(REPLY, "")
        return if (w.kind == Kind.RENAME && w.what.isNotEmpty()) w.copy(by = name) else w.copy(what = name)
    }

    /** La canción que dice la radio, mientras se cumple algo sobre ella. */
    private var onAir: Song? = null

    private suspend fun act(a: Ask, first: String, said: List<String>): Reply {
        val s = song?.takeIf { Stations.isOne(it.id) }
        if (a.kind == Kind.LIKE && a.what == "station") {
            if (s == null) return nothing
            return if (Stations.isMine(s.id)) Reply(true, tr("Ya estaba en tus emisoras")) else { LibraryStore.toggleLike(s); Reply(true, tr("Guardada en tus emisoras")) }
        }
        if (a.kind == Kind.LIKE && a.what == "album" && s == null) {
            val on = song ?: return nothing
            val d = withContext(Dispatchers.IO) { runCatching { YouTubeMusic.about(on) }.getOrNull() }?.let { Discs.Disc(it.albumId, it.album, on.artist, withContext(Dispatchers.IO) { YouTubeMusic.albumTracks(it.albumId) }.firstOrNull()?.song?.thumbnailUrl ?: on.thumbnailUrl) } ?: return Reply(false, tr("No sé de qué disco es"))
            return if (withContext(Dispatchers.Main) { Discs.has(d) }) Reply(true, tr("«{0}» ya estaba en Tu biblioteca", d.name)) else { withContext(Dispatchers.Main) { Discs.save(d) }; Reply(true, tr("Guardado: «{0}»", d.name)) }
        }
        if (s != null && (a.kind in LIVE || a.kind == Kind.TIMER && a.what in setOf("end", "songs", "chapter"))) return Reply(false, tr("La radio es en directo: eso no se puede"))
        val about = s != null && when (a.kind) {
            Kind.LIKE, Kind.UNLIKE, Kind.SAME, Kind.RADIO -> true
            Kind.WHAT -> a.what in ABOUT
            Kind.ADD, Kind.FOLLOW -> a.by.isEmpty() && (a.kind == Kind.ADD || a.what.isEmpty())
            Kind.DOWNLOAD -> a.what.isEmpty()
            else -> false
        }
        if (!about) return fulfil(a, first, said)
        // Con la radio, «me gusta» o «añádela» es a la canción que está sonando en ella
        val heard = Stations.now ?: return Reply(false, tr("Esta emisora no dice qué canción suena"))
        if (a.kind == Kind.WHAT && a.what == "prev") return Stations.aired.filter { it.station == heard.station }.getOrNull(1)?.let { Reply(true, tr("Antes ha sonado «{0}», de {1}", it.title, it.artist)) } ?: Reply(true, tr("No me consta que haya sonado nada antes"))
        val track = (if (a.kind == Kind.WHAT && a.what in setOf("", "who")) s!!.copy(title = heard.title, artist = heard.artist) else Stations.track(heard)) ?: return Reply(false, tr("No encuentro «{0}» para guardarla", heard.text))
        onAir = track
        return try { fulfil(a, first, said) } finally { onAir = null }
    }

    private suspend fun fulfil(a: Ask, first: String, said: List<String>): Reply = when (a.kind) {
        Kind.PAUSE -> { if (Player.isPlaying) Player.toggle(); done() }
        Kind.RESUME -> if (song == null) play(Ask(Kind.ANYTHING), first, emptyList()) else { resume(); done() }
        Kind.NEXT -> if (song == null) nothing else { Player.next(); resume(); done() }
        Kind.PREVIOUS -> if (song == null) nothing else { val now = Player.index; Player.previous(); if (Player.index == now && now > 0) Player.jumpTo(now - 1); resume(); done() }
        Kind.CANCEL -> done(tr("Vale"))
        Kind.HELP -> Reply(true, tr("Pongo canciones, artistas y playlists, subo el volumen y guardo la que suena. ¿Qué quieres?"), again = true)
        Kind.VOLUME -> volume(a)
        Kind.LIKE -> song?.let { s -> if (LibraryStore.isLiked(s.id)) Reply(true, tr("Ya estaba en Tus me gusta")) else { LibraryStore.toggleLike(s); done(tr("Añadida a Tus me gusta")) { if (LibraryStore.isLiked(s.id)) LibraryStore.toggleLike(s) } } }
            ?: if (Voice.parse(first).kind == Kind.LIKED) play(Ask(Kind.LIKED), first, said) else nothing
        Kind.UNLIKE -> song?.let { s -> if (!LibraryStore.isLiked(s.id)) Reply(true, tr("No está en Tus me gusta")) else { LibraryStore.toggleLike(s); done(tr("Eliminada de Tus me gusta")) { if (!LibraryStore.isLiked(s.id)) LibraryStore.toggleLike(s) } } } ?: nothing
        Kind.HIDE -> if (a.what == "rest") song?.takeIf { !Podcasts.isEpisode(it.id) }?.let { s -> val until = Hidden.rest(s); Player.next(); done(restLabel(until)) { Hidden.show(Hidden.Entry(false, s.id, "", "", 0)) } } ?: nothing else song?.let { s -> Hidden.hide(s); Player.next(); done(tr("Vale, no te recomendaremos esta canción")) { Hidden.show(Hidden.all.first { it.key == s.id && !it.isArtist }) } } ?: nothing
        Kind.ADD -> add(a)
        Kind.CREATE -> create(a, first)
        Kind.REMOVE -> remove(a)
        Kind.QUEUE -> VoiceFinder.find(listOf(a.what), Voice.parse(a.what, Lang.en))?.let { f ->
            if (song == null) start(f) else { val before = Player.queue.size; if (a.first) Player.playNext(f.songs.take(100)) else Player.addToQueue(f.songs.take(100)); if (Player.queue.size == before) nothing else done(if (a.first) tr("Después suena «{0}»", f.name) else tr("«{0}» está en la cola", f.name)) }
        } ?: missing(first, a.what)
        Kind.CLEAR -> if (Player.index >= Player.queue.lastIndex) Reply(true, tr("No hay nada más en la cola")) else done(tr("Cola vaciada"), Player.clearUpcoming())
        Kind.SHUFFLE -> if (song == null) (if (a.n == 1) play(Ask(Kind.ANYTHING, mixed = true), first, emptyList()) else nothing) else { if (Player.shuffle != (a.n == 1)) Player.toggleShuffle(); done(if (a.n == 1) tr("Aleatorio puesto") else tr("Aleatorio quitado")) }
        Kind.MOMENT -> moment(a, first)
        Kind.LOOP -> if (a.what == "piece") piece(a.n) else if (a.what == "chorus") choruses(a.by, first) else if (a.what == "hook") hook() else if (a.what == "whole") { Best.stop(); done(tr("Desde ahora suenan enteras")) } else { if (a.what == "off") song?.let { Practice.unloop(it.id) }; val to = when (a.what) { "one" -> Player.Repeat.ONE; "all" -> Player.Repeat.ALL; else -> Player.Repeat.OFF }
            repeat(3) { if (Player.repeat != to) Player.cycleRepeat() }
            done(when (a.what) { "one" -> tr("Se repite esta canción"); "all" -> tr("Se repite toda la cola"); else -> tr("Ya no se repite") }) }
        Kind.TIMER -> timer(a)
        Kind.WHAT -> what(a)
        Kind.UNDO -> (if (a.what == "play") Player.playBefore() else null)?.let { undo = null; done(tr("Suena «{0}»", it.name)) } ?: undo?.let { it(); undo = null; done(tr("Vale, como estaba")) } ?: Reply(false, tr("No hay nada que deshacer"))
        Kind.SET -> set(a)
        Kind.FOLLOW -> follow(a, first)
        Kind.DELETE -> delete(a, first)
        Kind.PIN -> pin(a, first)
        Kind.RENAME -> rename(a, first)
        Kind.TALK -> when (a.what) {
            "morning" -> ask(tr("¡Buenos días! ¿Te pongo tus me gusta?")) { play(Ask(Kind.ANYTHING), first, emptyList()) }
            "cant" -> ask(VoiceChat.line(a.what)) { play(Ask(Kind.ANYTHING), first, emptyList()) }
            "bored" -> ask(tr("Eso se arregla con música. ¿Te pongo algo nuevo?")) { play(Ask(Kind.DISCOVER), first, emptyList()) }
            "night" -> ask(tr("Buenas noches. ¿Paro la música en media hora?")) { timer(Ask(Kind.TIMER, n = 1800)) }
            else -> Reply(true, VoiceChat.line(a.what), again = a.what in setOf("hello", "how", "afternoon", "sing", "bad"))
        }
        Kind.RESTART -> seek { 0 }
        Kind.SEEK -> if (a.what == "chapter") chapter(a.n) ?: act(Ask(if (a.n > 0) Kind.NEXT else Kind.PREVIOUS), first, said) else seek { now -> when (a.what) { "+" -> now + a.n * 1000L; "-" -> now - a.n * 1000L; else -> a.n * 1000L } }
        Kind.EQ -> { val was = Equalizer.enabled to Equalizer.preset; val t = TONES[a.what]
            if (t == null) Equalizer.changeEnabled(false) else { Equalizer.choose(t); Equalizer.changeEnabled(true) }
            done(if (t == null) tr("Ecualizador quitado") else tr("Ecualizador") + ": " + tr(t)) { Equalizer.choose(was.second); Equalizer.changeEnabled(was.first) } }
        Kind.RADIO -> song?.let { Player.startRadio(it); done(tr("Ahora vienen canciones parecidas")) } ?: nothing
        Kind.SAME -> song?.let { s -> if (a.what == "version") version(s, a.by) else (if (a.what == "album") VoiceFinder.albumOf(s) else VoiceFinder.by(s))?.takeIf { it.songs.isNotEmpty() }?.let { start(it) } ?: Reply(false, if (a.what == "album") tr("No sé de qué disco es") else tr("No he encontrado más canciones suyas")) } ?: nothing
        Kind.OTHER -> more.firstOrNull()?.let { start(VoiceFinder.Found(listOf(it), it.title, more = more.drop(1))) } ?: ask(tr("¿Cuál quieres entonces?"))
        Kind.DOWNLOAD -> download(a, first)
        Kind.OPEN -> open(a)
        Kind.OFF -> { Settings.changeVoice(false); done(tr("Asistente apagado")) }
        Kind.SPEED -> if (a.what == "tone") Reply(true, tr("El tono solo se puede cambiar en el móvil")) else if (a.what == "voice") Reply(true, tr("Eso solo se puede en el móvil. Aquí prueba con «ponla sin voz», que busca una versión para cantarla")) else song?.takeIf { !Podcasts.isEpisode(it.id) }?.let { s -> val old = Practice.speedOf(s.id)
            Practice.speed(s.id, when (a.what) { "+" -> old + a.n / 100f; "-" -> old - a.n / 100f; else -> a.n / 100f }); done(tr("Velocidad {0}", speedLabel(Practice.speedOf(s.id)))) { Practice.speed(s.id, old) } } ?: if (song == null) nothing else { val old = Podcasts.speed
            Player.changeSpeed(when (a.what) { "+" -> old + a.n / 100f; "-" -> old - a.n / 100f; else -> a.n / 100f }); done(tr("Velocidad {0}", speedLabel(Podcasts.speed))) { Player.changeSpeed(old) } }
        Kind.ALARM -> notHere
        else -> play(a, first, said)
    }

    private fun resume() { if (!Player.isPlaying && !Player.isLoading) Player.toggle() }

    private suspend fun play(a: Ask, first: String, said: List<String>): Reply {
        if (a.kind == Kind.PODCAST && a.what.isEmpty() && Podcasts.started.isEmpty() && Podcasts.followed.isEmpty()) return ask(tr("¿Qué pódcast quieres?"), a)
        if (a.kind == Kind.STATION && Jam.active) return Reply(false, tr("En un Jam no se puede poner la radio"))
        if (a.kind == Kind.STATION && a.what.isEmpty() && Stations.mine.isEmpty() && Stations.recent.isEmpty()) return ask(tr("¿Qué emisora quieres?"), a)
        val bare = a.kind == Kind.FREE && !Voice.asks(first, Lang.en)
        if (bare) Commands.near(said, .72f)?.let { near -> val o = Voice.orders(near, Lang.en)[0].ask; if (o.kind != Kind.FREE) return act(o, near, listOf(near)) }
        if (bare && first.split(' ').size > 7) return confused
        val f = VoiceFinder.find(said, a) ?: return if (a.what.isEmpty() && a.by.isEmpty()) empty else missing(first, a.what.ifEmpty { a.by })
        // Lo que sale tiene poco que ver con lo que ha dicho: mejor preguntar
        if (a.kind == Kind.FREE && likeness(a.what, f) < if (bare) .6f else .4f) {
            val s = f.songs.first()
            return ask(tr("No encuentro «{0}». ¿Pongo «{1}», de {2}?", Voice.written(first, a.what), s.title, s.artist)) { start(f) }
        }
        return start(f)
    }

    private fun likeness(said: String, f: VoiceFinder.Found): Float {
        val there = Voice.plain(f.name + " " + f.songs.first().let { it.title + " " + it.artist }).split(' ').map(Voice::sound)
        val words = Voice.plain(said).split(' ').filter { it.length > 2 && it !in SMALL }.map(Voice::sound).ifEmpty { return 1f }
        return words.count { w -> there.any { it == w || w.length > 3 && Voice.alike(it, w) >= .7f } } / words.size.toFloat()
    }

    /** Otra versión de la que suena: en directo, acústica… */
    private suspend fun version(s: Song, kind: String): Reply {
        val f = YouTubeMusic.versions(s); val songs = f.only(kind)
        if (songs.isEmpty()) return Reply(false, if (f.failed) YtRest.why() ?: tr("Ahora mismo no se puede buscar. Prueba en un rato") else if (kind.isEmpty()) tr("No he encontrado otras versiones") else tr("No he encontrado esa versión"))
        return start(VoiceFinder.Found(songs, tr("Otras versiones de {0}", Versions.base(s))))
    }

    private fun start(f: VoiceFinder.Found): Reply {
        val was = Player.queue; val at = Player.index; val ms = Player.positionMs; val from = Player.queueSource
        more = f.more
        Player.play(f.songs, if (f.mixed) Shuffle.start(f.songs) else 0, f.name, f.mixed, f.startMs)
        val one = f.songs.singleOrNull()
        return done(if (Stations.isOne(f.songs[0].id)) tr("Suena «{0}»", f.songs[0].title) else if (one == null) tr("Suena «{0}»", f.name) else tr("Suena «{0}», de {1}", one.title, one.artist), if (was.isEmpty() || at < 0) null else ({ Player.play(was, at, from, startMs = ms) }))
    }

    private fun missing(first: String, what: String) = YtRest.why()?.let { Reply(false, it) } ?: Reply(false, tr("No he encontrado «{0}». Dilo de otra manera", Voice.written(first, what)), again = true)
    private fun unknown(first: String, what: String) = Reply(false, tr("No tienes ninguna playlist que se llame «{0}»", Voice.written(first, what)), again = true)

    private fun volume(a: Ask): Reply {
        val now = if (Player.muted) 0f else Player.volume
        val to = (when (a.what) { "+" -> now + a.n / 100f; "-" -> now - a.n / 100f; "on" -> if (now > 0) now else Player.volume.coerceAtLeast(.4f); else -> a.n / 100f }).coerceIn(0f, 1f)
        Player.changeVolume(to)
        return done(if (to == 0f) tr("Sin volumen") else if (a.what == "+" && now >= 1f) tr("Ya está al máximo") else tr("Volumen al {0} %", (to * 100).roundToInt())) { Player.changeVolume(now) }
    }

    /** null: lo que suena no tiene partes, o no quedan más. */
    private suspend fun chapter(by: Int): Reply? {
        val s = song ?: return null
        val at = Chapters.jump(Chapters.of(s.id, Player.durationMs), Player.positionMs, by) ?: return null
        return seek { at }
    }

    private fun seek(to: (Long) -> Long): Reply {
        if (song == null) return nothing
        Player.seek(to(Player.positionMs).coerceIn(0, (Player.durationMs - 1000).coerceAtLeast(0))); resume()
        return done()
    }

    private fun lasts(seconds: Long): String = if (seconds < 60) tr("{0} segundos", seconds) else spanLabel(seconds.toInt())

    private suspend fun timer(a: Ask): Reply = when (a.what) {
        "off" -> { val had = SleepTimer.active; SleepTimer.cancel(); Reply(true, if (had) tr("Temporizador quitado") else tr("No hay ningún temporizador puesto")) }
        "songs" -> { SleepTimer.startSongs(a.n); Reply(true, if (a.n < 2) tr("La música se para al acabar esta canción") else tr("La música se para cuando acaben {0} canciones", a.n)) }
        "chapter" -> { song?.let { Chapters.of(it.id, Player.durationMs) }; SleepTimer.startChapter(); Reply(true, if (SleepTimer.chapter) tr("Se parará al acabar este capítulo") else tr("Se parará al acabar el episodio")) }
        "end" -> { SleepTimer.startEndOfSong(); Reply(true, tr("La música se para al acabar esta canción")) }
        "left" -> if (SleepTimer.endsAt > 0) Reply(true, tr("La música se para en {0}", lasts((SleepTimer.endsAt - System.currentTimeMillis()) / 1000)))
            else if (SleepTimer.chapter) Reply(true, tr("Se parará al acabar este capítulo"))
            else if (SleepTimer.songsLeft > 0) Reply(true, tr("La música se para cuando acaben {0} canciones", SleepTimer.songsLeft)) else what(a)
        "at" -> { val at = Until.next(a.n, a.last); SleepTimer.startAt(at); Reply(true, Until.told(at)) }
        "ask" -> ask(tr("¿De cuánto tiempo?"), a)
        "more" -> {
            val left = (SleepTimer.endsAt - System.currentTimeMillis()).coerceAtLeast(0) / 1000
            val m = ((left + a.n) / 60f).roundToInt().coerceIn(1, 24 * 60); SleepTimer.start(m); Reply(true, tr("La música se para en {0}", lasts(m * 60L)))
        }
        else -> { val m = (a.n / 60f).roundToInt().coerceIn(1, 24 * 60); SleepTimer.start(m); Reply(true, tr("La música se para en {0}", lasts(m * 60L))) }
    }

    /** Guarda el segundo por el que va, o pone uno guardado. */
    private fun moment(a: Ask, first: String): Reply {
        if (a.what == "note" || a.what == "unnote" || a.what == "read") {
            val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val was = Notes.of(s.id)
            if (a.what == "read") return Reply(true, was ?: tr("No has apuntado nada de esta canción"))
            if (a.what == "unnote" && was == null) return Reply(true, tr("No has apuntado nada de esta canción"))
            // Lo que ya había apuntado no se pierde
            val now = if (a.what == "unnote") "" else listOfNotNull(was, Voice.written(first, a.by).replaceFirstChar(Char::uppercase)).joinToString(". ")
            if (now.length > Notes.MAX) return Reply(false, tr("Ya no cabe más en la nota de esta canción"))
            Notes.set(s.id, now)
            return done(if (now.isEmpty()) tr("Nota quitada") else tr("Apuntado")) { Notes.set(s.id, was.orEmpty()) }
        }
        if (a.what == "save") {
            val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing
            val m = Moments.add(s, Player.positionMs) ?: return Reply(true, tr("Ese momento ya lo tenías"))
            return done(tr("Momento guardado")) { Moments.remove(m) }
        }
        val all = Moments.all()
        val m = (if (a.by.isEmpty()) all.firstOrNull() else VoiceFinder.among(all.map { it.song }, a.by)?.let { s -> all.first { it.song.id == s.id } }) ?: return Reply(true, if (all.isEmpty()) tr("Todavía no has guardado ningún momento") else tr("No tienes ningún momento de «{0}»", Voice.written(a.by, a.by)))
        if (song?.id == m.song.id) { Player.seek(m.ms); resume() } else Player.play(listOf(m.song), source = tr("Tus momentos"), startMs = m.ms)
        return done(tr("Suena «{0}»", m.song.title))
    }

    /** Repite los últimos [seconds] de la que suena. */
    private fun piece(seconds: Int): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val at = Player.positionMs
        Practice.loop(s.id, at - seconds * 1000L, at)
        return done(tr("Se repite este trozo")) { Practice.unloop(s.id) }
    }

    /** Al estribillo de la que suena. */
    private suspend fun hook(): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val was = Player.positionMs
        val at = Best.where(s, Player.durationMs)
        if (song?.id != s.id) return done()
        Player.seek(at); resume()
        return done(tr("Por el estribillo")) { if (song?.id == s.id) Player.seek(was) }
    }

    /** «Solo los estribillos» de una playlist tuya, de tus me gusta o, sin decir cuál, de lo que está sonando. */
    private fun choruses(what: String, first: String): Reply {
        if (Jam.active || Casting.active) return Reply(false, tr("En un Jam o en otro altavoz las canciones suenan enteras"))
        val list = if (what.isEmpty() || what == "@likes") null else VoiceFinder.playlist(what) ?: return unknown(first, what)
        val songs = (list?.songs ?: if (what == "@likes") LibraryStore.liked else Player.queue.drop(Player.index.coerceAtLeast(0))).filter { !Podcasts.isEpisode(it.id) }
        if (songs.isEmpty()) return if (what.isEmpty()) nothing else Reply(false, tr("La playlist está vacía"))
        Player.playBest(songs, list?.name ?: if (what == "@likes") tr("Tus me gusta") else Player.queueSource)
        return done(tr("Suena solo el estribillo de cada canción")) { Best.stop(); Player.playBefore() }
    }

    private suspend fun what(a: Ask): Reply {
        when (a.what) {
            "again" -> return Reply(true, last.ifEmpty { tr("No he dicho nada") })
            "time" -> return Reply(true, LocalTime.now().format(DateTimeFormatter.ofPattern("H:mm")).let { if (it.startsWith("1:")) tr("Es la {0}", it) else tr("Son las {0}", it) })
            "date" -> return Reply(true, tr("Hoy es {0}", LocalDate.now().format(DateTimeFormatter.ofPattern(if (Lang.en) "EEEE, MMMM d" else "EEEE, d 'de' MMMM", Lang.locale))))
            "volume" -> return Reply(true, tr("El volumen está al {0} %", (Player.volume * 100).roundToInt()))
        }
        VoiceAnswers.to(a, song)?.let { return if (it.isEmpty()) nothing else Reply(true, it) }
        val s = song ?: return nothing
        return when (a.what) {
            "", "who" -> Reply(true, if (a.what == "who") tr("Es {0}, con «{1}»", s.artist, s.title) else tr("Suena «{0}», de {1}", s.title, s.artist))
            "long" -> Reply(true, tr("Dura {0}", lasts(Player.durationMs / 1000)))
            "left" -> Reply(true, tr("Se acaba en {0}", lasts(((Player.durationMs - Player.positionMs) / 1000).coerceAtLeast(1))))
            "next", "coming" -> Reply(true, Player.queue.getOrNull(Player.index + 1)?.let { tr("Después viene «{0}», de {1}", it.title, it.artist) } ?: tr("No hay nada más en la cola"))
            else -> notHere
        }
    }

    // ------------------------------------------------------------------ Playlists

    private suspend fun add(a: Ask): Reply {
        val s = if (a.by.isEmpty()) song ?: return nothing else VoiceFinder.find(listOf(a.by), Ask(Kind.SONG, a.by))?.songs?.firstOrNull() ?: return missing(a.by, a.by)
        if (a.what.isEmpty()) return ask(tr("¿A qué playlist?"), a)
        val list = VoiceFinder.playlist(a.what) ?: return ask(tr("No tienes ninguna playlist que se llame «{0}». ¿La creo?", Voice.written(a.what, a.what))) { made(Voice.written(a.what, a.what), s) }
        return put(s, list)
    }
    private fun put(s: Song, list: Playlist) = if (LibraryStore.addToPlaylist(list.id, s)) { undo = { LibraryStore.removeFromPlaylist(list.id, s.id) }; Reply(true, tr("Añadida a «{0}»", list.name)) } else Reply(true, tr("Ya estaba en «{0}»", list.name))
    private fun made(name: String, s: Song?): Reply {
        val id = LibraryStore.createPlaylist(name); if (s != null) LibraryStore.addToPlaylist(id, s)
        undo = { if ((LibraryStore.playlist(id)?.songs?.size ?: 0) <= 1) LibraryStore.deletePlaylist(id) }
        return Reply(true, tr("Creada la playlist «{0}»", name))
    }
    private fun create(a: Ask, first: String): Reply {
        if (a.by == "@queue" || a.by == "@top") {
            val songs = if (a.by == "@queue") Player.queue.toList() else YearRecap.of(0, PlayLog.entries(0)).playlist
            if (songs.size < 2) return Reply(true, if (a.by == "@queue") tr("La cola está vacía") else tr("Aún has escuchado muy poco"))
            val name = if (a.what.isNotEmpty()) Voice.written(first, a.what) else if (a.by == "@queue") tr("Mi cola") else tr("Mis más escuchadas")
            val id = LibraryStore.createPlaylist(name); LibraryStore.addManyToPlaylist(id, songs)
            undo = { LibraryStore.deletePlaylist(id) }
            return Reply(true, tr("Creada la playlist «{0}» con {1} canciones", name, songs.size))
        }
        if (a.what.isEmpty()) return ask(tr("¿Cómo la llamo?"), a)
        VoiceFinder.playlist(a.what, 1f)?.let { return if (a.first) song?.let { s -> put(s, it) } ?: nothing else Reply(true, tr("Ya tienes una playlist que se llama «{0}»", it.name)) }
        return made(Voice.written(first, a.what), song.takeIf { a.first })
    }
    /** La que suena o, si dice cuál, esa; de una playlist, de los me gusta o de la cola. */
    private fun remove(a: Ask): Reply {
        if (a.what == "@queue") {
            val next = Player.queue.drop(Player.index + 1); val s = VoiceFinder.among(next, a.by) ?: return Reply(true, tr("No está en la cola"))
            Player.removeFromQueue(Player.index + 1 + next.indexOf(s)); return Reply(true, tr("Quitada de la cola"))
        }
        if (a.what == "@likes") {
            val s = VoiceFinder.among(LibraryStore.liked, a.by) ?: return Reply(true, tr("No está en Tus me gusta"))
            LibraryStore.toggleLike(s); undo = { if (!LibraryStore.isLiked(s.id)) LibraryStore.toggleLike(s) }; return Reply(true, tr("Eliminada de Tus me gusta"))
        }
        val now = song; if (a.by.isEmpty() && now == null) return nothing
        val lists = if (a.what.isNotEmpty()) listOf(VoiceFinder.playlist(a.what) ?: return unknown(a.what, a.what)) else LibraryStore.playlists.filter { p -> p.songs.any { it.id == now?.id } }
        if (lists.isEmpty()) return Reply(true, tr("No está en ninguna playlist"))
        val list = lists.singleOrNull() ?: lists.firstOrNull { it.name == Player.queueSource } ?: return ask(tr("¿De qué playlist?"), a)
        val s = (if (a.by.isEmpty()) list.songs.firstOrNull { it.id == now?.id } else VoiceFinder.among(list.songs, a.by)) ?: return Reply(true, tr("No está en «{0}»", list.name))
        undo = LibraryStore.removeFromPlaylist(list.id, s.id)
        return Reply(true, tr("Quitada de «{0}»", list.name))
    }
    private fun chosen(what: String) = if (what.isEmpty()) LibraryStore.playlists.firstOrNull { it.name == Player.queueSource } else VoiceFinder.playlist(what)
    /** Fijarla arriba en la biblioteca, o dejar de hacerlo. */
    private fun pin(a: Ask, first: String): Reply {
        val list = chosen(a.what) ?: return if (a.what.isEmpty()) ask(tr("¿Qué playlist?"), a) else unknown(first, a.what)
        val uid = LibraryStore.cloudId(list.id) ?: return unknown(first, a.what); val old = Pins.has(uid); val on = a.n != 0
        Pins.set(uid, on)
        if (old != on) undo = { Pins.set(uid, old) }
        return Reply(true, if (on) tr("«{0}» sale arriba en tu biblioteca", list.name) else tr("«{0}» ya no está fijada", list.name))
    }
    /** Antes de borrarla, lo pregunta. */
    private fun delete(a: Ask, first: String): Reply {
        val list = chosen(a.what) ?: return if (a.what.isEmpty()) ask(tr("¿Qué playlist?"), a) else unknown(first, a.what)
        return ask(tr("¿Borro la playlist «{0}»? Tiene {1}", list.name, songsLabel(list.songs.size))) {
            undo = LibraryStore.removePlaylist(list.id)
            Reply(true, tr("Playlist borrada"))
        }
    }
    private fun rename(a: Ask, first: String): Reply {
        val list = chosen(a.what) ?: return if (a.what.isEmpty()) ask(tr("¿Qué playlist?"), a) else unknown(first, a.what)
        if (a.by.isEmpty()) return ask(tr("¿Cómo la llamo?"), a.copy(what = Voice.plain(list.name)))
        val name = Voice.written(first, a.by); LibraryStore.renamePlaylist(list.id, name); undo = { LibraryStore.renamePlaylist(list.id, list.name) }
        return Reply(true, tr("Ahora se llama «{0}»", name))
    }

    private suspend fun follow(a: Ask, first: String): Reply {
        val on = a.n == 1
        fun said(name: String) = Reply(true, if (on) tr("Ahora sigues a {0}", name) else tr("Ya no sigues a {0}", name))
        if (a.first) { val show = Podcasts.showOf(song?.id) ?: return Reply(false, tr("Ahora no suena ningún pódcast")); if (Podcasts.isFollowed(show.id) != on) Podcasts.toggle(show); return said(show.name) }
        val (name, id) = VoiceFinder.who(a.what.ifEmpty { Voice.plain(primaryArtist((song ?: return nothing).artist)) }) ?: return Reply(false, tr("No sé quién es «{0}»", Voice.written(first, a.what)))
        val old = Followed.artists.firstOrNull { it.channelId == id }
        if ((old != null) == on) return Reply(true, if (on) tr("Ya seguías a {0}", name) else tr("No seguías a {0}", name))
        val who = old ?: RelatedArtist(id, name, YouTubeMusic.artistPage(id)?.image, ""); Followed.toggle(who); undo = { Followed.toggle(who) }
        return said(name)
    }

    private fun download(a: Ask, first: String): Reply {
        val list = when (a.what) { "" -> null; "@likes" -> tr("Tus me gusta") to LibraryStore.liked.toList(); else -> (VoiceFinder.playlist(a.what) ?: return unknown(first, a.what)).let { it.name to it.songs } }
        val songs = (list?.second ?: listOf(song ?: return nothing)).filterNot { Downloads.isDownloaded(it.id) }
        if (songs.isEmpty()) return Reply(true, tr("Ya la tienes descargada"))
        Downloads.download(songs)
        return Reply(true, if (list == null) tr("Descargando…") else tr("Descargando «{0}»", list.first))
    }

    private fun set(a: Ask): Reply {
        val on = a.n != 0
        fun flag(name: String, old: Boolean, save: (Boolean) -> Unit): Reply { save(on); return done(name.replaceFirstChar { it.lowercase() }.let { if (on) tr("Activado: {0}", it) else tr("Desactivado: {0}", it) }) { save(old) } }
        return when (a.what) {
            "auto" -> flag(tr("Reproducción automática"), Settings.autoplay, Settings::changeAutoplay)
            "private" -> flag(tr("Sesión privada"), Settings.privateSession, Settings::changePrivate)
            "level" -> flag(tr("Igualar volumen"), Settings.normalize, Settings::changeNormalize)
            "fade" -> { val old = Settings.crossfadeSec; Settings.changeCrossfade(if (a.n >= 0) a.n else if (old > 0) old else 5); done(tr("Fundido entre canciones") + ", ${Settings.crossfadeSec} s") { Settings.changeCrossfade(old) } }
            "talk" -> flag(tr("Contestar hablando"), Settings.voiceTalks, Settings::changeVoiceTalks)
            else -> notHere
        }
    }

    private fun open(a: Ask): Reply {
        when (a.what) {
            "lyrics" -> Nav.side = SidePanel.Lyrics
            "queue" -> Nav.side = SidePanel.Queue
            "settings" -> Nav.go(Screen.Settings)
            "library" -> Nav.go(Screen.Home)
            "stats" -> Nav.go(Screen.Stats)
            "jam" -> Nav.go(Screen.Jam)
            "blend" -> Nav.go(Screen.Blend)
            "equalizer" -> Nav.showEqualizer = true
            "history" -> Nav.go(Screen.History)
            "podcasts" -> Nav.go(Screen.Podcasts)
            "radio" -> Nav.go(Screen.Radio)
            "quiz" -> Nav.quiz = true
            "tasting" -> Nav.tasting = true
            "desk" -> com.agomm.music.ui.DeskLyrics.turn(a.by != "off")
            "moments" -> if (Moments.all().isEmpty()) return Reply(true, tr("Todavía no has guardado ningún momento")) else Nav.moments = true
            "search" -> { Nav.searchQuery = a.by; Nav.go(Screen.Search) }
            else -> return notHere
        }
        return done()
    }

    private val YES = Regex("(?:(?:si|vale|claro|venga|ok|okay|esa|ese|ponla|ponlo|pon esa|pon|eso|correcto|perfecto|dale|hazlo|creala|borrala|por supuesto|bueno|yes|yeah|yep|sure|play it|do it|go ahead|please|por favor|gracias) ?)+")
    private val NO = Regex("(?:(?:no|nah|nope|que va|mejor no|ahora no|no thanks|no thank you|gracias|thanks|not now) ?)+")
    private val REPLY = Regex("^(?:a la playlist|a la lista|en la playlist|la playlist|de la|a la de|la de|a la|en la|a|en|to my|to the|to|the|se llama|que se llame|llamala|ponle|called|call it|name it) (?=\\S)")
    /** Lo que con la radio no tiene sentido. */
    private val LIVE = setOf(Kind.SPEED, Kind.SEEK, Kind.RESTART, Kind.LOOP, Kind.HIDE, Kind.MOMENT)
    private val ABOUT = setOf("", "who", "album", "writer", "producer", "year", "liked", "kept", "where", "first", "last", "prev")
    private val SMALL = setOf("los", "las", "una", "uno", "del", "con", "por", "que", "the", "and", "for", "cancion", "song")
    private val TONES = mapOf("graves" to "Graves", "potentes" to "Graves", "agudos" to "Agudos", "voz" to "Voces", "pop" to "Pop", "rock" to "Rock", "regueton" to "Reggaeton", "electronica" to "Electrónica")
}
