package com.example.mussicbrave.playback

import android.Manifest
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.mussicbrave.BuildConfig
import com.example.mussicbrave.Lang
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.R
import com.example.mussicbrave.Voice
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.AppShortcuts
import com.example.mussicbrave.ui.AssistantWindow
import com.example.mussicbrave.ui.spokenLanguage
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * El asistente de la app: se dice su nombre y lo que se quiere, seguido o esperando al aviso. Escucha con la app delante o
 * mientras suena música (o solo con Android Auto conectado, si se elige), y solo si se ha activado en Ajustes. El nombre se reconoce en el propio móvil, sin guardar ni
 * mandar nada; lo que se pide después lo pasa a texto el reconocimiento de voz del móvil.
 */
object Assistant {
    enum class State { OFF, WAITING, LISTENING, WORKING }

    var state by mutableStateOf(State.OFF)
        internal set
    /** Lo que va entendiendo de lo que se le pide. */
    var heard by mutableStateOf("")
        internal set
    /** Lo que dice él mientras escucha otra vez: que no ha encontrado algo, o qué le falta por saber. */
    var says by mutableStateOf("")
        internal set
    /** Lo fuerte que se oye la voz mientras escucha, de 0 a 1. */
    var level by mutableFloatStateOf(0f)
        internal set
    var on by mutableStateOf(false)
        private set
    /** Contesta en voz alta cuando no entiende, no encuentra algo o se le pregunta. */
    var talks by mutableStateOf(true)
        private set
    /** Esperar su nombre solo con el móvil conectado a Android Auto. Sin él, se le habla con los botones. */
    var carOnly by mutableStateOf(false)
        private set
    /** Android Auto está conectado. Solo se mira si [carOnly]. */
    private var car = false
    /** Toca esperar su nombre. */
    internal val waits: Boolean get() = on && (!carOnly || car)
    /** Va en el coche y es ahí donde se le quiere: oye todo el viaje, aunque la música esté parada. */
    internal val driving: Boolean get() = on && carOnly && car
    /** Ya se le ha enseñado el nombre. */
    val trained: Boolean get() = who != null
    /** Se puede pedir seguido del nombre, sin esperar al aviso. */
    fun quick(c: Context): Boolean = Build.VERSION.SDK_INT >= 33 && prefs(c).getString("assistant_deaf", null) != engine(c)
    /** Este reconocimiento de voz no ha leído el sonido que se le da. Una vez puede ser casualidad; a la segunda, siempre a esperar el aviso. */
    internal fun slow(c: Context) = prefs(c).run { edit().putString(if (getString("assistant_doubt", null) == engine(c)) "assistant_deaf" else "assistant_doubt", engine(c)).apply() }
    /** Sí lo lee: lo de la otra vez fue casualidad. */
    internal fun reads(c: Context) { if (prefs(c).contains("assistant_doubt")) prefs(c).edit().remove("assistant_doubt").apply() }
    private fun engine(c: Context) = runCatching { Settings.Secure.getString(c.contentResolver, "voice_recognition_service") }.getOrNull().orEmpty() + Build.VERSION.INCREMENTAL
    /** Lo aprendió con una versión de antes: si se le vuelve a enseñar, oye mejor. */
    val stale: Boolean get() = who?.takes?.isEmpty() == true
    /** Cuánto se fía de lo que oye: 0, solo si está muy claro; 2, enseguida. */
    var care by mutableIntStateOf(1)
        private set
    /** Quien maneja la música con la pantalla de la app viva. */
    var hands: VoiceHands? = null
    /** Está grabando otra cosa (enseñándole el nombre): que suelte el micrófono. */
    var away by mutableStateOf(false)
        private set
    internal val visible: Boolean get() = screens > 0
    /** Las pantallas de la app que se ven: la suya y la de hablarle desde fuera. */
    private var screens = 0

    /** Como se la llama: el nombre que se le enseñó, aunque luego cambie el idioma de la app. */
    val name: String get() = who?.name ?: tr("Oye Melodía")

    private var who by mutableStateOf<VoicePrint?>(null)
    private lateinit var file: File
    private fun prefs(c: Context) = c.getSharedPreferences(PlaybackService.SETTINGS_PREFS, Context.MODE_PRIVATE)

