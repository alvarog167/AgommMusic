package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.prefs.Preferences

private val prefs: Preferences = Preferences.userRoot().node("agommmusic")
private val bg = CoroutineScope(SupervisorJob() + Dispatchers.Main)

// ====================================================================== Ajustes

/** Ajustes de reproducción (los mismos que en el móvil). */
/** CANVAS: el vídeo oficial del disco o, si no tiene, su dibujo animado. ANIMATION: siempre el dibujo. OFF: quieta. */
enum class CoverMode { CANVAS, ANIMATION, OFF }

object Settings {
    /** En qué orden salen las playlists en la barra. */
    var listOrder by mutableStateOf(ListOrder.entries.getOrElse(prefs.getInt("library_order", 0)) { ListOrder.RECENT })
        private set
    fun changeListOrder(v: ListOrder) { listOrder = v; prefs.putInt("library_order", v.ordinal) }
    var autoplay by mutableStateOf(prefs.getBoolean("autoplay", true))
        private set
    var privateSession by mutableStateOf(false)
        private set
    var crossfadeSec by mutableStateOf(prefs.getInt("crossfade", 0))
        private set
    /** Igualar volumen entre canciones (Loudness). */
    var normalize by mutableStateOf(prefs.getBoolean("normalize", true))
        private set
    /** 0 = ahorro (48 kbps), 1 = alta (128 kbps). */
    var quality by mutableStateOf(prefs.getInt("quality", 1))
        private set

    /** Qué hace la portada grande del reproductor. */
    var coverMode by mutableStateOf(runCatching { CoverMode.valueOf(prefs.get("cover_mode", "CANVAS")) }.getOrDefault(CoverMode.CANVAS))
        private set
    fun changeCoverMode(v: CoverMode) { coverMode = v; prefs.put("cover_mode", v.name) }

    fun changeAutoplay(v: Boolean) { autoplay = v; prefs.putBoolean("autoplay", v) }
    fun changePrivate(v: Boolean) { privateSession = v }
    fun changeCrossfade(v: Int) { crossfadeSec = v.coerceIn(0, 12); prefs.putInt("crossfade", crossfadeSec) }
    fun changeQuality(v: Int) { quality = v; prefs.putInt("quality", v) }
    var skipSilence by mutableStateOf(prefs.getBoolean("skip_silence", true))
        private set
    fun changeSkipSilence(v: Boolean) { skipSilence = v; prefs.putBoolean("skip_silence", v) }
    fun changeNormalize(v: Boolean) { normalize = v; prefs.putBoolean("normalize", v); Player.refreshVolume() }

    /** El orden elegido en cada lista tuya (ver [SongList]). */
    fun listSort(list: String): Int = prefs.getInt("sort_" + list.takeLast(70), 0)
    fun changeListSort(list: String, mode: Int) { ("sort_" + list.takeLast(70)).let { if (mode == 0) prefs.remove(it) else prefs.putInt(it, mode) } }

    /** Aviso de Windows al empezar cada canción (con la ventana en segundo plano). */
    /** Avisar de los episodios nuevos de los pódcasts que sigues. */
    var episodeNotifications by mutableStateOf(prefs.getBoolean("episode_notif", true))
        private set
    fun changeEpisodeNotifications(v: Boolean) { episodeNotifications = v; prefs.putBoolean("episode_notif", v) }
    /** Avisar de lo que sacan los artistas que sigues. */
    var discNotifications by mutableStateOf(prefs.getBoolean("disc_notif", true))
        private set
    fun changeDiscNotifications(v: Boolean) { discNotifications = v; prefs.putBoolean("disc_notif", v) }
    /** El asistente por voz: apagado hasta que se quiera. */
    var voice by mutableStateOf(prefs.getBoolean("voice", false))
        private set
    fun changeVoice(v: Boolean) { voice = v; prefs.putBoolean("voice", v); AssistantKey.set(v); if (v) Assistant.standby() else Assistant.stop() }
    /** Que también empiece al decir «Oye Melodía»: hace falta tener el micrófono abierto, así que lo tiene que pedir uno. */
    var voiceCall by mutableStateOf(prefs.getBoolean("voice_call", false))
        private set
    fun changeVoiceCall(v: Boolean) { voiceCall = v; prefs.putBoolean("voice_call", v); if (v) Assistant.standby() else Assistant.stop() }
    var voiceTalks by mutableStateOf(prefs.getBoolean("voice_talks", true))
        private set
    fun changeVoiceTalks(v: Boolean) { voiceTalks = v; prefs.putBoolean("voice_talks", v) }

