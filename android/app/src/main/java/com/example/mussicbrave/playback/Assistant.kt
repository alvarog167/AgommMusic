package com.example.mussicbrave.playback

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.example.mussicbrave.Ask
import com.example.mussicbrave.Lang
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.R
import com.example.mussicbrave.Voice
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.spokenLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin

/**
 * El asistente de la app: se dice su nombre, suena un aviso y se pide lo que sea. Escucha con la app delante o mientras
 * suena música, y solo si se ha activado en Ajustes. El nombre se reconoce en el propio móvil, sin guardar ni mandar nada;
 * lo que se pide después lo pasa a texto el reconocimiento de voz del móvil.
 */
object Assistant {
    enum class State { OFF, WAITING, LISTENING, WORKING }

    var state by mutableStateOf(State.OFF)
        internal set
    /** Lo que va entendiendo de lo que se le pide. */
    var heard by mutableStateOf("")
        internal set
    var on by mutableStateOf(false)
        private set
    /** Ya se le ha enseñado el nombre. */
    val trained: Boolean get() = taught != null
    /** Cuánto se fía de lo que oye: 0, solo si está muy claro; 2, enseguida. */
    var care by mutableIntStateOf(1)
        private set
    /** Quien maneja la música con la pantalla de la app viva. */
    var hands: VoiceHands? = null
    /** Está grabando otra cosa (enseñándole el nombre): que suelte el micrófono. */
    var away by mutableStateOf(false)
        private set
    internal var visible = false
        private set

    /** Como se la llama: el nombre que se le enseñó, aunque luego cambie el idioma de la app. */
    val name: String get() = taught ?: tr("Oye Melodía")

    private var taught by mutableStateOf<String?>(null)
    private var weights: FloatArray? = null
    private lateinit var file: File
    private fun prefs(c: Context) = c.getSharedPreferences(PlaybackService.SETTINGS_PREFS, Context.MODE_PRIVATE)

    fun init(c: Context) {
        file = File(c.filesDir, "asistente.bin")
        runCatching { DataInputStream(file.inputStream().buffered()).use { i -> val n = i.readUTF(); weights = FloatArray(i.readInt()) { i.readFloat() }; taught = n } }
        on = prefs(c).getBoolean("assistant", false) && trained
        care = prefs(c).getInt("assistant_care", 1)
    }

    internal fun spotter(): NameSpotter? = weights?.let { NameSpotter(it, floatArrayOf(9f, 7f, 5.5f)[care.coerceIn(0, 2)]) }

    /** Ya sabe cómo suena su nombre con esa voz: se guarda (solo esos números, no el sonido) y se enciende. */
    fun learn(c: Context, w: FloatArray) {
        val n = tr("Oye Melodía"); weights = w; taught = n
        runCatching { DataOutputStream(file.outputStream().buffered()).use { o -> o.writeUTF(n); o.writeInt(w.size); w.forEach(o::writeFloat) } }
        turn(c, true)
    }

    fun turn(c: Context, value: Boolean) {
        on = value && trained
        prefs(c).edit().putBoolean("assistant", on).apply()
        if (on) wake(c) else c.stopService(Intent(c, EarService::class.java))
    }

    fun updateCare(c: Context, value: Int) { care = value; prefs(c).edit().putInt("assistant_care", value).apply(); EarService.live?.again() }

    fun allowed(c: Context) = ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** La app se pone delante o se va. Android solo deja empezar a escuchar con ella delante. */
    fun seen(c: Context, now: Boolean) { visible = now; if (now) wake(c) }

    /** Mientras se le enseña el nombre, el micrófono es para eso. */
    fun lend(c: Context, value: Boolean) { away = value; if (value) c.stopService(Intent(c, EarService::class.java)) else wake(c) }

    private fun wake(c: Context) {
        if (!on || away || !visible || !allowed(c)) return
        runCatching { ContextCompat.startForegroundService(c, Intent(c, EarService::class.java)) }
    }
}

