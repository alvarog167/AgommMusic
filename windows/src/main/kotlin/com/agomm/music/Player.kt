package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.agomm.music.ui.Nav
import javafx.application.Platform
import javafx.scene.media.Media
import javafx.scene.media.MediaPlayer
import javafx.util.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.prefs.Preferences

/**
 * Reproductor del PC: la misma fuente que en el móvil (YouTube vía NewPipe, sin anuncios).
 * Cada canción se baja a la caché (M4A, ~4 MB, menos de un segundo) y se reproduce desde ahí,
 * así adelantar es instantáneo y la siguiente ya está lista antes de que acabe la actual.
 */
object Player {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val prefs = Preferences.userRoot().node("agommmusic")

    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var index by mutableStateOf(-1)
        private set
    val current: Song? get() = queue.getOrNull(index)
    var isPlaying by mutableStateOf(false)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var queueSource by mutableStateOf("")
        private set
    var volume by mutableStateOf(prefs.getFloat("volume", 0.7f))
        private set
    var muted by mutableStateOf(false)
        private set
    /** Videoclip cuyo audio suena en lugar del de [current] (los que duran distinto que la canción), o null. */
    var clip by mutableStateOf<String?>(null)
        private set
    /** Se está viendo el videoclip: las canciones que entren suenan ya con el audio del suyo. */
    @Volatile var videoShown = false
    /**
     * El milisegundo que suena ahora mismo: [positionMs] solo se renueva cinco veces por segundo. Medido
     * contra el sonido que sale, va clavado (5-15 ms).
     */
    val preciseMs: Double get() = player?.takeIf { !isLoading }?.currentTime?.toMillis() ?: positionMs.toDouble()
    /** Lo que hay puesto (el reproductor, de qué es el audio y su archivo), cuando ya está listo. */
    fun playing(): Triple<Any, String, File>? {
        val p = player?.takeIf { !isLoading } ?: return null
        if (Stations.isOne(current?.id)) return Triple(p, current!!.id, File(""))
        return Triple(p, heard ?: return null, runCatching { File(java.net.URI(p.media.source)) }.getOrNull() ?: return null)
    }
    /** Lo que suena de verdad. */
    private val heard: String? get() = clip ?: current?.id

    enum class Repeat { OFF, ALL, ONE }
    /** Repetir: nada, la cola entera o la que suena. */
    var repeat by mutableStateOf(runCatching { Repeat.valueOf(prefs.get("repeat", "OFF")) }.getOrDefault(Repeat.OFF))
        private set

    /** Sin internet, esperando a que vuelva para seguir con la misma canción. */
    var waiting by mutableStateOf(false)
        private set

    /** Lo que ya ha sonado de esta cola, para que el aleatorio no se deje nada ni lo repita. */
    private val heardIds = HashSet<String>()

    private var player: MediaPlayer? = null
    private var loadJob: Job? = null
    private var originalOrder: List<Song> = emptyList()
    private val resolving = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<File>>()

    fun init() {
        com.agomm.music.ui.LyricsSize.start(prefs.getFloat("lyrics_scale", 1f)) { prefs.putFloat("lyrics_scale", it) }
        KeepNew.init(File(AppDirs.data, "keep.json"))
        NewDiscs.init(File(AppDirs.data, "discs.json"))
        Origins.init(File(AppDirs.data, "origins.json"))
        LongMixes.init(File(AppDirs.data, "mixes.json"))
        Chapters.init(File(AppDirs.data, "chapters.json")); Chapters.describe = VideoStreams::about
        Podcasts.init(File(AppDirs.data, "podcasts.json"))
        // JavaFX lee MP3 y lo que se emite a trozos; el AAC suelto, no
        Stations.plays = { codec, hls -> hls || codec.startsWith("MP3") }
        HomeRows.init(File(AppDirs.data, "home.txt"))
        Stations.init(File(AppDirs.data, "radio.json"))
        Extras.init(File(AppDirs.data, "extras.json"), { Account.email != null && !Account.mustChange }) { Account.post("/acc/x", it, auth = true) }
        Names.init(File(AppDirs.data, "names.json"), { Account.email != null && !Account.mustChange }) { path, body -> Account.post(path, body, auth = true) }
        Friends.init(File(AppDirs.data, "friends.json"), { Account.email != null && !Account.mustChange }) { path, body -> Account.post(path, body, auth = true) }
        Podcasts.share()
        NewPipe.init(NewPipeDownloader.instance, Localization("es", "ES"), ContentCountry("ES"))
        runCatching { Platform.startup {} }
        Platform.setImplicitExit(false)
        // Posición en pantalla
        scope.launch {
            var step = 200L
            while (true) {
                player?.let { p ->
                    positionMs = p.currentTime.toMillis().toLong().coerceAtLeast(0)
                    val d = p.totalDuration
                    if (d != null && !d.isUnknown && !d.isIndefinite) durationMs = d.toMillis().toLong()
                    if (isPlaying && !isLoading) { listenedMs += step; listenedOf = durationMs }
                    repeatPiece(p)
                    maybeCrossfade()
                    skipEdges(p)
                    makeReady()
                }
                step = if (Practice.looping) 40 else 200 // repitiendo un trozo, que vuelva en su sitio
                delay(step)
            }
        }
        scope.launch { Equalizer.watch() }
        RadioTitles.watch(scope)
        scope.launch { Practice.state.collect { player?.let(::tempo) } }
        // Guardar por dónde vas cada pocos segundos
        scope.launch {
            while (true) {
                delay(5000)
                if (current != null) {
                    prefs.putLong("pos", positionMs)
                    if (isPlaying && !isLoading) current?.let { remember(it.id, positionMs, durationMs); if (it.id == heard) Lengths.note(it.id, durationMs) }
                    if (durationMs > 0) prefs.putLong("dur", durationMs)
                    // La cola tal y como está, también si solo la has cambiado tú
                    if (queue !== savedQueue || index != savedIndex) saveSession()
                }
            }
        }
        restoreSession()
        trimCache()
    }

    // ------------------------------------------------------------------ Control

    /** Lo que has metido tú en la cola: al poner otra lista se ofrece recuperar lo que no llegó a sonar. */
    private val queuedByHand = HashSet<String>()

    /** Lo que sonaba antes de poner otra cosa, para volver a ello por donde iba. */
    class Was(val queue: List<Song>, val order: List<Song>, val index: Int, val ms: Long, val source: String, val shuffle: Boolean) {
        val song get() = queue[index]
        val name get() = source.ifBlank { song.title }
    }

    var was by mutableStateOf<Was?>(null)
        private set
    private var wasSince = 0L

