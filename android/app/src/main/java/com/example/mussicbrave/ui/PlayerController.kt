package com.example.mussicbrave.ui

import com.example.mussicbrave.playback.onlyBest
import com.example.mussicbrave.tr
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import com.example.mussicbrave.Song
import com.example.mussicbrave.playback.CarQueue
import com.example.mussicbrave.playback.PlaybackService
import com.example.mussicbrave.ui.player.CoverMode
import com.example.mussicbrave.playback.PlaybackStore
import com.example.mussicbrave.playback.toMediaItem
import com.example.mussicbrave.playback.clip
import com.example.mussicbrave.playback.toSong
import kotlinx.coroutines.launch

/**
 * Puente entre la interfaz (Compose) y el servicio de reproducción en segundo plano.
 * Todo lo que se hace aquí (play, siguiente, cola…) lo ejecuta el servicio, así que sigue
 * funcionando aunque la app se cierre; aquí solo reflejamos su estado para pintarlo.
 */
class PlayerController(
    private val player: MediaController,
    private val store: PlaybackStore,
    private val onLibraryChanged: () -> Unit,
    private val onError: (String) -> Unit,
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
    /** Recomendaciones parecidas a una lista (para el aleatorio inteligente). */
    private val suggest: (suspend (songs: List<Song>, count: Int) -> List<Song>)? = null,
    private val settings: android.content.SharedPreferences? = null
) {
    // ---- Fundido entre canciones (segundos; 0 = desactivado)
    var crossfadeSeconds by mutableIntStateOf(settings?.getInt(PlaybackService.KEY_CROSSFADE_SECONDS, 0) ?: 0)
        private set

    fun updateCrossfade(seconds: Int) {
        crossfadeSeconds = seconds
        settings?.edit()?.putInt(PlaybackService.KEY_CROSSFADE_SECONDS, seconds)?.apply()
    }

    // ---- Sesión privada (como en Spotify): lo que escuches no cuenta para el historial ni las recomendaciones
    var privateSession by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_PRIVATE_SESSION, false) ?: false)
        private set

    fun updatePrivateSession(enabled: Boolean) {
        privateSession = enabled
        settings?.edit()?.putBoolean(PlaybackService.KEY_PRIVATE_SESSION, enabled)?.apply()
    }

    // ---- Calidad de audio: 0 = baja (ahorra datos), 1 = normal, 2 = alta
    var audioQuality by mutableIntStateOf(settings?.getInt(PlaybackService.KEY_AUDIO_QUALITY, 2) ?: 2)
        private set

    fun updateAudioQuality(value: Int) {
        audioQuality = value
        settings?.edit()?.putInt(PlaybackService.KEY_AUDIO_QUALITY, value)?.apply()
    }

    /** La de los datos móviles; -1 = la misma. */
    var mobileQuality by mutableIntStateOf(settings?.getInt(PlaybackService.KEY_MOBILE_QUALITY, -1) ?: -1)
        private set

    fun updateMobileQuality(value: Int) {
        mobileQuality = value
        settings?.edit()?.putInt(PlaybackService.KEY_MOBILE_QUALITY, value)?.apply()
    }

    /** Igualar el volumen entre canciones (activado por defecto). */
    var levelVolume by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_LEVEL_VOLUME, true) ?: true)
        private set

    fun updateLevelVolume(value: Boolean) {
        levelVolume = value
        settings?.edit()?.putBoolean(PlaybackService.KEY_LEVEL_VOLUME, value)?.apply()
    }

    /** Qué hacer cuando la abre Gemini: escucharte, poner tus me gusta, seguir con lo último o nada. */
    var onGemini by mutableStateOf(settings?.getInt(KEY_GEMINI, GEMINI_LISTEN) ?: GEMINI_LISTEN)
        private set

    fun updateOnGemini(value: Int) {
        onGemini = value
        settings?.edit()?.putInt(KEY_GEMINI, value)?.apply()
    }

    /** Lo mismo por los dos lados, para un solo auricular. */
    var mono by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_MONO, false) ?: false)
        private set
    fun updateMono(value: Boolean) { mono = value; settings?.edit()?.putBoolean(PlaybackService.KEY_MONO, value)?.apply() }

    /** Sin el silencio del principio y del final (activado por defecto). */
    var skipSilence by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_SKIP_SILENCE, true) ?: true)
        private set

    fun updateSkipSilence(value: Boolean) {
        skipSilence = value
        settings?.edit()?.putBoolean(PlaybackService.KEY_SKIP_SILENCE, value)?.apply()
    }

    /** El verso que suena, en la notificación. */
    var lyricsOutside by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_LYRICS_OUTSIDE, false) ?: false)
        private set

    fun updateLyricsOutside(value: Boolean) {
        lyricsOutside = value
        settings?.edit()?.putBoolean(PlaybackService.KEY_LYRICS_OUTSIDE, value)?.apply()
    }

    /** Seguir sola al volver a conectar los cascos o el coche. */
    var backOn by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_BACK_ON, false) ?: false)
        private set

    fun updateBackOn(value: Boolean) {
        backOn = value
        settings?.edit()?.putBoolean(PlaybackService.KEY_BACK_ON, value)?.apply()
    }

    /** La portada en movimiento, a elegir en Ajustes → Apariencia. Quien la tenía quitada sigue sin ella. */
    var coverMode by mutableStateOf(CoverMode.of(settings?.getString(KEY_COVER, null), settings?.getBoolean("living_cover", true) ?: true))
        private set

    fun updateCoverMode(value: CoverMode) {
        coverMode = value
        settings?.edit()?.putString(KEY_COVER, value.name)?.apply()
    }

    /** Pide al servicio el id de sesión de audio (para abrir el ecualizador del sistema). */
    fun requestAudioSession(onResult: (Int) -> Unit) {
        val future = player.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_GET_AUDIO_SESSION, Bundle.EMPTY), Bundle.EMPTY)
        future.addListener({
            runCatching { future.get().extras.getInt(PlaybackService.KEY_AUDIO_SESSION) }.getOrNull()?.let(onResult)
        }, { it.run() })
    }

    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var currentIndex by mutableIntStateOf(0)
        private set
    var currentSong by mutableStateOf<Song?>(null)
        private set
    /** Videoclip cuyo audio suena en lugar del de la canción (los que duran distinto), o null. */
    var clip by mutableStateOf<String?>(null)
        private set
    /** La que sonará después, también en aleatorio. */
    val nextSong: Song? get() = player.nextMediaItemIndex.takeIf { it in 0 until player.mediaItemCount }?.let { player.getMediaItemAt(it).toSong() }

    /** La canción (la que suena o la siguiente) pasa a sonar con el audio de su videoclip. */
    fun useClip(songId: String, clip: String, clipMs: Long) {
        player.sendCustomCommand(
            SessionCommand(PlaybackService.COMMAND_SET_CLIP, Bundle.EMPTY),
            Bundle().apply { putString(PlaybackService.KEY_SONG, songId); putString(PlaybackService.KEY_CLIP, clip); putLong(PlaybackService.KEY_CLIP_MS, clipMs) }
        )
    }

    /** Vuelve al audio de las canciones; sin [current], la que suena se queda como está. */
    fun useSongs(current: Boolean) {
        player.sendCustomCommand(
            SessionCommand(PlaybackService.COMMAND_CLEAR_CLIPS, Bundle.EMPTY),
            Bundle().apply { putBoolean(PlaybackService.KEY_ENABLED, current) }
        )
    }

    /** "Quiere sonar" (incluye mientras carga), que es lo que debe reflejar el botón de play. */
    /** Han pedido ver la letra desde fuera del reproductor. */
    var lyricsAsked by mutableStateOf(false)
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var duration by mutableFloatStateOf(0f)
        private set
    var source by mutableStateOf("")
        private set

    /** Cambia cada vez que la canción salta a otro punto: en pausa, la barra solo se mueve entonces. */
    var jumps by mutableIntStateOf(0)
        private set

    /** 1 = hacia delante, -1 = hacia atrás. Se usa para animar el cambio de portada. */
    var direction by mutableIntStateOf(1)
        private set

    private var shuffleState by mutableStateOf(false)
    var shuffle: Boolean
        get() = shuffleState
        set(value) {
            player.shuffleModeEnabled = value
        }

    // ---- Aleatorio inteligente (como Spotify): mezcla tus canciones con recomendaciones parecidas
    var smartShuffle by mutableStateOf(false)
        private set
    /** Canciones añadidas por el aleatorio inteligente (se marcan con ✨ en la cola). */
    var smartIds by mutableStateOf<Set<String>>(emptySet())
        private set
    private var smartJob: kotlinx.coroutines.Job? = null

    /** Botón de aleatorio: apagado → aleatorio → aleatorio inteligente → apagado. */
    fun cycleShuffle() {
        when {
            !shuffle -> shuffle = true
            !smartShuffle && suggest != null -> enableSmartShuffle()
            else -> {
                disableSmartShuffle()
                shuffle = false
            }
        }
    }

    private fun enableSmartShuffle() {
        smartShuffle = true
        player.shuffleModeEnabled = true
        addSmartSongs()
    }

    private fun addSmartSongs() {
        val suggest = suggest ?: return
        val base = queue.filter { it.id !in smartIds }
        if (base.isEmpty()) return
        smartJob?.cancel()
        smartJob = scope?.launch {
            val count = (base.size / 3).coerceIn(3, 30)
            val known = queue.map { it.id }.toSet()
            val extra = runCatching { suggest(base, count) }.getOrDefault(emptyList())
                .filter { it.id !in known }.take(count)
            if (!smartShuffle || extra.isEmpty()) return@launch
            smartIds = smartIds + extra.map { it.id }
            // Repartidas al azar entre las que quedan por sonar
            if (!CarQueue.add(extra, mixed = true)) player.addMediaItems(extra.map { it.toMediaItem() })
        }
    }

    private fun disableSmartShuffle() {
        smartShuffle = false
        smartJob?.cancel()
        val ids = smartIds
        smartIds = emptySet()
        for (i in player.mediaItemCount - 1 downTo 0) {
            if (i != player.currentMediaItemIndex && player.getMediaItemAt(i).mediaId in ids) player.removeMediaItem(i)
        }
    }

    /** Repetir: nada, la cola entera o la que suena (Player.REPEAT_MODE_…). */
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set

    /** Botón de repetir: apagado → toda la cola → solo esta → apagado. */
    fun cycleRepeat() {
        player.repeatMode = when (repeat) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private var autoplayState by mutableStateOf(settings?.getBoolean(PlaybackService.KEY_AUTOPLAY, true) ?: true)
    var autoplay: Boolean
        get() = autoplayState
        set(value) {
            autoplayState = value
            settings?.edit()?.putBoolean(PlaybackService.KEY_AUTOPLAY, value)?.apply()
        }

    /** Los ajustes los aplica el servicio, que mira dónde se guardan. Si se cambian hablando, aquí se vuelven a leer. */
    private val settingsWatch = android.content.SharedPreferences.OnSharedPreferenceChangeListener { s, key ->
        when (key) {
            PlaybackService.KEY_CROSSFADE_SECONDS -> crossfadeSeconds = s.getInt(key, 0)
            PlaybackService.KEY_PRIVATE_SESSION -> privateSession = s.getBoolean(key, false)
            PlaybackService.KEY_AUDIO_QUALITY -> audioQuality = s.getInt(key, 2)
            PlaybackService.KEY_MOBILE_QUALITY -> mobileQuality = s.getInt(key, -1)
            PlaybackService.KEY_LEVEL_VOLUME -> levelVolume = s.getBoolean(key, true)
            PlaybackService.KEY_SKIP_SILENCE -> skipSilence = s.getBoolean(key, true)
            PlaybackService.KEY_MONO -> mono = s.getBoolean(key, false)
            PlaybackService.KEY_AUTOPLAY -> autoplayState = s.getBoolean(key, true)
            KEY_COVER -> coverMode = CoverMode.of(s.getString(key, null), true)
        }
    }
    init { settings?.registerOnSharedPreferenceChangeListener(settingsWatch) }

    private val listener = object : Player.Listener {
        override fun onTimelineChanged(timeline: Timeline, reason: Int) = syncQueue()

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val newIndex = player.currentMediaItemIndex
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                direction = if (newIndex >= currentIndex) 1 else -1
            }
            syncCurrent()
            // El servicio guarda la canción en el historial: refrescamos la biblioteca
            onLibraryChanged()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            isPlaying = playWhenReady
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { jumps++ }

        override fun onPlaybackStateChanged(playbackState: Int) {
            isBuffering = playbackState == Player.STATE_BUFFERING
            syncDuration()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            shuffleState = shuffleModeEnabled
            // Si se quita el aleatorio desde fuera (notificación, coche…), también el inteligente
            if (!shuffleModeEnabled && smartShuffle) disableSmartShuffle()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            repeat = repeatMode
        }

        override fun onPlayerError(error: PlaybackException) {
            onError(tr("No se ha podido reproducir {0}", currentSong?.title ?: tr("la canción")))
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED) || events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                syncDuration()
            }
        }
    }

    init {
        player.addListener(listener)
        // Si el servicio ya estaba sonando (p. ej. al volver a abrir la app), recuperamos su estado
        syncQueue()
        isPlaying = player.playWhenReady
        shuffleState = player.shuffleModeEnabled
        repeat = player.repeatMode
        syncDuration()
        if (currentSong != null) source = store.loadSource().ifBlank { tr("Tu música") }
    }

    fun release() {
        player.removeListener(listener)
        settings?.unregisterOnSharedPreferenceChangeListener(settingsWatch)
    }

    private fun syncQueue() {
        queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() }
        syncCurrent()
    }

    private fun syncCurrent() {
        currentIndex = player.currentMediaItemIndex.coerceAtLeast(0)
        currentSong = player.currentMediaItem?.toSong()
        clip = player.currentMediaItem?.clip
        syncDuration()
    }

    private fun syncDuration() {
        val d = player.duration
        duration = if (d == C.TIME_UNSET || d <= 0 || com.example.mussicbrave.Stations.isOne(player.currentMediaItem?.mediaId)) 0f else d / 1000f
        if (duration > 0) player.currentMediaItem?.takeIf { it.clip == null }?.let { com.example.mussicbrave.Lengths.note(it.mediaId, d) }
    }

    // ------------------------------------------------------------------ Acciones

    /** Lo que has metido tú en la cola: al poner otra lista se ofrece recuperar lo que no llegó a sonar. */
    private val queuedByHand = HashSet<String>()
    var onQueueLost: ((List<Song>) -> Unit)? = null

    /** «Solo los estribillos» de [songs]. Se espera un poco a saber dónde está el primero, para empezar ya por él. */
    fun playBest(songs: List<Song>, sourceName: String) {
        if (songs.isEmpty()) return
        val before = player.currentMediaItem
        scope?.launch {
            kotlinx.coroutines.withTimeoutOrNull(2_500) { com.example.mussicbrave.Best.find(songs[0]) }
            if (player.currentMediaItem?.mediaId != before?.mediaId) return@launch // mientras tanto ha puesto otra cosa
            com.example.mussicbrave.Best.start(songs)
            playFrom(songs, 0, sourceName, com.example.mussicbrave.Best.cut(songs[0].id, 0)?.from ?: 0L, best = true)
        }
    }

    fun playFrom(songs: List<Song>, index: Int, sourceName: String, startMs: Long = 0L, best: Boolean = false) {
        if (songs.isEmpty() || index !in songs.indices) return
        val fm = com.example.mussicbrave.Stations
        if (fm.isOne(songs[index].id) && fm.known(songs[index].id) == null) {
            scope?.launch { if (fm.find(songs[index].id) != null) songs.filter { fm.known(it.id) != null }.let { all -> playFrom(all, all.indexOf(songs[index]), sourceName) } }
            return
        }
        val lost = if (queuedByHand.isEmpty() || com.example.mussicbrave.Jam.active) emptyList()
        else songs.mapTo(HashSet()) { it.id }.let { new -> upcoming().filter { it.id in queuedByHand && it.id !in new }.distinctBy { it.id } }
        queuedByHand.clear()
        direction = 1
        com.example.mussicbrave.playback.LastQueue.leaving(songs, source)
        source = sourceName
        store.saveSource(sourceName)
        if (!best) com.example.mussicbrave.Best.stop()
        player.setMediaItems(songs.map { s -> s.toMediaItem().let { if (best) it.onlyBest() else it } }, index, if (com.example.mussicbrave.Stations.isOne(songs[index].id)) C.TIME_UNSET else startMs.coerceAtLeast(0L))
        player.prepare()
        player.play()
        // Lista nueva: si el aleatorio inteligente está activo, le busca sus recomendaciones
        smartIds = emptySet()
        if (smartShuffle) scope?.launch { kotlinx.coroutines.delay(300); addSmartSongs() }
        if (lost.isNotEmpty()) onQueueLost?.invoke(lost)
    }

    /** Para pasar la música al PC: dónde va la canción actual (ms) y pausar aquí. */
    val currentPositionMs: Long get() {
        val told = player.currentPosition
        // El mando calcula la posición entre aviso y aviso, y al saltar o seguir se va hasta un cuarto de segundo:
        // se le pregunta al propio reproductor (salvo que aún no haya atendido un salto recién pedido)
        val real = PlaybackService.live?.takeIf { it.currentMediaItemIndex == player.currentMediaItemIndex }?.currentPosition ?: told
        return (if (kotlin.math.abs(real - told) < 1000) real else told).coerceAtLeast(0)
    }

    fun pause() {
        player.pause()
    }

    fun togglePlayPause() {
        if (player.mediaItemCount == 0) return
        if (player.playWhenReady) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.play()
        }
    }

    fun next() {
        direction = 1
        if (player.hasNextMediaItem()) player.seekToNextMediaItem()
    }

    /** Si la canción lleva más de 3 s, vuelve al principio; si no, va a la anterior (como Spotify). */
    fun previous() {
        direction = -1
        player.seekToPrevious()
    }

    fun playNext(song: Song) = playNext(listOf(song))

    fun playNext(songs: List<Song>) {
        if (songs.isEmpty()) return
        if (player.mediaItemCount == 0) {
            playFrom(songs, 0, songs.first().title)
            return
        }
        queuedByHand += songs.map { it.id }
        if (!CarQueue.add(songs, first = true)) player.addMediaItems(player.currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
    }

    /** "Añadir a la cola": al final de lo que tengas pendiente. */
    fun addToQueue(song: Song) = addToQueue(listOf(song))

    fun addToQueue(songs: List<Song>) {
        if (songs.isEmpty()) return
        if (player.mediaItemCount == 0) {
            playFrom(songs, 0, songs.first().title)
            return
        }
        queuedByHand += songs.map { it.id }
        if (!CarQueue.add(songs)) player.addMediaItems(songs.map { it.toMediaItem() })
    }

    // Las posiciones de aquí abajo cuentan desde la siguiente, en el orden en que va a sonar (ver [upcoming])

    /** Lo que viene después, en el orden en que va a sonar (también en aleatorio). */
    fun upcoming(): List<Song> = CarQueue.upcoming()

    /** Mover una canción de la cola (arrastrándola). */
    fun moveInQueue(from: Int, to: Int) { CarQueue.move(from, to) }

    fun removeFromQueue(at: Int) { CarQueue.remove(at) }

    fun jumpInQueue(at: Int) {
        direction = 1
        CarQueue.jump(at)
    }

    /** Deja solo lo que suena. Devuelve cómo deshacerlo. */
    fun clearUpcoming(): () -> Unit {
        val now = currentSong?.id
        val songs = CarQueue.clear()
        return { if (currentSong?.id == now) CarQueue.add(songs) }
    }

    /** Vuelve a lo que sonaba antes de poner esto, por donde iba. */
    fun playBefore() {
        val w = com.example.mussicbrave.playback.LastQueue.back(source) ?: return
        queuedByHand.clear()
        direction = 1
        source = w.source
        store.saveSource(w.source)
        smartIds = emptySet()
    }

    /** Reproduce una lista en orden aleatorio. */
    fun playShuffled(songs: List<Song>, sourceName: String) {
        if (songs.isEmpty()) return
        player.shuffleModeEnabled = true
        playFrom(songs, com.example.mussicbrave.Shuffle.start(songs), sourceName)
    }

    /** Pone un episodio y, detrás, los que salieron después. Sigue por donde lo dejaste. */
    fun playEpisode(list: List<com.example.mussicbrave.Episode>, chosen: com.example.mussicbrave.Episode, show: com.example.mussicbrave.Podcast?) {
        val queue = com.example.mussicbrave.episodesFrom(list, chosen)
        com.example.mussicbrave.Podcasts.know(queue, show)
        player.shuffleModeEnabled = false
        playFrom(queue.map { it.song }, 0, show?.name ?: tr("Pódcasts"), com.example.mussicbrave.Podcasts.resumeAt(chosen.song.id))
    }

    /** Pone una emisora; las demás de la lista quedan detrás: «siguiente» es cambiar de emisora. false: en un Jam no se puede. */
    fun playStation(list: List<com.example.mussicbrave.Station>, chosen: com.example.mussicbrave.Station): Boolean {
        if (com.example.mussicbrave.Jam.active) return false
        val at = list.indexOf(chosen); val queue = if (at < 0) listOf(chosen) else list.drop((at - 20).coerceAtLeast(0)).take(60)
        com.example.mussicbrave.Stations.know(queue)
        player.shuffleModeEnabled = false
        player.repeatMode = Player.REPEAT_MODE_OFF
        if (smartShuffle) disableSmartShuffle()
        playFrom(queue.map { it.song }, queue.indexOf(chosen), tr("Radio en directo"))
        return true
    }

    val speed: Float get() = player.playbackParameters.speed

    /** La velocidad de los pódcasts, y ya la del que suena. */
    fun changeSpeed(v: Float) {
        com.example.mussicbrave.Podcasts.changeSpeed(v)
        player.setPlaybackSpeed(v)
    }

    fun seek(seconds: Float) {
        player.seekTo((seconds * 1000).toLong())
    }

    /** Posición actual en segundos. MediaController la extrapola sola, así que la barra avanza suave. */
    fun estimatedPosition(): Float = currentPositionMs / 1000f

    /** Pide al servicio que actualice el corazón de la notificación (tras dar "me gusta" desde la app). */
    fun refreshNotificationLike() {
        player.sendCustomCommand(SessionCommand(PlaybackService.COMMAND_REFRESH_LIKE, Bundle.EMPTY), Bundle.EMPTY)
    }

    companion object {
        private const val KEY_GEMINI = "on_gemini"
        const val KEY_COVER = "cover_mode"
        const val GEMINI_LISTEN = 0
        const val GEMINI_LIKED = 1
        const val GEMINI_GO_ON = 2
        const val GEMINI_NOTHING = 3
    }
}
