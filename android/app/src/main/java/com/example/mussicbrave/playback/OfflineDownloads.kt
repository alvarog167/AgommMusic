package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import com.example.mussicbrave.Podcasts
import com.example.mussicbrave.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Descargas para escuchar sin conexión. Las canciones se descargan de una en una en segundo plano
 * y se guardan como archivo en Música/AgommMusic (que el reproductor consulta antes de ir a internet).
 *
 * La cola está **guardada en disco**: si cierras la app o reinicias el móvil a mitad de descargar una
 * playlist, lo que faltaba se reanuda solo (lo arranca [DownloadJob] cuando hay red). Las que fallan
 * varias veces se apartan y puedes reintentarlas.
 */
@OptIn(UnstableApi::class)
object OfflineDownloads {

    private const val CHUNK_BYTES = 1024L * 1024 // 1 MB
    private const val MAX_RETRIES = 4            // reintentos de trozo dentro de una descarga
    private const val MAX_SONG_ATTEMPTS = 5      // intentos de una canción antes de apartarla

    /** Canciones ya descargadas, por ID. */
    private val _downloaded = MutableStateFlow<Map<String, Song>>(emptyMap())
    val downloaded: StateFlow<Map<String, Song>> = _downloaded

    /** Progreso (0..1) de las canciones en cola o descargándose. */
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress

    /** Cola pendiente guardada en disco (en cola o descargándose, aún no terminadas). */
    private val _pending = MutableStateFlow<Map<String, Song>>(emptyMap())
    val pending: StateFlow<Map<String, Song>> = _pending

    /** Canciones que han fallado varias veces y esperan a que las reintentes. */
    private val _failed = MutableStateFlow<Map<String, Song>>(emptyMap())
    val failed: StateFlow<Map<String, Song>> = _failed

    /** Las de los mixes del día (OfflineMixes): suenan sin conexión, pero no salen en Descargas ni como archivo. */
    private val _auto = MutableStateFlow<Set<String>>(emptySet())
    val auto: StateFlow<Set<String>> = _auto

    private val attempts = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Song>(Channel.UNLIMITED)
    private var worker: Job? = null

    // Crear el archivo en Música/AgommMusic va en su propia cola: si Android tarda en registrarlo
    // (pasa tras encender el móvil, mientras indexa), las descargas siguen sin esperar.
    private val exportQueue = Channel<Song>(Channel.UNLIMITED)
    private val exportsInFlight = java.util.concurrent.atomic.AtomicInteger(0)

    /** Hay trabajo en marcha: descargas pendientes o archivos por crear. */
    val busy: Boolean get() = hasPending || exportsInFlight.get() > 0
    private lateinit var appContext: Context

    fun init(context: Context) {
        if (::appContext.isInitialized) {
            resumePending() // por si el job nos arranca con la app ya viva
            return
        }
        appContext = context.applicationContext
        _downloaded.value = loadIndex()
        _pending.value = loadPending()
        _failed.value = loadFailed()
        _auto.value = prefs().getStringSet("auto", emptySet()).orEmpty().toSet()
        migrateToSingleFile()
        worker = scope.launch {
            for (song in queue) {
                if (!isActive) break
                if (song.id !in _progress.value) continue // cancelada mientras esperaba
                // Las de los mixes, nunca con datos móviles: se quedan pendientes y no hacen esperar a las tuyas
                if (song.id in _auto.value && !isOnWifi()) { _progress.update { it - song.id }; continue }
                // "Solo con Wi-Fi": con datos móviles esperamos (sin gastar) hasta que haya Wi-Fi
                while (wifiOnly && !isOnWifi() && song.id in _progress.value) {
                    _waitingForWifi.value = true
                    kotlinx.coroutines.delay(5_000)
                }
                _waitingForWifi.value = false
                if (song.id !in _progress.value) continue
                val ok = downloadNow(song)
                if (!ok && song.id in _pending.value) {
                    val n = (attempts[song.id] ?: 0) + 1
                    attempts[song.id] = n
                    if (n >= MAX_SONG_ATTEMPTS) { if (song.id in _auto.value) remove(listOf(song)) else markFailed(song) }
                }
                updateNotice()
            }
        }
        scope.launch {
            val cache = AudioCache.downloads(appContext)
            for (song in exportQueue) {
                try {
                    // Un solo archivo: lo pasamos a Música/AgommMusic y quitamos la copia interna.
                    // Hasta entonces la canción ya suena desde la copia interna.
                    // Los episodios se quedan en la interna: son enormes y no pintan nada entre la música.
                    if (song.id in _downloaded.value && !Podcasts.isEpisode(song.id) && DownloadFiles.export(appContext, song)) {
                        runCatching { cache.removeResource(song.id) }
                    }
                } catch (e: Exception) {
                    e.printStackTrace() // se reintentará al volver a abrir la app
                } finally {
                    exportsInFlight.decrementAndGet()
                }
            }
        }
        // Reanuda lo que quedó a medias de una sesión anterior
        resumePending()
        updateNotice()
        scope.launch { kotlinx.coroutines.delay(20_000); runCatching { mend() } }
        scope.launch { for (song in lyricsQueue) if (withLyrics) runCatching { keepLyrics(song) } }
        scope.launch { kotlinx.coroutines.delay(45_000); runCatching { oldLyrics() } }
    }