    private fun leaving(coming: List<Song>) {
        val now = System.currentTimeMillis()
        // Yendo de una canción a otra en poco rato, lo que se quiere recuperar sigue siendo lo primero
        val brief = was != null && now - wasSince < 60_000
        wasSince = now
        if (brief || Jam.active || index !in queue.indices) return
        // Una canción suelta recién puesta no cuenta, aunque la app ya le haya puesto parecidas detrás
        if (index == 0 && positionMs < 30_000 && queue.drop(1).all { it.id in autoAdded }) return
        if (originalOrder.size == coming.size && originalOrder.map { it.id } == coming.map { it.id }) return
        was = Was(queue, originalOrder, index, positionMs, queueSource, shuffle)
    }

    /** Vuelve a lo de antes; lo que suena ahora pasa a ser lo de antes. */
    fun playBefore(): Was? {
        val w = was ?: return null
        Best.stop()
        was = null; wasSince = 0
        leaving(w.order); wasSince = 0
        queuedByHand.clear()
        resumeAt = w.ms
        originalOrder = w.order; queueSource = w.source; shuffle = w.shuffle
        smartJob?.cancel(); smartIds = emptySet(); heardIds.clear()
        if (!w.shuffle) smartShuffle = false
        queue = w.queue; index = w.index
        load(autoPlay = true)
        return w
    }

    /** «Solo los estribillos» de [songs]. Se espera un poco a saber dónde está el primero, para empezar ya por él. */
    fun playBest(songs: List<Song>, source: String) {
        if (songs.isEmpty()) return
        val before = queue
        scope.launch {
            kotlinx.coroutines.withTimeoutOrNull(2_500) { Best.find(songs[0]) }
            if (queue === before) play(songs, source = source, best = true) // si no, mientras tanto ha puesto otra cosa
        }
    }

    fun play(songs: List<Song>, start: Int = 0, source: String = "", shuffled: Boolean = false, startMs: Long = 0, best: Boolean = false) {
        if (songs.isEmpty()) return
        if (best) Best.start(songs) else Best.stop()
        leaving(songs)
        val lost = if (queuedByHand.isEmpty() || Jam.active) emptyList()
        else songs.mapTo(HashSet()) { it.id }.let { new -> queue.drop(index + 1).filter { it.id in queuedByHand && it.id !in new }.distinctBy { it.id } }
        queuedByHand.clear()
        resumeAt = startMs.coerceAtLeast(0)
        originalOrder = songs
        queueSource = source
        shuffle = shuffled
        smartJob?.cancel()
        smartIds = emptySet()
        heardIds.clear()
        if (!shuffled) smartShuffle = false
        if (shuffled) {
            val first = songs[start.coerceIn(songs.indices)]
            queue = listOf(first) + Shuffle.songs(songs - first, first)
            index = 0
        } else {
            queue = songs
            index = start.coerceIn(songs.indices)
        }
        load(autoPlay = true)
        if (smartShuffle) addSmartSongs()
        if (lost.isNotEmpty()) Nav.offer(tr("Tenías {0} en la cola", if (lost.size == 1) tr("1 canción") else tr("{0} canciones", lost.size)), tr("Recuperar")) { playNext(lost) }
    }

    /** Pone un episodio y, detrás, los que salieron después. Sigue por donde lo dejaste. */
    fun playEpisode(list: List<Episode>, chosen: Episode, show: Podcast?) {
        val q = episodesFrom(list, chosen)
        Podcasts.know(q, show)
        play(q.map { it.song }, 0, show?.name ?: tr("Pódcasts"))
    }

    /** Pone una emisora; las demás de la lista quedan detrás: «siguiente» es cambiar de emisora. */
    fun playStation(list: List<Station>, chosen: Station) {
        if (Jam.active) return Nav.toast(tr("En un Jam no se puede poner la radio"))
        val at = list.indexOf(chosen); val q = if (at < 0) listOf(chosen) else list.drop((at - 20).coerceAtLeast(0)).take(60)
        Stations.know(q)
        play(q.map { it.song }, q.indexOf(chosen), tr("Radio en directo"))
    }

    private var pausedAt = 0L

    fun toggle() {
        if (waiting) { // sin internet: ya no se espera
            loadJob?.cancel()
            waiting = false; isLoading = false; isPlaying = false
            return
        }
        val p = player
        if (p == null) {
            if (current != null) load(autoPlay = true)
            return
        }
        if (Stations.isOne(current?.id)) {
            // Tras un rato en pausa lo guardado ya es viejo: se vuelve al directo
            if (isPlaying) pausedAt = System.currentTimeMillis() else if (System.currentTimeMillis() - pausedAt > 8_000) return load(autoPlay = true)
        }
        if (isPlaying) { fx { p.pause() }; current?.let { remember(it.id, positionMs, durationMs); if (Podcasts.isEpisode(it.id)) Extras.soon() } } else fx { p.play() }
        isPlaying = !isPlaying
    }

    fun next() {
        val to = nextIndex()
        if (to >= 0) {
            if (startReady(to)) return
            index = to
            load(autoPlay = true)
        } else if (!Stations.isOne(current?.id)) {
            autoplayRadio()
        }
    }

    /** La que viene después (repitiendo la cola, tras la última va la primera), o -1. */
    private fun nextIndex(): Int = when {
        index < queue.lastIndex -> index + 1
        repeat == Repeat.ALL && queue.isNotEmpty() -> 0
        else -> -1
    }

    /** Botón de repetir: apagado → toda la cola → solo esta → apagado. */
    fun cycleRepeat() {
        repeat = Repeat.entries[(repeat.ordinal + 1) % Repeat.entries.size]
        prefs.put("repeat", repeat.name)
        // Repetir la cola es repetir lo tuyo: fuera lo que se había añadido solo y aún no ha sonado
        if (repeat == Repeat.ALL && index >= 0 && current?.id !in autoAdded) queue = queue.take(index + 1) + queue.drop(index + 1).filter { it.id !in autoAdded }
        if (current != null) prefetch()
    }

    fun previous() {
        if (Stations.isOne(current?.id)) {
            if (index > 0) { index--; load(autoPlay = true) }
        } else if (positionMs > 3000 || index <= 0) {
            seek(0)
        } else {
            index--
            load(autoPlay = true)
        }
    }

    /** [tell]: avisar al Chromecast, si suena en uno. */
    fun seek(ms: Long, tell: Boolean = true) {
        positionMs = ms
        if (tell) Casting.moved(ms)
        val p = player
        // Si aún está cargando, empieza directamente ahí en cuanto esté lista
        if (p == null || isLoading) resumeAt = ms
        p?.let { fx { it.seek(Duration.millis(ms.toDouble())) } }
    }

    fun jumpTo(i: Int) {
        if (i in queue.indices) {
            index = i
            load(autoPlay = true)
        }
    }

    fun changeVolume(v: Float) {
        if (Casting.active) return Casting.changeVolume(v)
        volume = v.coerceIn(0f, 1f)
        muted = false
        prefs.putFloat("volume", volume)
        applyVolume()
    }

    fun toggleMute() {
        muted = !muted
        applyVolume()
    }

