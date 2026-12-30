package com.example.mussicbrave.playback

import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Stations
import com.example.mussicbrave.Cuts
import com.example.mussicbrave.Practice
import com.example.mussicbrave.R
import com.example.mussicbrave.tr
import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.SessionError
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.withContext
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.Song
import com.example.mussicbrave.YouTubeRepository
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Servicio de reproducción en segundo plano (Media3).
 * Sigue sonando con la app cerrada o la pantalla apagada, y Media3 crea automáticamente
 * la notificación multimedia, los controles de la pantalla de bloqueo y los de auriculares/Bluetooth.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    private var crossfade: Crossfade? = null
    private var edgeSilence: EdgeSilence? = null
    private val leveler = VolumeLeveler()
    private lateinit var autoLibrary: AutoLibrary
    private val voiceFinder by lazy { VoiceFinder(this, db, autoLibrary) }
    private lateinit var db: PlaylistDatabaseHelper
    private lateinit var store: PlaybackStore
    private var restoring = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        db = PlaylistDatabaseHelper(this)
        store = PlaybackStore(this)
        autoLibrary = AutoLibrary(this, db)
        // Para que el aleatorio deje para más tarde lo de estos días
        scope.launch(Dispatchers.IO) { runCatching { com.example.mussicbrave.Shuffle.learn(db.getPlayEvents(System.currentTimeMillis() - com.example.mussicbrave.Shuffle.MEMORY, 5_000).groupBy({ it.song.id }, { it.timestamp }).mapValues { it.value.max() }) } }
        StreamResolver.moves = getSharedPreferences("audio_moves", MODE_PRIVATE)
        AudioCache.cloudDir = java.io.File(cacheDir, "soundcloud")
        StreamResolver.warmUp()
        stopAlarmNow = { keep -> scope.launch { stopAlarm(keep) } }
        refreshButtons = { scope.launch { updateLikeButton() } }
        com.example.mussicbrave.JamAndroid.queue = { songs -> scope.launch { applyJam(songs) } }
        // Copia de seguridad semanal también cuando solo se usa desde el coche o el widget
        Thread {
            // Una vez: quitar escuchas repetidas (llegaban por la cuenta y por el enlace con el PC y se sumaban)
            val settings = getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE)
            if (!settings.getBoolean("plays_dedup_v1", false)) {
                runCatching {
                    val removed = db.removeDuplicatePlays()
                    if (removed > 0) com.example.mussicbrave.recommend.TasteEngine.invalidateProfile()
                    android.util.Log.e("PlaysDedup", "escuchas repetidas quitadas: $removed")
                }
                settings.edit().putBoolean("plays_dedup_v1", true).apply()
            }
            com.example.mussicbrave.Backup.autoBackupIfDue(this)
            // Y la copia en la nube (una vez al día si hay cuenta y algo ha cambiado)
            com.example.mussicbrave.CloudAccount.autoBackupIfDue(this)
        }.start()

        // Los elementos de la cola usan URIs "yt:<id>". Al cargarlos se busca primero en las descargas,
        // luego en la caché de lo escuchado y, si no, se obtiene la URL real del audio de YouTube.
        OfflineDownloads.init(this)
        val playbackFactory = AudioCache.playbackFactory(this)

        // Empezamos a sonar con solo 0,5 s de audio descargado (por defecto ExoPlayer espera 2,5 s)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 20_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500
            )
            // Lo que acaba de sonar sigue en memoria (1 MB por minuto): repetir un trozo o volver atrás es al momento
            .setBackBuffer(90_000, true)
            .build()

        val player = ExoPlayer.Builder(this, EdgeSilence.renderers(this))
            .setMediaSourceFactory(SongsAndRadio(this, DefaultMediaSourceFactory(this).setDataSourceFactory(playbackFactory).setLoadErrorHandlingPolicy(NoSignal.Policy(this))))
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true) // pausa al desconectar los auriculares
            .setWakeMode(C.WAKE_MODE_NETWORK)  // mantiene CPU y wifi despiertos con la pantalla apagada
            .build()
        player.addListener(PlayerEvents(player))
        NoSignal(this, player, scope)
        player.addListener(RadioWatch(player))
        live = player
        val shown = CarPlayer(player)
        scope.launch { androidx.compose.runtime.snapshotFlow { Stations.now?.text }.collect(shown::air) }
        carNote = { title, below -> if (title == null || mediaSession?.connectedControllers?.any { it.packageName in CARS } == true) shown.note(title, below, if (title == null) null else CarArt.bubble(when { Assistant.state == Assistant.State.LISTENING -> "listens"; Assistant.says.isEmpty() -> "thinks"; else -> "talks" })) }

        // Igualar volumen entre canciones (activado por defecto, como en Spotify)
        obey(KEY_LEVEL_VOLUME)
        leveler.attach("main", player.audioSessionId)
        AppEqualizer.attach(this, "main", player.audioSessionId)

        edgeSilence = EdgeSilence(player, scope)
        obey(KEY_SKIP_SILENCE); obey(KEY_MONO)
        edgeSilence?.start()

        // Fundido entre canciones: un segundo reproductor ligero (sin foco de audio) para la que entra
        crossfade = Crossfade(player, scope) {
            ExoPlayer.Builder(this, EdgeSilence.renderers(this))
                .setMediaSourceFactory(SongsAndRadio(this, DefaultMediaSourceFactory(this).setDataSourceFactory(playbackFactory).setLoadErrorHandlingPolicy(NoSignal.Policy(this))))
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                    /* handleAudioFocus = */ false
                )
                .build()
                .also { secondary ->
                    secondary.skipSilenceEnabled = edgeSilence?.enabled == true // solo suena el principio
                    leveler.attach("secondary", secondary.audioSessionId)
                    AppEqualizer.attach(this, "secondary", secondary.audioSessionId)
                }
        }
        for (key in listOf(KEY_CROSSFADE_SECONDS, KEY_PRIVATE_SESSION, KEY_AUDIO_QUALITY, KEY_AUTOPLAY)) obey(key)
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).registerDefaultNetworkCallback(netWatch) }
        crossfade?.start()
        settings.registerOnSharedPreferenceChangeListener(settingsWatch)
        // Que el ecualizador del sistema (p. ej. SoundAlive de Samsung) pueda actuar sobre nuestra música
        runCatching {
            sendBroadcast(
                Intent(android.media.audiofx.AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION)
                    .putExtra(android.media.audiofx.AudioEffect.EXTRA_AUDIO_SESSION, player.audioSessionId)
                    .putExtra(android.media.audiofx.AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                    .putExtra(android.media.audiofx.AudioEffect.EXTRA_CONTENT_TYPE, android.media.audiofx.AudioEffect.CONTENT_TYPE_MUSIC)
            )
        }

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Antes de anunciarse: quien se conecta (el coche) ve ya la última canción. Si la recibe vacía y luego cambia, la tarjeta del coche se queda en blanco
        restoreLastSession(player)
        mediaSession = MediaLibrarySession.Builder(this, shown, LibraryCallback())
            .setSessionActivity(openApp)
            .setBitmapLoader(SquareArtworkLoader(DataSourceBitmapLoader(this)))
            .build()
        // Notificación de reproducción con el logo de AgommMusic en la barra de estado
        setMediaNotificationProvider(
            androidx.media3.session.DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(com.example.mussicbrave.R.drawable.ic_notif_logo)
            }
        )
        updateLikeButton()
        Casting.attach(this, player, scope)
        WidgetUpdater.update(this, player.currentMediaItem?.toSong(), false)
        watchSleepTimer(player)
        watchPractice(player)
        watchCuts(player)
        val lit = screenOn(this, scope)
        com.example.mussicbrave.ui.FloatLyrics.watch(this, player, lit, scope)
        obey(KEY_LYRICS_OUTSIDE)
        lyricsOutside(player, scope, lyricsOut, lit, { mediaSession?.connectedControllers?.any { it.packageName in CARS } == true }, shown::sing)
        BackOn(player) { settings.getBoolean(KEY_BACK_ON, false) && !Casting.active }.also { player.addListener(it); it.watch(AppEqualizer.output, scope) }
        watchLibraryForCar()
        // Limpieza del registro de escuchas para que nunca ocupe demasiado
        scope.launch(Dispatchers.IO) { runCatching { db.prunePlayEvents() } }
    }

    /** Lo elegido en el coche para una canción de la cola («qué hacer|canción»). */
    private fun carAction(mediaId: String) {
        val next = CarQueue.upcoming()
        val at = next.indexOfFirst { it.id == mediaId.substringAfterLast(AutoLibrary.SEP) }
        if (at < 0) return
        when (mediaId.substringBeforeLast(AutoLibrary.SEP)) {
            AutoLibrary.DO_NOW -> CarQueue.jump(at)
            AutoLibrary.DO_NEXT -> CarQueue.move(at, 0)
            AutoLibrary.DO_LAST -> CarQueue.move(at, next.lastIndex)
            AutoLibrary.DO_REMOVE -> CarQueue.remove(at)
        }
        carQueueChanged()
    }

    private val settings by lazy { getSharedPreferences(SETTINGS_PREFS, MODE_PRIVATE) }
    private val settingsWatch = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> obey(key) }

    /** Aplica un ajuste: al arrancar y cada vez que se cambia, en su pantalla o hablando. */
    /** Con datos móviles (o un Wi-Fi de pago), la calidad que se haya puesto para ellos; si no se ha puesto, la de siempre. */
    private fun chooseQuality() {
        val always = settings.getInt(KEY_AUDIO_QUALITY, 2); val mobile = settings.getInt(KEY_MOBILE_QUALITY, -1)
        StreamResolver.quality = if (metered && mobile >= 0) mobile else always
        // De vuelta al Wi-Fi: lo que se guardó con menos calidad se vuelve a bajar en la buena, menos lo que está sonando y lo de al lado
        if (!metered && mobile in 0 until always) android.os.Handler(mainLooper).post {
            val p = live
            val busy = if (p == null) emptySet() else (p.currentMediaItemIndex - 3..p.currentMediaItemIndex + 3).filter { it in 0 until p.mediaItemCount }.map { p.getMediaItemAt(it).mediaId }.toSet()
            Thread { AudioCache.dropBelow(always, busy) }.start()
        }
    }
    @Volatile private var metered = false
    private val netWatch = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: android.net.Network, caps: android.net.NetworkCapabilities) {
            val now = !caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            if (now != metered) { metered = now; chooseQuality() }
        }
    }

    private val lyricsOut = kotlinx.coroutines.flow.MutableStateFlow(false)

    private fun obey(key: String?) {
        when (key) {
            KEY_LEVEL_VOLUME -> leveler.enabled = settings.getBoolean(key, true)
            KEY_SKIP_SILENCE -> edgeSilence?.enabled = settings.getBoolean(key, true)
            KEY_MONO -> VoiceDown.mono = settings.getBoolean(key, false)
            KEY_CROSSFADE_SECONDS -> crossfade?.durationMs = settings.getInt(key, 0) * 1000L
            KEY_PRIVATE_SESSION -> privateSession = settings.getBoolean(key, false)
            KEY_AUDIO_QUALITY, KEY_MOBILE_QUALITY -> chooseQuality()
            KEY_LYRICS_OUTSIDE -> lyricsOut.value = settings.getBoolean(key, false)
            KEY_AUTOPLAY -> autoplayEnabled = settings.getBoolean(key, true)
        }
    }

    /** Las que están en la cola por el Jam. */
    private var jamIds = emptySet<String>()

    /** La lista del Jam, en su orden, va justo detrás de lo que suena; lo que ya tenías en la cola queda después. */
    private fun applyJam(songs: List<Song>?) {
        if (songs == null) { jamIds = emptySet(); return } // ha terminado: lo que haya en la cola sigue
        val player = mediaSession?.player ?: return
        if (player.mediaItemCount == 0) {
            if (songs.isEmpty()) return
            player.setMediaItems(songs.map { it.toMediaItem() })
            player.prepare()
            player.play()
        } else {
            // Con aleatorio o repetir una, los votos no valdrían de nada
            player.shuffleModeEnabled = false
            player.repeatMode = Player.REPEAT_MODE_OFF
            val want = songs.map { it.id }
            val first = player.currentMediaItemIndex + 1
            for (i in player.mediaItemCount - 1 downTo first) player.getMediaItemAt(i).mediaId.let { if (it in jamIds && it !in want) player.removeMediaItem(i) }
            songs.forEachIndexed { k, s ->
                val at = first + k
                val had = (at until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == s.id }
                if (had == null) player.addMediaItem(at.coerceAtMost(player.mediaItemCount), s.toMediaItem()) else if (had != at) player.moveMediaItem(had, at)
            }
            if (player.playbackState == Player.STATE_ENDED && player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.play() }
        }
        jamIds = songs.mapTo(HashSet()) { it.id }
    }

    /** El coche vuelve a pedir la cola. Nunca debe fallar: se llama desde los avisos del reproductor. */
    private fun carQueueChanged() {
        runCatching { mediaSession?.notifyChildrenChanged(AutoLibrary.QUEUE, Int.MAX_VALUE, null) }
    }

    /** Si cambian tus me gusta, playlists o recientes, el coche vuelve a pedir esas carpetas. */
    private fun watchLibraryForCar() {
        // Si solo usas el coche (sin abrir la app), las recomendaciones se renuevan igualmente una vez al día
        scope.launch {
            delay(8_000)
            val cached = withContext(Dispatchers.IO) { com.example.mussicbrave.recommend.TasteEngine.loadCached(this@PlaybackService) }
            val now = System.currentTimeMillis()
            val today = ((now + java.util.TimeZone.getDefault().getOffset(now)) / (24 * 60 * 60 * 1000L)).toInt()
            if (cached == null || cached.dayKey != today || cached.nowMix == null) {
                runCatching { com.example.mussicbrave.recommend.TasteEngine.compute(this@PlaybackService, db, cached) }
                PlaybackEvents.notifyCarLibraryChanged()
            }
        }
        scope.launch {
            PlaybackEvents.carLibraryChanged.collectLatest {
                delay(300) // agrupa varios cambios seguidos en un solo aviso
                val session = mediaSession ?: return@collectLatest
                autoLibrary.invalidateRecs()
                listOf(
                    AutoLibrary.FOR_YOU, AutoLibrary.NOW, AutoLibrary.FOR_YOU_SONGS, AutoLibrary.DISCOVER, AutoLibrary.RADAR,
                    AutoLibrary.ON_REPEAT, AutoLibrary.REWIND, AutoLibrary.MEMORY, AutoLibrary.ARTISTS,
                    AutoLibrary.RECENT, AutoLibrary.LIKED, AutoLibrary.PLAYLISTS, AutoLibrary.DOWNLOADS
                ).plus(com.example.mussicbrave.Folders.all.map { AutoLibrary.FOLDER_PREFIX + it.id }).plus(com.example.mussicbrave.Podcasts.followed.map { AutoLibrary.PODCAST_PREFIX + it.id }).forEach { id ->
                    session.notifyChildrenChanged(id, Int.MAX_VALUE, null)
                }
                (1..com.example.mussicbrave.recommend.Taste.MIXES).forEach { session.notifyChildrenChanged("${AutoLibrary.MIX_PREFIX}$it", Int.MAX_VALUE, null) }
                db.getAllPlaylists().forEach { p ->
                    session.notifyChildrenChanged("${AutoLibrary.PLAYLIST_PREFIX}${p.id}", Int.MAX_VALUE, null)
                }
            }
        }
    }

    /** Recupera la última cola (en pausa) para poder seguir donde lo dejaste. */
    private fun restoreLastSession(player: ExoPlayer) {
        val session = store.load()?.takeIf { it.queue.isNotEmpty() } ?: return
        autoAdded += session.auto
        restoring = true
        try {
            // Si lo guardado está desajustado (índice fuera de la cola), empezamos por la primera
            val index = session.index.takeIf { it in session.queue.indices } ?: 0
            val position = if (Stations.isOne(session.queue[index].id)) C.TIME_UNSET else if (index == session.index) session.positionMs else 0L
            player.setMediaItems(session.queue.map { it.toMediaItem() }, index, position)
            player.repeatMode = session.repeat
            player.shuffleModeEnabled = session.shuffle
            // Preparada (sin sonar): se ve su duración y al dar a Play empieza al instante
            player.prepare()
        } catch (e: Exception) {
            // Una sesión guardada corrupta nunca debe impedir abrir la app
            player.clearMediaItems()
        } finally {
            restoring = false
        }
    }

    private fun saveSession() {
        val player = mediaSession?.player ?: return
        if (player.mediaItemCount == 0) return
        val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() }
        store.save(queue, player.currentMediaItemIndex, player.currentPosition, player.shuffleModeEnabled, player.repeatMode)
    }

    /** Practicar una canción ([Practice]): su velocidad y, si se repite un trozo, volver al principio al llegar al final. */
    private fun watchPractice(player: ExoPlayer) {
        scope.launch {
            var before: Practice.State? = null
            Practice.state.collectLatest { p ->
                if ((p ?: before) == null) return@collectLatest
                if ((before?.speed != p?.speed || before?.tone != p?.tone) && player.currentMediaItem?.mediaId == (p ?: before)?.songId) player.playbackParameters = androidx.media3.common.PlaybackParameters(p?.speed ?: 1f, Practice.pitchOf(p?.songId))
                before = p
                if (p == null || !p.loops) return@collectLatest
                val changes = PlayerChanges(player)
                try {
                    while (player.currentMediaItem?.mediaId == p.songId) {
                        // Hasta el final del todo, un pelín antes: si no, pasaría a la siguiente
                        val end = if (player.duration > 0) minOf(p.to, player.duration - 400) else p.to
                        val left = end - player.currentPosition
                        if (left <= 0 || player.currentPosition < p.from - 1_000) { player.seekTo(p.from); delay(80) }
                        // Los últimos instantes se cuentan aquí, para volver en su sitio
                        else if (left < 250 && player.isPlaying) delay((left / player.playbackParameters.speed).toLong().coerceAtLeast(5))
                        else changes.await(left - 200)
                    }
                } finally { changes.release() }
            }
        }
    }

    /**
     * Las canciones recortadas ([Cuts]): empieza por su sitio y, al llegar al final del trozo, salta al de la canción. Así acaba
     * como cualquier otra: el temporizador, el repetir y la siguiente van igual que siempre.
     */
    private fun watchCuts(player: ExoPlayer) {
        val changes = PlayerChanges(player)
        scope.launch { launch { Cuts.changed.collect { changes.again() } }; launch { com.example.mussicbrave.Best.changed.collect { changes.again() } }; Practice.state.collect { changes.again() } }
        scope.launch {
            try {
                while (true) {
                    val c = cutOf(player)
                    if (c == null || !player.isPlaying && !(player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)) { changes.await(null); continue }
                    val at = player.currentPosition; val end = player.duration
                    val left = if (c.to in 1 until end && at < c.to + Cuts.PAST) c.to - at else null
                    when {
                        at < c.from - 400 -> { player.seekTo(c.from); delay(60) }
                        left == null || at >= end - 1_000 -> changes.await(null)
                        left <= 0 -> { player.seekTo(end - 20); changes.await(null) }
                        left < 250 -> delay((left / player.playbackParameters.speed).toLong().coerceAtLeast(5))
                        else -> changes.await(left - 200)
                    }
                }
            } finally { changes.release() }
        }
    }

    /** El recorte de la que suena, si toca. Con el audio de su videoclip, en un Jam, en la tele o practicando un trozo, no. */
    private fun cutOf(player: ExoPlayer): Cuts.Cut? =
        player.currentMediaItem?.takeIf { it.clip == null && !Practice.looping && !Casting.active && com.example.mussicbrave.Jam.room == null }?.cut(player.duration.coerceAtLeast(0))

    /** Aplica el temporizador de apagado elegido en la app. */
    private fun watchSleepTimer(player: ExoPlayer) {
        scope.launch {
            SleepTimer.state.collectLatest { state ->
                player.pauseAtEndOfMediaItems = state is SleepTimer.State.EndOfSong
                if (state is SleepTimer.State.Chapter) while (true) {
                    delay(300)
                    val at = player.currentPosition
                    if (player.currentMediaItem?.mediaId != state.songId) return@collectLatest SleepTimer.cancel() // has puesto otra cosa
                    if (at < state.endMs) continue
                    // Si te has saltado partes, vale la que estés oyendo
                    if (at > state.endMs + 3_000) return@collectLatest SleepTimer.setChapter(state.songId, at)
                    player.pause(); return@collectLatest SleepTimer.cancel()
                }
                if (state is SleepTimer.State.At) {
                    // Fundido de salida en los últimos 15 s (como Spotify): no se corta de golpe
                    val fadeMs = 15_000L
                    delay((state.endsAtMs - System.currentTimeMillis() - fadeMs).coerceAtLeast(0L))
                    val start = player.volume
                    val steps = 30
                    try {
                        for (i in 1..steps) {
                            delay(fadeMs / steps)
                            player.volume = start * (1f - i.toFloat() / steps)
                        }
                        player.pause()
                        SleepTimer.cancel()
                    } finally {
                        player.volume = start // también si se cancela el temporizador a mitad del fundido
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ Despertador

    private var alarmJobs = listOf<kotlinx.coroutines.Job>()
    private var savedBeforeAlarm: Triple<List<MediaItem>, Int, Long>? = null
    private var modesBeforeAlarm = false to Player.REPEAT_MODE_OFF
    private var ringtone: android.media.Ringtone? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ALARM_START -> runCatching { startAlarm(intent.getIntExtra(MusicAlarm.EXTRA_ID, MusicAlarm.ringingId)) }.onFailure { playFallbackRingtone() }
            ACTION_QUICK_PLAY -> runCatching { quickPlay(intent.getStringExtra(EXTRA_SOURCE).orEmpty()) }
            ACTION_ALARM_STOP -> stopAlarm(keepPlaying = intent.getBooleanExtra(EXTRA_KEEP_PLAYING, false))
        }
        return super.onStartCommand(intent, flags, startId)
    }

    /** Widget de accesos rápidos: Me gusta (aleatorio), Descargas o Recientes empiezan a sonar. */
    private fun quickPlay(source: String) {
        val player = mediaSession?.player ?: return
        val songs = when (source) {
            QuickPlayWidget.SOURCE_LIKED -> com.example.mussicbrave.Shuffle.songs(db.getLikedSongs())
            QuickPlayWidget.SOURCE_DOWNLOADS -> OfflineDownloads.downloaded.value.values.filter { !Podcasts.isEpisode(it.id) }.let { com.example.mussicbrave.Shuffle.songs(it) }
            // La última que pusiste y, detrás, tus otras emisoras
            QuickPlayWidget.SOURCE_RADIO -> if (com.example.mussicbrave.Jam.active) emptyList() else (Stations.recent.take(1) + Stations.mine).distinctBy { it.id }.also(Stations::know).map { it.song }
            else -> db.getRecentHistory(50)
        }
        if (songs.isEmpty()) {
            // Nada que poner: abrimos la app para que elija
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        player.shuffleModeEnabled = false
        if (source == QuickPlayWidget.SOURCE_RADIO) player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItems(songs.take(200).map { it.toMediaItem() }, 0, if (source == QuickPlayWidget.SOURCE_RADIO) androidx.media3.common.C.TIME_UNSET else 0L)
        player.prepare()
        player.play()
    }

    private fun startAlarm(id: Int) {
        val player = live ?: return
        val config = MusicAlarm.get(this, id) ?: MusicAlarm.Alarm()
        var songs = when (config.kind) {
            "playlist" -> db.getSongsForPlaylist(config.playlistId)
            "liked" -> db.getLikedSongs()
            else -> config.songs
        }.ifEmpty { config.songs }.ifEmpty { db.getLikedSongs() }.ifEmpty { db.getRecentHistory(30) }
        // Con una emisora: detrás van tus me gusta, por si justo esa mañana no emite
        val station = songs.firstOrNull()?.takeIf { Stations.isOne(it.id) }
        if (station != null) songs = listOf(station) + com.example.mussicbrave.Shuffle.songs(db.getLikedSongs().ifEmpty { db.getRecentHistory(30) }).take(50)
        // Sin internet: lo descargado de esa lista (o cualquier descarga) para que suene igual
        if (!NoSignal.online(this)) {
            songs = songs.filter { OfflineDownloads.isDownloaded(it.id) }
                .ifEmpty { OfflineDownloads.downloaded.value.values.filter { !Podcasts.isEpisode(it.id) } }
        }
        if (config.shuffle && station == null) songs = com.example.mussicbrave.Shuffle.songs(songs)
        alarmRinging.value = true
        if (config.vibrate) startVibration()
        applyAlarmVolume(MusicAlarm.effectiveVolume(this, config))
        // Si nadie la para, se calla sola cuando diga su ajuste
        val autoStop = scope.launch {
            delay(config.ringMinutes.coerceAtLeast(1) * 60_000L)
            if (alarmRinging.value) {
                MusicAlarm.cancelRingingNotification(this@PlaybackService)
                stopAlarm()
            }
        }
        alarmJobs = listOf(autoStop)
        if (songs.isEmpty()) {
            playFallbackRingtone()
            return
        }
        Casting.disconnect() // la alarma suena siempre en el móvil
        crossfade?.cancel()
        // Guardamos lo que estabas escuchando para dejarlo igual al parar la alarma
        if (savedBeforeAlarm == null && player.mediaItemCount > 0) {
            modesBeforeAlarm = player.shuffleModeEnabled to player.repeatMode
            savedBeforeAlarm = Triple(
                (0 until player.mediaItemCount).map { player.getMediaItemAt(it) },
                player.currentMediaItemIndex,
                player.currentPosition
            )
        }
        // Suena por el canal de alarma: se oye aunque el móvil esté en silencio o con el volumen multimedia a 0
        player.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ false
        )
        val ramp = config.rampSeconds.coerceAtLeast(0)
        player.volume = if (ramp == 0) 1f else 0.12f
        player.shuffleModeEnabled = false
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItems(songs.take(100).map { it.toMediaItem() }, 0, 0L)
        player.prepare()
        player.play()
        alarmJobs = alarmJobs + listOf(
            // Despertar suave: el volumen sube poco a poco (lo que diga la alarma)
            scope.launch {
                for (i in 1..ramp) {
                    delay(1_000)
                    if (!alarmRinging.value) return@launch
                    player.volume = 0.12f + 0.88f * i / ramp
                }
            },
            // Si a los 25 s no ha empezado a sonar (sin red, YouTube caído…), tono de alarma del móvil
            scope.launch {
                delay(25_000)
                if (alarmRinging.value && !player.isPlaying && !pastRadio(player)) playFallbackRingtone()
                // La radio se puede cortar más tarde: se vigila mientras suena la alarma
                while (station != null && alarmRinging.value) {
                    delay(12_000)
                    if (alarmRinging.value && player.playWhenReady && !player.isPlaying && ringtone?.isPlaying != true && !pastRadio(player)) { delay(12_000); if (alarmRinging.value && player.playWhenReady && !player.isPlaying) playFallbackRingtone() }
                }
            },
        )
    }

    /** La alarma era con una emisora y no se oye: a lo que va detrás. Devuelve si había algo. */
    private fun pastRadio(player: Player): Boolean {
        if (!Stations.isOne(player.currentMediaItem?.mediaId) || !player.hasNextMediaItem()) return false
        player.seekToNextMediaItem(); player.prepare(); player.play(); return true
    }

    /** Volumen de alarma del móvil antes de sonar (para dejarlo como estaba). */
    private var previousAlarmVolume = -1

    private fun applyAlarmVolume(percent: Int) {
        if (percent < 0) return
        runCatching {
            val am = getSystemService(android.media.AudioManager::class.java)
            val stream = android.media.AudioManager.STREAM_ALARM
            val max = am.getStreamMaxVolume(stream)
            if (previousAlarmVolume < 0) previousAlarmVolume = am.getStreamVolume(stream)
            am.setStreamVolume(stream, (max * percent / 100f).toInt().coerceIn(1, max), 0)
        }
    }

    private fun restoreAlarmVolume() {
        if (previousAlarmVolume < 0) return
        runCatching {
            getSystemService(android.media.AudioManager::class.java)
                .setStreamVolume(android.media.AudioManager.STREAM_ALARM, previousAlarmVolume, 0)
        }
        previousAlarmVolume = -1
    }

    private fun vibrator(): android.os.Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            getSystemService(android.os.VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") getSystemService(android.os.Vibrator::class.java)

    private fun startVibration() {
        runCatching {
            val pattern = longArrayOf(0, 600, 900)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator()?.vibrate(
                    android.os.VibrationEffect.createWaveform(pattern, 0),
                    android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
                )
            } else @Suppress("DEPRECATION") vibrator()?.vibrate(pattern, 0)
        }
    }

    private fun stopVibration() {
        runCatching { vibrator()?.cancel() }
    }

    private fun playFallbackRingtone() {
        alarmRinging.value = true
        if (ringtone?.isPlaying == true) return
        runCatching {
            val uri = android.media.RingtoneManager.getActualDefaultRingtoneUri(this, android.media.RingtoneManager.TYPE_ALARM)
                ?: android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_ALARM)
            ringtone = android.media.RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM).build()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isLooping = true
                play()
            }
            (mediaSession?.player)?.pause()
        }
    }

    private fun stopAlarm(keepPlaying: Boolean = false) {
        if (!alarmRinging.value && ringtone == null) return
        alarmRinging.value = false
        alarmJobs.forEach { it.cancel() }
        alarmJobs = emptyList()
        stopVibration()
        restoreAlarmVolume()
        ringtone?.stop()
        ringtone = null
        live?.let { player ->
            if (!keepPlaying) {
                player.pause()
                // Vuelve tu cola de antes, en la misma canción y segundo (sin ponerla a sonar)
                savedBeforeAlarm?.let { (items, index, position) ->
                    runCatching { player.setMediaItems(items, index.coerceIn(0, items.lastIndex), position) }
                    player.shuffleModeEnabled = modesBeforeAlarm.first
                    player.repeatMode = modesBeforeAlarm.second
                }
            }
            savedBeforeAlarm = null // "Seguir escuchando": la música de la alarma continúa como siempre
            player.volume = 1f
            player.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true
            )
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveSession()
        super.onTaskRemoved(rootIntent)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onDestroy() {
        live = null; carNote = { _, _ -> }
        com.example.mussicbrave.JamAndroid.queue = null
        com.example.mussicbrave.PcLink.live(this, "music", false)
        stopAlarmNow = null
        refreshButtons = null
        settings.unregisterOnSharedPreferenceChangeListener(settingsWatch)
        runCatching { getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(netWatch) }
        saveSession()
        Casting.detach()
        scope.cancel()
        crossfade?.release()
        edgeSilence?.release()
        leveler.release()
        AppEqualizer.detachAll()
        AudioCache.cancelPreload()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ Audio del videoclip

    /** Se está cambiando el audio de la canción que suena: para el historial es la misma escucha. */
    private var swapping = false

    private fun setClip(songId: String, clip: String?, clipMs: Long) {
        val player = live ?: return
        val index = listOf(player.currentMediaItemIndex, player.nextMediaItemIndex)
            .firstOrNull { it in 0 until player.mediaItemCount && player.getMediaItemAt(it).mediaId == songId } ?: return
        useAudio(player, index, clip, clipMs)
    }

    private fun clearClips(alsoCurrent: Boolean, keep: Int = C.INDEX_UNSET) {
        val player = live ?: return
        for (i in 0 until player.mediaItemCount) {
            if (i != keep && (alsoCurrent || i != player.currentMediaItemIndex)) useAudio(player, i, null, 0)
        }
    }

    /** Las posiciones de la cola en el orden del aleatorio. */
    private fun shuffleTurns(player: Player): IntArray {
        val timeline = player.currentTimeline
        return generateSequence(timeline.getFirstWindowIndex(true)) { timeline.getNextWindowIndex(it, Player.REPEAT_MODE_OFF, true) }
            .takeWhile { it != C.INDEX_UNSET }.toList().toIntArray()
    }

    /** Cambia de dónde sale el audio de una canción de la cola; si es la que suena, sigue en el mismo segundo. */
    private fun useAudio(player: ExoPlayer, index: Int, clip: String?, clipMs: Long) {
        val item = player.getMediaItemAt(index)
        if (item.clip == clip) return
        val current = index == player.currentMediaItemIndex
        // Si el otro es más corto y ya habría terminado, sus últimos segundos
        val length = if (clip != null) clipMs else (VideoFinder.known(item.mediaId)?.songSeconds ?: 0) * 1000L
        val position = player.currentPosition.let { if (length > 0) it.coerceAtMost((length - 10_000).coerceAtLeast(0)) else it }
        // Media3 quita la canción y la mete de nuevo, con otro turno en el aleatorio: se le deja el suyo
        val order = shuffleTurns(player)
        swapping = current
        try {
            player.replaceMediaItem(index, item.withClip(clip))
            if (order.size == player.mediaItemCount) player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
            if (current) player.seekTo(index, position)
        } finally {
            swapping = false
        }
    }

    // ------------------------------------------------------------------ Eventos del reproductor

    private inner class PlayerEvents(private val player: ExoPlayer) : Player.Listener {

        private var retriedId: String? = null
        private var restartedId: String? = null

        /** Lo que ya ha sonado de esta cola, para que el aleatorio no se deje nada ni lo repita. */
        private val heard = HashSet<String>()

        init {
            // Por dónde va el episodio, por si la app se cierra de golpe
            scope.launch {
                val changes = PlayerChanges(player)
                while (true) {
                    changes.await(5_000L.takeIf { player.duration >= com.example.mussicbrave.LongMixes.LONG || player.currentMediaItem?.mediaId?.let(Podcasts::isEpisode) == true })
                    if (player.isPlaying) tellEpisode(player.currentMediaItem?.mediaId, player.currentPosition, player.duration)
                }
            }
        }

        private fun tellEpisode(id: String?, at: Long, length: Long, ended: Boolean = false) {
            if (id == null || com.example.mussicbrave.LocalMusic.isOne(id)) return
            if (Podcasts.isEpisode(id)) Podcasts.tell(id, at, length.coerceAtLeast(0), ended)
            else if (com.example.mussicbrave.Jam.room == null) com.example.mussicbrave.LongMixes.tell(id, at, length, ended)
        }

        // ---- Medición de lo escuchado (alimenta el motor de recomendaciones)
        private var trackedSong: Song? = null
        private var trackedDurationMs = 0L
        private var trackedCut = false
        private var listenedMs = 0L
        private var playingSince = 0L

        private fun pauseClock() {
            if (playingSince > 0L) {
                listenedMs += android.os.SystemClock.elapsedRealtime() - playingSince
                playingSince = 0L
            }
        }

        private fun startClock() {
            if (playingSince == 0L) playingSince = android.os.SystemClock.elapsedRealtime()
        }

        /** Guarda la escucha de la canción que acaba de dejar de sonar. */
        private fun finishTracked(completed: Boolean) {
            pauseClock()
            val song = trackedSong ?: return
            val listened = listenedMs
            val duration = trackedDurationMs
            trackedSong = null
            listenedMs = 0L
            if (listened < 3_000 && !completed) return // la pasaste sin llegar a oírla: no dice nada
            if (Podcasts.isEpisode(song.id) || com.example.mussicbrave.LocalMusic.isOne(song.id)) return // un pódcast no dice qué música te gusta
            if (privateSession) return // sesión privada: no aprendemos nada de esta escucha
            // Saltada = la cambiaste antes de 30 s y sin haber oído la mitad
            val skipped = !completed && listened < 30_000 && (duration <= 0 || listened < duration / 2)
            val heard = if (completed && duration > 0 && !trackedCut) duration else listened // de una recortada, lo que ha sonado
            com.example.mussicbrave.Shuffle.heard(song.id)
            scope.launch(Dispatchers.IO) {
                db.recordPlay(song, heard, duration, skipped)
                com.example.mussicbrave.recommend.TasteEngine.invalidateProfile()
            }
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (swapping) return
            if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId || reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
                tellEpisode(oldPosition.mediaItem?.mediaId, oldPosition.positionMs, 0, reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
            if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex && reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
            finishTracked(completed = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (swapping) return // al quitar la última del aleatorio, por un instante parece que ha acabado
            if (playbackState == Player.STATE_READY) {
                player.duration.takeIf { it > 0 }?.let { trackedDurationMs = it }
            }
            if (playbackState == Player.STATE_ENDED) {
                tellEpisode(player.currentMediaItem?.mediaId, player.duration, player.duration, true)
                finishTracked(completed = true)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (swapping) return
            // Cola nueva con el aleatorio puesto: se empieza por la elegida y detrás van todas las demás
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) { heard.clear(); CarQueue.shuffle() }
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) SleepTimer.songEnded()
            mediaItem?.mediaId?.let(heard::add)
            // Las que ya no suenan vuelven a su propio audio (la siguiente la gestiona la pantalla del videoclip)
            scope.launch { clearClips(alsoCurrent = false, keep = player.nextMediaItemIndex) }
            // Si la canción cambió sin pasar por onPositionDiscontinuity (cola nueva), cerramos la anterior
            if (trackedSong != null && trackedSong?.id != mediaItem?.mediaId) finishTracked(completed = false)
            trackedSong = if (restoring) null else mediaItem?.toSong()
            trackedCut = mediaItem?.let { it.clip == null && (it.best || Cuts.of(it.mediaId) != null) } == true
            // Con reproducción continua la siguiente ya está cargada y no vuelve a pasar por "lista"
            trackedDurationMs = player.duration.takeIf { it > 0 } ?: 0L
            listenedMs = 0L
            playingSince = 0L
            if (player.isPlaying) startClock()
            com.example.mussicbrave.Friends.playing(mediaItem?.toSong()?.takeIf { !com.example.mussicbrave.LocalMusic.isOne(it.id) && player.playWhenReady && !privateSession && !Podcasts.isEpisode(it.id) })
            Practice.playing(mediaItem?.mediaId)
            // Un episodio sigue por donde lo dejaste, y a la velocidad de los pódcasts
            val episode = Podcasts.isEpisode(mediaItem?.mediaId)
            (if (episode) mediaItem?.toSong()?.let(Podcasts::tune) ?: Podcasts.speed else Practice.speedOf(mediaItem?.mediaId)).let { androidx.media3.common.PlaybackParameters(it, if (episode) 1f else Practice.pitchOf(mediaItem?.mediaId)) }.let { if (player.playbackParameters != it) player.playbackParameters = it }
            if (!restoring && mediaItem != null && player.currentPosition < 1000 && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
                (if (episode) Podcasts.resumeAt(mediaItem.mediaId) else if (com.example.mussicbrave.Jam.room == null) com.example.mussicbrave.LongMixes.resumeAt(mediaItem.mediaId) else 0)
                    .let { if (it > 0) player.seekTo(it) }
            if (!restoring && !privateSession && !episode) mediaItem?.toSong()?.let {
                db.addToHistory(it)
                PlaybackEvents.notifyCarLibraryChanged() // "Recientes" en el coche
            }
            com.example.mussicbrave.Jam.playing(mediaItem?.toSong()?.takeIf { !com.example.mussicbrave.LocalMusic.isOne(it.id) && !Stations.isOne(it.id) }, player.playWhenReady)
            updateLikeButton()
            carQueueChanged()
            WidgetUpdater.update(this@PlaybackService, mediaItem?.toSong(), player.playWhenReady)
            saveSession()
            maybeAutoplay()
            prefetchAround()
            if (!restoring) Podcasts.over(mediaItem?.mediaId).let { if (it.isNotEmpty()) OfflineDownloads.remove(it) }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) com.example.mussicbrave.Friends.playing(player.currentMediaItem?.toSong()?.takeIf { !com.example.mussicbrave.LocalMusic.isOne(it.id) && !privateSession && !Podcasts.isEpisode(it.id) })
            // Con música sonando también llegan al momento los cambios hechos en el PC
            com.example.mussicbrave.PcLink.live(this@PlaybackService, "music", isPlaying)
            EarService.live?.played()
            if (isPlaying) {
                // Tras restaurar la sesión, la canción cuenta en cuanto le das a reproducir
                if (trackedSong == null) trackedSong = player.currentMediaItem?.toSong()
                startClock()
            } else {
                pauseClock()
                saveSession()
                if (player.playbackState != Player.STATE_ENDED) tellEpisode(player.currentMediaItem?.mediaId, player.currentPosition, player.duration)
                if (Podcasts.isEpisode(player.currentMediaItem?.mediaId)) com.example.mussicbrave.Extras.soon()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            com.example.mussicbrave.Jam.playing(player.currentMediaItem?.toSong()?.takeIf { !com.example.mussicbrave.LocalMusic.isOne(it.id) && !Stations.isOne(it.id) }, playWhenReady)
            WidgetUpdater.update(this@PlaybackService, player.currentMediaItem?.toSong(), playWhenReady)
            // El temporizador "al acabar la canción" ya ha cumplido su función
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM &&
                SleepTimer.state.value is SleepTimer.State.EndOfSong
            ) {
                SleepTimer.cancel()
            }
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (!swapping) carQueueChanged()
            // Cola nueva o canciones añadidas: preparamos las que van a sonar
            prefetchAround()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled) CarQueue.shuffle(heard)
            prefetchAround()
            updateLikeButton() // refresca también el botón de aleatorio
            maybeAutoplay() // la que suena puede haber pasado a ser la última
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) = updateLikeButton() // el botón de velocidad

        override fun onRepeatModeChanged(repeatMode: Int) {
            // Repetir la cola es repetir lo tuyo: fuera lo que se había añadido solo y aún no ha sonado
            if (repeatMode == Player.REPEAT_MODE_ALL && player.currentMediaItem?.mediaId !in autoAdded)
                for (i in player.mediaItemCount - 1 downTo 0) player.getMediaItemAt(i).mediaId.let { if (it in autoAdded && it !in heard) player.removeMediaItem(i) }
            prefetchAround()
            maybeAutoplay()
            updateLikeButton() // y el botón de repetir
        }

        /** Obtiene por adelantado el audio de las 2 siguientes y de la anterior para que cambiar sea casi instantáneo. */
        private fun prefetchAround() {
            if (swapping) return
            // Es solo una optimización: si falla, nunca debe cortar los avisos del reproductor (coche, notificación…)
            try {
                prefetchAroundUnsafe()
            } catch (e: Exception) {
                android.util.Log.w("PlaybackService", "No se pudo precargar", e)
            }
        }

        private fun prefetchAroundUnsafe() {
            if (player.mediaItemCount == 0 || Stations.isOne(player.currentMediaItem?.mediaId)) return
            val timeline = player.currentTimeline
            if (timeline.isEmpty || player.currentMediaItemIndex !in 0 until timeline.windowCount) return
            val ids = mutableListOf<String>()
            fun known(item: MediaItem) = item.mediaId.also { StreamResolver.know(item.toSong()); if (item.best) scope.launch { com.example.mussicbrave.Best.find(item.toSong()) } }
            player.currentMediaItem?.let(::known)?.let(ids::add)
            var index = player.currentMediaItemIndex
            repeat(2) {
                // En la última canción no hay siguiente: no seguimos (pedir la siguiente de "ninguna" revienta)
                if (index == C.INDEX_UNSET) return@repeat
                index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
                if (index != C.INDEX_UNSET) ids += known(player.getMediaItemAt(index))
            }
            val previous = player.previousMediaItemIndex
            if (previous != C.INDEX_UNSET) ids += known(player.getMediaItemAt(previous))
            StreamResolver.prefetch(ids.distinct())
            // Y bajamos ya el principio de la siguiente: al pasar de canción suena al instante, aunque haya poca cobertura
            val next = player.nextMediaItemIndex
            if (next != C.INDEX_UNSET) player.getMediaItemAt(next).let { AudioCache.preload(this@PlaybackService, it.clip ?: it.mediaId) }
        }

        /** Una emisora que se corta se vuelve a buscar una vez; si no contesta, se dice y se espera: saltar a otra no tendría sentido. */
        private fun radioFailed(id: String) {
            if (alarmRinging.value) { if (!pastRadio(player)) playFallbackRingtone(); return } // despertar es lo primero
            if (retriedId != id && player.playWhenReady) { retriedId = id; player.seekToDefaultPosition(); player.prepare(); scope.launch { delay(30_000); if (retriedId == id && player.isPlaying) retriedId = null }; return }
            retriedId = null
            if (player.playWhenReady) { player.pause(); NoSignal.notice.value = tr("«{0}» no contesta ahora mismo. Prueba otra emisora.", Stations.known(id)?.name.orEmpty()) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val currentId = player.currentMediaItem?.mediaId
            if (Stations.isOne(currentId)) return radioFailed(currentId!!)
            // Un archivo que ya no está o no se entiende: no hay otro sitio de donde sacarlo
            if (com.example.mussicbrave.LocalMusic.isOne(currentId)) { if (player.hasNextMediaItem() && player.playWhenReady) { player.seekToNextMediaItem(); player.prepare() } else NoSignal.notice.value = tr("Ese archivo ya no está o no se puede abrir"); return }
            player.currentMediaItem?.let { StreamResolver.know(it.toSong()) }
            // Ha fallado el audio del videoclip: sigue la canción con el suyo
            player.currentMediaItem?.clip?.let { clip ->
                StreamResolver.invalidate(clip)
                scope.launch {
                    if (player.currentMediaItem?.clip != clip) return@launch
                    useAudio(player, player.currentMediaItemIndex, null, 0)
                    player.prepare()
                }
                return
            }
            // La URL puede haber caducado (las de YouTube duran unas horas): la volvemos a obtener una vez
            if (currentId != null && retriedId != currentId) {
                retriedId = currentId
                StreamResolver.invalidate(currentId)
                player.prepare() // si sonaba, sigue; en pausa se queda en pausa
                return
            }
            // Se cortó a medias y YouTube ya no la da: se olvida lo que había para poder ponerla desde otro sitio
            if (currentId != null && restartedId != currentId && AudioCache.hasSome(currentId)) {
                restartedId = currentId
                scope.launch {
                    withContext(Dispatchers.IO) { AudioCache.forget(currentId) }
                    if (player.currentMediaItem?.mediaId != currentId) return@launch
                    player.prepare()
                }
                return
            }
            if (currentId != null && !com.example.mussicbrave.Spare.offline(error)) com.example.mussicbrave.CrashReport.noSound(this@PlaybackService, currentId, error)
            // Si sigue sin poder reproducirse (bloqueada, eliminada…), pasamos a la siguiente
            if (player.playWhenReady) {
                if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() }
                return
            }
            // En pausa (al abrir la app) no se toca nada: al dar a Play se intenta de nuevo
            retriedId = null
            currentId?.let(StreamResolver::invalidate)
        }

        /** Si detrás de la que suena ya no hay nada; con aleatorio cuenta su turno, no su sitio en la lista. */
        private fun isLastTurn(): Boolean {
            val timeline = player.currentTimeline
            val index = player.currentMediaItemIndex
            return index in 0 until timeline.windowCount &&
                timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled) == C.INDEX_UNSET
        }

        /** Al llegar a la última canción de la cola añadimos canciones parecidas, como el autoplay de Spotify. */
        private fun maybeAutoplay() {
            val current = player.currentMediaItem ?: return
            if (!autoplayEnabled || player.repeatMode == Player.REPEAT_MODE_ALL || !isLastTurn() || Podcasts.isEpisode(current.mediaId) || com.example.mussicbrave.LocalMusic.isOne(current.mediaId)) return
            val seedId = current.mediaId
            val seed = current.toSong()
            scope.launch {
                val queue = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() }
                val known = queue.map { it.id }.toSet()
                // Autoplay inteligente (YouTube Music + tus gustos); si falla, la radio clásica de YouTube
                val smart = runCatching {
                    com.example.mussicbrave.recommend.TasteEngine.autoplay(this@PlaybackService, db, seed, queue, queue.filter { it.id !in autoAdded }.ifEmpty { listOf(seed) })
                }.getOrDefault(emptyList())
                val more = smart.ifEmpty { com.example.mussicbrave.Hidden.filter(YouTubeRepository.radio(seedId)).filter { it.id !in known }.take(20) }
                if (more.isNotEmpty() && player.currentMediaItem?.mediaId == seedId && player.repeatMode != Player.REPEAT_MODE_ALL && isLastTurn()) {
                    // Media3 les daría turnos al azar, casi todos ya pasados: van detrás de las que había
                    val turns = shuffleTurns(player)
                    if (autoAdded.size > 2000) autoAdded.clear()
                    more.forEach { autoAdded += it.id }
                    player.addMediaItems(more.map { it.toMediaItem() })
                    val order = turns + IntArray(more.size) { turns.size + it }
                    if (order.size == player.mediaItemCount) player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
                }
            }
        }
    }

    // ------------------------------------------------------------------ Botón "me gusta" en la notificación

    private fun updateLikeButton() {
        val session = mediaSession ?: return
        val song = session.player.currentMediaItem?.toSong()
        val fm = Stations.isOne(song?.id)
        val liked = song != null && if (fm) Stations.isMine(song.id) else db.isSongLiked(song.id)
        val button = CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if (fm) (if (liked) tr("Quitar de tus emisoras") else tr("Guardar la emisora")) else if (liked) tr("Quitar de Me gusta") else tr("Me gusta"))
            .setCustomIconResId(if (liked) com.example.mussicbrave.R.drawable.ic_notif_heart_filled else com.example.mussicbrave.R.drawable.ic_notif_heart)
            .setSessionCommand(SessionCommand(COMMAND_TOGGLE_LIKE, Bundle.EMPTY))
            .build()
        // Aleatorio (verde si está activo), como en Spotify: sale en el coche y en la notificación
        val shuffleOn = session.player.shuffleModeEnabled
        val shuffle = CommandButton.Builder(if (shuffleOn) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(if (shuffleOn) tr("Desactivar aleatorio") else tr("Aleatorio"))
            .setCustomIconResId(if (shuffleOn) com.example.mussicbrave.R.drawable.ic_notif_shuffle_on else com.example.mussicbrave.R.drawable.ic_notif_shuffle)
            .setSessionCommand(SessionCommand(COMMAND_TOGGLE_SHUFFLE, Bundle.EMPTY))
            .build()
        // Radio: después de esta canción, sigue con canciones parecidas
        val radio = CommandButton.Builder(CommandButton.ICON_RADIO)
            .setDisplayName(tr("Radio de esta canción"))
            .setCustomIconResId(com.example.mussicbrave.R.drawable.ic_notif_radio)
            .setSessionCommand(SessionCommand(COMMAND_START_RADIO, Bundle.EMPTY))
            .build()
        // Repetir: la cola, la canción o nada
        val mode = session.player.repeatMode
        val repeat = CommandButton.Builder(when (mode) { Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE; Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL; else -> CommandButton.ICON_REPEAT_OFF })
            .setDisplayName(when (mode) { Player.REPEAT_MODE_ONE -> tr("Dejar de repetir"); Player.REPEAT_MODE_ALL -> tr("Repetir la canción"); else -> tr("Repetir") })
            .setCustomIconResId(when (mode) { Player.REPEAT_MODE_ONE -> R.drawable.ic_notif_repeat_one; Player.REPEAT_MODE_ALL -> R.drawable.ic_notif_repeat_on; else -> R.drawable.ic_notif_repeat })
            .setSessionCommand(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
            .build()
        // Pedirle música sin decir su nombre: en el coche, a un toque
        val talk = if (!Assistant.on) null else CommandButton.Builder(CommandButton.ICON_UNDEFINED)
            .setDisplayName(tr("Pedir por voz"))
            .setCustomIconResId(R.drawable.ic_car_mic)
            .setSessionCommand(SessionCommand(COMMAND_TALK, Bundle.EMPTY))
            .build()
        fun simple(icon: Int, name: String, command: String) = CommandButton.Builder(icon).setDisplayName(name).setSessionCommand(SessionCommand(command, Bundle.EMPTY)).build()
        // De un pódcast interesa saltar adelante y atrás, y la velocidad; no barajar ni la radio
        session.setMediaButtonPreferences(ImmutableList.copyOf(if (fm) listOfNotNull(button, talk) else if (Podcasts.isEpisode(song?.id)) listOfNotNull(
            simple(CommandButton.ICON_SKIP_BACK_15, tr("Atrás {0} s", 15), COMMAND_BACK),
            simple(CommandButton.ICON_SKIP_FORWARD_30, tr("Adelante {0} s", 30), COMMAND_AHEAD),
            talk,
            simple(speedIcon(Podcasts.speed), tr("Velocidad {0}", com.example.mussicbrave.speedLabel(Podcasts.speed)), COMMAND_SPEED),
            button
        ) else listOfNotNull(button, shuffle, talk, repeat, radio)))
    }

    private fun speedIcon(v: Float) = when (v) {
        .8f -> CommandButton.ICON_PLAYBACK_SPEED_0_8; 1.2f -> CommandButton.ICON_PLAYBACK_SPEED_1_2; 1.5f -> CommandButton.ICON_PLAYBACK_SPEED_1_5
        1.8f -> CommandButton.ICON_PLAYBACK_SPEED_1_8; 2f -> CommandButton.ICON_PLAYBACK_SPEED_2_0; else -> CommandButton.ICON_PLAYBACK_SPEED_1_0
    }

    /** Sustituye lo que queda de la cola por la radio de la canción actual (sigue sonando sin cortes). */
    private fun startRadio() { scope.launch { runCatching { CarQueue.radio(this@PlaybackService, db) } } }

    /** Ejecuta trabajo (red, base de datos) fuera del hilo principal y lo devuelve como futuro para Media3. */
    private fun <T> future(block: suspend () -> T): ListenableFuture<T> {
        val result = SettableFuture.create<T>()
        scope.launch {
            try {
                result.set(withContext(Dispatchers.IO) { block() })
            } catch (e: Throwable) {
                result.setException(e)
            }
        }
        return result
    }

    private fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (pageSize <= 0 || pageSize == Int.MAX_VALUE) return items
        val from = (page * pageSize).coerceAtMost(items.size)
        return items.subList(from, (from + pageSize).coerceAtMost(items.size))
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            if (controller.packageName in CARS) Assistant.outside(this@PlaybackService)
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(SessionCommand(COMMAND_TOGGLE_LIKE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_REFRESH_LIKE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_TOGGLE_SHUFFLE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_START_RADIO, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_REPEAT, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_TALK, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_BACK, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_AHEAD, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_SPEED, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_GET_AUDIO_SESSION, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_SET_CLIP, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_CLEAR_CLIPS, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_QUEUE_MOVE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_QUEUE_REMOVE, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_QUEUE_JUMP, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_IS_LIKED, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_LYRICS, Bundle.EMPTY))
                .add(SessionCommand(COMMAND_LOOK, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        /** Lo manejan desde el coche, los auriculares o el aviso: el asistente puede empezar a oír sin abrir la app. */
        @Deprecated("") override fun onPlayerCommandRequest(session: MediaSession, controller: MediaSession.ControllerInfo, playerCommand: Int): Int {
            Assistant.outside(this@PlaybackService)
            return SessionResult.RESULT_SUCCESS
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != COMMAND_TALK) Assistant.outside(this@PlaybackService)
            when (customCommand.customAction) {
                COMMAND_TOGGLE_LIKE -> {
                    session.player.currentMediaItem?.toSong()?.let { if (Stations.isOne(it.id)) Stations.toggle(it.id) else db.toggleLikeSong(it); com.example.mussicbrave.PcLink.notifyChanged() }
                    updateLikeButton()
                    // Avisamos a la app (mismo proceso) para que actualice el corazón
                    PlaybackEvents.notifyLibraryChanged()
                }
                COMMAND_REFRESH_LIKE -> updateLikeButton()
                COMMAND_TOGGLE_SHUFFLE -> session.player.shuffleModeEnabled = !session.player.shuffleModeEnabled
                COMMAND_START_RADIO -> startRadio()
                COMMAND_REPEAT -> session.player.run { repeatMode = when (repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } }
                COMMAND_TALK -> Assistant.talk(this@PlaybackService)
                COMMAND_BACK -> session.player.run { seekTo((currentPosition - 15_000).coerceAtLeast(0)) }
                COMMAND_AHEAD -> session.player.run { (currentPosition + 30_000).let { if (duration <= 0 || it < duration) seekTo(it) else seekTo((duration - 1000).coerceAtLeast(0)) } }
                COMMAND_SPEED -> { Podcasts.changeSpeed(Podcasts.speeds.let { it[(it.indexOf(Podcasts.speed) + 1) % it.size] }); session.player.setPlaybackSpeed(Podcasts.speed); updateLikeButton() }
                COMMAND_SET_CLIP -> args.getString(KEY_SONG)?.let { setClip(it, args.getString(KEY_CLIP), args.getLong(KEY_CLIP_MS)) }
                COMMAND_QUEUE_MOVE -> CarQueue.move(args.getInt(KEY_FROM, -1), args.getInt(KEY_TO, -1))
                COMMAND_QUEUE_REMOVE -> CarQueue.remove(args.getInt(KEY_FROM, -1))
                COMMAND_QUEUE_JUMP -> CarQueue.jump(args.getInt(KEY_FROM, -1))
                COMMAND_IS_LIKED -> {
                    val liked = args.getString(KEY_SONG)?.let { db.isSongLiked(it) } ?: false
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putBoolean(KEY_ENABLED, liked) }))
                }
                COMMAND_LOOK -> return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply {
                    putString(KEY_ACCENT, com.example.mussicbrave.ui.theme.Accent.name); putString(KEY_LANG, if (com.example.mussicbrave.Lang.en) "en" else "es")
                }))
                COMMAND_LYRICS -> {
                    val song = session.player.currentMediaItem?.toSong()?.takeIf { it.id == args.getString(KEY_SONG) }
                        ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    return future {
                        val repo = com.example.mussicbrave.LyricsRepository
                        val found = repo.lyricsFor(song, args.getFloat(KEY_SECONDS))
                        val ready = if (found != null && args.getBoolean(KEY_ENABLED)) repo.fit(song, found) { SongSound.voice(song.id) } else found
                        SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { ready?.let { putString(KEY_LYRICS, repo.toJson(it)) } })
                    }
                }
                COMMAND_CLEAR_CLIPS -> clearClips(args.getBoolean(KEY_ENABLED))
                COMMAND_GET_AUDIO_SESSION -> {
                    val id = live?.audioSessionId ?: 0
                    return Futures.immediateFuture(
                        SessionResult(SessionResult.RESULT_SUCCESS, Bundle().apply { putInt(KEY_AUDIO_SESSION, id) })
                    )
                }
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        // ---------------- Navegación (Android Auto)

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(if (params?.isSuggested == true) autoLibrary.suggestions() else if (params?.isRecent == true) autoLibrary.last() else autoLibrary.root(), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            LibraryResult.ofItemList(page(autoLibrary.children(parentId), page, pageSize), params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = future {
            autoLibrary.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = future {
            // Las letras a medias no contestan: el coche pondría un momento que no hay nada
            autoLibrary.searchAll(query)?.let { session.notifySearchResultChanged(browser, query, it, params) }
            LibraryResult.ofVoid()
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = future {
            LibraryResult.ofItemList(page(autoLibrary.searchItems(query), page, pageSize), params)
        }

        // ---------------- Reproducir lo elegido en el coche (o por voz)

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // La propia app ya manda la cola completa y lista para sonar
            if (mediaItems.isNotEmpty() && mediaItems.all { it.localConfiguration != null }) {
                return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(mediaItems, startIndex, startPositionMs))
            }
            // No es una canción, sino algo que hacer con la cola: se hace, y lo que suena sigue igual
            mediaItems.firstOrNull()?.mediaId?.takeIf { it.startsWith(AutoLibrary.DO) }?.let {
                carAction(it)
                return Futures.immediateFailedFuture(UnsupportedOperationException(tr("Hecho en la cola")))
            }
            return future {
                val first = mediaItems.firstOrNull()
                val voiceQuery = first?.requestMetadata?.searchQuery
                val chosen = when {
                    // "Ok Google, pon … en AgommMusic"
                    first != null && first.mediaId.isBlank() && !voiceQuery.isNullOrBlank() ->
                        AutoLibrary.Picked(voiceFinder.find(listOf(voiceQuery.toString()), first.requestMetadata.extras)?.let { if (it.mixed) it.songs.shuffled() else it.songs } ?: autoLibrary.search(voiceQuery.toString()), 0)
                    // "Ok Google, pon música en AgommMusic" (sin decir qué): tus Me gusta, o lo último escuchado
                    first != null && first.mediaId.isBlank() ->
                        AutoLibrary.Picked(com.example.mussicbrave.Shuffle.songs(autoLibrary.songsOf(AutoLibrary.LIKED)).ifEmpty { autoLibrary.songsOf(AutoLibrary.RECENT) }, 0)
                    // Canción tocada en una carpeta: suena toda la carpeta desde ella
                    mediaItems.size == 1 && first != null -> autoLibrary.resolveSelection(first) ?: AutoLibrary.Picked(listOf(first.toSong()), 0)
                    else -> AutoLibrary.Picked(mediaItems.map { autoLibrary.resolveSelection(it)?.let { p -> p.songs[p.index] } ?: it.toSong() }, startIndex.coerceAtLeast(0), startPositionMs)
                }
                if (chosen.mixed) withContext(Dispatchers.Main) { mediaSession.player.shuffleModeEnabled = true }
                MediaSession.MediaItemsWithStartPosition(chosen.songs.map { it.toMediaItem() }, chosen.index.coerceIn(0, (chosen.songs.size - 1).coerceAtLeast(0)), chosen.at)
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
            return future {
                mediaItems.map { item ->
                    item.takeIf { it.localConfiguration != null }
                        ?: autoLibrary.resolveSelection(item)?.let { p -> p.songs[p.index].toMediaItem() }
                        ?: item.requestMetadata.searchQuery?.let { q -> autoLibrary.search(q.toString()).firstOrNull()?.toMediaItem() }
                        ?: item.toSong().toMediaItem()
                }.toMutableList()
            }
        }

        // Al conectar el coche sin nada sonando, permite seguir con lo último que escuchaste
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = store.load()
                ?: return Futures.immediateFailedFuture(UnsupportedOperationException(tr("Nada que reanudar")))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(saved.queue.map { it.toMediaItem() }, saved.index, if (Stations.isOne(saved.queue.getOrNull(saved.index)?.id)) C.TIME_UNSET else saved.positionMs)
            )
        }
    }

    companion object {
        /** El reproductor de verdad, para saber con exactitud por dónde va (hilo principal). */
        var live: ExoPlayer? = null; private set
        /** Escribe algo en la tarjeta del coche que esté conectado, en lugar de la canción; null: vuelve la canción. */
        var carNote: (String?, String?) -> Unit = { _, _ -> }; private set
        private val CARS = setOf("com.google.android.projection.gearhead", "com.android.car.media")
        const val YT_SCHEME = "yt"
        const val COMMAND_TOGGLE_LIKE = "com.example.mussicbrave.TOGGLE_LIKE"
        const val COMMAND_REFRESH_LIKE = "com.example.mussicbrave.REFRESH_LIKE"
        const val COMMAND_TOGGLE_SHUFFLE = "com.example.mussicbrave.TOGGLE_SHUFFLE"
        const val KEY_ENABLED = "enabled"
        const val SETTINGS_PREFS = "settings"
        const val KEY_CROSSFADE_SECONDS = "crossfade_seconds"
        const val KEY_AUTOPLAY = "autoplay"
        const val KEY_PRIVATE_SESSION = "private_session"
        const val KEY_AUDIO_QUALITY = "audio_quality"
        /** Con datos móviles; -1 = la misma. */
        const val KEY_MOBILE_QUALITY = "audio_quality_mobile"
        const val COMMAND_START_RADIO = "com.example.mussicbrave.START_RADIO"
        const val COMMAND_REPEAT = "com.example.mussicbrave.REPEAT"
        /** Escuchar una orden ya, sin decir el nombre del asistente. */
        const val COMMAND_TALK = "com.example.mussicbrave.TALK"
        // Los botones de los pódcasts
        const val COMMAND_BACK = "com.example.mussicbrave.BACK"
        const val COMMAND_AHEAD = "com.example.mussicbrave.AHEAD"
        const val COMMAND_SPEED = "com.example.mussicbrave.SPEED"
        const val KEY_SKIP_SILENCE = "skip_silence"
        const val KEY_MONO = "mono"
        const val KEY_BACK_ON = "back_on"
        const val KEY_LYRICS_OUTSIDE = "lyrics_outside"
        const val KEY_LEVEL_VOLUME = "level_volume"
        const val ACTION_ALARM_START = "com.example.mussicbrave.ALARM_START"
        const val ACTION_QUICK_PLAY = "com.example.mussicbrave.QUICK_PLAY"
        const val EXTRA_SOURCE = "source"
        const val ACTION_ALARM_STOP = "com.example.mussicbrave.ALARM_STOP_PLAYBACK"
        const val EXTRA_KEEP_PLAYING = "keep_playing"

        /** Parar la alarma desde el receptor (mismo proceso: sin depender de arrancar servicios). */
        @Volatile var stopAlarmNow: ((keepPlaying: Boolean) -> Unit)? = null

        /** Los botones de la notificación y del coche pueden haber cambiado. */
        @Volatile var refreshButtons: (() -> Unit)? = null

        /** El despertador está sonando ahora mismo (lo mira la pantalla de la alarma). */
        val alarmRinging = kotlinx.coroutines.flow.MutableStateFlow(false)

        /** Sesión privada: no se guarda historial ni escuchas. */
        @Volatile var privateSession = false
        /** Que una canción (la que suena o la siguiente) suene con el audio de su videoclip. */
        const val COMMAND_SET_CLIP = "com.example.mussicbrave.SET_CLIP"
        const val KEY_SONG = "song"
        const val KEY_CLIP = "clip"
        const val KEY_BEST = "best"
        const val KEY_CLIP_MS = "clip_ms"
        /** Todas con su propio audio otra vez (KEY_ENABLED: también la que suena). */
        const val COMMAND_CLEAR_CLIPS = "com.example.mussicbrave.CLEAR_CLIPS"
        /** La cola en el orden en que suena (posiciones contando desde la siguiente). */
        const val COMMAND_QUEUE_MOVE = "com.example.mussicbrave.QUEUE_MOVE"
        const val COMMAND_QUEUE_REMOVE = "com.example.mussicbrave.QUEUE_REMOVE"
        const val COMMAND_QUEUE_JUMP = "com.example.mussicbrave.QUEUE_JUMP"
        const val KEY_FROM = "from"
        const val KEY_TO = "to"
        const val COMMAND_IS_LIKED = "com.example.mussicbrave.IS_LIKED"
        /** La letra de la que suena; con KEY_ENABLED, ya cuadrada con la voz. */
        const val COMMAND_LYRICS = "com.example.mussicbrave.LYRICS"
        /** El color y el idioma elegidos, para la pantalla del coche cuando la enseña otra app nuestra. */
        const val COMMAND_LOOK = "com.example.mussicbrave.LOOK"
        const val KEY_ACCENT = "accent"
        const val KEY_LANG = "lang"
        const val KEY_SECONDS = "seconds"
        const val KEY_LYRICS = "lyrics"
        const val COMMAND_GET_AUDIO_SESSION = "com.example.mussicbrave.GET_AUDIO_SESSION"
        const val KEY_AUDIO_SESSION = "audio_session"

        private var autoplayEnabled = true
        /** Las que ha puesto la app detrás de lo tuyo. Se guardan con la cola. En el hilo principal. */
        internal val autoAdded = HashSet<String>()
    }
}