    /** Las recién descargadas, a la espera de su letra. */
    private val lyricsQueue = kotlinx.coroutines.channels.Channel<Song>(kotlinx.coroutines.channels.Channel.UNLIMITED)

    /** Con la canción se guarda su letra, para verla sin conexión. Hace falta saber lo que dura: hay varias versiones. */
    private suspend fun keepLyrics(song: Song): Boolean {
        if (com.example.mussicbrave.LyricsRepository.looked(song.id)) return true
        val long = runCatching { DownloadFiles.seconds(appContext, song.id) }.getOrDefault(0).takeIf { it > 0 } ?: runCatching { VideoFinder.seconds(song.id) }.getOrDefault(0)
        return com.example.mussicbrave.LyricsRepository.keep(song, long.toFloat())
    }

    /** Las que se descargaron antes de que se guardara la letra: con Wi-Fi, de una en una y sin prisa. */
    private suspend fun oldLyrics() {
        if (!lyricsTurn.tryLock()) return // ya se están mirando
        try { findOld() } finally { lyricsTurn.unlock() }
    }
    private val lyricsTurn = kotlinx.coroutines.sync.Mutex()

    private suspend fun findOld() {
        var failed = 0
        for (song in _downloaded.value.values.filter { !Podcasts.isEpisode(it.id) && !com.example.mussicbrave.LyricsRepository.looked(it.id) }) {
            if (!withLyrics || !isOnWifi() || failed >= 3) return
            if (runCatching { keepLyrics(song) }.getOrDefault(false)) failed = 0 else failed++
            kotlinx.coroutines.delay(2_000)
        }
    }

    /**
     * Hasta la 3.14, si YouTube cortaba una descarga pasado el primer mega, el resto se guardaba de otro
     * audio y la canción se paraba al minuto. Esas se bajan otra vez. Solo se mira una vez, con Wi-Fi.
     */
    private suspend fun mend() {
        if (prefs().getInt("mended", 0) >= 1 || !isOnWifi()) return
        val broken = _downloaded.value.values.filter { s ->
            val cut = DownloadFiles.isCut(appContext, s)
            // Con el archivo ya convertido no se nota: se compara con lo que dura de verdad
            cut == true || cut == null && try { VideoFinder.seconds(s.id) > DownloadFiles.seconds(appContext, s.id) + 8 } catch (e: VideoFinder.NoVideo) { false }
        }
        if (broken.isNotEmpty()) {
            android.util.Log.i("OfflineDownloads", "Cortadas, se bajan otra vez: ${broken.map { it.title }}")
            broken.forEach { AudioCache.downloads(appContext).removeResource(it.id); DownloadFiles.remove(appContext, it.id) }
            _downloaded.update { it - broken.map { s -> s.id }.toSet() }
            saveIndex(); add(broken)
        }
        prefs().edit().putInt("mended", 1).apply()
    }

    fun isDownloaded(id: String) = id in _downloaded.value

    /** Las canciones que has descargado tú: ni las de los mixes del día ni los episodios. */
    val music: List<Song> get() = _downloaded.value.values.filter { it.id !in _auto.value && !Podcasts.isEpisode(it.id) }

