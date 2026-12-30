package com.example.mussicbrave.playback

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Discs
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Ask.Kind
import com.example.mussicbrave.Best
import com.example.mussicbrave.Jam
import com.example.mussicbrave.Commands
import com.example.mussicbrave.Hidden
import com.example.mussicbrave.Lang
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.PcLink
import com.example.mussicbrave.Playlist
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Moments
import com.example.mussicbrave.Notes
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Stations
import com.example.mussicbrave.Practice
import com.example.mussicbrave.Song
import com.example.mussicbrave.Until
import com.example.mussicbrave.Voice
import com.example.mussicbrave.YouTubeRepository
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.AppShortcuts
import com.example.mussicbrave.ui.FollowedArtist
import com.example.mussicbrave.ui.FollowedArtists
import com.example.mussicbrave.ui.PlayerController
import com.example.mussicbrave.ui.player.CoverMode
import com.example.mussicbrave.ui.theme.Accent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Calendar
import kotlin.math.roundToInt

/** Quien maneja la música cuando se pide algo hablando: la pantalla de la app o, si no está abierta, el servicio. */
interface VoiceHands {
    fun pause()
    fun resume()
    fun next()
    fun previous()
    fun play(found: VoiceFinder.Found)
    fun tell(text: String)
    /** Está en ello: buscando. */
    fun busy(text: String) = tell(text)
    /** No se ha encontrado nada con [what]. */
    fun lost(what: String)
}

/**
 * Cómo ha ido. [say]: lo que hay que contestar en voz alta; [show]: lo que basta con enseñar, porque ya se oye; [again]: que
 * siga escuchando, porque le falta algo por saber o no lo ha encontrado; [settled]: la música ya está como tiene que estar,
 * no hay que volver a ponerla; [lost]: lo que no ha encontrado; [then]: lo que queda por hacer después de contestar.
 */
class Reply(val ok: Boolean, val say: String = "", val show: String = "", val again: Boolean = false, val settled: Boolean = false, val lost: String = "", val then: (() -> Unit)? = null)

/** Cumple lo que se pide hablando. */
@OptIn(UnstableApi::class)
class VoiceOrders(private val context: Context, private val db: PlaylistDatabaseHelper, private val finder: VoiceFinder, private val scope: CoroutineScope, private val hands: VoiceHands) {
    private var job: Job? = null
    private var work: Deferred<Reply>? = null
    /** Sonaba algo cuando la han llamado. */
    var playing = false
    /** Lo que se ha dejado a medias, a falta de un nombre o un rato: lo siguiente que diga es eso. */
    private var waiting: Ask? = null
        get() = field?.takeIf { SystemClock.elapsedRealtime() - since < 60_000 }
        set(v) { field = v; since = SystemClock.elapsedRealtime() }
    private var since = 0L
    /** Lo que ha propuesto hacer: si dice que sí, se hace. */
    private var offer: (suspend () -> Reply)? = null
        get() = field?.takeIf { SystemClock.elapsedRealtime() - offered < 60_000 }
        set(v) { field = v; offered = SystemClock.elapsedRealtime() }
    private var offered = 0L
    /** El nombre que ha dicho, de todas las maneras en que el móvil cree haberlo oído. */
    private var names: List<String> = emptyList()
    private var guessed: Pair<String, Deferred<VoiceFinder.Found?>>? = null
    /** Los nombres a secas que no ha encontrado. */
    private var vague = 0
    private val answers = VoiceAnswers(context, db, finder)
    private val player: Player? get() = PlaybackService.live
    private val song: Song? get() = onAir ?: CarQueue.current()

    private var read: Pair<String, List<Voice.Part>>? = null
    /** Todo lo que pide en una frase. */
    private fun parts(said: String): List<Voice.Part> = read?.takeIf { it.first == said }?.second ?: Voice.orders(said, Lang.en).also { read = said to it }

    private fun asks(said: String) = Voice.asks(said, Lang.en)

    /** Con [said] ya se sabe qué hacer, sin esperar a que diga nada más. */
    fun complete(said: String): Boolean = if (offer != null && Voice.plain(said).let { yes.matches(it) || no.matches(it) }) true else waiting == null && parts(said).last().ask.kind !in OPEN

    /** Ha hecho una pausa: ir buscando ya, por si ha terminado. */
    fun guess(said: String) {
        if (guessed?.first == said || waiting != null || said.length < 4) return
        val ask = parts(said).singleOrNull()?.ask?.takeIf { it.kind in PLAYED } ?: return
        guessed?.second?.cancel()
        guessed = said to scope.async { runCatching { finder.find(listOf(said), ask = ask) }.getOrNull()?.also { f -> if (!f.mixed) f.songs.getOrNull(f.from)?.let { AudioCache.ready(context, it) } } }
    }

    fun stop() { job?.cancel(); work?.cancel(); guessed?.second?.cancel() }

    /** Sin asistente: lo que haya que contestar se enseña y, si no se encuentra, se busca escribiendo. */
    fun obey(said: List<String>) = obey(said) { r ->
        if (r.lost.isNotEmpty()) hands.lost(r.lost) else if (r.say.isNotEmpty()) hands.tell(r.say)
        r.then?.invoke()
    }

    /** [said]: lo que el móvil cree haber oído, lo más probable primero. */
    fun obey(said: List<String>, done: (Reply) -> Unit) {
        // Lo primero que cree haber oído no siempre es lo mejor: antes que «ya con Columbia», «pon Columbia»
        fun plays(s: String) = parts(s).let { it.size > 1 || it[0].ask.kind != Kind.FREE } || asks(s)
        val first = (said.firstOrNull()?.takeIf(::plays) ?: said.firstOrNull(::asks) ?: said.firstOrNull())?.trim()?.ifEmpty { null } ?: return done(Reply(false))
        job?.cancel(); work?.cancel()
        job = scope.launch {
            // Aparte: si internet no contesta, no se espera más
            val w = scope.async { answer(first, said) }; work = w
            val r = try { withTimeoutOrNull(20_000) { w.await() } ?: slow.also { w.cancel() } } catch (e: CancellationException) { throw e } catch (e: Exception) {
                android.util.Log.e("Asistente", "al responder", e)
                if (e is IOException || !NoSignal.online(context)) offline else confused
            }
            if (r.show.isNotEmpty() && r.say.isEmpty()) hands.tell(r.show)
            if (r.say.isNotEmpty() && !r.again) last = r.say
            done(r)
        }
    }

    /** Lo que ha dicho, tal como lo ha escrito el móvil. */
    private var heard = ""

    private suspend fun answer(first: String, said: List<String>): Reply {
        heard = first
        val near = offer; offer = null; val left = waiting; waiting = null
        if (near != null) { val t = Voice.plain(first); if (yes.matches(t)) return near(); if (no.matches(t)) return Reply(true, show = tr("Vale")) }
        val whole = if (left == null) null else completed(left, first, said)
        val parts = if (whole != null) listOf(Voice.Part(whole, first)) else parts(first)
        if (whole == null) names = said.flatMap { parts(it) }.map { it.ask }.filter { it.kind == parts[0].ask.kind }.map { it.what }
        if (parts.size == 1) return act(parts[0].ask, first, said)
        // Varias cosas seguidas: «pon Quevedo, sube el volumen y apágate en una hora»
        val all = parts.mapIndexed { i, p ->
            names = listOf(p.ask.what); val before = song?.id
            act(p.ask, p.said, listOf(p.said)).also { r -> if (r.settled && i < parts.lastIndex) repeat(20) { if (song?.id == before) delay(100) } } // «esta» ya es la nueva
        }
        fun sum(texts: List<String>) = texts.filter { it.isNotEmpty() }.joinToString(" ") { if (it.last() in ".?!…") it else "$it." }.removeSuffix(".")
        return Reply(all.all { it.ok }, sum(all.map { it.say }), sum(all.map { it.show }), all.any { it.again }, all.any { it.settled }, all.firstOrNull { it.lost.isNotEmpty() }?.lost.orEmpty(), all.firstNotNullOfOrNull { it.then })
    }