// ---------------------------------------------------------------------- Conversión Song <-> MediaItem

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .apply { val s = if (Stations.isOne(id)) Stations.known(id) else null; if (com.example.mussicbrave.LocalMusic.isOne(id)) setUri(com.example.mussicbrave.LocalMusic.uri(id)) else if (s == null) setUri("${PlaybackService.YT_SCHEME}:$id") else { setUri(s.url); if (s.hls) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) } }
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(ArtworkProvider.playing(thumbnailUrl))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()

/** El videoclip cuyo audio suena en lugar del de la canción, o null. */
val MediaItem.clip: String? get() = mediaMetadata.extras?.getString(PlaybackService.KEY_CLIP)

/** Puesta con «Solo los estribillos» ([com.example.mussicbrave.Best]). Va en cada canción: así una alarma o cualquier otra cola suenan enteras. */
val MediaItem.best: Boolean get() = mediaMetadata.extras?.getBoolean(PlaybackService.KEY_BEST) == true && com.example.mussicbrave.Best.has(mediaId)
fun MediaItem.onlyBest(): MediaItem = buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(Bundle().apply { putBoolean(PlaybackService.KEY_BEST, true) }).build()).build()

/** El trozo que suena de esta canción, si no suena entera: su estribillo o lo que hayas recortado tú. */
fun MediaItem.cut(total: Long): Cuts.Cut? = if (best) com.example.mussicbrave.Best.cut(mediaId, total) else Cuts.of(mediaId)