    /**
     * Antes cada descarga ocupaba el doble: una copia interna (para sonar) y otra como archivo
     * normal. Ahora hay un solo archivo. Al arrancar unificamos lo descargado antes: nos aseguramos
     * de que cada canción tenga su archivo y quitamos la copia interna duplicada.
     */
    private fun migrateToSingleFile() {
        scope.launch {
            val cache = AudioCache.downloads(appContext)
            // Copias que se quedaron a medias porque se cerró la app
            runCatching { appContext.cacheDir.listFiles { f -> f.name.startsWith("export_") && f.lastModified() < System.currentTimeMillis() - 3_600_000 }?.forEach { it.delete() } }
            val broken = ArrayList<Song>()
            _downloaded.value.values.filter { it.id !in _auto.value }.forEach { song ->
                runCatching {
                    val hasFile = DownloadFiles.has(appContext, song.id) || (!Podcasts.isEpisode(song.id) && DownloadFiles.export(appContext, song))
                    val cached = cache.getCachedBytes(song.id, 0, Long.MAX_VALUE)
                    if (hasFile) { if (cached > 0) cache.removeResource(song.id) }
                    else if (cached < ContentMetadata.getContentLength(cache.getContentMetadata(song.id))) broken += song
                }
            }
            // Le falta un trozo (se cerró la app mientras se guardaba): se baja otra vez
            if (broken.isNotEmpty()) { _downloaded.update { it - broken.map { s -> s.id }.toSet() }; saveIndex(); enqueue(broken) }
        }
    }

    /** Descargar solo con Wi-Fi (o red sin límite de datos). Activado por defecto. */
    var wifiOnly: Boolean
        get() = prefs().getBoolean("wifi_only", true)
        set(value) { prefs().edit().putBoolean("wifi_only", value).apply() }

    /** Guardar con cada canción su letra, para verla sin conexión. Activado por defecto. */
    var withLyrics: Boolean
        get() = prefs().getBoolean("lyrics", true)
        set(value) { prefs().edit().putBoolean("lyrics", value).apply(); if (value) scope.launch { runCatching { oldLyrics() } } }

    private val _waitingForWifi = MutableStateFlow(false)
    /** Hay descargas pendientes esperando a tener Wi-Fi. */
    val waitingForWifi: StateFlow<Boolean> = _waitingForWifi