    /** [w] con lo que le faltaba. null si lo que dice es otra cosa. */
    private suspend fun completed(w: Ask, first: String, said: List<String>): Ask? {
        if (w.kind == Kind.TIMER) return Voice.span(first)?.let { Ask(Kind.TIMER, n = it) }
        if (w.kind == Kind.ALARM) return Voice.clock(first)
        val ask = parts(first)[0].ask
        if (ask.kind == Kind.CREATE && w.kind == Kind.ADD) return ask.copy(first = true)
        if (ask.kind == Kind.CANCEL || asks(first)) return null
        if (w.kind == Kind.RENAME && w.what.isNotEmpty()) return Voice.plain(first).replace(reply, "").takeIf { it.isNotEmpty() }?.let { w.copy(by = it) }
        names = said.map { s -> Voice.parse(s, Lang.en, true).let { if (it.kind == Kind.CREATE || it.kind == Kind.PLAYLIST) it.what else Voice.plain(s) }.replace(reply, "") }
        return if (w.kind == Kind.CREATE || ask.kind in PLAYED || names.any { finder.playlist(it, exact = true) != null }) w.copy(what = names.first()) else null
    }

    // ------------------------------------------------------------------ Dejarlo como estaba

    /** Lo que sonaba, para poder volver a ponerlo. null: nada. */
    private class Before(val songs: List<Song>, val index: Int, val at: Long, val shuffle: Boolean, val name: String)
    private fun before(): Before? = player?.takeIf { it.mediaItemCount > 0 }?.let { p -> Before(CarQueue.all(), p.currentMediaItemIndex, p.currentPosition, p.shuffleModeEnabled, PlaybackStore(context).loadSource()) }

    /** Apunta cómo deshacer lo que se acaba de hacer. [music]: ha cambiado lo que sonaba. */
    private fun undoable(music: Boolean = false, how: suspend VoiceOrders.() -> Reply) {
        val u = SystemClock.elapsedRealtime() to how
        undo = u; if (music) undoMusic = u
    }

    private suspend fun undo(music: Boolean): Reply {
        val u = (if (music) undoMusic else undo)?.takeIf { SystemClock.elapsedRealtime() - it.first < 30 * 60_000 }
        // Lo que se haya puesto tocando la pantalla, después de lo último que se le pidió, también se deshace
        if (music && (u == null || LastQueue.since > u.first + 4_000)) LastQueue.back(PlaybackStore(context).loadSource())?.let { w -> PlaybackStore(context).saveSource(w.source); return Reply(true, show = tr("Suena «{0}»", w.name), settled = true) }
        if (u == null) return if (music && player?.hasPreviousMediaItem() == true) { hands.previous(); hands.resume(); settled } else Reply(false, tr("No hay nada que deshacer"))
        if (undo === u) undo = null
        if (undoMusic === u) undoMusic = null
        return u.second(this)
    }

    private fun back(b: Before): Reply {
        val p = player ?: return nothing
        p.shuffleModeEnabled = b.shuffle
        hands.play(VoiceFinder.Found(b.songs, b.name, b.at, from = b.index))
        return Reply(true, show = tr("Suena «{0}»", title(b.songs[b.index])), settled = true)
    }

    private fun missing(what: String) = if (!NoSignal.online(context)) offline else com.example.mussicbrave.YtRest.why()?.let { Reply(false, it) } ?: Reply(false, tr("No he encontrado «{0}». Dilo de otra manera", Voice.written(heard, what)), again = true, lost = what)
    private val offline get() = Reply(false, tr("Sin conexión no puedo buscarlo"))
    private val nothing get() = Reply(false, tr("Ahora no suena nada"))
    private val slow get() = if (!NoSignal.online(context)) offline else Reply(false, tr("Internet va muy lento ahora. Prueba otra vez en un momento"))
    private val confused get() = Reply(false, tr("No te he entendido. Dilo otra vez"), again = true)
    /** Puede que ni le hablaran a él: sin decirlo en voz alta ni volver a escuchar. */
    private val lost get() = Reply(false, show = tr("No te he entendido"))
    private val settled get() = Reply(true, settled = true)
    private fun ask(text: String, yes: suspend () -> Reply): Reply { offer = yes; return Reply(true, text, again = true) }

    /** La canción que dice la radio, mientras se cumple algo sobre ella. */
    private var onAir: Song? = null