    /** Guardar con cada descarga su letra, para verla sin conexión. */
    var downloadLyrics by mutableStateOf(prefs.getBoolean("download_lyrics", true))
        private set
    fun changeDownloadLyrics(v: Boolean) { downloadLyrics = v; prefs.putBoolean("download_lyrics", v); if (v) Downloads.oldLyrics(0) }
    /** Quitar solas las descargas que lleven estos meses sin sonar; 0, nunca. */
    var cleanMonths by mutableStateOf(prefs.getInt("clean_months", 0))
        private set
    fun changeCleanMonths(v: Int) { cleanMonths = v; prefs.putInt("clean_months", v) }
    var songNotifications by mutableStateOf(prefs.getBoolean("song_notif", false))
        private set
    fun changeSongNotifications(v: Boolean) { songNotifications = v; prefs.putBoolean("song_notif", v) }

    /** Al cerrar la ventana, seguir sonando en la bandeja (junto al reloj). */
    var closeToTray by mutableStateOf(prefs.getBoolean("close_to_tray", false))
        private set
    fun changeCloseToTray(v: Boolean) { closeToTray = v; prefs.putBoolean("close_to_tray", v) }

    /** Abrir AgommMusic al encender el PC (clave "Run" del usuario en el registro). */
    var startWithWindows by mutableStateOf(runCatching {
        val p = ProcessBuilder("reg", "query", RUN_KEY, "/v", "AgommMusic").redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText().contains("AgommMusic") && p.waitFor() == 0
    }.getOrDefault(false))
        private set

    fun changeStartWithWindows(v: Boolean) {
        val exe = java.io.File(System.getenv("LOCALAPPDATA") ?: "", "Programs\\AgommMusic\\AgommMusic.exe").path
        val cmd = if (v) listOf("reg", "add", RUN_KEY, "/v", "AgommMusic", "/t", "REG_SZ", "/d", "\"" + exe + "\" --minimized", "/f")
        else listOf("reg", "delete", RUN_KEY, "/v", "AgommMusic", "/f")
        val ok = runCatching { ProcessBuilder(cmd).redirectErrorStream(true).start().waitFor() == 0 }.getOrDefault(false)
        if (ok) startWithWindows = v
    }

    private const val RUN_KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run"
}

// ====================================================================== Ecualizador

