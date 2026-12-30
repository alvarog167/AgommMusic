package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.agomm.music.ui.Nav
import kotlinx.coroutines.*
import java.io.BufferedWriter
import java.io.File

/**
 * El asistente del PC: se le habla pulsando el micrófono. Oye y contesta con lo que trae Windows, sin internet y sin mandar
 * la voz a ningún sitio; quien abre el micrófono es un programa aparte (packaging/Oido.cs), solo mientras se habla.
 * Si se quiere ([Settings.voiceCall]) también espera a oír «Oye Melodía», y entonces el micrófono se queda abierto. Lo reconoce
 * dicho por cualquiera, y mejor a quien se lo haya enseñado ([Lesson]).
 */
object Assistant {
    enum class State { OFF, STARTING, LISTENING, THINKING, ANSWER }

    var state by mutableStateOf(State.OFF)
        private set
    /** Lo que va oyendo y, después, lo que contesta. */
    var heard by mutableStateOf("")
        private set
    var answer by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var close: Job? = null
    private var ear: Process? = null
    private var tell: BufferedWriter? = null
    private var rounds = 0
    /** Con un archivo de voz en lugar del micrófono, para las pruebas. */
    internal var wav: String? = null
    internal var callWav: String? = null

    val available: Boolean get() = Assistant::class.java.getResource("/voz/AgommMusicVoz.exe") != null

    /** El botón del micrófono: hablar o, si ya está escuchando, dejarlo. [far]: desde otro programa, así que se avisa con un toque de que ya escucha. */
    fun press(far: Boolean = false) { if (lesson != null) return; if (state == State.OFF || state == State.ANSWER) { rounds = 0; listen(far) } else stop() }

    fun stop() {
        job?.cancel(); close?.cancel(); send("STOP"); send("HUSH")
        VoiceOrders.forget(); state = State.OFF; Player.duck(false); rest()
    }

    private fun listen(far: Boolean = false) {
        close?.cancel(); job?.cancel(); send("HUSH")
        heard = ""; answer = ""; state = State.STARTING
        Player.duck(true)
        job = scope.launch {
            if (!start()) return@launch
            teach(); withContext(Dispatchers.IO) { send(wav?.let { "WAV $it" } ?: "LISTEN") }
            state = State.LISTENING; limit()
            if (far) chime()
        }
    }

    /** Le pasa tus nombres, que pueden haber cambiado desde la última vez. */
    private suspend fun teach() {
        val names = withContext(Dispatchers.Default) { names() }
        withContext(Dispatchers.IO) { names.forEach(::send); VoiceNames.famous.forEach { send("+F $it") }; send("GRAMMAR"); send(if (BetterEar.ready) "KEEP ${BetterEar.take}" else "KEEP") }
    }

    // ---- «Oye Melodía»
    private val waits: Boolean get() = Settings.voice && Settings.voiceCall && available
    private var guard: Job? = null
    /** Esperando de verdad: con el micrófono abierto. */
    var waiting by mutableStateOf(false)
        private set
    private var tries = 0

    /** Se pone a esperar a que le llamen, si está pedido y no está haciendo otra cosa. */
    fun standby(after: Long = 0) {
        guard?.cancel()
        if (!waits) return
        guard = scope.launch {
            delay(after)
            if (state != State.OFF || !waits || lesson != null) return@launch
            if (language != null && language != Lang.en) quit() // ha cambiado de idioma: el programa solo sabe uno
            if (!start(quiet = true)) { again(); return@launch }
            teach()
            if (state == State.OFF && waits) { send(callWav?.let { "GUARD $it" } ?: "GUARD"); waiting = true }
        }
    }

    /** No ha podido (sin micrófono, o lo han quitado): cada vez con más calma, hasta uno por minuto. */
    private fun again() { waiting = false; if (waits && state == State.OFF) standby(minOf(60_000L, 3_000L shl minOf(tries++, 5))) }

    /** Le han llamado, y el programa ya está oyendo lo que siga: puede ir en la misma frase. */
    private fun called() {
        close?.cancel(); job?.cancel(); idle?.cancel(); guard?.cancel()
        waiting = false; tries = 0; rounds = 0; heard = ""; answer = ""
        Player.duck(true); state = State.LISTENING; limit()
    }