    private suspend fun act(a: Ask, first: String, said: List<String>): Reply {
        val s = song?.takeIf { Stations.isOne(it.id) }
        if (a.kind == Kind.LIKE && a.what == "station") {
            if (s == null) return nothing
            return if (Stations.isMine(s.id)) Reply(true, tr("Ya estaba en tus emisoras")) else { Stations.toggle(s.id); Reply(true, tr("Guardada en tus emisoras")) }
        }
        if (a.kind == Kind.LIKE && a.what == "album" && s == null) {
            val on = song ?: return nothing
            val d = withContext(Dispatchers.IO) { com.example.mussicbrave.recommend.YouTubeMusic.about(on) }?.let { Discs.Disc(it.albumId, it.album, on.artist, withContext(Dispatchers.IO) { com.example.mussicbrave.recommend.YouTubeMusic.albumTracks(it.albumId) }.firstOrNull()?.song?.thumbnailUrl ?: on.thumbnailUrl) } ?: return Reply(false, tr("No sé de qué disco es"))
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
        Kind.PAUSE -> { hands.pause(); settled }
        Kind.RESUME -> if ((player?.mediaItemCount ?: 0) == 0) goOn() else { hands.resume(); settled }
        Kind.NEXT -> if ((player?.mediaItemCount ?: 0) == 0) nothing else if (player?.hasNextMediaItem() == false) Reply(false, tr("No hay nada más en la cola")) else { hands.next(); hands.resume(); settled }
        Kind.PREVIOUS -> { hands.previous(); hands.resume(); settled }
        Kind.CANCEL -> Reply(true, show = tr("Vale"))
        Kind.HELP -> Reply(true, tr("Pongo canciones, artistas y playlists, subo el volumen, guardo la que suena, pongo alarmas y respondo a lo que me preguntes. ¿Qué quieres?"), again = true)
        Kind.VOLUME -> volume(a)
        Kind.LIKE -> like(first, said)
        Kind.UNLIKE -> song?.let { s -> if (db.isSongLiked(s.id)) undoable { mark(s, true); Reply(true, tr("Añadida a Tus me gusta")) }; mark(s, false); Reply(true, tr("Eliminada de Tus me gusta")) } ?: nothing
        Kind.HIDE -> if (a.what == "rest") song?.takeIf { !Podcasts.isEpisode(it.id) }?.let { s ->
            val until = Hidden.rest(s); hands.next(); hands.resume()
            undoable { Hidden.show(Hidden.Entry(false, s.id, s.title, s.thumbnailUrl, 0)); Reply(true, tr("Vale, como estaba")) }
            Reply(true, show = com.example.mussicbrave.restLabel(until), settled = true)
        } ?: nothing else song?.let { s ->
            val had = db.isSongLiked(s.id)
            Hidden.hide(s); mark(s, false); hands.next(); hands.resume()
            undoable { Hidden.show(Hidden.Entry(false, s.id, s.title, s.thumbnailUrl, 0)); mark(s, had); Reply(true, tr("Vale, como estaba")) }
            Reply(true, show = tr("Vale, no te recomendaremos esta canción"), settled = true)
        } ?: nothing
        Kind.ADD -> add(a)
        Kind.CREATE -> create(a, first)
        Kind.REMOVE -> if (a.by.isEmpty()) remove(a) else drop(a, first)
        Kind.QUEUE -> queue(a)
        Kind.CLEAR -> CarQueue.clear().let { gone ->
            if (gone.isEmpty()) Reply(true, tr("No hay nada más en la cola")) else { undoable { CarQueue.add(gone); Reply(true, tr("Vale, como estaba")) }; Reply(true, tr("Cola vaciada")) }
        }
        Kind.SHUFFLE -> shuffle(a.n == 1)
        Kind.MOMENT -> moment(a, first)
        Kind.LOOP -> if (a.what == "piece") piece(a.n) else if (a.what == "chorus") choruses(a.by) else if (a.what == "hook") hook() else if (a.what == "whole") { Best.stop(); Reply(true, tr("Desde ahora suenan enteras")) } else player?.takeIf { it.mediaItemCount > 0 }?.let { p ->
            if (a.what == "off") song?.let { Practice.unloop(it.id) }
            val old = p.repeatMode; undoable { player?.repeatMode = old; Reply(true, tr("Vale, como estaba")) }
            p.repeatMode = when (a.what) { "one" -> Player.REPEAT_MODE_ONE; "all" -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF }
            Reply(true, when (a.what) { "one" -> tr("Se repite esta canción"); "all" -> tr("Se repite toda la cola"); else -> tr("Ya no se repite") })
        } ?: nothing
        Kind.TIMER -> timer(a, first)
        Kind.ALARM -> alarm(a, first)
        Kind.WHAT -> when (a.what) {
            "again" -> Reply(true, last.ifEmpty { tr("No he dicho nada") })
            "bio" -> bio(a.by, first)
            else -> answers.also { it.onAir = onAir }.to(a)?.let { Reply(true, it) } ?: nothing
        }
        Kind.UNDO -> undo(a.what == "play")
        Kind.SET -> set(a)
        Kind.FOLLOW -> follow(a, first)
        Kind.DELETE -> delete(a)
        Kind.PIN -> pin(a)
        Kind.RENAME -> rename(a, first)
        Kind.TALK -> chat(a.what)
        Kind.RESTART -> seek { 0 }
        Kind.SEEK -> if (a.what == "chapter") chapter(a.n) ?: act(Ask(if (a.n > 0) Kind.NEXT else Kind.PREVIOUS), first, said) else seek { now -> when (a.what) { "+" -> now + a.n * 1000L; "-" -> now - a.n * 1000L; else -> a.n * 1000L } }
        Kind.SPEED -> if (a.what == "voice") sing(a.n == 1) else if (a.what == "tone") key(a.n) else player?.let { p ->
            val v = (when (a.what) { "+" -> p.playbackParameters.speed + a.n / 100f; "-" -> p.playbackParameters.speed - a.n / 100f; else -> a.n / 100f }).coerceIn(.5f, 3f)
            val old = p.playbackParameters.speed; val talk = Podcasts.isEpisode(song?.id)
            undoable { if (talk) Podcasts.changeSpeed(old) else song?.let { Practice.speed(it.id, old) }; player?.setPlaybackSpeed(old); Reply(true, tr("Vale, como estaba")) }
            if (talk) Podcasts.changeSpeed(v) else song?.let { Practice.speed(it.id, v) }
            p.setPlaybackSpeed(v); Reply(true, show = tr("Velocidad {0}", "%.2f".format(Lang.locale, v).trimEnd('0').trimEnd(',', '.')))
        } ?: nothing
        Kind.EQ -> tones[a.what].let { t ->
            val old = AppEqualizer.state.value
            undoable { if (old.enabled && old.preset in AppEqualizer.PRESETS) AppEqualizer.setPreset(old.preset) else AppEqualizer.setEnabled(old.enabled); Reply(true, tr("Vale, como estaba")) }
            if (t == null) AppEqualizer.setEnabled(false) else AppEqualizer.setPreset(t); Reply(true, show = if (t == null) tr("Ecualizador quitado") else tr("Ecualizador") + ": " + tr(t)) }
        Kind.RADIO -> if (song == null) nothing else if (onAir != null) song!!.let { s -> com.example.mussicbrave.recommend.YouTubeMusic.radio(s.id).map { it.song }.takeIf { it.isNotEmpty() }?.let { start(VoiceFinder.Found(it, tr("Parecidas a {0}", s.title))) } ?: Reply(false, tr("No he encontrado canciones parecidas")) } else before().let { b -> if (CarQueue.radio(context, db)) { if (b != null) undoable(true) { back(b) }; hands.resume(); Reply(true, show = tr("Ahora vienen canciones parecidas"), settled = true) } else Reply(false, tr("No he encontrado canciones parecidas")) }
        Kind.SAME -> song?.let { s -> if (a.what == "version") version(s, a.by) else same(s, a.what == "album") } ?: nothing
        Kind.OTHER -> other(a)
        Kind.DOWNLOAD -> download(a)
        Kind.OPEN -> open(a)
        Kind.OFF -> Reply(true, tr("Vale, dejo de escuchar. Para volver a oírte, enciéndeme en Ajustes"), then = { Assistant.turn(context, false) })
        else -> play(a, first, said)
    }

    // ------------------------------------------------------------------ Hablar

    private fun chat(about: String): Reply = when (about) {
        "morning" -> ask(tr("¡Buenos días! ¿Te pongo tus me gusta?")) { put(Ask(Kind.ANYTHING)) }
        "night" -> if (playing) ask(tr("Buenas noches. ¿Paro la música en media hora?")) { timer(Ask(Kind.TIMER, n = 1800), "") } else ask(tr("Buenas noches. ¿Te pongo música para dormir?")) { put(Ask(Kind.MOOD, if (Lang.en) "sleep" else "para dormir")) }
        "bored" -> ask(tr("Eso se arregla con música. ¿Te pongo algo nuevo?")) { put(Ask(Kind.DISCOVER)) }
        "cant" -> ask(VoiceChat.line(about)) { put(Ask(Kind.ANYTHING)) }
        else -> Reply(true, VoiceChat.line(about), again = about in setOf("hello", "how", "afternoon", "sing", "bad"))
    }

    /** Abre una pantalla de la app. Con la app escondida, Android solo deja si puede ponerse encima de otras. */
    private fun open(a: Ask): Reply {
        if (a.what == "desk") { // en el móvil, la letra flotante
            if (!com.example.mussicbrave.ui.AssistantWindow.allowed(context)) return Reply(false, tr("Enciende la letra flotante en Ajustes: Android tiene que darme permiso"))
            val on = a.by != "off"; com.example.mussicbrave.ui.FloatLyrics.turn(on)
            return Reply(true, if (on) tr("Letra flotante puesta") else tr("Letra flotante quitada"))
        }
        if (!Assistant.visible && !Settings.canDrawOverlays(context)) return Reply(false, tr("Abre la app y te lo enseño"))
        val link = AppShortcuts.OPEN + a.what + if (a.by.isEmpty()) "" else "?q=" + Uri.encode(a.by)
        return if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) Reply(true) else Reply(false, tr("Abre la app y te lo enseño"))
    }

    // ------------------------------------------------------------------ Poner algo

    private suspend fun play(a: Ask, first: String, said: List<String>): Reply {
        if (a.kind == Kind.PODCAST && a.what.isEmpty() && Podcasts.started.isEmpty() && Podcasts.followed.isEmpty()) { waiting = a; return Reply(true, tr("¿Qué pódcast quieres?"), again = true) }
        if (a.kind == Kind.STATION && a.what.isEmpty() && Stations.mine.isEmpty() && Stations.recent.isEmpty()) { waiting = a; return Reply(true, tr("¿Qué emisora quieres?"), again = true) }
        // Una frase larga que no pide nada es de una conversación: ni se busca. Y un nombre a secas tiene que parecerse a lo que sale
        val bare = a.kind == Kind.FREE && !asks(first)
        if (bare && first.split(' ').size > 7) return lost
        suspend fun near(least: Float) = (if (bare) Commands.near(said, least) else null)?.let { act(parts(it)[0].ask, it, listOf(it)) }
        near(.85f)?.let { return it }
        hands.busy(tr("Buscando «{0}»", if (first.length > 30 && a.what.isNotEmpty()) Voice.written(first, a.what) else first))
        val found = finder.owned(said, a) ?: guessed?.takeIf { it.first == first }?.second?.await() ?: finder.find(said, ask = a)
        val like = if (found == null) 0f else likeness(a.what.ifEmpty { first }, found)
        if (like < .6f) near(.72f)?.let { return it }
        if (like < .6f && bare) {
            // Puede que fuera una orden, y que el móvil la haya entendido a la segunda
            said.map { it to parts(it)[0].ask }.firstOrNull { it.second.kind !in PLAYED }?.let { (s, other) -> return act(other, s, listOf(s)) }
            // Manda hacer algo que no se sabe hacer: una canción no viene a cuento
            if (Commands.orders(first)) return confused
        }
        if (found == null || bare && like < .3f) {
            // A la segunda que no pide nada claro, es que no le hablan a él
            return if (bare && vague++ > 0) lost else if (a.what.isEmpty() && a.by.isEmpty()) empty() else missing(a.what.ifEmpty { a.by })
        }
        // Lo que sale tiene poco que ver con lo que ha dicho: mejor preguntar
        if (a.kind == Kind.FREE && (bare && like < .6f || like < .4f && words(a.what).size >= 3)) {
            offer = { start(found) }; val s = found.songs.first()
            return Reply(bare, tr("No encuentro «{0}». ¿Pongo «{1}», de {2}?", Voice.written(first, a.what), title(s), s.artist), again = true, lost = a.what)
        }
        return start(found, a.what)
    }