    fun init(c: Context) {
        file = File(c.filesDir, "asistente.bin")
        runCatching {
            DataInputStream(file.inputStream().buffered()).use { i ->
                val name = i.readUTF(); val weights = FloatArray(i.readInt()) { i.readFloat() }
                val takes = runCatching { List(i.readInt()) { Array(NameSpotter.KEEP) { FloatArray(SpeechPrint.SIZE) { i.readFloat() } } } }.getOrDefault(emptyList())
                who = VoicePrint(name, weights, takes)
            }
        }
        on = prefs(c).getBoolean("assistant", false) && trained
        care = prefs(c).getInt("assistant_care", 1)
        talks = prefs(c).getBoolean("assistant_talks", true)
        carOnly = prefs(c).getBoolean("assistant_car", false)
        if (carOnly) CarLink.start(c)
    }

    internal fun spotter(c: Context): NameSpotter? = who?.let { NameSpotter.of(c, it, care) }

    /** Ya sabe cómo suena su nombre con esa voz: se guarda (solo números, no el sonido) y se enciende. */
    fun learn(c: Context, weights: FloatArray, takes: List<Array<FloatArray>>) {
        val v = VoicePrint(tr("Oye Melodía"), weights, takes); who = v
        runCatching {
            DataOutputStream(file.outputStream().buffered()).use { o ->
                o.writeUTF(v.name); o.writeInt(weights.size); weights.forEach(o::writeFloat)
                o.writeInt(takes.size); for (t in takes) for (p in t) p.forEach(o::writeFloat)
            }
        }
        turn(c, true)
    }

    fun turn(c: Context, value: Boolean) {
        on = value && trained
        prefs(c).edit().putBoolean("assistant", on).apply()
        if (on) wake(c) else c.stopService(Intent(c, EarService::class.java))
        PlaybackService.refreshButtons?.invoke() // el de hablar, en el coche
        runCatching { AppShortcuts.set(c) }
    }

    fun updateCare(c: Context, value: Int) { care = value; prefs(c).edit().putInt("assistant_care", value).apply(); EarService.live?.again() }

    fun updateTalks(c: Context, value: Boolean) { talks = value; prefs(c).edit().putBoolean("assistant_talks", value).apply() }

    fun updateCarOnly(c: Context, value: Boolean) {
        carOnly = value; prefs(c).edit().putBoolean("assistant_car", value).apply()
        if (value) CarLink.start(c)
        wake(c); EarService.live?.recheck()
    }

    /** Lo que se sabe de Android Auto: conectado o no. */
    internal fun drive(c: Context, now: Boolean) {
        if (car == now) return
        car = now
        if (!carOnly) return
        if (now) { wake(c); outside(c) }
        EarService.live?.recheck()
    }

    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** La app se pone delante o se va. Android solo deja empezar a escuchar con ella delante. */
    fun seen(c: Context, now: Boolean) { screens = (screens + if (now) 1 else -1).coerceAtLeast(0); if (now) { if (on && carOnly) CarLink.look(c); wake(c) } }

    /** Que deje lo que está haciendo. */
    fun cancel() { EarService.live?.cancel() }

    /** Mientras se le enseña el nombre, el micrófono es para eso. */
    fun lend(c: Context, value: Boolean) { away = value; if (value) c.stopService(Intent(c, EarService::class.java)) else wake(c) }

    private fun wake(c: Context) { if (waits && !away && visible && allowed(c)) start(c) }

    /**
     * La música se está manejando desde fuera de la app: el coche, los auriculares, el aviso… Quien toca ahí le presta
     * a la app el permiso de Android para empezar a oír, unos segundos, así que no hace falta abrirla en el móvil.
     */
    fun outside(c: Context) { if (waits && !away && !visible && EarService.live == null && Build.VERSION.SDK_INT >= 29 && allowed(c)) start(c) }

    /** Con lo que se diga, si no es una orden, se busca; lo recoge quien lo ha pedido. */
    internal var search: ((String) -> Unit)? = null