    // ---- Enseñarle la voz
    /** Cómo suena «Oye Melodía» con tu voz: solo números, y se quedan en este PC. */
    private val voicePrint: File get() = File(AppDirs.data, "asistente-${if (Lang.en) "en" else "es"}.bin")
    var knows by mutableStateOf(false)
        private set
    /** Lo que va pasando mientras se le enseña. null: no se le está enseñando. */
    var lesson by mutableStateOf<Lesson?>(null)
        private set
    /** [count]: las veces que ya valen; [again]: la última no se parece a las demás; [broken]: no hay micrófono. */
    data class Lesson(val count: Int = 0, val hearing: Boolean = false, val again: Boolean = false, val done: Boolean = false, val broken: Boolean = false)
    const val TIMES = 4
    private var paused = false

    fun learn() {
        guard?.cancel(); idle?.cancel(); job?.cancel(); close?.cancel(); if (state != State.OFF) stop()
        guard?.cancel(); waiting = false; tries = 0; lesson = Lesson()
        if (Player.isPlaying && !paused) { paused = true; Player.toggle() } // con música sonando se grabaría también la música
        job = scope.launch {
            if (!start(quiet = true)) { lesson = lesson?.copy(broken = true); return@launch }
            withContext(Dispatchers.IO) { lessonWav?.let { send("TEACHWAV $it") }; send("TEACH $voicePrint") }
        }
    }
    internal var lessonWav: String? = null

    /** Se ha cerrado la ventana de enseñarle, acabada o no. */
    fun lessonOver() {
        lesson = null; job?.cancel(); send("UNGUARD"); look()
        if (paused && !Player.isPlaying) Player.toggle(); paused = false
        rest()
    }

    fun forget() { voicePrint.delete(); look(); send("ME $voicePrint"); if (state == State.OFF && waits) { send("UNGUARD"); waiting = false; tries = 0; standby(300) } }
    fun look() { knows = voicePrint.exists() }

    private fun taught(l: String) {
        val now = lesson ?: return
        lesson = when {
            l == "TAUGHT" -> now.copy(count = TIMES, hearing = false, again = false, done = true).also { look() }
            l == "DEAF" -> now.copy(broken = true, hearing = false)
            l.startsWith("TALK ") -> now.copy(hearing = l.endsWith("1"))
            l.startsWith("TAKE ") -> l.split(' ').let { now.copy(count = it[1].toInt(), again = it[2] == "1") }
            else -> now
        }
    }

    /** Abre el programa que oye, si no está ya abierto. */
    private suspend fun start(quiet: Boolean = false): Boolean {
        fun no(): Boolean { if (!quiet) fail(tr("No se ha podido abrir el micrófono")); return false }
        if (ear?.isAlive == true) return true
        val p = withContext(Dispatchers.IO) { runCatching { ProcessBuilder(program().path, if (Lang.en) "en" else "es").redirectError(ProcessBuilder.Redirect.DISCARD).start() }.getOrNull() }
        if (p == null) return no()
        ear = p; tell = p.outputStream.bufferedWriter(); language = Lang.en
        val ready = CompletableDeferred<Boolean>()
        Thread {
            runCatching { p.inputStream.bufferedReader().forEachLine { l -> if (l == "READY") ready.complete(true) else scope.launch { if (ear === p) got(l) } } }
            ready.complete(false)
            scope.launch { if (ear === p) { ear = null; tell = null; if (lesson != null) lesson = lesson?.copy(broken = true) else if (state == State.OFF) again() else if (listening) fail(tr("No se ha podido abrir el micrófono")) } } // se ha cerrado solo
        }.apply { isDaemon = true }.start()
        val ok = withTimeoutOrNull(8_000) { ready.await() } ?: return no()
        if (ok) withContext(Dispatchers.IO) { if (voicePrint.exists()) send("ME $voicePrint") }
        return ok
    }

    private val listening: Boolean get() = state == State.LISTENING || state == State.STARTING

    /** Por si no llega a contestar nunca: no se queda escuchando. */
    private var limit: Job? = null
    private fun limit() { limit?.cancel(); limit = scope.launch { delay(18_000); if (state == State.LISTENING) stop() } }

    /** Se guarda una vez por versión: es un archivo dentro de la app. */
    private fun program(): File {
        val bytes = Assistant::class.java.getResourceAsStream("/voz/AgommMusicVoz.exe")!!.use { it.readBytes() }
        return File(AppDirs.base, "voz/AgommMusicVoz.exe").also { f ->
            if (!f.exists() || !f.readBytes().contentEquals(bytes)) { f.parentFile.mkdirs(); f.writeBytes(bytes) }
        }
    }