    // ------------------------------------------------------------------ Aleatorio inteligente

    /** Aleatorio inteligente (como en el móvil): mete en la cola canciones recomendadas parecidas. */
    var smartShuffle by mutableStateOf(false)
        private set
    /** Canciones que ha añadido el aleatorio inteligente (en la cola salen con ✨). */
    var smartIds by mutableStateOf<Set<String>>(emptySet())
        private set
    private var smartJob: Job? = null

    /** Botón de aleatorio: apagado → aleatorio → aleatorio inteligente → apagado. */
    fun cycleShuffle() {
        when {
            !shuffle -> toggleShuffle()
            !smartShuffle -> { smartShuffle = true; addSmartSongs() }
            else -> { disableSmartShuffle(); toggleShuffle() }
        }
    }

    private fun addSmartSongs() {
        val base = queue.filter { it.id !in smartIds }
        if (base.isEmpty()) return
        smartJob?.cancel()
        smartJob = scope.launch {
            val count = (base.size / 3).coerceIn(3, 30)
            // Radios de varias canciones de la cola, para que se parezcan a toda la lista y no a una sola
            val extra = runCatching { Recommender.similarTo(base, count) }.getOrDefault(emptyList())
            if (!smartShuffle || extra.isEmpty()) return@launch
            smartIds = smartIds + extra.map { it.id }
            // Se reparten al azar entre las que quedan por sonar
            val upcoming = queue.drop(index + 1).toMutableList()
            extra.forEach { upcoming.add(kotlin.random.Random.nextInt(upcoming.size + 1), it) }
            queue = queue.take(index + 1) + upcoming
            prefetch()
        }
    }

    private fun disableSmartShuffle() {
        smartShuffle = false
        smartJob?.cancel()
        val ids = smartIds
        smartIds = emptySet()
        val cur = current
        val kept = queue.filterIndexed { i, s -> i == index || s.id !in ids }
        queue = kept
        index = kept.indexOfFirst { it === cur }.coerceAtLeast(0)
    }

    fun toggleShuffle() {
        val cur = current ?: return
        shuffle = !shuffle
        if (shuffle) originalOrder = queue
        val (q, at) = if (shuffle) QueueRules.shuffled(queue, index, heardIds + cur.id) else QueueRules.unshuffled(queue, index, originalOrder, autoAdded)
        queue = q
        index = at
        prefetch()
    }

    fun playNext(song: Song) = playNext(listOf(song))

    fun playNext(songs: List<Song>) {
        if (songs.isEmpty()) return
        if (current == null) return play(songs)
        autoAdded -= songs.map { it.id }.toSet() // ahora las has elegido tú
        queuedByHand += songs.map { it.id }
        queue = QueueRules.next(queue, index, songs)
        prefetch()
    }

    fun addToQueue(song: Song) = addToQueue(listOf(song))