/** Oye el micrófono y espera el nombre. Mientras vive hay un aviso fijo y el punto verde de Android. */
@OptIn(UnstableApi::class)
class EarService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val finder by lazy { VoiceFinder(this, PlaylistDatabaseHelper(this)) }
    private var ear: Ear? = null
    private var recognizer: SpeechRecognizer? = null
    private var used = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() { super.onCreate(); live = this }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == OFF) { Assistant.turn(this, false); return START_NOT_STICKY }
        val up = runCatching { if (Build.VERSION.SDK_INT >= 30) startForeground(ID, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE) else startForeground(ID, notice()) }.isSuccess
        if (!up) { stopSelf(); return START_NOT_STICKY }
        main.removeCallbacks(watch); watch.run()
        return START_NOT_STICKY // si Android lo cierra, no puede volver a oír hasta que se abra la app
    }

    override fun onTaskRemoved(rootIntent: Intent?) { if (PlaybackService.live?.isPlaying != true) stopSelf() }

    /**
     * Oye con la app delante o con música, y un par de minutos más por si se la ha pausado. Después suelta el micrófono,
     * y si pasa un rato se va. Hasta Android 9 solo una app puede tener el micrófono: ahí, solo con la app delante.
     */
    private val watch = object : Runnable {
        override fun run() {
            val busy = Assistant.state == Assistant.State.LISTENING || Assistant.state == Assistant.State.WORKING
            val now = SystemClock.elapsedRealtime(); val shared = Build.VERSION.SDK_INT >= 29
            if (Assistant.visible || busy || shared && PlaybackService.live?.isPlaying == true) used = now
            when {
                now - used > LEAVE -> { stopSelf(); return }
                busy -> {}
                now - used <= if (shared) LINGER else 0 -> open()
                else -> close()
            }
            main.postDelayed(this, 2000)
        }
    }

    private fun open() {
        val old = ear; val aloud = aloud()
        if (old != null && old.isAlive && old.aloud == aloud) return
        if (old != null && SystemClock.elapsedRealtime() < old.failed + 10_000) return // el micrófono lo tiene otra app: ya lo soltará
        old?.quit()
        ear = Ear(this, aloud, old) { main.post { called() } }.also { it.start() }
        Assistant.state = Assistant.State.WAITING
    }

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
        object : VoiceHands by h { override fun tell(text: String) { h.tell(text); show(text) } }
    }

    /** Con la app escondida no se ve su tarjeta: lo mismo, en un aviso arriba, sin sonido y que se quita solo. */
    private fun show(text: String, more: String? = null) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Assistant.visible) { nm.cancel(ID + 1); return }
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(TALK) == null)
            nm.createNotificationChannel(NotificationChannel(TALK, tr("Lo que oye y responde el asistente"), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false); setShowBadge(false) })
        nm.notify(ID + 1, NotificationCompat.Builder(this, TALK)
            .setSmallIcon(R.drawable.ic_notif_logo).setPriority(NotificationCompat.PRIORITY_HIGH).setShowWhen(false)
            .setContentTitle(text).setContentText(more).setContentIntent(openApp()).setAutoCancel(true).setTimeoutAfter(if (more == null) 5000 else 15_000)
            .build())
    }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun called() {
        if (Assistant.state != Assistant.State.WAITING) return
        close()
        wasPlaying = PlaybackService.live?.isPlaying == true
        if (wasPlaying) hands.pause()
        Assistant.heard = ""; Assistant.state = Assistant.State.LISTENING
        ding(true); show(tr("Te escucho…"), tr("Pide una canción, un artista, un disco o una playlist"))
        main.postDelayed({ if (Assistant.state == Assistant.State.LISTENING) ask() }, 260) // que no se oiga el aviso a sí mismo
    }

    /** Lo que diga ahora, a texto. [again]: ya es el segundo intento. */
    private fun ask(again: Boolean = false) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { hands.tell(tr("Este móvil no tiene reconocimiento de voz")); return finish(false) }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { Assistant.heard = it; show(it, tr("Te escucho…")) } }
                override fun onResults(b: Bundle?) = got(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filter { it.isNotBlank() }.orEmpty())
                override fun onError(e: Int) {
                    android.util.Log.e("Asistente", "reconocimiento: error $e")
                    when (e) {
                        // El micrófono aún no estaba suelto o el reconocimiento estaba con otra cosa
                        SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 11 ->
                            if (!again) { main.postDelayed({ if (Assistant.state == Assistant.State.LISTENING) ask(true) }, 500); return }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> hands.tell(tr("La app de voz de tu móvil no tiene permiso para el micrófono. Dáselo en los ajustes del móvil"))
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> hands.tell(tr("Sin conexión no puedo entender lo que pides"))
                        12, 13 -> hands.tell(tr("El reconocimiento de voz de tu móvil no tiene este idioma"))
                    }
                    got(emptyList())
                }
                override fun onReadyForSpeech(b: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, b: Bundle?) {}
            })
            startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, spokenLanguage())
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            )
        }
        main.removeCallbacks(tooLong); main.postDelayed(tooLong, 12_000)
    }

    private val tooLong = Runnable { got(emptyList()) }

    private fun got(said: List<String>) {
        if (Assistant.state != Assistant.State.LISTENING) return
        main.removeCallbacks(tooLong); recognizer?.destroy(); recognizer = null
        if (said.isEmpty()) return finish(false)
        Assistant.heard = said.first(); Assistant.state = Assistant.State.WORKING
        val kind = Voice.parse(said.first(), Lang.en).kind
        VoiceOrders(finder, scope, hands).obey(said) { ok ->
            // Para escuchar se ha parado la música: si lo que se ha pedido no la pone, sigue
            if (ok && (kind == Ask.Kind.NEXT || kind == Ask.Kind.PREVIOUS)) hands.resume()
            finish(ok, ok)
        }
    }

    /** [ok]: se ha hecho. [quiet]: la música ya está como tiene que estar. */
    private fun finish(ok: Boolean, quiet: Boolean = false) {
        if (!ok) ding(false)
        if (Assistant.heard.isEmpty() || Assistant.visible) getSystemService(NotificationManager::class.java).cancel(ID + 1)
        if (!quiet && wasPlaying) hands.resume()
        wasPlaying = false; Assistant.state = Assistant.State.OFF
        main.removeCallbacks(watch); main.postDelayed(watch, 700)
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
            val player = p ?: return
            if (found.mixed) player.shuffleModeEnabled = true else if (found.inOrder) player.shuffleModeEnabled = false
            player.setMediaItems(found.songs.map { it.toMediaItem() }, if (found.mixed) found.songs.indices.random() else 0, found.startMs)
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
            .setContentTitle(tr("Di «{0}» y pide música", Assistant.name))
            .setContentIntent(openApp())
            .addAction(0, tr("Apagar"), PendingIntent.getService(this, 1, Intent(this, EarService::class.java).setAction(OFF), flags))
            .build()
    }

    override fun onDestroy() {
        live = null; main.removeCallbacksAndMessages(null); scope.cancel()
        recognizer?.destroy(); recognizer = null
        ear?.quit(); ear = null
        if (Assistant.state == Assistant.State.LISTENING && wasPlaying) hands.resume()
        Assistant.state = Assistant.State.OFF
        super.onDestroy()
    }

    companion object {
        private const val ID = 7741
        private const val CHANNEL = "assistant"
        private const val TALK = "assistant_talk"
        private const val OFF = "off"
        private const val LINGER = 2 * 60_000L
        private const val LEAVE = 15 * 60_000L
        var live: EarService? = null
            private set
    }
}