    /** Sin nada en el reproductor, lo último que sonaba y por donde iba. */
    private suspend fun goOn(): Reply {
        val s = PlaybackStore(context).load()?.takeIf { it.index in it.queue.indices } ?: return put(Ask(Kind.ANYTHING))
        hands.play(VoiceFinder.Found(s.queue, s.source, s.positionMs, from = s.index))
        return Reply(true, show = tr("Suena «{0}»", title(s.queue[s.index])), settled = true)
    }

    /** Lo que se propone o se elige por ti. */
    private suspend fun put(a: Ask): Reply = finder.find(emptyList(), ask = a)?.let { start(it) } ?: empty()
    private fun empty() = if (!NoSignal.online(context)) offline else Reply(false, tr("Ahí no tienes nada todavía. Dime una canción o un artista"), again = true)

    /** [what]: con qué palabras lo ha pedido. */
    private fun start(f: VoiceFinder.Found, what: String = ""): Reply {
        before()?.let { b -> undoable(true) { back(b) } }
        hands.play(f)
        if (f.style.isEmpty() || f.style != style) refused = emptySet()
        chosen = f.songs.first().id; asked = what; more = f.more; style = f.style; refused = refused + f.name
        val one = f.songs.singleOrNull()
        return Reply(true, show = if (Stations.isOne(f.songs[0].id)) tr("Suena «{0}»", f.songs[0].title) else if (one == null) tr("Suena «{0}»", f.name) else tr("Suena «{0}», de {1}", title(one), one.artist), settled = true)
    }

    /** Otra versión de la que suena: en directo, acústica… */
    private suspend fun version(s: Song, kind: String): Reply {
        hands.busy(tr("Buscando otras versiones…"))
        val f = com.example.mussicbrave.recommend.YouTubeMusic.versions(s); val songs = f.only(kind)
        if (songs.isEmpty()) return Reply(false, if (f.failed) com.example.mussicbrave.YtRest.why() ?: tr("Ahora mismo no se puede buscar. Prueba en un rato") else if (kind.isEmpty()) tr("No he encontrado otras versiones") else tr("No he encontrado esa versión"))
        return start(VoiceFinder.Found(songs, tr("Otras versiones de {0}", com.example.mussicbrave.Versions.base(s))))
    }

    /** Lo que hay alrededor de la que suena: su disco o más de quien la canta. */
    private suspend fun same(s: Song, album: Boolean): Reply {
        hands.busy(tr("Buscando…"))
        val f = (if (album) finder.albumOf(s) else finder.by(s))?.takeIf { it.songs.isNotEmpty() } ?: return Reply(false, if (album) tr("No sé de qué disco es") else tr("No he encontrado más canciones suyas"))
        return if (album && f.songs.size < 3) Reply(true, tr("Es un sencillo, no hay más canciones")) else start(f)
    }

    /** No era esa: la siguiente de las que podían ser. */
    private suspend fun other(a: Ask): Reply {
        if (style.isNotEmpty() && CarQueue.all().any { it.id == chosen }) {
            hands.busy(tr("Buscando…"))
            return finder.another(style, refused)?.let { start(it, asked) } ?: Reply(true, tr("¿Cuál quieres entonces?"), again = true)
        }
        if (a.what == "list") return put(Ask(Kind.ANYTHING))
        if (song == null || song?.id != chosen || asked.isEmpty()) return Reply(true, tr("¿Cuál quieres entonces?"), again = true)
        val left = more.ifEmpty { finder.others(asked) }.filter { it.id != chosen }
        val s = left.firstOrNull() ?: return Reply(true, tr("¿Cuál quieres entonces?"), again = true)
        return start(VoiceFinder.Found(listOf(s), s.title, more = left.drop(1)), asked)
    }

    private fun words(t: String) = Voice.plain(t).split(' ').filter { it.length > 2 && it !in small }.map(Voice::sound)

    /** Cuántas de las palabras que ha dicho están en lo que ha salido, de 0 a 1. */
    private fun likeness(said: String, f: VoiceFinder.Found): Float {
        val there = Voice.plain(f.name + " " + f.songs.first().let { it.title + " " + it.artist }).split(' ').map(Voice::sound)
        val words = words(said).ifEmpty { return 1f }
        return words.count { w -> there.any { it == w || w.length > 3 && Voice.alike(it, w) >= .7f } } / words.size.toFloat()
    }

    private suspend fun shuffle(on: Boolean): Reply {
        val p = player
        if (p == null || p.mediaItemCount == 0) return if (on) put(Ask(Kind.ANYTHING, mixed = true)) else nothing
        val old = p.shuffleModeEnabled; undoable { player?.shuffleModeEnabled = old; Reply(true, tr("Vale, como estaba")) }
        p.shuffleModeEnabled = on
        return Reply(true, if (on) tr("Aleatorio puesto") else tr("Aleatorio quitado"))
    }

    private suspend fun queue(a: Ask): Reply {
        val found = finder.find(listOf(a.what)) ?: return missing(a.what)
        if ((player?.mediaItemCount ?: 0) == 0) return start(found, a.what)
        val new = found.songs.take(100); CarQueue.add(new, a.first)
        undoable { // las que se han metido, de atrás adelante
            for (s in new.asReversed()) CarQueue.upcoming().indexOfLast { it.id == s.id }.takeIf { it >= 0 }?.let(CarQueue::remove)
            Reply(true, tr("Quitada de la cola"))
        }
        return Reply(true, if (a.first) tr("Después suena «{0}»", found.name) else tr("«{0}» está en la cola", found.name))
    }

    // ------------------------------------------------------------------ La que suena

    private fun mark(s: Song, on: Boolean) {
        if (db.isSongLiked(s.id) == on) return
        db.setLikedByUser(s, on); PcLink.notifyChanged(); PlaybackEvents.notifyLibraryChanged()
    }

    private suspend fun like(first: String, said: List<String>): Reply {
        // «Me gusta» sin nada sonando es que las quiere oír
        val s = song ?: return if (Voice.parse(first).kind == Kind.LIKED) play(Ask(Kind.LIKED), first, said) else nothing
        val had = db.isSongLiked(s.id); mark(s, true)
        if (!had) undoable { mark(s, false); Reply(true, tr("Eliminada de Tus me gusta")) }
        return Reply(true, if (had) tr("Ya estaba en Tus me gusta") else tr("Añadida a Tus me gusta"))
    }

    private suspend fun add(a: Ask): Reply {
        val s = if (a.by.isEmpty()) song ?: return nothing else finder.find(listOf(a.by))?.songs?.firstOrNull() ?: return missing(a.by)
        val keep = if (a.by.isEmpty()) a else a.copy(what = "")
        if (a.what.isEmpty()) { waiting = keep; return Reply(true, tr("¿A qué playlist?"), again = true) }
        val list = names.firstNotNullOfOrNull { finder.playlist(it, exact = true) } ?: names.firstNotNullOfOrNull { finder.playlist(it) } ?: run {
            waiting = keep; val name = Voice.written(a.what, a.what)
            return ask(tr("No tienes ninguna playlist que se llame «{0}». ¿La creo?", name)) { waiting = null; made(name, s) }
        }
        return put(s, list)
    }