    /** Dos notas suaves: te ha oído, aunque la ventana esté escondida. */
    private fun chime() {
        if (System.getenv("AGOMM_TEST") != null) return
        Thread { runCatching {
            val f = javax.sound.sampled.AudioFormat(44_100f, 16, 1, true, false); val b = chimeSound(Player.volume)
            javax.sound.sampled.AudioSystem.getSourceDataLine(f).run { open(f); start(); write(b, 0, b.size); drain(); close() }
        } }.apply { isDaemon = true }.start()
    }
    internal fun chimeSound(volume: Float): ByteArray {
        val n = 44_100 * 22 / 100; val loud = 32_767 * .16 * (.35 + .65 * volume)
        val o = java.nio.ByteBuffer.allocate(n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until n) {
            val t = i / 44_100.0
            fun note(hz: Double, from: Double) = (t - from).let { if (it < 0) 0.0 else kotlin.math.sin(2 * Math.PI * hz * it) * minOf(1.0, it / .006) * kotlin.math.exp(-it * 22) }
            o.putShort(((note(659.3, 0.0) + note(987.8, .08)) * loud * minOf(1.0, (n - i) / 900.0)).toInt().coerceIn(-32_768, 32_767).toShort())
        }
        return o.array()
    }

    private var language: Boolean? = null

    @Synchronized private fun send(line: String) { runCatching { tell?.run { write(line); newLine(); flush() } } }

    /** Tus nombres, para que los entienda aunque estén en otro idioma. Se quedan en este PC. */
    private fun names(): List<String> {
        fun tidy(t: String) = t.replace(Regex("""\s*[(\[].*"""), "").replace(Regex("[^\\p{L}\\p{N}' ]+"), " ").replace(Regex("\\s+"), " ").trim().takeIf { it.length in 2..60 && it.any(Char::isLetter) }
        val songs = (LibraryStore.liked + LibraryStore.history + LibraryStore.playlists.flatMap { it.songs }).distinctBy { it.id }
        return LibraryStore.playlists.mapNotNull { tidy(it.name) }.distinct().take(200).map { "+P $it" } +
            (Followed.artists.map { it.name } + songs.take(1500).map { primaryArtist(it.artist) }).mapNotNull(::tidy).distinct().take(400).map { "+A $it" } +
            songs.mapNotNull { tidy(it.title) }.distinct().take(800).map { "+S $it" } + (if (Lang.en) ORDERS_EN else ORDERS).map { "+O $it" }
    }

    private fun got(l: String) {
        when {
            l == "NOLANG" -> { ear = null; if (waits) Settings.changeVoiceCall(false); fail(tr("A tu Windows le falta el reconocimiento de voz de este idioma. Añádelo en Configuración → Hora e idioma → Voz")) }
            lesson != null -> taught(l)
            l == "WOKE" -> if (state == State.OFF && waits) called()
            l == "CALM" -> if (state == State.LISTENING) { chime(); wav?.let { send("WAV $it") } } // solo le han llamado: espera lo que se quiere
            l == "DEAF" -> if (state == State.OFF) again()
            l == "SAID" -> if (state == State.ANSWER) ended()
            state != State.LISTENING && state != State.STARTING -> Unit // de una vez anterior
            l == "NOMIC" -> fail(tr("No encuentro ningún micrófono. Conecta uno o dale permiso en Configuración → Privacidad → Micrófono"))
            l == "NOTHING" -> if (rounds > 0 || waits) stop() else fail(tr("No te he oído. Prueba otra vez"))
            l.startsWith("PART ") -> heard = l.substring(5)
            l.startsWith("HEARD ") -> obey(l.substring(6).split('\t'))
            l.startsWith("AUDIO ") -> listenWell(l.substring(6).split('\t').filter { it.isNotBlank() })
        }
    }

    /** La frase está grabada: la entiende [BetterEar] y, si no puede, vale lo que ha oído Windows. */
    private fun listenWell(windows: List<String>) {
        limit?.cancel(); state = State.THINKING
        job = scope.launch {
            val all = withContext(Dispatchers.Default) { names() }
            val known = withContext(Dispatchers.Default) {
                all.mapNotNull { n -> when (n.take(2)) { "+P" -> VoiceNames.Kind.LIST; "+A" -> VoiceNames.Kind.ARTIST; "+S" -> VoiceNames.Kind.SONG; else -> null }?.let { VoiceNames.Name(n.drop(3), it, true) } } + VoiceNames.famous.map { VoiceNames.Name(it, VoiceNames.Kind.ARTIST, false) }
            }
            val text = BetterEar.hear(known.filter { it.own && it.kind == VoiceNames.Kind.ARTIST }.take(28).map { it.text } + known.filter { it.kind == VoiceNames.Kind.LIST }.take(8).map { it.text }, Lang.en)
            val said = text?.let { withContext(Dispatchers.Default) { VoiceNames.said(it, known, Lang.en) } } ?: windows
            if (said.isEmpty()) { state = State.LISTENING; got("NOTHING") } else obey(said)
        }
    }