/** Ecualizador de 10 bandas (el de JavaFX) con preajustes como los del móvil. */
object Equalizer {
    val frequencies = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
    val presets: Map<String, List<Float>> = linkedMapOf(
        "Normal" to List(10) { 0f },
        "Graves" to listOf(7f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f),
        "Reggaeton" to listOf(6f, 5f, 3f, 1f, 0f, 0f, 1f, 2f, 3f, 3f),
        "Pop" to listOf(-1f, 1f, 3f, 4f, 3f, 1f, 0f, 1f, 2f, 2f),
        "Rock" to listOf(5f, 4f, 2f, 0f, -1f, 0f, 2f, 3f, 4f, 4f),
        "Electrónica" to listOf(6f, 5f, 2f, 0f, -2f, 1f, 0f, 2f, 4f, 5f),
        "Voces" to listOf(-2f, -1f, 0f, 2f, 4f, 4f, 3f, 1f, 0f, -1f),
        "Agudos" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 3f, 5f, 6f, 7f)
    )

    var enabled by mutableStateOf(prefs.getBoolean("eq_on", false))
        private set
    var gains by mutableStateOf(load())
        private set
    var preset by mutableStateOf(prefs.get("eq_preset", "Normal"))
        private set

    private fun load(): List<Float> =
        prefs.get("eq_gains", "").split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 10 } ?: List(10) { 0f }

    fun changeEnabled(v: Boolean) { enabled = v; prefs.putBoolean("eq_on", v); keep(); Player.applyEqualizer() }

    fun choose(name: String) {
        val g = presets[name] ?: return
        preset = name
        gains = g
        save()
    }

    fun setBand(i: Int, db: Float) {
        gains = gains.toMutableList().also { it[i] = db.coerceIn(-12f, 12f) }
        preset = tr("Personalizado")
        save()
    }

    private fun save() {
        prefs.put("eq_gains", gains.joinToString(","))
        prefs.put("eq_preset", preset)
        keep()
        Player.applyEqualizer()
    }

    // ------------------------------------------------------------------ Uno para cada altavoz

    /** Cada altavoz o casco del PC recuerda su ecualizador. */
    var perDevice by mutableStateOf(prefs.getBoolean("eq_per_device", false))
        private set
    /** Por dónde suena ahora; null hasta saberlo. */
    var output by mutableStateOf<AudioOutput?>(null)
        private set

    /** Al activarlo, lo que hay puesto queda para el que suena; los demás empiezan igual hasta que los cambies. */
    fun changePerDevice(v: Boolean) {
        perDevice = v
        prefs.putBoolean("eq_per_device", v)
        if (!v) return
        prefs.put("eq_base", pack())
        val o = output ?: return
        if (prefs.get(slot(o), null) != null) load(o) else keep()
    }

    /** Windows ha cambiado de salida (o es la primera vez que se mira). */
    internal fun outputChanged(to: AudioOutput) {
        if (to == output) return
        val other = to.key != output?.key
        output = to
        if (perDevice && other) load(to)
    }

    /** Mira de vez en cuando por dónde suena: solo cuando hace falta. */
    suspend fun watch() {
        while (true) {
            if (perDevice || com.agomm.music.ui.Nav.showEqualizer) {
                val now = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AudioOutput.now() }
                if (now != null) outputChanged(now)
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    // El nombre que da Windows es largo y las claves de los ajustes no pueden pasar de 80 letras
    private fun slot(o: AudioOutput) = "eq_dev_" + java.util.UUID.nameUUIDFromBytes(o.key.toByteArray())

    private fun pack() = org.json.JSONObject().put("on", enabled).put("preset", preset).put("gains", gains.joinToString(",")).toString()

    private fun keep() { if (perDevice) output?.let { prefs.put(slot(it), pack()) } }

    private fun load(o: AudioOutput) {
        val saved = prefs.get(slot(o), null) ?: prefs.get("eq_base", null) ?: return
        val j = runCatching { org.json.JSONObject(saved) }.getOrNull() ?: return
        gains = j.optString("gains").split(",").mapNotNull { it.toFloatOrNull() }.takeIf { it.size == 10 } ?: return
        preset = j.optString("preset", "Normal")
        enabled = j.optBoolean("on")
        prefs.putBoolean("eq_on", enabled)
        save()
    }
}

// ====================================================================== Temporizador

/** Temporizador para dormir: baja el volumen poco a poco en los últimos 15 s y pausa. */
object SleepTimer {
    var endsAt by mutableStateOf(0L)
        private set
    var endOfSong by mutableStateOf(false)
        private set
    private var job: Job? = null

    /** Parar al acabar estas canciones, contando la que suena (0: no). Con una es [endOfSong]. */
    var songsLeft by mutableStateOf(0)
        private set

    /** Parar al acabar el capítulo que suena. */
    var chapter by mutableStateOf(false)
        private set

    val active get() = endsAt > 0 || endOfSong || songsLeft > 0 || chapter

    /** En el último capítulo, o si no tiene, al acabar el episodio. */
    fun startChapter() {
        clear()
        val id = Player.current?.id
        fun end() = Chapters.jump(Chapters.ready(id), Player.positionMs, 1)
        var at = end() ?: return startEndOfSong()
        chapter = true
        job = bg.launch {
            while (true) {
                delay(300)
                val now = Player.positionMs
                if (Player.current?.id != id) { chapter = false; return@launch } // has puesto otra cosa
                if (now < at - 1000) continue
                // Si te has saltado partes, vale la que estés oyendo
                if (now > at + 3_000) { at = end() ?: return@launch startEndOfSong(); continue }
                Player.fadeOutAndPause(1000)
                chapter = false
                SleepPc.musicStopped()
                return@launch
            }
        }
    }

    fun startSongs(count: Int) { clear(); if (count <= 1) endOfSong = true else songsLeft = count }

    /** Ha acabado una canción y empieza la siguiente. */
    fun songEnded() { if (songsLeft > 0 && --songsLeft == 1) { songsLeft = 0; endOfSong = true } }

    fun start(minutes: Int) {
        clear()
        until(System.currentTimeMillis() + minutes * 60_000L)
    }

    /** A una hora. */
    fun startAt(ms: Long) { clear(); until(ms) }

    /** Un rato más del que quedaba. */
    fun more(minutes: Int) { val end = endsAt; if (end > 0) { clear(); until(end + minutes * 60_000L) } }

    private fun until(end: Long) {
        endsAt = end
        job = bg.launch {
            while (System.currentTimeMillis() < endsAt - 15_000) delay(1000)
            Player.fadeOutAndPause(15_000)
            endsAt = 0
            SleepPc.musicStopped()
        }
    }

    fun startEndOfSong() {
        clear()
        endOfSong = true
    }

    /** Lo llama el reproductor al terminar una canción: true = hay que parar aquí. */
    fun consumeEndOfSong(): Boolean {
        if (!endOfSong) { songEnded(); return false }
        endOfSong = false
        SleepPc.musicStopped()
        return true
    }

    fun cancel() { clear(); SleepPc.wanted = false }

    private fun clear() {
        job?.cancel()
        job = null
        endsAt = 0
        endOfSong = false
        songsLeft = 0
        chapter = false
    }
}

// ====================================================================== Descargas

/**
 * Canciones guardadas para siempre en el PC (no se borran al limpiar la caché).
 * Sirven sin conexión y suenan al instante.
 */
/** «Mixes sin conexión»: los primeros mixes del día se bajan solos y los de ayer se borran. No salen en Descargas. */
object OfflineMixes {
    private const val MIXES = 5
    private const val SONGS = 25
    private val dir = File(AppDirs.base, "mixes")
    private var job: kotlinx.coroutines.Job? = null
    var enabled by mutableStateOf(prefs.getBoolean("offline_mixes", false))
        private set

    fun change(v: Boolean) { enabled = v; prefs.putBoolean("offline_mixes", v); refresh(Recommender.mixes) }
    fun fileFor(id: String): File? = File(dir, "$id.m4a").takeIf { it.length() > 10_000 }

    fun refresh(mixes: List<Curated>) {
        job?.cancel()
        job = bg.launch(Dispatchers.IO) {
            val want = if (enabled) mixes.take(MIXES).flatMap { it.songs.take(SONGS) }.distinctBy { it.id } else emptyList()
            if (enabled && want.isEmpty()) return@launch
            val names = want.mapTo(HashSet()) { it.id + ".m4a" }
            dir.listFiles()?.forEach { if (it.name !in names && it.name != Player.current?.id + ".m4a") it.delete() }
            if (want.isEmpty()) return@launch
            dir.mkdirs()
            for (s in want) {
                if (Downloads.fileFor(s.id) != null) continue
                runCatching {
                    val tmp = File(dir, s.id + ".part")
                    val cached = File(AppDirs.audio, s.id + ".m4a")
                    if (cached.length() > 10_000) cached.copyTo(tmp, overwrite = true) else Player.fetchAudio(s, tmp)
                    java.nio.file.Files.move(tmp.toPath(), File(dir, s.id + ".m4a").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
                kotlinx.coroutines.delay(400) // sin prisa: que no se note en lo que suena
            }
        }
    }
}

object Downloads {
    private const val DIR_PREF = "downloads_dir"

    /** Carpeta por defecto: Música\\AgommMusic. */
    private val defaultDir: File by lazy {
        val music = if (System.getenv("AGOMM_TEST") != null) null
        else runCatching { com.sun.jna.platform.win32.Shell32Util.getKnownFolderPath(com.sun.jna.platform.win32.KnownFolders.FOLDERID_Music) }.getOrNull()
        File(music ?: AppDirs.base.path, "AgommMusic")
    }

    /** Dónde se guardan las descargas (archivos con el nombre de la canción). Se puede cambiar en Ajustes. */
    var dir: File by mutableStateOf(
        (prefs.get(DIR_PREF, "").takeIf { it.isNotBlank() }?.let { File(it) } ?: defaultDir).apply { runCatching { mkdirs() } }
    )
        private set

    /** ¿La carpeta es la de por defecto? (para enseñarlo en Ajustes). */
    val isDefaultDir: Boolean get() = dir.absolutePath == defaultDir.absolutePath

    /**
     * Cambia la carpeta de descargas y mueve allí las que ya había (los archivos con su nombre),
     * para que no queden repartidas. Devuelve false si la carpeta no se puede usar.
     */
    fun changeDir(newDir: File): Boolean {
        runCatching { newDir.mkdirs() }
        if (!newDir.isDirectory) return false
        val old = dir
        if (newDir.absolutePath == old.absolutePath) return true
        prefs.put(DIR_PREF, newDir.absolutePath)
        dir = newDir
        bg.launch(Dispatchers.IO) {
            names.values.toList().forEach { name ->
                val src = File(old, name)
                if (src.exists()) runCatching {
                    java.nio.file.Files.move(src.toPath(), File(newDir, name).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
        return true
    }
    /** Donde se guardaban antes (id.m4a). */
    private val oldDir = File(AppDirs.base, "downloads")
    private val file = File(AppDirs.data, "downloads.json")
    private val namesFile = File(AppDirs.data, "downloads_names.json")
    /** id de la canción → nombre de su archivo. */
    private val names = java.util.concurrent.ConcurrentHashMap<String, String>().also { m ->
        runCatching { JSONObject(namesFile.readText()).let { o -> o.keys().forEach { k -> m[k] = o.getString(k) } } }
    }

    private val reserved = Regex("(?i)(con|prn|aux|nul|com\\d|lpt\\d)(\\..*)?")

    /** "Artista - Título", sin los caracteres que Windows no permite. */
    fun fileName(s: Song): String {
        val base = (if (s.artist.isBlank() || s.artist == "Desconocido") s.title else s.artist + " - " + s.title)
            .replace(Regex("[\\\\/:*?\"<>|%\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimEnd('.', ' ').take(120).trim()
        return if (base.isBlank() || reserved.matches(base)) tr("Canción ") + s.id else base
    }

    /** Nombre libre para esta canción (si ya hay otra con el mismo, se añade el id). */
    @Synchronized
    private fun claim(s: Song): String {
        names[s.id]?.let { return it }
        val n = fileName(s) + ".m4a"
        val taken = names.values.any { it.equals(n, true) } || File(dir, n).exists()
        return (if (taken) fileName(s) + " (" + s.id + ").m4a" else n).also { names[s.id] = it; saveNames() }
    }

    @Synchronized
    private fun saveNames() { runCatching { namesFile.writeText(JSONObject(names as Map<*, *>).toString()) } }

    /** Pasa las descargas antiguas (id.m4a) a la carpeta de música con su nombre. */
    fun migrate() {
        bg.launch(Dispatchers.IO) {
            songs.forEach { s ->
                val old = File(oldDir, s.id + ".m4a")
                if (!old.exists()) return@forEach
                runCatching { java.nio.file.Files.move(old.toPath(), File(dir, claim(s)).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING) }
            }
        }
    }

    fun openFolder() { runCatching { java.awt.Desktop.getDesktop().open(dir) } }

    /** Abre la carpeta con el archivo de esta canción marcado. */
    fun reveal(id: String) {
        val f = fileFor(id) ?: return openFolder()
        runCatching { com.sun.jna.platform.win32.Shell32.INSTANCE.ShellExecute(null, "open", "explorer.exe", "/select,\"" + f.absolutePath + "\"", null, 1) }
    }

    var songs by mutableStateOf(load())
        private set
    var ids by mutableStateOf(songs.map { it.id }.toSet())
        private set
    /** Las canciones, sin los episodios (que se ven en Pódcasts). */
    val music: List<Song> get() = songs.filter { !Podcasts.isEpisode(it.id) }
    /** Las que se están bajando o esperan su turno. */
    var working by mutableStateOf<Set<String>>(emptySet())
        private set
    /** Progreso de la descarga en curso: (hechas, total) o null. */
    var progress by mutableStateOf<Pair<Int, Int>?>(null)
        private set

    private val limiter = Semaphore(3)

    fun fileFor(id: String): File? = ownFile(id) ?: OfflineMixes.fileFor(id)
    private fun ownFile(id: String): File? =
        (names[id]?.let { File(dir, it) }?.takeIf { it.exists() } ?: File(oldDir, "$id.m4a")).takeIf { it.exists() && it.length() > 10_000 }
    fun isDownloaded(id: String) = id in ids
    /** Un archivo que ha bajado la aplicación, no uno tuyo. */
    fun made(f: File) = f.parentFile == dir && f.name in names.values

    /** De una en una, para no agobiar a quien da las letras. */
    private val lyricsTurn = kotlinx.coroutines.sync.Mutex()

    /** Con la canción se guarda su letra, para verla sin conexión. Hace falta saber lo que dura: hay varias versiones. */
    private suspend fun keepLyrics(s: Song): Boolean {
        if (Podcasts.isEpisode(s.id) || LyricsRepository.looked(s.id)) return true
        lyricsTurn.lock()
        try { return LyricsRepository.keep(s, VideoStreams.seconds(s.id).toFloat()) } finally { lyricsTurn.unlock() }
    }

    /** Las que se descargaron antes de que se guardara la letra: de una en una y sin prisa. */
    fun oldLyrics(wait: Long = 45_000) {
        bg.launch(Dispatchers.IO) {
            delay(wait)
            var failed = 0
            for (s in music.filter { !LyricsRepository.looked(it.id) }) {
                if (failed >= 3 || !Settings.downloadLyrics) return@launch
                if (runCatching { keepLyrics(s) }.getOrDefault(false)) failed = 0 else failed++
                delay(2_000)
            }
        }
    }

    fun download(list: List<Song>) {
        val todo = list.distinctBy { it.id }.filter { !LocalMusic.isOne(it.id) && it.id !in ids && it.id !in working }
        if (todo.isEmpty()) return
        todo.forEach { if (Podcasts.isEpisode(it.id)) Podcasts.keep(it) }
        working = working + todo.map { it.id }
        bg.launch {
            var done = 0
            progress = 0 to todo.size
            kotlinx.coroutines.coroutineScope {
                todo.map { s ->
                    launch(Dispatchers.IO) {
                        limiter.withPermit {
                            runCatching {
                                val cached = File(AppDirs.audio, s.id + ".m4a")
                                val target = File(dir, claim(s))
                                // Se baja aparte y se coloca entero: en la carpeta no quedan archivos a medias
                                val tmp = File(AppDirs.data, s.id + ".part")
                                if (cached.exists() && cached.length() > 10_000) cached.copyTo(tmp, overwrite = true)
                                else Player.fetchAudio(s, tmp)
                                java.nio.file.Files.move(tmp.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                                kotlinx.coroutines.withContext(Dispatchers.Main) { add(s) }
                                if (Settings.downloadLyrics) bg.launch(Dispatchers.IO) { runCatching { keepLyrics(s) } }
                            }
                        }
                        kotlinx.coroutines.withContext(Dispatchers.Main) { done++; progress = done to todo.size; working = working - s.id }
                    }
                }
            }
            progress = null
        }
    }

    /** Baja lo nuevo de las listas que se quieren siempre descargadas. Lo que falle se vuelve a intentar la próxima vez. */
    fun keepNew() {
        for (list in KeepNew.on) {
            val songs = if (list == KeepNew.LIKED) LibraryStore.liked else Smart.kept(list)?.let { com.agomm.music.ui.smartSongs(it) } ?: LibraryStore.localIdOf(list)?.let(LibraryStore::playlist)?.songs ?: continue
            val fresh = KeepNew.fresh(list, songs) { it.id }.ifEmpty { continue }
            KeepNew.done(list, fresh.filter { it.id in ids }.map { it.id })
            download(fresh)
        }
    }

    /** Pone o quita que una lista esté siempre descargada; al ponerlo se baja lo que falte. */
    fun keep(list: String, songs: List<Song>, on: Boolean) {
        if (!on) { KeepNew.stop(list); return }
        KeepNew.start(list, songs.filter { it.id in ids }.map { it.id })
        download(songs)
    }

    fun remove(list: List<Song>) {
        val rm = list.map { it.id }.toSet()
        rm.forEach { id ->
            names.remove(id)?.let { File(dir, it).delete() }
            File(oldDir, "$id.m4a").delete()
        }
        saveNames()
        songs = songs.filter { it.id !in rm }
        ids = songs.map { it.id }.toSet()
        save()
        Podcasts.drop(rm)
    }

    /** Las que llevan [months] meses sin sonar, ni aquí ni en el móvil (ver [OldDownloads]). */
    fun old(months: Int): OldDownloads.Found {
        val heard = HashMap<String, Long>()
        PlayLog.entries().forEach { heard.merge(it.song.id, it.at, ::maxOf) }
        Podcasts.heard.values.forEach { if (it.at > 0 || it.done) heard.merge(it.song.id, it.on, ::maxOf) }
        val next = Player.queue.drop(Player.index.coerceAtLeast(0)).take(50).mapTo(HashSet()) { it.id }
        return OldDownloads.find(songs, months, heard, { ownFile(it)?.lastModified() ?: 0 }, { ownFile(it)?.length() ?: 0 }, next)
    }

    fun clean(old: OldDownloads.Found) {
        if (old.songs.isEmpty()) return
        remove(old.songs)
        prefs.putInt("clean_count", old.songs.size); prefs.putLong("clean_bytes", old.bytes)
    }

    /** Cuántas se quitaron la última vez que hubo alguna, y lo que ocupaban. */
    fun lastClean(): Pair<Int, Long>? = prefs.getInt("clean_count", 0).takeIf { it > 0 }?.let { it to prefs.getLong("clean_bytes", 0) }

    /** Una vez al día, si se ha pedido en Ajustes. */
    suspend fun cleanDaily() {
        val now = System.currentTimeMillis()
        if (Settings.cleanMonths == 0 || now - prefs.getLong("clean_at", 0) in 0 until 24 * 60 * 60_000L) return
        val old = old(Settings.cleanMonths)
        kotlinx.coroutines.withContext(Dispatchers.Main) { clean(old) }
        prefs.putLong("clean_at", now)
    }

    private fun add(s: Song) {
        if (s.id in ids) return
        songs = listOf(s) + songs
        ids = ids + s.id
        save()
        KeepNew.on.forEach { KeepNew.done(it, listOf(s.id)) } // si luego la quitas tú, no vuelve sola
    }

    fun bytes(): Long = songs.sumOf { fileFor(it.id)?.length() ?: 0L }

    private fun load(): List<Song> = runCatching { JSONArray(file.readText()).songs() }.getOrDefault(emptyList())
    private fun save() { runCatching { file.writeText(songs.toJsonArray().toString()) } }
}

/** Lo que se hace solo cada cierto rato: mirar si hay episodios nuevos y quitar las descargas que ya no escuchas. */
object Chores {
    fun start() {
        bg.launch(Dispatchers.IO) {
            delay(3 * 60_000L)
            while (true) {
                runCatching { Podcasts.look(6 * 60 * 60_000L).let { if (it.isNotEmpty()) kotlinx.coroutines.withContext(Dispatchers.Main) { notifyEpisodes(it) } } }
                runCatching {
                    val new = NewDiscs.check(Followed.artists.map { it.channelId to it.name }) { id -> YouTubeMusic.artistReleases(id, 6 * 60 * 60_000L)?.let { it.singles + it.albums } }
                    if (new.isNotEmpty()) kotlinx.coroutines.withContext(Dispatchers.Main) { notifyDiscs(new) }
                }
                runCatching { Downloads.cleanDaily() }
                runCatching { kotlinx.coroutines.withContext(Dispatchers.Main) { Podcasts.over(Player.current?.id).let { if (it.isNotEmpty()) Downloads.remove(it) } } }
                runCatching { Downloads.keepNew() }
                delay(60 * 60_000L)
            }
        }
    }
}

// ====================================================================== Escuchas (para "Tu resumen")

/** Registro de lo que escuchas en el PC: qué, cuándo y cuánto rato. */
object PlayLog {
    data class Entry(val song: Song, val at: Long, val listenedMs: Long, val durationMs: Long = 0)

    private val file = File(AppDirs.data, "plays.jsonl")
    /** Escuchas hechas en el móvil (llegan al sincronizar). */
    private val phoneFile = File(AppDirs.data, "plays_phone.jsonl")
    private val lock = Any()
    private var known = -1L

    /** Sube al llegar escuchas nuevas (para refrescar el resumen). */
    var version by androidx.compose.runtime.mutableStateOf(0)
        private set

    /** Las que pasas a los pocos segundos: no son escuchas (no salen en el resumen), pero dicen lo que no te apetece. */
    private val skipFile = File(AppDirs.data, "skips.jsonl")
    fun skips(sinceMs: Long): List<Entry> = read(skipFile).filter { it.at >= sinceMs }

    fun record(song: Song, listenedMs: Long, durationMs: Long = 0) {
        if (listenedMs < 3_000 || Settings.privateSession || LocalMusic.isOne(song.id)) return
        val line = song.toJson().put("at", System.currentTimeMillis()).put("ms", listenedMs).put("dur", durationMs).toString()
        val skipped = listenedMs < 10_000
        synchronized(lock) { runCatching { (if (skipped) skipFile else file).appendText(line + "\n") } }
        if (skipped) return
        version++
        Relay.nudge(soon = false)
    }

    private fun read(f: File): List<Entry> = synchronized(lock) {
        runCatching {
            f.readLines().mapNotNull { l ->
                runCatching {
                    val o = JSONObject(l)
                    Entry(Song.fromJson(o), o.optLong("at"), o.optLong("ms"), o.optLong("dur"))
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    /** Desde cuándo se enseña el historial por días: lo de antes de borrarlo no vuelve a salir. */
    val historySince: Long get() = prefs.getLong("history_since", 0L)
    fun historyCleared() = prefs.putLong("history_since", System.currentTimeMillis())

    /** Todo lo escuchado, en el PC y en el móvil. */
    fun entries(sinceMs: Long = 0): List<Entry> = dedupe((read(file) + read(phoneFile)).filter { it.at >= sinceMs })

    /**
     * Una misma escucha puede haber llegado dos veces (del móvil por el enlace y por la cuenta, o la
     * propia del PC devuelta por el móvil): misma canción a la misma hora (±2 s) cuenta una sola vez.
     */
    private fun dedupe(list: List<Entry>): List<Entry> {
        val lastAt = HashMap<String, Long>()
        return list.sortedBy { it.at }.filter { e ->
            val prev = lastAt[e.song.id]
            if (prev != null && e.at - prev <= 2000) false else { lastAt[e.song.id] = e.at; true }
        }
    }

    private fun knownKeys(): HashSet<String> = (read(file) + read(phoneFile)).mapTo(HashSet()) { it.song.id + "@" + it.at / 1000 }

    private fun isKnown(keys: Set<String>, e: Entry): Boolean {
        val s = e.at / 1000
        return (s - 2..s + 2).any { keys.contains(e.song.id + "@" + it) }
    }

    // ------------------------------------------------------------------ Compartir el resumen con el móvil

    /** Hasta qué momento tenemos las escuchas del móvil (el móvil manda las siguientes). */
    fun phoneKnown(): Long = synchronized(lock) {
        if (known < 0) known = read(phoneFile).maxOfOrNull { it.at } ?: 0L
        known
    }

    fun addPhonePlays(arr: JSONArray) {
        val limit = System.currentTimeMillis() + 10 * 60_000L
        synchronized(lock) {
            val from = phoneKnown()
            val fresh = (0 until minOf(arr.length(), 1000)).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
                runCatching { Entry(Song.fromJson(o), o.getLong("at"), o.getLong("ms").coerceIn(0, 6 * 3600_000L)) }.getOrNull()
            }.filter { it.at in (from + 1)..limit }.sortedBy { it.at }
            val keys = knownKeys()
            val fresh2 = fresh.filter { !isKnown(keys, it) }
            if (fresh.isNotEmpty()) known = fresh.last().at
            if (fresh2.isEmpty()) return
            runCatching { phoneFile.appendText(fresh2.joinToString("") { it.song.toJson().put("at", it.at).put("ms", it.listenedMs).toString() + "\n" }) }
        }
        version++
    }

    /** Escuchas del PC que el móvil aún no tiene. */
    fun pcPlaysAfter(at: Long): JSONArray = JSONArray().also { a ->
        read(file).filter { it.at > at }.sortedBy { it.at }.take(500).forEach { a.put(it.song.toJson().put("at", it.at).put("ms", it.listenedMs)) }
    }

    fun clearPhone() = synchronized(lock) { phoneFile.delete(); known = 0L; version++ }

    // ------------------------------------------------------------------ Con la cuenta

    /** Escuchas de este PC después de [at] (para subirlas a la cuenta). */
    fun ownAfter(at: Long, max: Int): List<Entry> = read(file).filter { it.at > at }.sortedBy { it.at }.take(max)

    /** De estas (de una copia de seguridad), las que no están aquí. */
    fun unknown(list: List<Entry>): List<Entry> = synchronized(lock) { val keys = knownKeys(); list.filter { !isKnown(keys, it) } }

    /** Se guardan con las de tus otros aparatos: no se vuelven a subir a la cuenta. */
    fun keep(list: List<Entry>) {
        synchronized(lock) {
            val new = unknown(list).ifEmpty { return }
            runCatching { phoneFile.appendText(new.joinToString("") { it.song.toJson().put("at", it.at).put("ms", it.listenedMs).put("dur", it.durationMs).toString() + "\n" }) }
            known = -1L
        }
        version++
    }

    /** Escuchas de tus otros dispositivos que llegan de la cuenta ({at, ms, song}). */
    fun addCloudPlays(arr: JSONArray) {
        val list = (0 until minOf(arr.length(), 2000)).mapNotNull { arr.optJSONObject(it) }.mapNotNull { o ->
            runCatching { Entry(Song.fromJson(o.getJSONObject("song")), o.getLong("at"), o.optLong("ms").coerceIn(0, 6 * 3600_000L)) }.getOrNull()
        }
        if (list.isEmpty()) return
        synchronized(lock) {
            val keys = knownKeys()
            val fresh = list.filter { !isKnown(keys, it) }
            if (fresh.isEmpty()) return
            runCatching { phoneFile.appendText(fresh.joinToString("") { it.song.toJson().put("at", it.at).put("ms", it.listenedMs).toString() + "\n" }) }
            known = -1L
        }
        version++
    }
}
// ====================================================================== Artistas que sigues

object Followed {
    /** Los que sigues (en el móvil o aquí): van con la biblioteca sincronizada. */
    val artists: List<RelatedArtist> get() = LibraryStore.followed

    fun isFollowing(id: String) = LibraryStore.followed.any { it.channelId == id }

    fun toggle(a: RelatedArtist): Boolean {
        val now = !isFollowing(a.channelId)
        LibraryStore.follow(a, now)
        return now
    }

    /** Los que seguías solo en este PC antes de sincronizarlos: pasan a la biblioteca una vez. */
    fun migrate() {
        val file = File(AppDirs.data, "followed.json")
        if (!file.exists()) return
        runCatching {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { a.getJSONObject(it) }.forEach { o ->
                val r = RelatedArtist(o.getString("id"), o.optString("n"), o.optString("th").ifBlank { null }, tr("Artista"))
                if (!isFollowing(r.channelId)) LibraryStore.follow(r, true)
            }
        }
        file.delete()
    }
}

// ====================================================================== Compartir

object SharedPlaylist {
    data class Parsed(val name: String, val ids: List<String>)

    /** Mismo enlace que crea el móvil: lo abre AgommMusic o, sin la app, YouTube. */
    fun buildLink(name: String, songs: List<Song>): String {
        val ids = songs.map { it.id }.distinct().take(200).joinToString(",")
        return "https://www.youtube.com/watch_videos?video_ids=$ids#agomm=" + java.net.URLEncoder.encode(name, "UTF-8")
    }

    fun parse(text: String?): Parsed? {
        if (text.isNullOrBlank() || !text.contains("watch_videos")) return null
        val url = Regex("""https?://\S*watch_videos\S*""").find(text)?.value ?: return null
        val ids = Regex("""video_ids=([^#&\s]+)""").find(url)?.groupValues?.get(1)?.split(",")
            ?.map { it.trim() }?.filter { it.matches(Regex("[A-Za-z0-9_-]{11}")) }.orEmpty()
        if (ids.isEmpty()) return null
        val name = url.substringAfter("#agomm=", "").takeIf { it.isNotBlank() }
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) } ?: tr("Playlist compartida")
        return Parsed(name, ids)
    }

    fun copyToClipboard(text: String) {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(java.awt.datatransfer.StringSelection(text), null)
    }

    fun readClipboard(): String? = runCatching {
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.getData(java.awt.datatransfer.DataFlavor.stringFlavor) as? String
    }.getOrNull()
}