/** La misma canción (mismo id, misma ficha), pero sonando con el audio de [clip]; null = el suyo. */
fun MediaItem.withClip(clip: String?): MediaItem = if (Stations.isOne(mediaId) || com.example.mussicbrave.LocalMusic.isOne(mediaId)) this else buildUpon()
    .setUri("${PlaybackService.YT_SCHEME}:${clip ?: mediaId}")
    .setMediaMetadata(mediaMetadata.buildUpon().setExtras(Bundle().apply { if (clip != null) putString(PlaybackService.KEY_CLIP, clip) }).build())
    .build()

fun MediaItem.toSong(): Song = Song(
    id = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString().orEmpty(),
    thumbnailUrl = mediaMetadata.artworkUri?.let(ArtworkProvider::original) ?: "https://i.ytimg.com/vi/$mediaId/hqdefault.jpg"
)

/**
 * Las miniaturas de YouTube vienen con franjas negras (vídeo 16:9 dentro de una imagen 4:3).
 * Para la notificación y la pantalla de bloqueo recortamos un cuadrado del centro, como una carátula.
 */
@OptIn(UnstableApi::class)
private class SquareArtworkLoader(private val delegate: BitmapLoader) : BitmapLoader {
    override fun supportsMimeType(mimeType: String) = delegate.supportsMimeType(mimeType)
    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = square(delegate.decodeBitmap(data))
    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        // Las de ArtworkProvider ya vienen cuadradas y sin franjas
        return delegate.loadBitmap(uri).let { if (uri.authority == ArtworkProvider.AUTHORITY) it else square(it) }
    }

    private fun square(future: ListenableFuture<Bitmap>): ListenableFuture<Bitmap> =
        Futures.transform(future, { bitmap ->
            val w = bitmap.width; val h = bitmap.height; val side = maxOf(w, h)
            // Lo que no es de YouTube no lleva franjas: el logotipo de una emisora o la portada de un archivo tuyo, enteros
            if (side - minOf(w, h) <= side / 20) bitmap
            else Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { out ->
                android.graphics.Canvas(out).run { drawColor(android.graphics.Color.WHITE); drawBitmap(bitmap, (side - w) / 2f, (side - h) / 2f, null) }
            }
        }, MoreExecutors.directExecutor())
}
