package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    var error by mutableStateOf<String?>(null)
    var queueSource by mutableStateOf("")
        private set
    var volume by mutableStateOf(prefs.getFloat("volume", 0.7f))
        private set
    var muted by mutableStateOf(false)
        private set
    /** Espectro del audio (0..1 por banda) para el visualizador. */
    var spectrum by mutableStateOf(FloatArray(SPECTRUM_BANDS))
        private set
    const val SPECTRUM_BANDS = 128

    private var player: MediaPlayer? = null
    private var loadJob: Job? = null
    private var originalOrder: List<Song> = emptyList()
    private val resolving = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<File>>()

    fun init() {
        NewPipe.init(NewPipeDownloader.instance, Localization("es", "ES"), ContentCountry("ES"))
        runCatching { Platform.startup {} }
        Platform.setImplicitExit(false)
        // Posición en pantalla
        scope.launch {
            while (true) {
                player?.let { p ->
                    positionMs = p.currentTime.toMillis().toLong().coerceAtLeast(0)
                    val d = p.totalDuration
                    if (d != null && !d.isUnknown && !d.isIndefinite) durationMs = d.toMillis().toLong()
                    if (isPlaying && !isLoading) listenedMs += 200
                    maybeCrossfade()
                }
                delay(200)
            }
        }
        // Guardar por dónde vas cada pocos segundos
        scope.launch {
            while (true) {
                delay(5000)
                if (current != null) {
                    prefs.putLong("pos", positionMs)
                    if (durationMs > 0) prefs.putLong("dur", durationMs)
                }
            }
        }
        restoreSession()
        trimCache()
    }

    // ------------------------------------------------------------------ Control

    fun play(songs: List<Song>, start: Int = 0, source: String = "", shuffled: Boolean = false, startMs: Long = 0) {
        if (songs.isEmpty()) return
        resumeAt = startMs.coerceAtLeast(0)
        originalOrder = songs
        queueSource = source
        shuffle = shuffled
        smartJob?.cancel()
        smartIds = emptySet()
        if (!shuffled) smartShuffle = false
        if (shuffled) {
            val first = songs[start.coerceIn(songs.indices)]
            queue = listOf(first) + (songs - first).shuffled()
            index = 0
        } else {
            queue = songs
            index = start.coerceIn(songs.indices)
        }
        load(autoPlay = true)
        if (smartShuffle) addSmartSongs()
    }

    fun toggle() {
        val p = player
        if (p == null) {
            if (current != null) load(autoPlay = true)
            return
        }
        if (isPlaying) fx { p.pause() } else fx { p.play() }
        isPlaying = !isPlaying
    }

    fun next() {
        if (index < queue.lastIndex) {
            index++
            load(autoPlay = true)
        } else {
            autoplayRadio()
        }
    }

    fun previous() {
        if (positionMs > 3000 || index <= 0) {
            seek(0)
        } else {
            index--
            load(autoPlay = true)
        }
    }

    fun seek(ms: Long) {
        positionMs = ms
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
            val known = queue.map { it.id }.toSet()
            val out = LinkedHashMap<String, Song>()
            // Radios de varias canciones de la cola, para que se parezcan a toda la lista y no a una sola
            withContext(Dispatchers.IO) {
                for (seed in base.shuffled().take(5)) {
                    if (out.size >= count) break
                    runCatching { YouTubeMusic.radio(seed.id) }.getOrDefault(emptyList()).map { it.song }
                        .filter { it.id !in known }.shuffled().take(count / 4 + 2)
                        .forEach { out.putIfAbsent(it.id, it) }
                }
            }
            val extra = out.values.take(count)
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
        if (shuffle) {
            val rest = queue.drop(index + 1).shuffled()
            queue = queue.take(index + 1) + rest
        } else {
            val pos = originalOrder.indexOfFirst { it.id == cur.id }
            if (pos >= 0) {
                queue = originalOrder
                index = pos
            }
        }
    }

    fun playNext(song: Song) {
        if (current == null) return play(listOf(song))
        queue = queue.take(index + 1).filter { it.id != song.id || it == current } + song + queue.drop(index + 1).filter { it.id != song.id }
        prefetch()
    }

    fun addToQueue(song: Song) {
        if (current == null) return play(listOf(song))
        queue = queue + song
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

    /** Deja solo lo que suena ahora. */
    fun clearUpcoming() {
        if (index < 0) return
        queue = queue.take(index + 1)
    }

    /** Baja el volumen poco a poco y pausa (temporizador para dormir). */
    suspend fun fadeOutAndPause(ms: Long) {
        val p = player ?: return
        val steps = 30
        for (i in steps downTo 0) {
            val v = level(current?.id) * i / steps
            fx { p.volume = v }
            delay(ms / steps)
        }
        fx { p.pause() }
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

    /** Radio de una canción: ella primero y luego ~50 parecidas de YouTube Music. */
    fun startRadio(seed: Song) {
        play(listOf(seed), source = "Radio de " + seed.title)
        scope.launch {
            val more = YouTubeMusic.radio(seed.id).map { it.song }.filter { it.id != seed.id }
            if (current?.id == seed.id) queue = queue + more
        }
    }

    // ------------------------------------------------------------------ Carga

    /** Volumen real para [id]: curva perceptual del deslizador × igualar volumen. */
    private fun level(id: String?): Double = if (muted) 0.0 else (volume * volume).toDouble() * Loudness.gain(id)

    private fun applyVolume() {
        val v = level(current?.id)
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
        originalOrder = songs
        index = prefs.getInt("index", 0).coerceIn(songs.indices)
        queueSource = prefs.get("source", "")
        positionMs = prefs.getLong("pos", 0)
        durationMs = prefs.getLong("dur", 0)
        resumeAt = positionMs
    }

    private fun saveSession() {
        val start = (index - 50).coerceAtLeast(0)
        val part = queue.subList(start, (start + 300).coerceAtMost(queue.size))
        runCatching { java.io.File(AppDirs.data, "queue.json").writeText(part.toJsonArray().toString()) }
        prefs.putInt("index", index - start)
        prefs.put("source", queueSource)
    }

    private var listenedMs = 0L
    private var listenedSong: Song? = null

    /** Guarda cuánto rato sonó la canción anterior (para "Tu resumen"). */
    private fun flushListened() {
        val s = listenedSong
        if (s != null && listenedMs > 0) PlayLog.record(s, listenedMs)
        listenedMs = 0
        listenedSong = current
    }

    private fun load(autoPlay: Boolean) {
        val song = current ?: return
        loadJob?.cancel()
        cancelCrossfade()
        disposePlayer()
        flushListened()
        isLoading = true
        isPlaying = autoPlay
        positionMs = 0
        durationMs = 0
        error = null
        loadJob = scope.launch {
            try {
                val loud = async { runCatching { kotlinx.coroutines.withTimeoutOrNull(4000) { Loudness.fetch(song.id) } } }
                val file = audioFile(song)
                if (current?.id != song.id) return@launch
                loud.await()
                val p = withContext(Dispatchers.IO) { MediaPlayer(Media(file.toURI().toString())) }
                player = p
                p.volume = level(song.id)
                attach(p, file)
                val seekTo = resumeAt
                resumeAt = 0
                p.setOnReady {
                    val target = if (resumeAt > 0) resumeAt.also { resumeAt = 0 } else seekTo
                    if (target > 0) p.seek(Duration.millis(target.toDouble()))
                    scope.launch { isLoading = false }
                }
                if (autoPlay) fx { p.play() }
                file.setLastModified(System.currentTimeMillis())
                if (!Settings.privateSession) LibraryStore.recordPlay(song)
                if (autoPlay) notifySong(song)
                saveSession()
                prefetch()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                isLoading = false
                error = "«" + song.title + "» no está disponible"
                delay(1200)
                if (current?.id == song.id) next()
            }
        }
    }

    private fun attach(p: MediaPlayer, file: File) {
        fx { configureEq(p) }
        // Visualizador: JavaFX nos da la energía de cada banda unas 20 veces por segundo
        p.audioSpectrumNumBands = SPECTRUM_BANDS
        p.audioSpectrumInterval = 0.05
        p.audioSpectrumThreshold = -70
        p.setAudioSpectrumListener { _, _, magnitudes, _ ->
            // Escala logarítmica: 32 barras repartidas como el oído (muchas para graves y medios)
            val bars = 32
            val out = FloatArray(bars) { i ->
                // Zona útil: de ~170 Hz a ~11 kHz (bandas 1..64 de 128)
                val lo = Math.log(1.0); val hi = Math.log(64.0)
                val from = Math.exp(lo + (hi - lo) * i / bars).toInt().coerceIn(1, SPECTRUM_BANDS - 1)
                val to = Math.exp(lo + (hi - lo) * (i + 1) / bars).toInt().coerceIn(from + 1, SPECTRUM_BANDS)
                var m = -70f
                for (b in from until to) m = maxOf(m, magnitudes[b])
                // Los agudos tienen menos energía: les damos un empujón
                (Math.pow(((m + 70f) / 70f).coerceIn(0f, 1f).toDouble(), 2.2).toFloat() * (1f + i / 22f)).coerceIn(0f, 1f)
            }
            javax.swing.SwingUtilities.invokeLater { spectrum = out }
        }
        p.setOnEndOfMedia {
            scope.launch {
                if (SleepTimer.consumeEndOfSong()) {
                    isPlaying = false
                    fx { p.pause(); p.seek(Duration.ZERO) }
                } else next()
            }
        }
        p.setOnError { scope.launch { error = "No se ha podido reproducir"; file.delete(); next() } }
    }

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
        val secs = Settings.crossfadeSec
        if (secs <= 0 || fadeJob != null || !isPlaying || isLoading || durationMs <= 0) return
        if (durationMs - positionMs > secs * 1000L || durationMs < secs * 3000L) return
        if (SleepTimer.endOfSong) return
        val nextSong = queue.getOrNull(index + 1) ?: return
        val nextFile = Downloads.fileFor(nextSong.id) ?: File(AppDirs.audio, nextSong.id + ".m4a").takeIf { it.exists() && it.length() > 10_000 } ?: return
        val old = player ?: return
        val oldTarget = level(current?.id)
        val target = level(nextSong.id)
        val incoming = MediaPlayer(Media(nextFile.toURI().toString()))
        incoming.volume = 0.0
        fx { incoming.play() }
        fading = old
        // La nueva pasa a ser "la actual" ya
        old.onEndOfMedia = null
        flushListened()
        index++
        player = incoming
        attach(incoming, nextFile)
        positionMs = 0
        durationMs = 0
        if (!Settings.privateSession) LibraryStore.recordPlay(nextSong)
        notifySong(nextSong)
        saveSession()
        prefetch()
        fadeJob = scope.launch {
            val steps = (secs * 10).coerceAtLeast(10)
            for (i in 1..steps) {
                val k = i.toDouble() / steps
                fx { incoming.volume = target * k; old.volume = oldTarget * (1 - k) }
                delay(secs * 1000L / steps)
            }
            fx { runCatching { old.stop(); old.dispose() } }
            fading = null
            fadeJob = null
        }
    }

    private fun disposePlayer() {
        val old = player ?: return
        player = null
        fx { runCatching { old.stop(); old.dispose() } }
    }

    private fun prefetch() {
        queue.getOrNull(index + 1)?.let { s -> scope.launch { runCatching { Loudness.fetch(s.id) }; runCatching { audioFile(s) } } }
    }

    /** Al acabar la cola, sigue con canciones parecidas (como en el móvil). */
    private fun autoplayRadio() {
        val seed = current ?: return
        if (!Settings.autoplay) {
            isPlaying = false
            player?.let { p -> fx { p.pause() } }
            return
        }
        scope.launch {
            val more = YouTubeMusic.radio(seed.id).map { it.song }.filter { s -> queue.none { it.id == s.id } }
            if (more.isNotEmpty()) {
                queue = queue + more
                index++
                load(autoPlay = true)
            } else {
                isPlaying = false
                player?.let { p -> fx { p.pause() } }
            }
        }
    }

    private suspend fun audioFile(song: Song): File {
        Downloads.fileFor(song.id)?.let { return it }
        val file = File(AppDirs.audio, song.id + ".m4a")
        if (file.exists() && file.length() > 10_000) return file
        val job = resolving.getOrPut(song.id) {
            scope.async(Dispatchers.IO) {
                val url = streamUrl(song.id)
                AudioFetcher.download(url, file) {}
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

    fun streamUrlFor(videoId: String): String = streamUrl(videoId)

    private fun streamUrl(videoId: String): String {
        val ex = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$videoId")
        ex.fetchPage()
        val usable = ex.audioStreams.filter { !it.content.isNullOrBlank() && it.isUrl }
        // JavaFX reproduce AAC (M4A); nos quedamos con la mejor calidad
        val m4a = usable.filter { it.format?.name.equals("m4a", true) }
        val best = (if (Settings.quality == 0) m4a.minByOrNull { it.averageBitrate } else m4a.maxByOrNull { it.averageBitrate })
            ?: throw java.io.IOException("Sin audio compatible")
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
            if (current?.id != null && f.name.startsWith(current!!.id)) return@forEach
            total -= f.length()
            f.delete()
        }
    }

    fun cacheBytes(): Long = AppDirs.audio.listFiles()?.sumOf { it.length() } ?: 0L

    fun clearCache() {
        AppDirs.audio.listFiles()?.forEach { f -> if (current?.id == null || !f.name.startsWith(current!!.id)) f.delete() }
    }

    private fun fx(block: () -> Unit) = Platform.runLater(block)

}