    private fun put(s: Song, list: Playlist): Reply {
        if (db.getSongsForPlaylist(list.id).any { it.id == s.id }) return Reply(true, tr("Ya estaba en «{0}»", list.name))
        db.addSongToPlaylist(list.id, s); PlaybackEvents.notifyLibraryChanged()
        undoable { db.removeSongFromPlaylist(list.id, s.id); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Quitada de «{0}»", list.name)) }
        return Reply(true, tr("Añadida a «{0}»", list.name))
    }

    /** «Quita La Perla de Tecno Gym»: la que se llama [Ask.by], de esa playlist, de los me gusta o de la cola. */
    private suspend fun drop(a: Ask, first: String): Reply {
        if (a.what == "@queue") {
            val all = CarQueue.upcoming(); val at = finder.among(all, a.by)?.let { s -> all.indexOfFirst { it.id == s.id } } ?: return Reply(true, tr("No está en la cola"))
            CarQueue.remove(at); undoable { CarQueue.add(listOf(all[at]), at == 0); Reply(true, tr("Vale, como estaba")) }
            return Reply(true, tr("Quitada de la cola"))
        }
        if (a.what == "@likes") {
            val s = withContext(Dispatchers.IO) { finder.among(db.getLikedSongs(), a.by) } ?: return Reply(true, tr("No está en Tus me gusta"))
            mark(s, false); undoable { mark(s, true); Reply(true, tr("Añadida a Tus me gusta")) }
            return Reply(true, tr("Eliminada de Tus me gusta"))
        }
        val list = names.firstNotNullOfOrNull { finder.playlist(it) } ?: finder.playlist(a.what) ?: return Reply(true, tr("No tienes ninguna playlist que se llame «{0}»", Voice.written(first, a.what)))
        val s = withContext(Dispatchers.IO) { finder.among(db.getSongsForPlaylist(list.id), a.by) } ?: return Reply(true, tr("No está en «{0}»", list.name))
        return take(s, list)
    }

    private fun take(s: Song, list: Playlist): Reply {
        val all = db.getSongsForPlaylist(list.id)
        db.removeSongFromPlaylist(list.id, s.id); PlaybackEvents.notifyLibraryChanged()
        undoable { db.addSongToPlaylist(list.id, s); db.reorderPlaylist(list.id, all); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Añadida a «{0}»", list.name)) } // en su mismo sitio
        return Reply(true, tr("Quitada de «{0}»", list.name))
    }

    /** Sin decir de cuál, de la que está sonando o de la única en la que está. */
    private suspend fun remove(a: Ask): Reply {
        val s = song ?: return nothing
        val all = withContext(Dispatchers.IO) { db.getAllPlaylists().filter { p -> db.getSongsForPlaylist(p.id).any { it.id == s.id } } }
        if (all.isEmpty()) return Reply(true, tr("No está en ninguna playlist"))
        val list = if (a.what.isEmpty()) all.firstOrNull { it.name == PlaybackStore(context).loadSource() } ?: all.singleOrNull() else names.firstNotNullOfOrNull { finder.playlist(it) }
        if (list == null) { waiting = a.copy(what = ""); return Reply(true, tr("¿De qué playlist?"), again = true) }
        if (all.none { it.id == list.id }) return Reply(true, tr("No está en «{0}»", list.name))
        return take(s, list)
    }

    private suspend fun create(a: Ask, first: String): Reply {
        if (a.by == "@queue" || a.by == "@top") {
            val songs = if (a.by == "@queue") CarQueue.all() else withContext(Dispatchers.IO) { com.example.mussicbrave.recommend.TasteEngine.recapOf(0, db.getPlayEvents(0L, 100_000).filter { !it.skipped }).playlist }
            if (songs.size < 2) return Reply(true, if (a.by == "@queue") tr("La cola está vacía") else tr("Aún has escuchado muy poco"))
            val name = if (a.what.isNotEmpty()) Voice.written(first, a.what) else if (a.by == "@queue") tr("Mi cola") else tr("Mis más escuchadas")
            val id = db.createPlaylist(name); db.addSongsToPlaylist(id, songs); PlaybackEvents.notifyLibraryChanged()
            undoable { db.deletePlaylist(id); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Playlist borrada")) }
            return Reply(true, tr("Creada la playlist «{0}» con {1} canciones", name, songs.size))
        }
        if (a.what.isEmpty()) { waiting = a; return Reply(true, tr("¿Cómo la llamo?"), again = true) }
        val name = Voice.written(first, a.what); val s = song.takeIf { a.first }
        finder.playlist(a.what, exact = true)?.let { return if (s != null) put(s, it) else Reply(true, tr("Ya tienes una playlist que se llama «{0}»", it.name)) }
        return made(name, s)
    }

    /** Una playlist nueva, con [s] dentro si la hay. */
    private fun made(name: String, s: Song?): Reply {
        val id = db.createPlaylist(name); if (s != null) db.addSongToPlaylist(id, s)
        PlaybackEvents.notifyLibraryChanged()
        undoable { if (db.getSongsForPlaylist(id).size > 1) Reply(false, tr("Ya tiene más canciones: bórrala tú en la app")) else { db.deletePlaylist(id); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Playlist borrada")) } }
        return Reply(true, tr("Creada la playlist «{0}»", name))
    }

    private fun unknown(what: String) = Reply(false, tr("No tienes ninguna playlist que se llame «{0}»", Voice.written(what, what)), again = true)

    /** Antes de borrarla, lo pregunta. Sin decir cuál, la que está sonando. */
    private suspend fun delete(a: Ask): Reply {
        val playing = PlaybackStore(context).loadSource()
        val list = if (a.what.isEmpty()) db.getAllPlaylists().firstOrNull { it.name == playing } else names.firstNotNullOfOrNull { finder.playlist(it) }
        if (list == null) return if (a.what.isEmpty()) { waiting = a; Reply(true, tr("¿Qué playlist?"), again = true) } else unknown(a.what)
        return ask(tr("¿Borro la playlist «{0}»? Tiene {1}", list.name, songsLabel(list.songsCount))) {
            val songs = db.getSongsForPlaylist(list.id)
            db.toTrash(list.id); db.deletePlaylist(list.id); PlaybackEvents.notifyLibraryChanged()
            undoable { com.example.mussicbrave.Trash.back(list.name, songs); db.addSongsToPlaylist(db.createPlaylist(list.name), songs); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Creada la playlist «{0}»", list.name)) }
            Reply(true, tr("Playlist borrada"))
        }
    }

    /** Fijarla arriba en la biblioteca, o dejar de hacerlo. Sin decir cuál, la que está sonando. */
    private suspend fun pin(a: Ask): Reply {
        val playing = PlaybackStore(context).loadSource()
        val list = if (a.what.isEmpty()) db.getAllPlaylists().firstOrNull { it.name == playing } else names.firstNotNullOfOrNull { finder.playlist(it) }
        if (list == null) return if (a.what.isEmpty()) { waiting = a; Reply(true, tr("¿Qué playlist?"), again = true) } else unknown(a.what)
        val uid = db.uidOf(list.id); val old = com.example.mussicbrave.Pins.has(uid); val on = a.n != 0
        com.example.mussicbrave.Pins.set(uid, on)
        if (old != on) undoable { com.example.mussicbrave.Pins.set(uid, old); Reply(true, tr("Vale, como estaba")) }
        return Reply(true, if (on) tr("«{0}» sale arriba en tu biblioteca", list.name) else tr("«{0}» ya no está fijada", list.name))
    }

    private suspend fun rename(a: Ask, first: String): Reply {
        val playing = PlaybackStore(context).loadSource()
        val list = if (a.what.isEmpty()) db.getAllPlaylists().firstOrNull { it.name == playing } else finder.playlist(a.what)
        if (list == null) return if (a.what.isEmpty()) { waiting = a; Reply(true, tr("¿Qué playlist?"), again = true) } else unknown(a.what)
        if (a.by.isEmpty()) { waiting = a.copy(what = Voice.plain(list.name)); return Reply(true, tr("¿Cómo la llamo?"), again = true) }
        val name = Voice.written(first, a.by)
        db.renamePlaylist(list.id, name); PlaybackEvents.notifyLibraryChanged()
        undoable { db.renamePlaylist(list.id, list.name); PlaybackEvents.notifyLibraryChanged(); Reply(true, tr("Ahora se llama «{0}»", list.name)) }
        return Reply(true, tr("Ahora se llama «{0}»", name))
    }

    /** A un artista (sin decir cuál, al que canta lo que suena) o el pódcast que se está oyendo. */
    private suspend fun follow(a: Ask, first: String): Reply {
        val on = a.n == 1
        fun done(name: String) = Reply(true, if (on) tr("Ahora sigues a {0}", name) else tr("Ya no sigues a {0}", name))
        if (a.first) {
            val show = Podcasts.showOf(song?.id) ?: return Reply(false, tr("Ahora no suena ningún pódcast"))
            if (Podcasts.isFollowed(show.id) != on) { Podcasts.toggle(show); undoable { Podcasts.toggle(show); Reply(true, tr("Vale, como estaba")) } }
            return done(VoiceAnswers.quoted(show.name))
        }
        hands.busy(tr("Buscando…"))
        val (who, id) = finder.who(a.what.ifEmpty { Voice.plain((song ?: return nothing).artist.substringBefore(", ")) }) ?: return if (!NoSignal.online(context)) offline else Reply(false, tr("No sé quién es «{0}»", Voice.written(first, a.what)))
        val all = FollowedArtists(context); val old = all.artists.firstOrNull { it.channelId == id }
        if ((old != null) == on) return Reply(true, if (on) tr("Ya seguías a {0}", who) else tr("No seguías a {0}", who))
        val artist = old ?: FollowedArtist(who, id, runCatching { YouTubeRepository.artist(id)?.avatarUrl }.getOrNull())
        all.toggle(artist); undoable { FollowedArtists(context).toggle(artist); Reply(true, tr("Vale, como estaba")) }
        return done(who)
    }

    /** Un ajuste de la app. Se guarda, y quien lo usa se entera solo. */
    private fun set(a: Ask): Reply {
        val s = context.getSharedPreferences(PlaybackService.SETTINGS_PREFS, Context.MODE_PRIVATE); val on = a.n != 0
        fun <T> change(old: T, new: T, name: String, save: (T) -> Unit): Reply {
            if (new != old) { save(new); undoable { save(old); Reply(true, tr("Vale, como estaba")) } }
            return Reply(true, name)
        }
        fun state(name: String) = name.replaceFirstChar { it.lowercase() }.let { if (on) tr("Activado: {0}", it) else tr("Desactivado: {0}", it) }
        fun flag(key: String, normal: Boolean, name: String) = change(s.getBoolean(key, normal), on, state(name)) { s.edit().putBoolean(key, it).apply() }
        return when (a.what) {
            "auto" -> flag(PlaybackService.KEY_AUTOPLAY, true, tr("Reproducción automática"))
            "private" -> flag(PlaybackService.KEY_PRIVATE_SESSION, false, tr("Sesión privada"))
            "level" -> flag(PlaybackService.KEY_LEVEL_VOLUME, true, tr("Igualar volumen"))
            "silence" -> flag(PlaybackService.KEY_SKIP_SILENCE, true, tr("Saltar silencios"))
            "fade" -> {
                val old = s.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0); val new = if (a.n >= 0) a.n else if (old > 0) old else 5
                change(old, new, state(tr("Fundido entre canciones")) + if (new > 0) ", $new s" else "") { s.edit().putInt(PlaybackService.KEY_CROSSFADE_SECONDS, it).apply() }
            }
            "quality" -> change(s.getInt(PlaybackService.KEY_AUDIO_QUALITY, 2), a.n, tr("Calidad de audio") + ": " + listOf(tr("Baja"), "Normal", tr("Alta"))[a.n]) { s.edit().putInt(PlaybackService.KEY_AUDIO_QUALITY, it).apply() }
            "cover" -> {
                val old = CoverMode.of(s.getString(PlayerController.KEY_COVER, null), true)
                change(old, if (!on) CoverMode.OFF else if (old != CoverMode.OFF) old else CoverMode.CANVAS, state(tr("Portada en movimiento"))) { s.edit().putString(PlayerController.KEY_COVER, it.name).apply() }
            }
            "wifi" -> change(OfflineDownloads.wifiOnly, on, state(tr("Descargar solo con Wi-Fi"))) { OfflineDownloads.wifiOnly = it }
            "talk" -> change(Assistant.talks, on, if (on) tr("Vale, te contesto hablando") else tr("Vale, te contesto sin hablar")) { Assistant.updateTalks(context, it) }
            else -> change(Accent.name, a.by, tr("Color de la app") + ": " + tr(a.by)) { Accent.choose(context, it) }
        }
    }

    /** Quién es [name] (vacío: quien canta lo que suena) y, si no está sonando, que si pone algo suyo. */
    private suspend fun bio(name: String, first: String): Reply {
        val now = if (name.isEmpty()) song ?: return nothing else null
        hands.busy(tr("Buscando…"))
        val (who, id) = finder.who(if (now == null) name else Voice.plain(now.artist.substringBefore(", "))) ?: return if (!NoSignal.online(context)) offline else Reply(false, tr("No sé quién es «{0}»", if (now == null) Voice.written(first, name) else now.artist))
        val text = answers.bio(who, id) ?: return Reply(false, tr("No sé mucho de {0}", who))
        return if (now != null) Reply(true, text) else ask(text + " " + tr("¿Te pongo algo suyo?")) { finder.songsBy(id, who).takeIf { it.songs.isNotEmpty() }?.let { start(it) } ?: empty() }
    }

    /** La que suena o, si dice cuál, una playlist entera. */
    private suspend fun download(a: Ask): Reply {
        val wait = tr("Se descargará cuando tengas Wi-Fi (sin gastar datos)").takeIf { OfflineDownloads.wifiOnly && !OfflineDownloads.isOnWifi() }
        if (a.what.isEmpty()) {
            val s = song ?: return nothing
            if (OfflineDownloads.isDownloaded(s.id)) return Reply(true, tr("Ya la tienes descargada"))
            OfflineDownloads.enqueue(listOf(s)); return Reply(true, wait ?: tr("Descargando…"))
        }
        val list = if (a.what == "@likes") null else finder.playlist(a.what) ?: return unknown(a.what)
        val songs = withContext(Dispatchers.IO) { if (list == null) db.getLikedSongs() else db.getSongsForPlaylist(list.id) }; val left = songs.filterNot { OfflineDownloads.isDownloaded(it.id) }
        val name = list?.name ?: tr("Tus me gusta")
        if (left.isEmpty()) return Reply(true, if (songs.isEmpty()) tr("«{0}» está vacía", name) else tr("Ya la tienes descargada"))
        OfflineDownloads.enqueue(left)
        return Reply(true, wait ?: tr("Descargando «{0}»", name))
    }

    private fun title(s: Song) = VoiceAnswers.title(s)

    /** null: lo que suena no tiene partes, o no quedan más. */
    private suspend fun chapter(by: Int): Reply? {
        val p = player ?: return null; val id = p.currentMediaItem?.mediaId ?: return null
        val at = com.example.mussicbrave.Chapters.jump(com.example.mussicbrave.Chapters.of(id, p.duration.takeIf { it != C.TIME_UNSET } ?: 0), p.currentPosition, by) ?: return null
        return seek { at }
    }

    private fun seek(to: (Long) -> Long): Reply {
        val p = player?.takeIf { it.mediaItemCount > 0 } ?: return nothing
        val end = if (p.duration == C.TIME_UNSET) Long.MAX_VALUE else (p.duration - 1000).coerceAtLeast(0)
        p.seekTo(to(p.currentPosition).coerceIn(0, end)); hands.resume()
        return settled
    }

    // ------------------------------------------------------------------ A su hora

    /** Guarda el segundo por el que va, o pone uno guardado. */
    private suspend fun moment(a: Ask, first: String): Reply {
        if (a.what == "note" || a.what == "unnote" || a.what == "read") {
            val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val was = Notes.of(s.id)
            if (a.what == "read") return Reply(true, was ?: tr("No has apuntado nada de esta canción"))
            if (a.what == "unnote" && was == null) return Reply(true, tr("No has apuntado nada de esta canción"))
            // Lo que ya había apuntado no se pierde
            val now = if (a.what == "unnote") "" else listOfNotNull(was, Voice.written(first, a.by).replaceFirstChar(Char::uppercase)).joinToString(". ")
            if (now.length > Notes.MAX) return Reply(false, tr("Ya no cabe más en la nota de esta canción"))
            Notes.set(s.id, now)
            undoable { Notes.set(s.id, was.orEmpty()); Reply(true, tr("Vale, como estaba")) }
            return Reply(true, if (now.isEmpty()) tr("Nota quitada") else tr("Apuntado"))
        }
        if (a.what == "save") {
            val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val at = player?.currentPosition ?: return nothing
            val m = Moments.add(s, at) ?: return Reply(true, tr("Ese momento ya lo tenías"))
            undoable { Moments.remove(m); Reply(true, tr("Momento quitado")) }
            return Reply(true, tr("Momento guardado"))
        }
        val all = Moments.all()
        val m = (if (a.by.isEmpty()) all.firstOrNull() else finder.among(all.map { it.song }, a.by)?.let { s -> all.first { it.song.id == s.id } }) ?: return Reply(true, if (all.isEmpty()) tr("Todavía no has guardado ningún momento") else tr("No tienes ningún momento de «{0}»", Voice.written(heard, a.by)))
        if (song?.id == m.song.id) player?.seekTo(m.ms) else hands.play(VoiceFinder.Found(listOf(m.song), tr("Tus momentos"), m.ms))
        hands.resume()
        return Reply(true, show = tr("Suena «{0}»", title(m.song)), settled = true)
    }

    /** La voz de quien canta, bajada o como siempre. */
    private fun sing(on: Boolean): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing
        if (Casting.active) return Reply(true, tr("Al enviarla a otro aparato no se le puede bajar la voz"))
        val old = Practice.state.value?.takeIf { it.songId == s.id }?.quiet == true
        if (old != on) { Practice.quiet(s.id, on); undoable { Practice.quiet(s.id, old); Reply(true, tr("Vale, como estaba")) } }
        return Reply(true, if (on) tr("Toda tuya: le he bajado la voz") else tr("Vuelve la voz"))
    }

    /** El tono de la que suena: un semitono más ([by] 1), uno menos (-1) o el suyo (0). */
    private fun key(by: Int): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing
        if (Casting.active) return Reply(true, tr("Al enviarla a otro aparato no se le puede cambiar el tono"))
        val old = Practice.state.value?.takeIf { it.songId == s.id }?.tone ?: 0
        Practice.tone(s.id, if (by == 0) 0 else old + by)
        val now = Practice.state.value?.tone ?: 0
        if (now != old) undoable { Practice.tone(s.id, old); Reply(true, tr("Vale, como estaba")) }
        return Reply(true, show = if (now == 0) tr("En su tono") else if (now > 0) tr("Tono +{0}", now) else tr("Tono −{0}", -now))
    }

    /** Repite los últimos [seconds] de la que suena. */
    private fun piece(seconds: Int): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val at = player?.currentPosition ?: return nothing
        undoable { Practice.unloop(s.id); Reply(true, tr("Ya no se repite")) }
        Practice.loop(s.id, at - seconds * 1000L, at)
        return Reply(true, show = tr("Se repite este trozo"), settled = true)
    }

    /** Al estribillo de la que suena. */
    private suspend fun hook(): Reply {
        val s = song?.takeIf { !Podcasts.isEpisode(it.id) } ?: return nothing; val p = player ?: return nothing; val was = p.currentPosition
        val at = Best.where(s, p.duration.coerceAtLeast(0))
        if (song?.id != s.id) return Reply(true)
        undoable { if (song?.id == s.id) player?.seekTo(was); Reply(true, tr("Vale, como estaba")) }
        p.seekTo(at); p.play()
        return Reply(true, show = tr("Por el estribillo"), settled = true)
    }

    /** «Solo los estribillos» de una playlist tuya, de tus me gusta o, sin decir cuál, de lo que está sonando. */
    private suspend fun choruses(what: String): Reply {
        if (Jam.active || Casting.active) return Reply(false, tr("En un Jam o en otro altavoz las canciones suenan enteras"))
        val store = PlaybackStore(context); val list = if (what.isEmpty() || what == "@likes") null else finder.playlist(what) ?: return unknown(what)
        val songs = (if (list != null) withContext(Dispatchers.IO) { db.getSongsForPlaylist(list.id) } else if (what == "@likes") withContext(Dispatchers.IO) { db.getLikedSongs() } else CarQueue.all().drop(player?.currentMediaItemIndex?.coerceAtLeast(0) ?: 0)).filter { !Podcasts.isEpisode(it.id) }
        if (songs.isEmpty()) return if (what.isEmpty()) nothing else Reply(false, tr("La playlist está vacía"))
        val p = player ?: return nothing; val name = list?.name ?: if (what == "@likes") tr("Tus me gusta") else store.loadSource()
        kotlinx.coroutines.withTimeoutOrNull(2_500) { Best.find(songs[0]) }
        LastQueue.leaving(songs, store.loadSource()); store.saveSource(name)
        undoable(music = true) { Best.stop(); LastQueue.back(PlaybackStore(context).loadSource())?.let { store.saveSource(it.source) }; Reply(true, tr("Vale, como estaba")) }
        Best.start(songs); p.setMediaItems(songs.map { it.toMediaItem().onlyBest() }, 0, Best.cut(songs[0].id, 0)?.from ?: 0); p.prepare(); p.play()
        return Reply(true, tr("Suena solo el estribillo de cada canción"))
    }

    private fun undoTimer() = SleepTimer.state.value.let { old ->
        undoable {
            when (old) { is SleepTimer.State.At -> SleepTimer.setAt(maxOf(old.endsAtMs, System.currentTimeMillis() + 60_000)); SleepTimer.State.EndOfSong -> SleepTimer.setEndOfSong(); is SleepTimer.State.Songs -> SleepTimer.setSongs(old.left); is SleepTimer.State.Chapter -> SleepTimer.setChapter(old.songId, player?.currentPosition ?: 0); SleepTimer.State.Off -> SleepTimer.cancel() }
            Reply(true, if (old == SleepTimer.State.Off) tr("Temporizador quitado") else tr("Vale, como estaba"))
        }
    }

    private suspend fun timer(a: Ask, first: String): Reply = when (a.what) {
        "off" -> { val had = SleepTimer.state.value != SleepTimer.State.Off; if (had) undoTimer(); SleepTimer.cancel(); Reply(true, if (had) tr("Temporizador quitado") else tr("No hay ningún temporizador puesto")) }
        "songs" -> { undoTimer(); SleepTimer.setSongs(a.n); Reply(true, if (a.n < 2) tr("La música se para al acabar esta canción") else tr("La música se para cuando acaben {0} canciones", a.n)) }
        "chapter" -> {
            undoTimer()
            player?.let { p -> p.currentMediaItem?.mediaId?.let { id -> com.example.mussicbrave.Chapters.of(id, p.duration.takeIf { it != C.TIME_UNSET } ?: 0); SleepTimer.setChapter(id, p.currentPosition) } } ?: SleepTimer.setEndOfSong()
            Reply(true, if (SleepTimer.state.value is SleepTimer.State.Chapter) tr("Se parará al acabar este capítulo") else tr("Se parará al acabar el episodio"))
        }
        "end" -> { undoTimer(); SleepTimer.setEndOfSong(); Reply(true, tr("La música se para al acabar esta canción")) }
        "left" -> when (val s = SleepTimer.state.value) {
            is SleepTimer.State.At -> Reply(true, tr("La música se para en {0}", VoiceAnswers.lasts(((s.endsAtMs - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1) * 60)))
            SleepTimer.State.EndOfSong -> Reply(true, tr("La música se para al acabar esta canción"))
            is SleepTimer.State.Chapter -> Reply(true, tr("Se parará al acabar este capítulo"))
            is SleepTimer.State.Songs -> Reply(true, tr("La música se para cuando acaben {0} canciones", s.left))
            // «¿Cuánto queda?» sin temporizador es de la canción
            else -> if (Regex("tempori|timer|apag|par[ae]").containsMatchIn(Voice.plain(first))) Reply(true, tr("No hay ningún temporizador puesto")) else answers.to(a.copy(kind = Kind.WHAT))?.let { Reply(true, it) } ?: nothing
        }
        "at" -> { undoTimer(); val at = Until.next(a.n, a.last); SleepTimer.setAt(at); Reply(true, Until.told(at)) }
        "ask" -> { waiting = a; Reply(true, tr("¿De cuánto tiempo?"), again = true) }
        "more" -> {
            val left = ((SleepTimer.state.value as? SleepTimer.State.At)?.endsAtMs ?: System.currentTimeMillis()) - System.currentTimeMillis()
            val m = ((left / 1000 + a.n) / 60f).roundToInt().coerceIn(1, 24 * 60)
            undoTimer(); SleepTimer.setMinutes(m); Reply(true, tr("La música se para en {0}", VoiceAnswers.lasts(m * 60L)))
        }
        else -> { val m = (a.n / 60f).roundToInt().coerceIn(1, 24 * 60); undoTimer(); SleepTimer.setMinutes(m); Reply(true, tr("La música se para en {0}", VoiceAnswers.lasts(m * 60L))) }
    }

    /** «A las 5», sin decir si de la mañana o de la tarde: la que llegue antes. Para despertar, de la mañana, si no es una siesta. */
    private fun sooner(at: Int, now: Int, waking: Boolean): Int {
        fun left(t: Int) = (t - now + 24 * 60 - 1) % (24 * 60)
        val late = (at + 12 * 60) % (24 * 60)
        return if (left(late) < left(at) && (!waking || left(late) < 4 * 60)) late else at
    }

    private suspend fun alarm(a: Ask, first: String): Reply {
        if (a.what == "ask") { waiting = a; return Reply(true, tr("¿A qué hora?"), again = true) }
        if (a.what == "off") {
            val on = MusicAlarm.all(context).filter { MusicAlarm.nextTrigger(it) != null }
            val gone = if (every.containsMatchIn(Voice.plain(first))) on else listOfNotNull(MusicAlarm.next(context)?.first)
            if (gone.isEmpty()) return Reply(true, tr("No tienes ninguna alarma puesta"))
            val at = MusicAlarm.nextTrigger(gone[0])!!; gone.forEach { MusicAlarm.setEnabled(context, it.id, false) }
            undoable { gone.forEach { MusicAlarm.upsert(context, it) }; AlarmWidgetUpdater.update(context); Reply(true, tr("Vale, como estaba")) }
            return Reply(true, if (gone.size > 1) tr("Alarmas quitadas") else tr("Quitada la alarma de {0}", answers.day(at)))
        }
        val now = Calendar.getInstance(); val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
        val at = when {
            a.what == "in" -> (minute + (a.n + 59) / 60) % (24 * 60)
            a.last || a.first || a.what.isNotEmpty() || a.n >= 13 * 60 || a.n < 60 -> a.n
            else -> sooner(a.n, minute, wake.containsMatchIn(Voice.plain(first)))
        }
        val days = when (a.what) { "daily" -> (1..7).toSet(); "weekdays" -> (Calendar.MONDAY..Calendar.FRIDAY).toSet(); "weekend" -> setOf(Calendar.SATURDAY, Calendar.SUNDAY); else -> emptySet() }
        val music = if (a.by.isEmpty()) null else finder.find(listOf(a.by)) ?: return missing(a.by)
        val new = MusicAlarm.Alarm(hour = at / 60, minute = at % 60, days = days).let { n ->
            if (music == null) n else if (music.list != 0L) n.copy(kind = "playlist", playlistId = music.list, title = music.name) else if (Stations.isOne(music.songs[0].id)) n.copy(kind = "songs", songs = music.songs.take(1), title = music.songs[0].title) else n.copy(kind = "songs", songs = music.songs.take(50), title = music.name)
        }
        // «Mañana a las 9» dicho a las 8 no es dentro de una hora
        val saved = MusicAlarm.upsert(context, if (!a.first || at <= minute) new else new.copy(dateMs = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis))
        AlarmWidgetUpdater.update(context)
        undoable { MusicAlarm.delete(context, saved.id); AlarmWidgetUpdater.update(context); Reply(true, tr("Alarma quitada")) }
        val next = MusicAlarm.nextTrigger(saved) ?: return Reply(false, tr("No he podido poner la alarma"))
        val set = when (a.what) { "daily" -> tr("Alarma puesta todos los días a {0}", answers.clock(next)); "weekdays" -> tr("Alarma puesta de lunes a viernes a {0}", answers.clock(next)); "weekend" -> tr("Alarma puesta los fines de semana a {0}", answers.clock(next)); else -> tr("Alarma puesta para {0}", answers.day(next)) }
        return Reply(true, if (music == null) set else tr("{0}, con «{1}»", set, saved.title))
    }

    private fun volume(a: Ask): Reply {
        val am = context.getSystemService(AudioManager::class.java); val top = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC); val cast = Casting.active
        val step = am.getStreamVolume(AudioManager.STREAM_MUSIC); val now = if (cast) Casting.volume.value else step / top.toFloat()
        val to = (when (a.what) { "+" -> now + a.n / 100f; "-" -> now - a.n / 100f; "on" -> if (now > 0) now else loud; else -> a.n / 100f }).coerceIn(0f, 1f)
        if (now > 0) loud = now
        undoable { if (cast) Casting.changeVolume(now) else runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0) }; Reply(true, show = tr("Volumen al {0} %", (now * 100).roundToInt())) }
        if (cast) Casting.changeVolume(to) else {
            var s = (to * top).roundToInt()
            if (a.what == "+") s = maxOf(s, step + 1) else if (a.what == "-") s = minOf(s, step - 1)
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, s.coerceIn(0, top), 0) }
        }
        return Reply(true, show = if (to == 0f) tr("Sin volumen") else if (a.what == "+" && now >= 1f) tr("Ya está al máximo") else tr("Volumen al {0} %", (to * 100).roundToInt()))
    }

    private companion object {
        /** «A la de Verano», «se llama Verano»: el nombre es «Verano». */
        val reply = Regex("^(?:(?:pues|mejor|en|a) )?(?:a la playlist|a la lista|en la playlist|la playlist|de la|a la de|la de|a la|en la|a|en|la|to my|to the|to|the|se llama|que se llame|llamala|ponle|called|call it|name it) (?=\\S)")
        /** Con esto puede faltar algo por decir: el nombre de lo que quiere. */
        val PLAYED = setOf(Kind.PLAYLIST, Kind.ALBUM, Kind.ARTIST, Kind.FROM, Kind.MOOD, Kind.SONG, Kind.FREE)
        /** Lo que con la radio no tiene sentido. */
        val LIVE = setOf(Kind.SPEED, Kind.SEEK, Kind.RESTART, Kind.LOOP, Kind.HIDE, Kind.MOMENT)
        val ABOUT = setOf("", "who", "album", "writer", "producer", "year", "liked", "kept", "where", "first", "last", "prev")
        val OPEN = PLAYED + setOf(Kind.PODCAST, Kind.STATION, Kind.CREATE, Kind.ADD, Kind.REMOVE, Kind.QUEUE, Kind.ANYTHING, Kind.LIKED, Kind.LIKE, Kind.TIMER, Kind.ALARM, Kind.OPEN, Kind.DOWNLOAD, Kind.TALK, Kind.DISCOVER, Kind.CANCEL, Kind.FOLLOW, Kind.DELETE, Kind.RENAME, Kind.PIN)
        val small = setOf("los", "las", "una", "uno", "del", "con", "por", "que", "the", "and", "for", "cancion", "song")
        val yes = Regex("(?:(?:si|vale|claro|venga|ok|okay|esa|ese|ponla|ponlo|pon esa|pon|eso|correcto|perfecto|dale|hazlo|creala|borrala|eliminala|delete it|por supuesto|bueno|yes|yeah|yep|sure|play it|do it|that one|go ahead|please|por favor|gracias) ?)+")
        val no = Regex("(?:(?:no|nah|nope|que va|mejor no|ahora no|no thanks|no thank you|gracias|thanks|not now) ?)+")
        val every = Regex("\\b(?:tod[ao]s|all|alarmas|alarms)\\b")
        val wake = Regex("\\b(?:despi?erta|levanta|wake)")
        val tones = mapOf("graves" to "Graves", "potentes" to "Graves potentes", "agudos" to "Agudos", "voz" to "Voz", "pop" to "Pop", "rock" to "Rock", "regueton" to "Reggaeton", "electronica" to "Electrónica", "acustico" to "Acústico", "noche" to "Noche")
        /** El volumen que había antes de quitarlo. */
        var loud = .4f
        /** Cómo dejar como estaba lo último que ha hecho, y lo último que ha puesto, y cuándo fue. */
        var undo: Pair<Long, suspend VoiceOrders.() -> Reply>? = null
        var undoMusic: Pair<Long, suspend VoiceOrders.() -> Reply>? = null
        /** Lo último que ha contestado, por si no se ha oído. */
        var last = ""
        /** La última que ha puesto, con qué palabras se le pidió y las otras que podían ser. */
        var chosen = ""; var asked = ""; var more: List<Song> = emptyList()
        /** De qué estilo es la lista que ha puesto y cuáles ha puesto ya. */
        var style = ""; var refused: Set<String> = emptySet()
    }
}