    /** Para las pruebas: lo que ha entendido, sin hacerlo. */
    internal var trial: ((List<String>) -> Unit)? = null

    private fun obey(said: List<String>) {
        trial?.let { state = State.OFF; Player.duck(false); it(said); return }
        heard = said.first(); state = State.THINKING
        job = scope.launch {
            val r = try { withTimeout(20_000) { VoiceOrders.obey(said) } } catch (e: TimeoutCancellationException) { Reply(false, tr("Internet va muy lento ahora. Prueba otra vez en un momento")) }
                catch (e: CancellationException) { throw e } catch (e: java.io.IOException) { Reply(false, tr("Sin conexión no puedo buscarlo")) }
            answer = listOf(r.say, r.show).filter { it.isNotEmpty() }.joinToString(". "); again = r.again; missed = !r.ok || r.again
            state = State.ANSWER
            if (answer.isNotEmpty() && !Settings.voiceTalks) Updater.tell(answer)
            if (r.say.isNotEmpty() && Settings.voiceTalks) { send("SAY " + r.say); close = scope.launch { delay(20_000); ended() } }
            else if (answer.isEmpty()) stop()
            else { Player.duck(false); close = scope.launch { delay(if (r.again) 1_500 else 3_500); ended() } }
        }
    }
    private var again = false
    /** Lo último no ha salido: puede que haya oído mal (se ofrece [BetterEar]). */
    var missed by mutableStateOf(false); private set

    /** Ya ha contestado: si le falta algo por saber, vuelve a escuchar. */
    private fun ended() {
        close?.cancel()
        if (again && ++rounds < 4) { val r = rounds; listen(); rounds = r } else close = scope.launch { Player.duck(false); delay(1_500); state = State.OFF; rest() }
    }

    private fun fail(text: String) { job?.cancel(); Player.duck(false); state = State.OFF; Nav.toast(text); Updater.tell(text); rest() }

    /** A los dos minutos sin usarlo se cierra del todo, salvo que tenga que esperar a que le llamen. */
    private var idle: Job? = null
    private fun rest() {
        idle?.cancel()
        if (waits) return standby(300)
        waiting = false; guard?.cancel(); send("UNGUARD")
        idle = scope.launch { delay(120_000); if (state == State.OFF) quit() }
    }
    fun quit() { runCatching { tell?.close() }; tell = null; ear = null; waiting = false; if (listening) { job?.cancel(); state = State.OFF; Player.duck(false) } }

    private val ORDERS = listOf(
        "pausa", "para la música", "sigue", "sigue con la música", "siguiente", "siguiente canción", "pasa a la siguiente", "canción anterior", "la anterior", "sube el volumen", "baja el volumen", "sube la música", "baja la música", "quita el sonido",
        "me gusta", "me gusta esta canción", "ya no me gusta", "repite esta canción", "quita la repetición", "modo aleatorio", "quita el aleatorio", "qué está sonando", "qué suena", "quién canta esto", "quién canta esta canción", "cuánto le queda", "qué viene después",
        "sigue a este artista", "pon algo parecido", "pon algo nuevo", "pon mis me gusta", "pon mis descargas", "pon música", "pon algo", "descarga esta canción", "añádela a una playlist", "crea una playlist", "abre la cola", "enséñame la letra", "abre los ajustes",
        "vacía la cola", "pon más de este artista", "pon el disco entero", "no es esa", "otra", "deshaz eso", "pon un temporizador", "quita el temporizador", "para al acabar esta canción", "sí", "no", "vale", "cancela", "nada", "hola", "gracias", "qué hora es", "qué sabes hacer", "cuéntame un chiste"
    )
    private val ORDERS_EN = listOf(
        "pause", "stop the music", "resume", "keep playing", "next", "next song", "skip", "previous song", "turn it up", "turn it down", "volume up", "volume down", "mute", "i like this song", "i don't like this song", "repeat this song", "shuffle on", "shuffle off",
        "what's playing", "who sings this", "how much is left", "what's next", "follow this artist", "play something similar", "play something new", "play my liked songs", "play my downloads", "play music", "download this song", "add it to a playlist", "create a playlist",
        "open the queue", "show me the lyrics", "open settings", "clear the queue", "more from this artist", "play the whole album", "not that one", "undo that", "set a timer", "cancel the timer", "yes", "no", "okay", "cancel", "hello", "thanks", "what time is it", "tell me a joke"
    )
}