    fun isOnWifi(): Boolean {
        val cm = appContext.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** ¿Queda algo por descargar? (lo usa el job para decidir si se vuelve a programar). */
    val hasPending: Boolean get() = _pending.value.isNotEmpty()

    fun enqueue(songs: List<Song>) {
        // Si pides tú una de los mixes, pasa a ser una descarga normal
        val kept = songs.filter { it.id in _auto.value }
        if (kept.isNotEmpty()) {
            setAuto(_auto.value - kept.map { it.id }.toSet())
            kept.filter { isDownloaded(it.id) }.forEach { exportsInFlight.incrementAndGet(); exportQueue.trySend(it) }
        }
        songs.forEach { if (Podcasts.isEpisode(it.id)) Podcasts.keep(it) }
        add(songs)
    }

    /** Baja lo nuevo de las listas que se quieren siempre descargadas. Solo con Wi-Fi: nadie lo ha pedido en ese momento. */
    fun keepNew(c: Context) {
        val keep = com.example.mussicbrave.KeepNew
        if (keep.on.isEmpty()) return
        init(c)
        if (!isOnWifi()) return
        val db = com.example.mussicbrave.PlaylistDatabaseHelper(c)
        val lists = db.uids(db.getAllPlaylists().map { it.id }).entries.associate { it.value to it.key }
        for (list in keep.on) {
            val songs = if (list == com.example.mussicbrave.KeepNew.LIKED) db.getLikedSongs() else com.example.mussicbrave.Smart.kept(list)?.let { com.example.mussicbrave.ui.smartSongs(it, db) } ?: db.getSongsForPlaylist(lists[list] ?: continue)
            val fresh = keep.fresh(list, songs) { it.id }.ifEmpty { continue }
            enqueue(fresh.filter { !isDownloaded(it.id) })
            keep.done(list, fresh.map { it.id })
        }
    }

    private fun setAuto(ids: Set<String>) { _auto.value = ids; prefs().edit().putStringSet("auto", ids).apply() }

    /** Deja bajadas justo estas (los mixes de hoy) y borra las de antes, sin tocar lo que descargaste tú. */
    fun keepAuto(songs: List<Song>) {
        val want = songs.map { it.id }.toSet()
        val old = _auto.value - want
        if (old.isNotEmpty()) remove((_downloaded.value + _pending.value).filterKeys { it in old }.values.toList())
        val fresh = songs.filter { it.id !in _downloaded.value && it.id !in _pending.value }
        setAuto((_auto.value intersect want) + fresh.map { it.id })
        add(fresh)
    }

    private fun add(songs: List<Song>) {
        val nuevas = songs.filter { !com.example.mussicbrave.LocalMusic.isOne(it.id) && it.id !in _downloaded.value && it.id !in _pending.value }
        if (nuevas.isEmpty()) return
        nuevas.forEach { song ->
            attempts.remove(song.id)
            _failed.update { it - song.id }
            _pending.update { it + (song.id to song) }
            _progress.update { it + (song.id to 0f) }
            queue.trySend(song)
        }
        savePending(); saveFailed()
        DownloadJob.schedule(appContext)
        updateNotice()
    }

    /** Vuelve a poner en cola lo pendiente que no se esté descargando ya (reanudar tras reinicio). */
    fun resumePending() {
        var changed = false
        _pending.value.values.forEach { song ->
            if (song.id !in _progress.value && song.id !in _downloaded.value) {
                _progress.update { it + (song.id to 0f) }
                queue.trySend(song)
                changed = true
            }
        }
        if (changed && ::appContext.isInitialized) DownloadJob.schedule(appContext)
    }

    /** Reintentar las que se apartaron por fallar. */
    fun retryFailed() {
        val list = _failed.value.values.toList()
        if (list.isEmpty()) return
        enqueue(list)
        DownloadNotice.clearFailed(appContext)
    }

    fun remove(songs: List<Song>) {
        val cache = AudioCache.downloads(appContext)
        val ids = songs.map { it.id }.toSet()
        songs.forEach { song ->
            attempts.remove(song.id)
            _progress.update { it - song.id }
            scope.launch { cache.removeResource(song.id); DownloadFiles.remove(appContext, song.id) }
        }
        _downloaded.update { current -> current - ids }
        _pending.update { it - ids }
        _failed.update { it - ids }
        if (_auto.value.any { it in ids }) setAuto(_auto.value - ids)
        Podcasts.drop(ids)
        saveIndex(); savePending(); saveFailed()
        updateNotice()
    }

    private fun markFailed(song: Song) {
        attempts.remove(song.id)
        _progress.update { it - song.id }
        _pending.update { it - song.id }
        _failed.update { it + (song.id to song) }
        savePending(); saveFailed()
        DownloadNotice.showFailed(appContext, _failed.value.size)
    }

    private fun updateNotice() {
        if (!::appContext.isInitialized) return
        val left = _pending.value.keys.filter { it !in _auto.value }
        DownloadNotice.update(appContext, left.size, left.all(Podcasts::isEpisode), _progress.value.filterKeys { it !in _auto.value }.values.maxOrNull() ?: 0f)
    }

    /** Devuelve true si la canción quedó descargada entera. */
    private fun downloadNow(song: Song): Boolean {
        StreamResolver.know(song)
        val cache = AudioCache.downloads(appContext)
        val dataSource = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(AudioCache.resolvingFactory(appContext))
            .setCacheKeyFactory(AudioCache.keyFactory)
            .createDataSource()
        try {
            // YouTube limita la velocidad si se pide el archivo entero de una vez, así que lo
            // descargamos en trozos (como hace NewPipe): así va a toda la velocidad de la conexión.
            // Lo que pesa el audio del que es cada trozo: si a mitad pasa a ser otro (otra calidad), lo que hay no vale y se empieza de nuevo
            fun mark() = cache.getContentMetadata(song.id).get("clen", "").orEmpty()
            fun mark(size: String) = cache.applyContentMetadataMutations(song.id, ContentMetadataMutations().set("clen", size))
            if (mark().isEmpty() && cache.getCachedBytes(song.id, 0, Long.MAX_VALUE) > 0) cache.removeResource(song.id)
            var position = 0L
            var failures = 0
            var complete = false
            while (song.id in _progress.value) {
                val spec = AudioCache.dataSpecFor(song.id).buildUpon()
                    .setPosition(position)
                    .setLength(CHUNK_BYTES)
                    .build()
                try {
                    CacheWriter(dataSource, spec, null, null).cache()
                } catch (e: java.io.IOException) {
                    // Conexión cortada a mitad de trozo: reintentamos desde donde se quedó.
                    // Si YouTube responde 403, la URL ha caducado: pedimos una nueva.
                    if (e is HttpDataSource.InvalidResponseCodeException && e.responseCode == 403) {
                        StreamResolver.invalidate(song.id)
                    }
                    if (++failures > MAX_RETRIES) throw e
                }
                val size = StreamResolver.sizeOf(song.id)
                if (size.isNotEmpty() && size != mark()) {
                    val other = mark().isNotEmpty()
                    if (other) cache.removeResource(song.id)
                    mark(size)
                    if (other) { position = 0L; if (++failures > MAX_RETRIES) break; continue }
                }
                val total = ContentMetadata.getContentLength(cache.getContentMetadata(song.id))
                val cachedInChunk = cache.getCachedBytes(song.id, position, CHUNK_BYTES).coerceAtLeast(0)
                if (cachedInChunk == 0L) {
                    if (++failures > MAX_RETRIES) break
                    continue
                }
                position += cachedInChunk
                if (total > 0) {
                    _progress.update { if (song.id in it) it + (song.id to (position.toFloat() / total).coerceIn(0f, 1f)) else it }
                    updateNotice()
                    if (position >= total) {
                        complete = true
                        break
                    }
                } else if (cachedInChunk < CHUNK_BYTES) {
                    // Sin tamaño conocido: un trozo incompleto significa que hemos llegado al final
                    complete = true
                    break
                }
            }
            // Solo la damos por descargada si está entera
            if (complete && song.id in _progress.value) {
                _downloaded.update { it + (song.id to song) }
                attempts.remove(song.id)
                _pending.update { it - song.id }
                saveIndex(); savePending()
                lyricsQueue.trySend(song)
                // El archivo con su nombre se crea aparte (ver exportQueue) para no frenar la cola
                if (song.id !in _auto.value) {
                    exportsInFlight.incrementAndGet()
                    exportQueue.trySend(song)
                }
            }
            return complete
        } catch (e: Exception) {
            e.printStackTrace()
            return false
        } finally {
            _progress.update { it - song.id }
        }
    }

    // Índice de descargas (los datos de cada canción, para poder listarlas sin conexión)
    private fun prefs() = appContext.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    private fun toArray(songs: Collection<Song>) = JSONArray().apply {
        songs.forEach { s -> put(JSONObject().put("id", s.id).put("title", s.title).put("artist", s.artist).put("thumb", s.thumbnailUrl)) }
    }

    private fun fromArray(text: String?): Map<String, Song> = try {
        val array = JSONArray(text ?: "[]")
        (0 until array.length()).associate { i ->
            val o = array.getJSONObject(i)
            val song = Song(o.getString("id"), o.getString("title"), o.getString("artist"), o.getString("thumb"))
            song.id to song
        }
    } catch (e: Exception) {
        emptyMap()
    }

    private fun saveIndex() { runCatching { prefs().edit().putString("songs", toArray(_downloaded.value.values).toString()).apply() } }
    private fun savePending() { runCatching { prefs().edit().putString("pending", toArray(_pending.value.values).toString()).apply() } }
    private fun saveFailed() { runCatching { prefs().edit().putString("failed", toArray(_failed.value.values).toString()).apply() } }

    private fun loadIndex() = fromArray(prefs().getString("songs", "[]"))
    private fun loadPending() = fromArray(prefs().getString("pending", "[]"))
    private fun loadFailed() = fromArray(prefs().getString("failed", "[]"))
}

/**
 * Reanuda las descargas pendientes en segundo plano aunque la app esté cerrada. Lo despierta el
 * sistema cuando hay red (Wi-Fi si está puesto "solo con Wi-Fi"); si al terminar aún queda algo
 * pendiente, se vuelve a programar con una espera cada vez mayor.
 */
class DownloadJob : android.app.job.JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        scope.launch {
            runCatching {
                OfflineDownloads.init(applicationContext)
                OfflineDownloads.resumePending()
                // Espera (con tope) a que se vacíe la cola
                val start = System.currentTimeMillis()
                while (System.currentTimeMillis() - start < 9 * 60_000L) {
                    if (!OfflineDownloads.busy) break
                    kotlinx.coroutines.delay(1500)
                }
            }
            // Si aún queda algo, que el sistema nos vuelva a llamar más tarde
            jobFinished(params, OfflineDownloads.hasPending)
        }
        return true
    }

    override fun onStopJob(params: android.app.job.JobParameters): Boolean = OfflineDownloads.hasPending

    companion object {
        private const val ID = 7320

        fun schedule(c: Context) {
            if (!OfflineDownloads.hasPending) return
            val js = c.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            val net = if (OfflineDownloads.wifiOnly || OfflineDownloads.pending.value.keys.all { it in OfflineDownloads.auto.value }) android.app.job.JobInfo.NETWORK_TYPE_UNMETERED
                      else android.app.job.JobInfo.NETWORK_TYPE_ANY
            // Reprograma siempre con la red correcta (puede haber cambiado el ajuste "solo Wi-Fi")
            js.schedule(
                android.app.job.JobInfo.Builder(ID, android.content.ComponentName(c, DownloadJob::class.java))
                    .setRequiredNetworkType(net)
                    .setBackoffCriteria(30_000L, android.app.job.JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}

/** Botón "Reintentar" de la notificación de descargas que fallaron. */
class RetryDownloadsReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: android.content.Intent) {
        OfflineDownloads.init(context.applicationContext)
        OfflineDownloads.retryFailed()
    }
}

/** La notificación de progreso de las descargas (y la de "no se pudieron descargar"). */
private object DownloadNotice {
    private const val CHANNEL = "descargas"
    private const val PROGRESS_ID = 4710
    private const val FAILED_ID = 4711

    private fun ensureChannel(c: Context) {
        if (android.os.Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL, tr("Descargas"), android.app.NotificationManager.IMPORTANCE_LOW).apply {
                    description = tr("Progreso de las canciones que descargas")
                    setShowBadge(false)
                }
            )
        }
    }

    private fun canNotify(c: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 33 ||
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun openAppIntent(c: Context): android.app.PendingIntent? {
        val i = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return null
        return android.app.PendingIntent.getActivity(c, 0, i, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun update(c: Context, remaining: Int, episodes: Boolean, currentProgress: Float) {
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (remaining <= 0) { runCatching { nm.cancel(PROGRESS_ID) }; return }
        if (!canNotify(c)) return
        ensureChannel(c)
        val text = if (episodes) (if (remaining == 1) tr("Queda 1 episodio") else tr("Quedan {0} episodios", remaining)) else if (remaining == 1) tr("Queda 1 canción") else tr("Quedan {0} canciones", remaining)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(com.example.mussicbrave.R.drawable.ic_notif_logo)
            .setContentTitle(if (episodes) tr("Descargando pódcasts") else tr("Descargando música"))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (currentProgress.coerceIn(0f, 1f) * 100).toInt(), currentProgress <= 0f)
            .setContentIntent(openAppIntent(c))
            .setForegroundServiceBehavior(androidx.core.app.NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .build()
        runCatching { nm.notify(PROGRESS_ID, n) }
    }

    fun showFailed(c: Context, count: Int) {
        if (count <= 0 || !canNotify(c)) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        ensureChannel(c)
        val retry = android.app.PendingIntent.getBroadcast(
            c, 1, android.content.Intent(c, RetryDownloadsReceiver::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        val text = if (count == 1) tr("1 canción no se pudo descargar") else tr("{0} canciones no se pudieron descargar", count)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(com.example.mussicbrave.R.drawable.ic_notif_logo)
            .setContentTitle(tr("Descargas incompletas"))
            .setContentText(text)
            .addAction(0, tr("Reintentar"), retry)
            .setContentIntent(openAppIntent(c))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(FAILED_ID, n) }
    }

    fun clearFailed(c: Context) {
        c.getSystemService(android.app.NotificationManager::class.java)?.let { runCatching { it.cancel(FAILED_ID) } }
    }
}