/**
 * El micrófono, en trozos de 80 ms. [aloud]: el móvil está sonando por su altavoz; entonces se le pide el sonido como en
 * una llamada, que es cuando quita de lo que oye lo que él mismo está sonando.
 */
class Mic(aloud: Boolean = false) : AutoCloseable {
    private val record: AudioRecord? = if (tape != null) null else AudioRecord.Builder()
        .setAudioSource(if (aloud) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION)
        .setAudioFormat(AudioFormat.Builder().setSampleRate(SpeechPrint.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(maxOf(AudioRecord.getMinBufferSize(SpeechPrint.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), SpeechPrint.BLOCK * 2 * 10))
        .apply { if (Build.VERSION.SDK_INT >= 30) setPrivacySensitive(false) } // que las demás apps puedan seguir oyendo
        .build()
    private val echo = if (aloud) runCatching { AcousticEchoCanceler.create(record!!.audioSessionId)?.apply { enabled = true } }.getOrNull() else null

    init {
        if (record?.state == AudioRecord.STATE_INITIALIZED) record.startRecording()
        if (record != null && record.recordingState != AudioRecord.RECORDSTATE_RECORDING) { close(); error("sin micrófono") }
    }

    fun read(block: ShortArray): Boolean {
        val r = record ?: return tape!!(block)
        var at = 0
        while (at < block.size) { val n = r.read(block, at, block.size - at); if (n <= 0) return false; at += n }
        return true
    }

    override fun close() { runCatching { echo?.release() }; runCatching { record?.stop() }; record?.release() }

    companion object {
        /** En las pruebas, de dónde sale el sonido en vez del micrófono. */
        internal var tape: ((ShortArray) -> Boolean)? = null

        /** Lo fuerte que suena un trozo, en decibelios (0 = lo máximo). */
        fun loud(b: ShortArray): Float { var e = 0.0; for (s in b) e += s.toDouble() * s; return (10 * log10(e / b.size / 1.0737e9 + 1e-10)).toFloat() }
    }
}

/** Oye hasta que alguien dice el nombre. [before]: quien tenía el micrófono, para esperar a que lo suelte. */
private class Ear(private val c: Context, val aloud: Boolean, private val before: Thread?, private val onName: () -> Unit) : Thread("asistente") {
    @Volatile private var going = true
    /** Cuándo falló, si ha fallado. */
    @Volatile var failed = -100_000L
        private set
    /** Se ha ido porque el micrófono no daba nada. */
    @Volatile private var deaf = false
    private var tried = (before as? Ear)?.deaf == true

    fun quit() { going = false }

    override fun run() {
        try {
            before?.join(1000)
            val spotter = Assistant.spotter() ?: return
            SpeechPrint(c).use { print ->
                Mic(aloud).use { mic ->
                    val watch = NameWatch(print, spotter); val block = ShortArray(SpeechPrint.BLOCK); var mute = 0
                    while (going && mic.read(block)) {
                        if (watch.hear(block)) { if (going) onName(); return }
                        // Medio minuto de ceros no es una habitación callada: el micrófono se ha quedado colgado. Se abre otra
                        // vez, una sola, y nunca si es que lo está usando otra app
                        if (block.any { it.toInt() != 0 }) { mute = 0; tried = false }
                        else if (++mute == 375 && !tried && c.getSystemService(AudioManager::class.java).activeRecordingConfigurations.size < 2) { deaf = true; return }
                    }
                }
            }
            if (going) failed = SystemClock.elapsedRealtime()
        } catch (e: Exception) { android.util.Log.e("Asistente", "micrófono", e); failed = SystemClock.elapsedRealtime() }
    }
}