    fun addToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        if (current == null) return play(songs)
        autoAdded -= songs.map { it.id }.toSet()
        queuedByHand += songs.map { it.id }
        queue = queue + songs
    }

    private var jamIds = emptySet<String>()

    /** La lista del Jam, en su orden, va justo detrás de lo que suena; lo que ya tenías en la cola queda después. */
    fun jam(songs: List<Song>?) {
        if (songs == null) { jamIds = emptySet(); return } // ha terminado: lo que haya en la cola sigue
        val want = songs.mapTo(HashSet()) { it.id }
        if (current == null) {
            if (songs.isNotEmpty()) { jamIds = want; play(songs, source = "Jam") }
            return
        }
        if (shuffle) { smartJob?.cancel(); smartShuffle = false; smartIds = emptySet(); shuffle = false } // con aleatorio, los votos no valdrían
        repeat = Repeat.OFF
        queue = queue.take(index + 1) + songs + queue.drop(index + 1).filter { it.id !in jamIds && it.id !in want }
        jamIds = want
        prefetch()
    }

    /** Mover una canción de la cola (arrastrando). */
    fun moveInQueue(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == index || to <= index) return
        queue = queue.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    fun removeFromQueue(i: Int) {
        if (i == index || i !in queue.indices) return
        queue = queue.toMutableList().also { it.removeAt(i) }
        if (i < index) index--
    }

    /** Deja solo lo que suena ahora. Devuelve cómo deshacerlo. */
    fun clearUpcoming(): () -> Unit {
        if (index < 0) return {}
        val now = current
        val next = queue.drop(index + 1)
        queue = queue.take(index + 1)
        return { if (current?.id == now?.id) queue = queue.take(index + 1) + next }
    }

    /** Baja el volumen poco a poco y pausa (temporizador para dormir). */
    suspend fun fadeOutAndPause(ms: Long) {
        if (player == null) return
        val steps = 30
        for (i in steps downTo 0) {
            val v = level(heard) * i / steps
            // La de ahora: a mitad puede entrar la siguiente, y es esa la que hay que bajar y parar
            player?.let { p -> fx { p.volume = v } }
            delay(ms / steps)
        }
        player?.let { p -> fx { p.pause() } }
        isPlaying = false
        applyVolume()
    }

    /** Aplica el ecualizador a lo que suena (y a lo que sonará). */
    fun applyEqualizer() {
        player?.let { p -> fx { configureEq(p) } }
    }

    private fun configureEq(p: MediaPlayer) {
        val eq = p.audioEqualizer ?: return
        eq.isEnabled = Equalizer.enabled
        eq.bands.forEachIndexed { i, band ->
            val idx = Equalizer.frequencies.indexOfFirst { kotlin.math.abs(it - band.centerFrequency) / it < 0.3 }
            band.gain = if (idx >= 0) Equalizer.gains[idx].toDouble() else 0.0
        }
    }

    /** Las elegidas, mezcladas con otras que pegan con todas. Si mientras se buscan pones otra cosa, se queda lo que has puesto. */
    fun playLike(songs: List<Song>) {
        val mine = songs.filter { !Podcasts.isEpisode(it.id) }.shuffled(); if (mine.isEmpty()) return
        val was = queue to queueSource
        scope.launch {
            val more = Recommender.similarTo(mine, 40)
            if (queue !== was.first || queueSource != was.second) return@launch
            if (more.isEmpty()) com.agomm.music.ui.Nav.toast(tr("No he encontrado canciones parecidas")) else play(SongList.weave(mine.take(20), more), source = SongList.like(mine))
        }
    }

    /** Radio de una canción: ella primero y luego ~50 parecidas de YouTube Music. */
    fun startRadio(seed: Song) {
        play(listOf(seed), source = tr("Radio de ") + seed.title)
        scope.launch {
            val more = Recommender.radioOf(seed)
            if (current?.id == seed.id) queue = queue + more
        }
    }

    // ------------------------------------------------------------------ Carga

    /** Volumen real para [id]: curva perceptual del deslizador × igualar volumen. */
    private fun level(id: String?): Double = if (muted || Casting.active) 0.0 else (volume * volume).toDouble() * Loudness.gain(id) * if (ducked) 0.12 else 1.0

    /** La velocidad de los pódcasts: la música va siempre a la suya. */
    fun changeSpeed(v: Float) {
        Podcasts.changeSpeed(v.coerceIn(0.5f, 3f))
        if (Podcasts.isEpisode(current?.id)) player?.let { p -> fx { p.rate = Podcasts.speed.toDouble() } }
    }

    /** La velocidad que le toca a lo que suena: la de su pódcast o, practicando una canción, la elegida. */
    private fun tempo(p: MediaPlayer) {
        val id = current?.id
        if (!Podcasts.isEpisode(id)) Practice.speedOf(id).toDouble().let { v -> fx { if (p.rate != v) p.rate = v } }
    }

    /** Practicando: al llegar al final del trozo, otra vez desde su principio. */
    private fun repeatPiece(p: MediaPlayer) {
        val s = Practice.state.value?.takeIf { it.loops && it.songId == current?.id } ?: return
        if (!isPlaying || isLoading || durationMs <= 0) return
        // Hasta el final del todo, un pelín antes: si no, pasaría a la siguiente
        if (positionMs >= minOf(s.to, durationMs - 400) || positionMs < s.from - 1_000) { fx { p.seek(Duration.millis(s.from.toDouble())) }; positionMs = s.from }
    }

    private var ducked = false
    /** La música muy bajita mientras se le habla al asistente. */
    fun duck(on: Boolean) { if (ducked != on) { ducked = on; refreshVolume() } }

    private fun applyVolume() {
        val v = level(heard)
        player?.let { p -> fx { p.volume = v } }
    }

    /** Tras activar/desactivar "Igualar volumen". */
    fun refreshVolume() { if (fadeJob == null) applyVolume() }

    private var resumeAt = 0L

    /** Al abrir la app: la cola y la canción de la última vez, en pausa y en el mismo segundo. */
    private fun restoreSession() {
        val raw = runCatching { java.io.File(AppDirs.data, "queue.json").readText() }.getOrNull() ?: return
        val songs = runCatching { org.json.JSONArray(raw).songs() }.getOrNull().orEmpty()
        if (songs.isEmpty()) return
        queue = songs
        index = prefs.getInt("index", 0).coerceIn(songs.indices)
        // Con el aleatorio puesto, el orden de la lista va aparte
        val order = runCatching { org.json.JSONArray(java.io.File(AppDirs.data, "order.json").readText()) }.getOrNull()
        shuffle = order != null
        val byId = songs.associateBy { it.id }
        originalOrder = order?.let { o -> (0 until o.length()).mapNotNull { byId[o.optString(it)] } } ?: songs
        runCatching { org.json.JSONArray(java.io.File(AppDirs.data, "auto.json").readText()) }.getOrNull()?.let { a -> for (i in 0 until a.length()) autoAdded += a.optString(i) }
        queueSource = prefs.get("source", "")
        positionMs = prefs.getLong("pos", 0)
        durationMs = prefs.getLong("dur", 0)
        resumeAt = positionMs
    }

    private var savedQueue: List<Song>? = null
    private var savedIndex = -1

    private fun saveSession() {
        savedQueue = queue
        savedIndex = index
        val start = (index - 50).coerceAtLeast(0)
        val part = queue.subList(start, (start + 300).coerceAtMost(queue.size))
        runCatching { java.io.File(AppDirs.data, "queue.json").writeText(part.toJsonArray().toString()) }
        prefs.putInt("index", index - start)
        val order = java.io.File(AppDirs.data, "order.json")
        runCatching {
            if (shuffle) { val ids = part.mapTo(HashSet()) { it.id }; order.writeText(org.json.JSONArray(originalOrder.map { it.id }.filter { it in ids }).toString()) }
            else order.delete()
        }
        runCatching { java.io.File(AppDirs.data, "auto.json").writeText(org.json.JSONArray(part.map { it.id }.filter { it in autoAdded }).toString()) }
        prefs.put("source", queueSource)
    }

    private var listenedMs = 0L
    /** Lo que dura la canción que se está contando. */
    private var listenedOf = 0L
    private var listenedSong: Song? = null

    /** Por dónde vas: un episodio o un mix largo siguen por donde iban. En un Jam manda la sala. */
    private fun remember(id: String, at: Long, length: Long, ended: Boolean = false) {
        if (Podcasts.isEpisode(id)) Podcasts.tell(id, at, length, ended) else if (!Jam.active) LongMixes.tell(id, at, length, ended)
    }
    private fun resumePoint(id: String) = if (Podcasts.isEpisode(id)) Podcasts.resumeAt(id) else if (Jam.active) 0 else LongMixes.resumeAt(id)

    /** Guarda cuánto rato sonó la canción anterior (para "Tu resumen"). */
    private fun flushListened() {
        val s = listenedSong
        // Un pódcast no dice qué música te gusta, ni es música para tu resumen
        if (s != null && listenedMs > 0) remember(s.id, positionMs, listenedOf)
        if (s != null && Podcasts.isEpisode(s.id)) Unit
        else if (s != null && listenedMs > 0) { PlayLog.record(s, listenedMs, listenedOf); if (listenedMs > 3_000 && !Settings.privateSession) Shuffle.heard(s.id) }
        listenedMs = 0
        listenedOf = 0
        listenedSong = current
    }

    private fun load(autoPlay: Boolean) {
        val song = current ?: return
        Practice.playing(song.id)
        loadJob?.cancel()
        swapJob?.cancel()
        waiting = false
        clip = null
        cancelCrossfade()
        dropReady()
        disposePlayer()
        flushListened()
        if (resumeAt == 0L) resumeAt = resumePoint(song.id)
        Podcasts.over(song.id).let { if (it.isNotEmpty()) Downloads.remove(it) }
        isLoading = true
        isPlaying = autoPlay
        positionMs = 0
        durationMs = 0
        loadJob = scope.launch {
            try {
                if (Stations.isOne(song.id)) return@launch tuneIn(song, autoPlay)
                // Con el videoclip a la vista, directamente con su audio si es distinto (sin él, el de la canción)
                val video = if (videoShown) kotlinx.coroutines.withTimeoutOrNull(2500) { VideoStreams.find(song.id).await() }?.takeIf { it.ownAudio } else null
                val clipAudio = video?.let { clipFile(it) }
                val sounds = if (clipAudio != null) video.id else song.id
                val loud = async { runCatching { kotlinx.coroutines.withTimeoutOrNull(4000) { Loudness.fetch(sounds) } } }
                val file = clipAudio ?: audioFile(song)
                if (current?.id != song.id) return@launch
                loud.await()
                clip = sounds.takeIf { it != song.id }
                val p = withContext(Dispatchers.IO) { MediaPlayer(Media(file.toURI().toString())) }
                player = p
                p.volume = level(sounds)
                attach(p, file)
                val seekTo = resumeAt
                resumeAt = 0
                val from = edges(sounds)?.start ?: 0
                p.setOnReady {
                    if (Podcasts.isEpisode(song.id)) p.rate = Podcasts.tune(song).toDouble() else tempo(p)
                    val target = if (resumeAt > 0) resumeAt.also { resumeAt = 0 } else maxOf(seekTo, from)
                    if (target > 0) p.seek(Duration.millis(target.toDouble()))
                    scope.launch { isLoading = false }
                }
                if (autoPlay) fx { p.play() }
                if (!LocalMusic.owns(file)) file.setLastModified(System.currentTimeMillis())
                if (!Settings.privateSession && !Podcasts.isEpisode(song.id)) LibraryStore.recordPlay(song)
                if (autoPlay) notifySong(song)
                heardIds += song.id
                saveSession()
                prefetch()
                if (Settings.skipSilence && !Podcasts.isEpisode(song.id)) EdgeSilence.learn(sounds, file) // por si no dio tiempo antes
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                val mine = LocalMusic.isOne(song.id)
                if (!mine && !withContext(Dispatchers.IO) { Online.check() }) return@launch waitForNet(song, autoPlay)
                if (!mine) CrashReport.noSound(song.id, e)
                isLoading = false
                Nav.toast("«" + song.title + tr("» no está disponible"))
                delay(1200)
                if (current?.id == song.id) next()
            }
        }
    }

    /** Con qué dirección suena cada emisora, cuando no es la primera suya. */
    private val works = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Una emisora: suena directa de internet, sin guardar nada. [tries]: veces seguidas que ha fallado; [had]: ya había sonado, así que la emisora va y merece la pena insistir. */
    private suspend fun tuneIn(song: Song, autoPlay: Boolean, tries: Int = 0, had: Boolean = false) {
        resumeAt = 0
        val s = Stations.find(song.id)
        // Si no arranca, se prueba con las otras direcciones de la misma emisora y, por último, otra vez con la suya
        val url = if (s == null) null else works[song.id] ?: if (had || tries == 0) s.url else (Stations.twins(s).take(3).map { it.url } + s.url).getOrNull(tries - 1)
        val to = url?.let { Stations.direct(it) }
        val p = to?.let { withContext(Dispatchers.IO) { runCatching { MediaPlayer(Media(it)) }.getOrNull() } }
        if (current?.id != song.id) { p?.let { fx { it.dispose() } }; return }
        if (p == null) return if (had) comeBack(song, tries + 1) else if (url != null && tries < 4) { works.remove(song.id); tuneIn(song, autoPlay, tries + 1) } else radioFailed(song)
        player = p
        var since = 0L
        p.volume = level(song.id)
        fx { configureEq(p) }
        val lost = {
            scope.launch {
                if (player !== p) return@launch
                val sounded = p.currentTime.toMillis() > 10_000
                disposePlayer()
                if (!isPlaying && (sounded || had)) isLoading = false // en pausa: al darle al play se vuelve al directo
                else if (!isPlaying) radioFailed(song)
                else if (sounded || had) { isLoading = true; loadJob = scope.launch { comeBack(song, if (sounded) 1 else tries + 1) } }
                else if (tries < 4) { works.remove(song.id); isLoading = true; loadJob = scope.launch { delay(300); if (current?.id == song.id) tuneIn(song, true, tries + 1) } }
                else radioFailed(song)
            }
            Unit
        }
        p.setOnError { lost() }
        p.setOnEndOfMedia { lost() }
        p.setOnReady { if (p.rate != 1.0) p.rate = 1.0; if (!autoPlay) scope.launch { if (player === p) isLoading = false } }
        p.setOnPlaying { scope.launch { if (player === p) { isLoading = false; if (since == 0L) since = System.currentTimeMillis() } } }
        if (autoPlay) { fx { p.play() }; Stations.started(song.id); if (tries == 0 && !had) notifySong(song) } else pausedAt = 0
        saveSession()
        // Sin red no siempre avisa: se queda callada. Si debería sonar y no avanza, es que se ha caído
        scope.launch {
            var last = -1.0; var still = 0
            while (player === p) {
                delay(3000)
                val at = p.currentTime.toMillis(); val on = isPlaying && since > 0 && p.status != MediaPlayer.Status.PAUSED
                still = if (on && at == last) still + 1 else 0
                last = at
                if (at > 0 && url != null) works[song.id] = url
                if (still >= (if (at > 0) 4 else 2)) { lost(); break }
            }
        }
    }

    /** La emisora que sonaba se ha cortado: vuelve sola en cuanto haya internet o la emisora conteste. */
    private suspend fun comeBack(song: Song, tries: Int) {
        if (tries > 6) return radioFailed(song)
        waiting = true // mientras, pausar es dejar de esperar
        delay(if (tries == 1) 1500 else (tries * 3000L))
        var told = false
        while (!withContext(Dispatchers.IO) { Online.check() }) {
            if (!told) { told = true; Nav.toast(tr("Sin conexión: la radio seguirá sola en cuanto vuelva")) }
            delay(3000)
        }
        waiting = false
        if (current?.id == song.id) tuneIn(song, true, tries, had = true)
    }

    private suspend fun radioFailed(song: Song) {
        isLoading = false; isPlaying = false
        val net = withContext(Dispatchers.IO) { Online.check() }
        if (current?.id == song.id) Nav.toast(if (net) tr("Esta emisora no se puede oír en el PC. Prueba otra.") else tr("Sin conexión. Prueba otra vez."))
    }

    /**
     * Sin internet: suena lo próximo que haya en el PC y, si no hay nada, se espera aquí mismo y sigue sola
     * cuando vuelve. Si no, cada canción que falla pasaría a la siguiente y la cola se iría entera.
     */
    private suspend fun waitForNet(song: Song, autoPlay: Boolean) {
        val saved = if (autoPlay) (index + 1..queue.lastIndex).firstOrNull { onDisk(queue[it].id) != null } else null
        if (saved != null) {
            Nav.toast(tr("Sin conexión: suena lo que tienes guardado en el PC"))
            index = saved
            return load(autoPlay = true)
        }
        Nav.toast(tr("Sin conexión: la música seguirá sola en cuanto vuelva"))
        waiting = true
        while (!withContext(Dispatchers.IO) { Online.check() }) delay(3000)
        if (current?.id == song.id) load(autoPlay)
    }

    /** El audio de una canción si ya está en el PC (descargada o en la caché). */
    internal fun onDisk(id: String): File? = if (LocalMusic.isOne(id)) LocalMusic.file(id) else Downloads.fileFor(id) ?: File(AppDirs.audio, "$id.m4a").takeIf { it.exists() && it.length() > 10_000 }

    private fun attach(p: MediaPlayer, file: File) {
        fx { configureEq(p) }
        p.setOnEndOfMedia { finished(p) }
        p.setOnError {
            scope.launch {
                if (player !== p) return@launch
                if (!LocalMusic.owns(file)) file.delete() // los tuyos no se tocan
                if (clip != null) useSong() else { Nav.toast(tr("No se ha podido reproducir")); next() }
            }
        }
    }

    private fun finished(p: MediaPlayer) {
            scope.launch {
                if (player !== p) return@launch
                // Con el PC muy cargado puede llegar al final antes de volver: se sigue repitiendo el trozo
                Practice.state.value?.takeIf { it.loops && it.songId == current?.id }?.let { s -> positionMs = s.from; fx { p.seek(Duration.millis(s.from.toDouble())); p.play() }; return@launch }
                current?.let { remember(it.id, 0, durationMs, ended = true); if (Podcasts.isEpisode(it.id)) listenedMs = 0 }
                if (SleepTimer.consumeEndOfSong()) {
                    isPlaying = false
                    fx { p.pause(); p.seek(Duration.ZERO) }
                } else if (repeat == Repeat.ONE) load(autoPlay = true) else next()
            }
    }

    // ------------------------------------------------------------------ Silencios del principio y del final

    /** Lo que se oye de [id], si hay que saltarse los silencios y ya se sabe. Con el videoclip a la vista, no: se vería el salto. */
    private fun edges(id: String?): EdgeSilence.Edges? =
        // Recortada por ti, o solo su estribillo: manda sobre los silencios. En un Jam suena entera, como a los demás
        (if (videoShown || Casting.active || Jam.active) null else Best.cut(id, if (id == heard) durationMs else 0) ?: Cuts.of(id))?.let { EdgeSilence.Edges(it.from, if (it.to > 0) it.to else if (Settings.skipSilence) EdgeSilence.known(id)?.end ?: 0 else 0) } ?:
        if (!Settings.skipSilence || videoShown || Casting.active || Podcasts.isEpisode(id)) null else EdgeSilence.known(id)

    /** Dónde acaba de verdad la que suena. */
    private fun endMs(): Long = edges(heard)?.end?.takeIf { it in 1 until durationMs && positionMs < it + Cuts.PAST } ?: durationMs

    private var skippedEnd: MediaPlayer? = null

    private fun skipEdges(p: MediaPlayer) {
        if (!isPlaying || isLoading || fadeJob != null || durationMs <= 0 || Practice.looping) return
        val e = edges(heard) ?: return
        if (positionMs < e.start - 400) { fx { p.seek(Duration.millis(e.start.toDouble())) }; positionMs = e.start }
        else if (e.end in 1 until durationMs && positionMs >= e.end && positionMs < e.end + Cuts.PAST && skippedEnd !== p) { skippedEnd = p; finished(p) }
    }

    // ------------------------------------------------------------------ Audio del videoclip

    private var swapJob: Job? = null

    /**
     * Pasa a sonar el audio de [video] en lugar del de [song], en el mismo segundo: es la misma
     * escucha (la cola, las estadísticas y los me gusta siguen siendo de la canción). La canción no
     * se para hasta que el otro está listo. Devuelve false si no se ha podido.
     */
    suspend fun useClip(song: Song, video: VideoStreams.Video): Boolean {
        swapJob?.cancel()
        while (isLoading && current?.id == song.id) delay(30)
        if (current?.id != song.id) return false
        // Sin empezar a sonar (al abrir la app): load() ya pondrá el audio que toca
        if (clip == video.id || player == null) return true
        val job = scope.async {
            val loud = async { runCatching { kotlinx.coroutines.withTimeoutOrNull(4000) { Loudness.fetch(video.id) } } }
            val file = clipFile(video) ?: return@async false
            loud.await()
            swap(song, file, video.id) { videoShown }
        }
        swapJob = job
        return try { job.await() } catch (e: kotlinx.coroutines.CancellationException) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            false
        } catch (e: Exception) { false }
    }

    /** Vuelve al audio de la canción, en el mismo segundo. */
    fun useSong() {
        swapJob?.cancel()
        val song = current ?: return
        if (clip == null) return
        swapJob = scope.launch {
            val done = try { swap(song, audioFile(song), null) { true } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }
            // Sin conexión y sin guardar: sigue el videoclip, salvo que sea él el que ha fallado
            if (!done && current?.id == song.id && player?.error != null) { Nav.toast(tr("No se ha podido reproducir")); next() }
        }
    }

    private suspend fun swap(song: Song, file: File, id: String?, wanted: () -> Boolean): Boolean {
        val p = withContext(Dispatchers.IO) { MediaPlayer(Media(file.toURI().toString())) }
        var kept = false
        try {
            p.volume = 0.0
            var waited = 0
            while (p.status == MediaPlayer.Status.UNKNOWN && p.error == null && waited < 5000) { delay(20); waited += 20 }
            if (p.error != null || p.status == MediaPlayer.Status.UNKNOWN) { if (!LocalMusic.owns(file)) file.delete(); return false }
            // Si el otro ya ha terminado a estas alturas, sus últimos segundos
            val total = p.totalDuration.toMillis().toLong()
            fun target() = positionMs.coerceAtMost((total - 10_000).coerceAtLeast(0))
            // En silencio hasta llegar a su sitio, mientras sigue sonando el de antes
            val at = target()
            fx { p.play(); p.seek(Duration.millis(at.toDouble())) }
            waited = 0
            while (p.currentTime.toMillis() < at + 1 && waited < 1500) { delay(20); waited += 20 }
            if (current?.id != song.id || !wanted()) return false
            cancelCrossfade()
            val old = player
            if (kotlin.math.abs(target() - p.currentTime.toMillis()) > 1000) fx { p.seek(Duration.millis(target().toDouble())) }
            kept = true
            player = p
            clip = id
            durationMs = total
            attach(p, file)
            tempo(p)
            applyVolume()
            if (!isPlaying) fx { p.pause() }
            old?.let { o -> o.onEndOfMedia = null; o.onError = null; fx { runCatching { o.stop(); o.dispose() } } }
            return true
        } finally {
            if (!kept) fx { runCatching { p.stop(); p.dispose() } }
        }
    }

    /** El audio de un videoclip, bajado entero (1 s); null si no se puede. */
    private suspend fun clipFile(video: VideoStreams.Video): File? = withContext(Dispatchers.IO) {
        val url = video.audioUrl ?: return@withContext null
        val file = File(AppDirs.audio, video.id + ".m4a")
        if (file.exists() && file.length() > 10_000) return@withContext file
        val job = resolving.getOrPut(video.id) {
            scope.async(Dispatchers.IO + SupervisorJob()) { AudioFetcher.downloadParallel(url, file); trimCache(); file }
        }
        try { job.await() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            System.err.println("Audio del videoclip ${video.id}: $e")
            null
        } finally { if (job.isCompleted) resolving.remove(video.id) }
    }

    /** La voz de [song], para ajustar su letra; null si no se puede leer. */
    suspend fun voiceOf(song: Song): Array<FloatArray>? = SongSound.voice(song.id) { runCatching { audioFile(song) }.getOrNull() }

    /** Los archivos de audio de [song] y de su videoclip, bajándolos si hace falta. */
    suspend fun audioOf(song: Song, video: VideoStreams.Video): Pair<File, File>? = clipFile(video)?.let { audioFile(song) to it }

    // ------------------------------------------------------------------ Fundido entre canciones

    private var fading: MediaPlayer? = null
    private var fadeJob: Job? = null

    private fun cancelCrossfade() {
        fadeJob?.cancel()
        fadeJob = null
        fading?.let { f -> fading = null; fx { runCatching { f.stop(); f.dispose() } } }
    }

    /** Como en el móvil: los últimos segundos de una canción se mezclan con el principio de la siguiente. */
    private fun maybeCrossfade() {
        val secs = if (Best.has(current?.id) && !videoShown) maxOf(Settings.crossfadeSec, (Best.FADE / 1000).toInt()) else Settings.crossfadeSec
        if (secs <= 0 || Casting.active || fadeJob != null || !isPlaying || isLoading || durationMs <= 0) return
        val end = endMs(); val span = Cuts.fade(secs * 1000L, edges(heard)?.start ?: 0, end)
        if (end - positionMs > span || durationMs < secs * 3000L) return
        if (SleepTimer.endOfSong || repeat == Repeat.ONE || Practice.looping) return
        val to = nextIndex()
        val nextSong = queue.getOrNull(to) ?: return
        if (videoShown && VideoStreams.known(nextSong.id)?.ownAudio == true) return // entrará con el audio de su videoclip
        val nextFile = onDisk(nextSong.id) ?: return
        val old = player ?: return
        val incoming = MediaPlayer(Media(nextFile.toURI().toString()))
        incoming.volume = 0.0
        edges(nextSong.id)?.start?.takeIf { it > 0 }?.let { incoming.setOnReady { incoming.seek(Duration.millis(it.toDouble())) } }
        fx { incoming.play() }
        fading = old
        val from = heard
        // La nueva pasa a ser "la actual" ya
        old.onEndOfMedia = null
        take(incoming, nextFile, to)
        SleepTimer.songEnded()
        fadeJob = scope.launch {
            val steps = (span / 100).toInt().coerceAtLeast(10)
            for (i in 1..steps) {
                val k = i.toDouble() / steps
                // Con seno y coseno entre las dos suenan siempre igual de fuerte: en línea recta, a mitad de la mezcla
                // la música se hundía. El volumen se mira en cada paso, por si lo cambias mientras tanto.
                val inn = level(nextSong.id) * kotlin.math.sin(k * Math.PI / 2); val out = level(from) * kotlin.math.cos(k * Math.PI / 2)
                fx { incoming.volume = inn; old.volume = out }
                delay(span / steps)
            }
            fx { runCatching { old.stop(); old.dispose() } }
            fading = null
            fadeJob = null
        }
    }

    /** [incoming], que ya está sonando, pasa a ser la actual: la número [to] de la cola. */
    private fun take(incoming: MediaPlayer, file: File, to: Int) {
        val song = queue[to]
        flushListened()
        swapJob?.cancel()
        index = to
        heardIds += song.id
        clip = null
        player = incoming
        Practice.playing(song.id)
        attach(incoming, file)
        positionMs = 0
        durationMs = 0
        if (!Settings.privateSession) LibraryStore.recordPlay(song)
        notifySong(song)
        saveSession()
        prefetch()
    }

    // ------------------------------------------------------------------ Sin hueco entre canciones

    private class Ready(val id: String, val player: MediaPlayer, val file: File)
    private var ready: Ready? = null

    private fun dropReady() {
        val r = ready ?: return
        ready = null
        fx { runCatching { r.player.dispose() } }
    }

    /** Cuando la que suena va acabando, la siguiente se deja abierta y en su sitio: así entra al momento. */
    private fun makeReady() {
        if (!isPlaying || isLoading || fadeJob != null || durationMs <= 0 || endMs() - positionMs > 10_000) return
        if (videoShown || Casting.active || repeat == Repeat.ONE) return dropReady()
        val s = queue.getOrNull(nextIndex()) ?: return dropReady()
        if (ready?.id == s.id) return
        dropReady()
        if (Podcasts.isEpisode(s.id) || resumePoint(s.id) > 0 || !Loudness.isKnown(s.id)) return // el episodio sigue por donde iba; y sin su volumen, daría un salto
        val file = onDisk(s.id) ?: return
        val p = runCatching { MediaPlayer(Media(file.toURI().toString())) }.getOrNull() ?: return
        val from = edges(s.id)?.start ?: 0
        p.volume = 0.0
        if (from > 0) p.setOnReady { p.seek(Duration.millis(from.toDouble())) }
        p.setOnError { scope.launch { if (ready?.player === p) dropReady() } }
        ready = Ready(s.id, p, file)
    }

    /** Pone la que estaba preparada, si es la número [to] de la cola. Devuelve false si no la hay o no está lista. */
    private fun startReady(to: Int): Boolean {
        val r = ready ?: return false
        val song = queue.getOrNull(to) ?: return false
        if (r.id != song.id || videoShown || Casting.active || r.player.error != null || r.player.status != MediaPlayer.Status.READY) return false
        ready = null
        val v = level(song.id)
        fx { r.player.volume = v; r.player.play() }
        loadJob?.cancel()
        cancelCrossfade()
        waiting = false
        resumeAt = 0
        val old = player
        take(r.player, r.file, to)
        isLoading = false
        isPlaying = true
        old?.let { o -> o.onEndOfMedia = null; o.onError = null; fx { runCatching { o.stop(); o.dispose() } } }
        return true
    }

    private fun disposePlayer() {
        val old = player ?: return
        player = null
        fx { runCatching { old.stop(); old.dispose() } }
    }

    private fun prefetch() {
        extendAhead()
        if (current?.let { Podcasts.isEpisode(it.id) } == true) return // el siguiente episodio, cuando toque: son cientos de megas
        if (Best.on) (listOfNotNull(current) + queue.drop(nextIndex().coerceAtLeast(0)).take(2)).forEach { s -> if (Best.has(s.id)) scope.launch { Best.find(s) } }
        queue.getOrNull(nextIndex())?.let { s -> scope.launch { runCatching { Loudness.fetch(s.id) }; runCatching { audioFile(s) }.getOrNull()?.let { if (Settings.skipSilence && !Podcasts.isEpisode(s.id)) EdgeSilence.learn(s.id, it) } } }
        if (videoShown) queue.getOrNull(nextIndex())?.let { s -> scope.launch { VideoStreams.find(s.id).await()?.takeIf { it.ownAudio }?.let { clipFile(it); AudioSync.offsetsFor(s, it) } } }
    }

    /** Las que se han añadido solas al acabarse la cola: no cuentan como elegidas por ti. */
    private val autoAdded = HashSet<String>()
    private fun chosen() = queue.filter { it.id !in autoAdded }.ifEmpty { listOfNotNull(current) }

    private var extending: Job? = null
    private var extendingFor = ""

    /** Con la última de la cola sonando, busca ya las siguientes: así no hay silencio al acabar. */
    private fun extendAhead() {
        val seed = current ?: return
        if (Podcasts.isEpisode(seed.id)) return
        if (!Settings.autoplay || repeat == Repeat.ALL || index != queue.lastIndex || (extendingFor == seed.id && extending?.isActive == true)) return
        extending?.cancel()
        extendingFor = seed.id
        extending = scope.launch {
            val more = runCatching { Recommender.next(queue, index, chosen()) }.getOrDefault(emptyList())
            if (more.isEmpty() || current?.id != seed.id || index != queue.lastIndex || repeat == Repeat.ALL) return@launch
            autoAdded += more.map { it.id }
            queue = queue + more
            prefetch()
        }
    }

    /** Al acabar la cola, sigue con canciones parecidas (como en el móvil). */
    private fun autoplayRadio() {
        val seed = current ?: return
        if (!Settings.autoplay || Podcasts.isEpisode(seed.id) || LocalMusic.isOne(seed.id)) {
            isPlaying = false
            player?.let { p -> fx { p.pause() } }
            return
        }
        scope.launch {
            val more = Recommender.next(queue, index, chosen())
            if (current?.id != seed.id) return@launch // mientras tanto has puesto otra cosa
            if (index < queue.lastIndex) { // ya las había traído extendAhead
                index++
                load(autoPlay = true)
            } else if (more.isNotEmpty()) {
                autoAdded += more.map { it.id }
                queue = queue + more
                index++
                load(autoPlay = true)
            } else {
                isPlaying = false
                player?.let { p -> fx { p.pause() } }
            }
        }
    }

    /** El audio de una canción, para oír un trozo aparte («Tu año»). */
    internal suspend fun audioFor(song: Song): File = audioFile(song)

    private suspend fun audioFile(song: Song): File {
        onDisk(song.id)?.let { return it }
        if (LocalMusic.isOne(song.id)) { withContext(Dispatchers.IO) { LocalMusic.load() }; return LocalMusic.file(song.id) ?: throw java.io.IOException(tr("Ese archivo ya no está")) }
        val file = File(AppDirs.audio, song.id + ".m4a")
        val job = resolving.getOrPut(song.id) {
            scope.async(Dispatchers.IO) {
                fetchAudio(song, file)
                trimCache()
                file
            }
        }
        try {
            return job.await()
        } finally {
            resolving.remove(song.id)
        }
    }

    /** Baja el audio de [song] a [file]. Si YouTube no lo da, el de la misma canción en otro sitio (ver [Spare]). */
    suspend fun fetchAudio(song: Song, file: File) {
        if (SoundCloud.isOne(song.id)) return SoundCloud.save(SoundCloud.track(song.id), file)
        try {
            if (Podcasts.isEpisode(song.id)) episode(song.id, file)
            else fromYouTube(song.id, file)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            if (Podcasts.isEpisode(song.id) || Spare.offline(e)) throw e
            val same = runCatching { Spare.onYouTube(song) { q -> YouTubeMusic.searchSongs(q).map { it.song to it.durationSec } } }.getOrDefault(Spare.Same(emptyList(), 0))
            for (id in same.ids) if (runCatching { fromYouTube(id, file) }.isSuccess) return println("Respaldo de ${song.id}: YouTube $id")
            val t = runCatching { Spare.onSoundCloud(song, same.seconds) }.getOrNull() ?: throw e
            if (runCatching { SoundCloud.save(t, file) }.isFailure) throw e
            println("Respaldo de ${song.id}: ${t.song.id} «${t.song.title}» de ${t.song.artist}")
        }
    }

    /** Horas de audio, a muchos trozos a la vez. Si YouTube lo corta, por el mismo camino de respaldo que las canciones. */
    private fun episode(id: String, file: File) = try { AudioFetcher.downloadParallel(streamUrl(id), file, 12) } catch (e: Exception) {
        AudioFetcher.downloadParallel(runCatching { VideoStreams.audioUrl(id) }.getOrNull() ?: throw e, file, 12)
    }

    private fun fromYouTube(id: String, file: File) = try { AudioFetcher.download(streamUrl(id), file) {} } catch (e: Exception) {
        // YouTube corta a algunos visitantes: con el que ya se sabe que funciona
        AudioFetcher.downloadParallel(runCatching { VideoStreams.audioUrl(id) }.getOrNull() ?: throw e, file)
    }

    fun streamUrlFor(videoId: String): String = streamUrl(videoId)

    private fun streamUrl(videoId: String): String {
        if (LocalMusic.isOne(videoId)) throw java.io.IOException("es un archivo de este PC")
        if (SoundCloud.isOne(videoId)) throw java.io.IOException("de SoundCloud: no hay una dirección única")
        val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        ex.fetchPage()
        val usable = ex.audioStreams.filter { !it.content.isNullOrBlank() && it.isUrl }
        // JavaFX reproduce AAC (M4A); nos quedamos con la mejor calidad
        val m4a = usable.filter { it.format?.name.equals("m4a", true) }
        val best = (if (Settings.quality == 0) m4a.minByOrNull { it.averageBitrate } else m4a.maxByOrNull { it.averageBitrate })
            ?: throw java.io.IOException(tr("Sin audio compatible"))
        return best.content
    }

    /** Caché de audio de 1 GB como mucho: fuera lo que hace más que no suena. */
    private fun trimCache(max: Long = 1024L * 1024 * 1024) {
        val files = AppDirs.audio.listFiles()?.filter { it.isFile } ?: return
        files.filter { it.name.endsWith(".part") && System.currentTimeMillis() - it.lastModified() > 3_600_000 }.forEach { it.delete() }
        var total = files.sumOf { it.length() }
        if (total <= max) return
        files.sortedBy { it.lastModified() }.forEach { f ->
            if (total <= max) return
            if (current?.id != null && f.name.startsWith(current!!.id) || clip?.let { f.name.startsWith(it) } == true) return@forEach
            total -= f.length()
            f.delete()
        }
    }

    fun cacheBytes(): Long = AppDirs.audio.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        AppDirs.audio.listFiles()?.forEach { f -> if (current?.id == null || !f.name.startsWith(current!!.id)) f.delete() }
    }

    /** En el hilo de JavaFX. Si para entonces ese reproductor ya se ha cerrado, no pasa nada. */
    private fun fx(block: () -> Unit) = Platform.runLater { runCatching(block).onFailure { System.err.println("Reproductor: $it") } }

}