    /**
     * Escuchar ya una orden, sin decir su nombre: vale aunque no esté encendida. [search]: dónde poner lo que diga, si no
     * es una orden. Falso: falta el permiso del micrófono.
     */
    fun talk(c: Context, search: ((String) -> Unit)? = null): Boolean {
        if (!allowed(c)) return false
        this.search = search
        EarService.live?.talk() ?: start(c, EarService.TALK)
        return true
    }

    // Sin «startForegroundService»: si Android no deja usar el micrófono, se para y ya está; con él, cerraría la app
    private fun start(c: Context, action: String? = null) = runCatching { c.startService(Intent(c, EarService::class.java).setAction(action)) }.onFailure { if (BuildConfig.DEBUG) android.util.Log.d("Asistente", "no arranca: $it") }
}

/** Oye el micrófono y espera el nombre. Mientras vive hay un aviso fijo y el punto verde de Android. */
@OptIn(UnstableApi::class)
class EarService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val db by lazy { PlaylistDatabaseHelper(this) }
    private val finder by lazy { VoiceFinder(this, db) }
    private var ear: Ear? = null
    /** Restar la música por nuestra cuenta no sale bien aquí: que lo haga el móvil. */
    private var helpless = false
    private var recognizer: SpeechRecognizer? = null
    private var used = 0L
    /** La última vez que se le ha hablado. */
    private var talked = -LINGER
    /** Ya puede usar el micrófono. */
    private var up = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate(); live = this
        Thread { runCatching { Voice.orders("pon algo", Lang.en) } }.start() // que la primera orden no tenga que esperar a que se preparen las reglas
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == OFF) { Assistant.turn(this, false); return START_NOT_STICKY }
        up = runCatching { if (Build.VERSION.SDK_INT >= 30) startForeground(ID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(ID, notice()) }.onFailure { trace("sin permiso para oír ahora: $it") }.isSuccess || up
        if (!up) { stopSelf(); return START_NOT_STICKY }
        used = SystemClock.elapsedRealtime()
        if (intent?.action == TALK) talk()
        main.removeCallbacks(watch); watch.run()
        if (Assistant.visible) window.hide() // ya se ve en la app
        return START_NOT_STICKY // si Android lo cierra, no puede volver a oír hasta que se abra la app
    }

    override fun onTaskRemoved(rootIntent: Intent?) { if (!Assistant.driving && PlaybackService.live?.isPlaying != true) stopSelf() }

    /** Ha cambiado cuándo tiene que oír: mirarlo ya. */
    fun recheck() { if (up) { main.removeCallbacks(watch); watch.run() } }

    /** La música empieza o se para. */
    fun played() { if (up) { main.removeCallbacks(watch); main.postDelayed(watch, 700) } }

    /**
     * Oye con la app delante o con música, y medio minuto más por si vuelve; un par de minutos si se le ha hablado, que lo
     * normal es seguir hablándole. Después suelta el micrófono y la memoria, y si pasa un rato se va. Hasta Android 9 solo
     * una app puede tener el micrófono: ahí, solo con la app delante.
     */
    private val watch = object : Runnable {
        override fun run() {
            val busy = Assistant.state == Assistant.State.LISTENING || Assistant.state == Assistant.State.WORKING
            val now = SystemClock.elapsedRealtime(); val shared = Build.VERSION.SDK_INT >= 29
            if (Assistant.visible || busy || shared && (Assistant.driving || PlaybackService.live?.isPlaying == true)) used = now
            if (busy) talked = now
            when {
                // Solo se le ha hablado con el botón, o ya no está en el coche: al acabar, se va
                !Assistant.waits -> if (!busy && Assistant.says.isEmpty()) { stopSelf(); return }
                ear?.silenced == true && !Assistant.visible -> { stopSelf(); return } // Android no le deja oír: ya lo intentará otra vez
                now - used > LEAVE -> { stopSelf(); return }
                busy -> {}
                now - used <= if (shared) SOON else 0 -> open()
                shared && now - talked <= LINGER -> open()
                else -> close()
            }
            main.postDelayed(this, if (ear != null || busy || !Assistant.waits) 2000 else 30_000) // sin el micrófono no hay nada que mirar: si vuelve la música, avisan
        }
    }

    private fun open() {
        val old = ear; val aloud = aloud()
        if (aloud && old != null && !old.phone && old.lost > 12) helpless = true
        val phone = aloud && helpless
        if (old != null && old.isAlive && old.phone == phone) return
        if (old != null && SystemClock.elapsedRealtime() < old.failed + 10_000) return // el micrófono lo tiene otra app: ya lo soltará
        old?.quit()
        ear = Ear(this, phone, old) { main.post { called() } }.also { it.start() }
        Assistant.state = Assistant.State.WAITING
    }

    /** Para hablarle sin haberla llamado: el micrófono, que se abre en cuanto se le pide lo que se diga. */
    private fun ready(): Ear? = ear?.takeIf { it.isAlive } ?: if (Assistant.quick(this)) Ear(this, aloud() && helpless, ear) { main.post { called() } }.also { ear = it } else null

    private fun close() { ear?.quit(); ear = null; if (Assistant.state == Assistant.State.WAITING) Assistant.state = Assistant.State.OFF }

    /** Ha cambiado algo de cómo oye: empezar otra vez. */
    fun again() { if (Assistant.state == Assistant.State.WAITING) { close(); main.removeCallbacks(watch); watch.run() } }

    /** La música está saliendo por el altavoz del propio móvil. */
    private fun aloud(): Boolean {
        if (Build.VERSION.SDK_INT < 30 || PlaybackService.live?.isPlaying != true) return false
        val outs = getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outs.none { it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE && it.type != AudioDeviceInfo.TYPE_TELEPHONY && it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE }
    }

    // ------------------------------------------------------------------ Lo han llamado

    private var wasPlaying = false
    private val hands: VoiceHands get() = (Assistant.hands ?: direct).let { h ->
        object : VoiceHands by h {
            override fun tell(text: String) { Assistant.says = text; show(text) }
            override fun busy(text: String) = show(text)
        }
    }

    private val window by lazy { AssistantWindow(this) }
    private val logo by lazy { BitmapFactory.decodeResource(resources, R.drawable.agomm_logo) }

    /** Con la app escondida, la burbuja sale encima de lo que haya. Sin permiso o con el móvil bloqueado, lo mismo en un aviso, sin sonido y que se quita solo. */
    private fun show(text: String, more: String? = null) {
        PlaybackService.carNote(text, more)
        val nm = getSystemService(NotificationManager::class.java)
        if (Assistant.visible || AssistantWindow.allowed(this) && getSystemService(PowerManager::class.java).isInteractive && !getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            nm.cancel(ID + 1); if (!Assistant.visible) window.show()
            return
        }
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHAT) == null)
            nm.createNotificationChannel(NotificationChannel(CHAT, tr("Lo que oye y responde el asistente"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        nm.notify(ID + 1, NotificationCompat.Builder(this, CHAT)
            .setSmallIcon(R.drawable.ic_notif_logo).setLargeIcon(logo).setPriority(NotificationCompat.PRIORITY_HIGH).setShowWhen(false)
            .setContentTitle(text).setContentText(more).setContentIntent(openApp()).setAutoCancel(true).setTimeoutAfter(if (more == null) 5000 else 15_000)
            .build())
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private var orders: VoiceOrders? = null
    private var talker: Talker? = null
    private var speech: Speech? = null
    private var source: ParcelFileDescriptor? = null
    /** Lo que se ha entendido hasta ahora, lo más probable primero. */
    private var best: List<String> = emptyList()
    /** Solo ha vuelto a decir el nombre. */
    private var recalled = false
    private var since = 0L
    private var ended = 0L
    /** Cuándo ha cambiado por última vez lo que va entendiendo. */
    private var changed = 0L
    /** Las veces que ha vuelto a escuchar sin que la llamen. */
    private var turns = 0
    /** Las que lleva seguidas sin entender o sin encontrar nada. */
    private var failed = 0
    private var attempt = 0
    private val quietTalker = Runnable { talker?.close(); talker = null }

    /** Para mirar los tiempos en las pruebas. */
    private fun trace(t: String) { if (BuildConfig.DEBUG) android.util.Log.d("Asistente", "${SystemClock.elapsedRealtime()} $t") }

    private fun called() {
        val e = ear ?: return
        trace("nombre ${PlaybackService.live?.isPlaying} ${PlaybackService.live?.playWhenReady} ${PlaybackService.live?.playbackState}")
        // La han llamado mientras hablaba: se calla y escucha
        if (Assistant.state != Assistant.State.WAITING && !(Assistant.state == Assistant.State.WORKING && talking)) { e.rearm(); return }
        begin(e.speech)
    }

    /** Le hablan sin llamarla, tocando el micrófono. Si ya estaba escuchando, es que han acabado. */
    fun talk() {
        if (Assistant.state == Assistant.State.LISTENING) { speech?.end() ?: got(best); return }
        begin(null)
    }

    private fun begin(now: Speech?) {
        wakePlayer()
        if (Assistant.state == Assistant.State.WORKING) { orders?.stop(); talker?.hush(); hangUp() } // la música ya la ha parado ella
        else { wasPlaying = PlaybackService.live?.isPlaying == true; if (wasPlaying) hands.pause() }
        talking = false; byMic = false
        main.removeCallbacks(quietText); quietText.run()
        orders = VoiceOrders(this, db, finder, scope, hands).also { it.playing = wasPlaying }; turns = 0; failed = 0
        main.removeCallbacks(quietTalker); if (Assistant.talks && talker == null) talker = Talker(this)
        listen(now)
    }

    /** Está contestando en voz alta. */
    private var talking = false
    /** En esta conversación, el reconocimiento de voz coge él el micrófono. */
    private var byMic = false

    /** Con la app cerrada y sin nada sonando no hay reproductor: se pone en marcha por si pide música. */
    private var link: ListenableFuture<MediaController>? = null
    private fun wakePlayer() {
        main.removeCallbacks(unlink)
        if (PlaybackService.live == null && link == null) link = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }
    private val unlink = Runnable { link?.let(MediaController::releaseFuture); link = null }

    /** Escucha lo que se quiere. [now]: lo que ya se está diciendo, si se ha dicho seguido del nombre. */
    private fun listen(now: Speech? = null) {
        Assistant.heard = ""; Assistant.state = Assistant.State.LISTENING
        best = emptyList(); recalled = false; since = SystemClock.elapsedRealtime(); ended = 0; trace("escucha")
        show(Assistant.says.ifEmpty { tr("Te escucho…") }, if (turns > 0) tr("Dilo ahora, sin llamarla otra vez") else tr("Pide música, sube el volumen, dale a me gusta…"))
        val e = ready()
        if (e != null && !byMic && Assistant.quick(this)) { // el sonido se lo da la app: no hay que soltar el micrófono y volver a cogerlo
            val s = now ?: e.listen(CHIME); speech = s
            if (!e.isAlive) e.start()
            ask(s)
            // Si sigue hablando, no hace falta avisar de que ya puede
            if (now == null) ding(true) else main.postDelayed({ if (speech === s && !s.over && s.hush >= 3) { s.ignore(CHIME); ding(true) } }, 600)
            main.removeCallbacks(follow); main.postDelayed(follow, 100)
        } else {
            speech = null; close(); ding(true)
            main.postDelayed({ if (Assistant.state == Assistant.State.LISTENING) ask(null) }, 260) // que no se oiga el aviso a sí mismo
        }
    }

    /** Está pendiente de cuándo se deja de hablar: es más rápido que esperar a que lo decida el reconocimiento de voz. */
    private val follow = object : Runnable {
        override fun run() {
            val s = speech ?: return
            if (Assistant.state != Assistant.State.LISTENING) return
            val now = SystemClock.elapsedRealtime(); val text = best.firstOrNull().orEmpty(); val quiet = s.hush * 80
            when {
                s.over -> { if (ended == 0L) { ended = now; trace("se ha callado") }; if (now - ended > 2500) return got(best) }
                text.isEmpty() -> if (s.talk < 3 && now - since > 5500) return got(emptyList()) else if (s.talk >= 3 && (quiet >= 1100 || now - since > 8000)) s.end()
                // Con ruido no se nota cuándo se calla: entonces, cuando deja de entender nada nuevo
                now - since > 12_000 || now - changed > 1700 || quiet >= (if (orders?.complete(text) == true) 480 else 800) -> s.end()
                quiet >= 320 -> orders?.guess(text)
            }
            main.postDelayed(this, 60)
        }
    }

    /** Pasa a texto lo que se dice en [s], o por el micrófono si no hay. [offline]: sin internet. */
    private fun ask(s: Speech?, offline: Boolean = false, again: Boolean = false) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return broken(tr("Este móvil no tiene reconocimiento de voz"))
        recognizer?.destroy(); source?.let { runCatching { it.close() } }; source = null
        val mine = ++attempt; fun old() = mine != attempt || Assistant.state != Assistant.State.LISTENING
        val pipe = s?.let { ParcelFileDescriptor.createPipe() }; var up = false
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                private fun read(b: Bundle?): List<String> {
                    val all = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filter { it.isNotBlank() }?.ifEmpty { null } ?: return emptyList()
                    return all.map(Voice::unnamed).filter { it.isNotBlank() }.also { recalled = it.isEmpty() }
                }
                override fun onPartialResults(b: Bundle?) {
                    val said = read(b); if (old() || said.isEmpty()) return
                    if (said.first() != best.firstOrNull()) changed = SystemClock.elapsedRealtime()
                    best = said; Assistant.heard = said.first(); show(said.first(), tr("Te escucho…")); trace("va $said")
                }
                override fun onResults(b: Bundle?) { if (!old()) got(read(b).ifEmpty { best }.also { if (s != null && it.isNotEmpty()) Assistant.reads(this@EarService) }) }
                override fun onError(e: Int) {
                    if (old()) return
                    android.util.Log.e("Asistente", "reconocimiento: error $e")
                    when (e) {
                        // Aún no estaba suelto el micrófono, o estaba con otra cosa
                        SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10, 11 ->
                            if (!again) { main.postDelayed({ if (!old()) ask(s, offline, true) }, if (s == null) 500 else 200); return }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> return broken(tr("La app de voz de tu móvil no tiene permiso para el micrófono. Dáselo en los ajustes del móvil"))
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> if (best.isEmpty()) {
                            // Con lo mismo que ya ha dicho: otra vez y, si no, sin internet
                            if (s != null && !offline) return ask(s, again || !NoSignal.online(this@EarService), true)
                            return broken(tr("Sin conexión no puedo entender lo que pides"))
                        }
                        12, 13 -> return broken(if (offline) tr("Sin conexión no puedo entender lo que pides") else tr("El reconocimiento de voz de tu móvil no tiene este idioma"))
                    }
                    got(best, e in setOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
                }
                override fun onReadyForSpeech(b: Bundle?) { up = true }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) { if (s == null) Assistant.level = ((v + 2) / 12).coerceIn(0f, 1f) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, spokenLanguage())
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            if (offline) i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            if (pipe != null) i.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0]).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                .putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SpeechPrint.RATE)
            startListening(i)
        }
        main.removeCallbacks(tooLong); main.postDelayed(tooLong, 15_000)
        if (s == null || pipe == null) return
        source = pipe[0]; s.pour(pipe[1])
        // No lo está leyendo: puede que este reconocimiento de voz solo sepa usar el micrófono. Pero si aún está arrancando, se le espera
        fun check(left: Int, after: Long) {
            main.postDelayed({
                if (old() || best.isNotEmpty() || runCatching { FileInputStream(pipe[0].fileDescriptor).available() }.getOrDefault(0) < 24_000) return@postDelayed
                if (!up && left > 0) return@postDelayed check(left - 1, 600)
                trace("no lee lo que se le da"); Assistant.slow(this); byMic = true; s.end(); listen()
            }, after)
        }
        check(4, 1600)
    }

    private val tooLong = Runnable { got(best) }

    /** [said]: lo que ha dicho, o nada. [unclear]: algo se ha oído, pero no se entiende. */
    private fun got(said: List<String>, unclear: Boolean = false) {
        if (Assistant.state != Assistant.State.LISTENING) return
        val s = speech; hangUp(); trace("entendido $said")
        if (said.isEmpty() && recalled && turns < 6) { turns++; return say(tr("Dime")) { listen() } }
        if (said.isEmpty()) return if ((s?.talk ?: 0) >= 4 || unclear && s == null) unclear() else finish(turns > 0)
        Assistant.search?.let { find -> Assistant.search = null; if (!Voice.isOrder(said.first(), Lang.en)) { find(said.first()); return finish(true) } }
        Assistant.heard = said.first(); Assistant.says = ""; Assistant.state = Assistant.State.WORKING
        orders!!.obey(said) { r ->
            trace("hecho ${r.ok} «${r.say}»${if (r.again) " otra vez" else ""}")
            if (r.ok) failed = 0 else failed++
            fun end() { finish(r.ok, r.settled); r.then?.invoke() }
            if (r.again && failed < 3 && turns < 6) { turns++; say(r.say) { listen() } }
            else if (r.lost.isNotEmpty()) { hands.lost(r.lost); say(tr("No he encontrado «{0}»", r.lost)) { end() } }
            else if (r.say.isNotEmpty()) say(r.say) { end() }
            else end()
        }
    }

    /** No hay manera de entenderle, y por qué. */
    private fun broken(why: String) { hangUp(); say(why) { finish(false) } }

    private fun hangUp() {
        main.removeCallbacks(tooLong); main.removeCallbacks(follow); attempt++
        speech?.end(); speech = null
        recognizer?.destroy(); recognizer = null
        source?.let { runCatching { it.close() } }; source = null
    }

    /** Lo dice y vuelve a escuchar, sin que haya que llamarla. A la tercera, lo deja. */
    private fun unclear() { turns++; if (failed++ < 2) say(if (failed == 1) tr("No te he entendido. Dilo otra vez") else tr("Sigo sin entenderte. Prueba un poco más despacio")) { listen() } else finish(false) }

    private val quietText = Runnable { Assistant.says = ""; Assistant.heard = ""; PlaybackService.carNote(null, null); main.removeCallbacks(unfloat); main.postDelayed(unfloat, 500) }
    /** Cuando ya se ha desvanecido. */
    private val unfloat = Runnable { if (Assistant.state != Assistant.State.LISTENING && Assistant.state != Assistant.State.WORKING && Assistant.says.isEmpty()) window.hide() }
    /** Lo último que ha contestado lo ha dicho en voz alta: ya no hace falta dejarlo a la vista. */
    private var spoken = false

    private fun say(text: String, then: () -> Unit) {
        Assistant.heard = ""; Assistant.says = text; Assistant.state = Assistant.State.WORKING; show(text)
        val t = talker
        fun after(said: Boolean) { talking = false; if (Assistant.state == Assistant.State.WORKING) { spoken = said; then() } }
        if (Assistant.talks && t != null) { talking = true; ear?.takeIf { it.named }?.rearm(); t.say(text, ::after) } else after(false) // mientras habla, se la puede volver a llamar
    }

    /** [ok]: se ha hecho. [settled]: la música ya está como tiene que estar. */
    private fun finish(ok: Boolean, settled: Boolean = false) {
        hangUp(); talking = false
        if (!ok) ding(false)
        if (Assistant.heard.isEmpty() && Assistant.says.isEmpty() || Assistant.visible) getSystemService(NotificationManager::class.java).cancel(ID + 1)
        trace("fin $ok $settled, sonaba $wasPlaying ${PlaybackService.live?.isPlaying} ${PlaybackService.live?.playWhenReady}")
        if (!settled && wasPlaying) hands.resume()
        wasPlaying = false; orders = null; Assistant.level = 0f; Assistant.search = null
        main.removeCallbacks(unlink); main.postDelayed(unlink, 20_000)
        // Lo que ha contestado se queda un momento a la vista
        val text = Assistant.says; main.removeCallbacks(quietText); main.postDelayed(quietText, if (text.isEmpty()) 0 else if (spoken) 700 else 1400 + 45L * text.length); spoken = false
        main.postDelayed(quietTalker, 60_000)
        val e = ear
        // Si no toca esperar el nombre, o se abrió cuando no tocaba y no lo sabe reconocer, se suelta: «watch» abre otro si hace falta
        if (!Assistant.waits || e?.named == false) { e?.quit(); ear = null; Assistant.state = Assistant.State.OFF }
        else if (e != null && e.isAlive) { e.rearm(); Assistant.state = Assistant.State.WAITING } else Assistant.state = Assistant.State.OFF
        main.removeCallbacks(watch); main.postDelayed(watch, 700)
    }

    /** Han tocado la burbuja: que lo deje. */
    fun cancel() {
        if (Assistant.state == Assistant.State.LISTENING || Assistant.state == Assistant.State.WORKING) { orders?.stop(); talker?.hush(); Assistant.says = ""; finish(true) } else quietText.run()
    }

    /** Sin la pantalla de la app: directamente al reproductor. */
    private val direct = object : VoiceHands {
        private val p get() = PlaybackService.live
        override fun pause() { p?.pause() }
        override fun resume() { p?.play() }
        override fun next() { p?.seekToNext() }
        override fun previous() { p?.seekToPreviousMediaItem() }
        override fun tell(text: String) {}
        override fun lost(what: String) {}
        override fun play(found: VoiceFinder.Found) {
            val player = p ?: run { if (link?.isDone == false) main.postDelayed({ play(found) }, 100); return } // aún está arrancando
            LastQueue.leaving(found.songs, PlaybackStore(this@EarService).loadSource())
            if (found.mixed) player.shuffleModeEnabled = true else if (found.inOrder) player.shuffleModeEnabled = false
            player.setMediaItems(found.songs.map { it.toMediaItem() }, if (found.mixed) com.example.mussicbrave.Shuffle.start(found.songs) else found.from, found.startMs)
            player.prepare(); player.play()
            PlaybackStore(this@EarService).saveSource(found.name)
        }
    }

    /** Dos notas: hacia arriba, te escucha; hacia abajo, no te ha entendido. */
    private fun ding(up: Boolean) = runCatching {
        val rate = 44100; val n = rate * 22 / 100; val notes = if (up) listOf(659.3, 987.8) else listOf(587.3, 440.0)
        val s = ShortArray(n) { i -> val k = i * 2 / n; val t = (i - k * n / 2) / rate.toDouble(); (sin(2 * PI * notes[k] * t) * exp(-t * 22) * 9000 * minOf(1.0, t * 400)).toInt().toShort() }
        val track = AudioTrack(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            n * 2, AudioTrack.MODE_STATIC, AudioManager.AUDIO_SESSION_ID_GENERATE
        )
        track.write(s, 0, n); track.play()
        main.postDelayed({ runCatching { track.release() } }, 600)
    }

    private fun notice(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Asistente por voz"), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo).setSilent(true).setOngoing(true).setShowWhen(false)
            .setContentTitle(if (Assistant.waits) tr("Di «{0}» y pide música", Assistant.name) else tr("Te escucho…"))
            .setContentIntent(openApp())
            .apply {
                if (!Assistant.waits) return@apply
                addAction(0, tr("Hablar"), PendingIntent.getService(this@EarService, 2, Intent(this@EarService, EarService::class.java).setAction(EarService.TALK), flags))
                addAction(0, tr("Apagar"), PendingIntent.getService(this@EarService, 1, Intent(this@EarService, EarService::class.java).setAction(OFF), flags))
            }
            .build()
    }

    override fun onDestroy() {
        live = null; main.removeCallbacksAndMessages(null); scope.cancel()
        hangUp(); talker?.close(); talker = null
        ear?.quit(); ear = null; unlink.run()
        if ((Assistant.state == Assistant.State.LISTENING || Assistant.state == Assistant.State.WORKING) && wasPlaying) hands.resume()
        Assistant.says = ""; Assistant.heard = ""; window.hide(); PlaybackService.carNote(null, null)
        Assistant.state = Assistant.State.OFF
        super.onDestroy()
    }

    companion object {
        private const val ID = 7741
        private const val CHANNEL = "assistant"
        private const val CHAT = "assistant_talk"
        private const val OFF = "off"
        /** Escuchar una orden sin que digan el nombre. */
        const val TALK = "talk"
        private const val SOON = 30_000L
        private const val LINGER = 2 * 60_000L
        private const val LEAVE = 15 * 60_000L
        /** Lo que se oye el aviso, para no confundirlo con la voz. */
        private const val CHIME = 420L
        var live: EarService? = null
            private set
    }
}
