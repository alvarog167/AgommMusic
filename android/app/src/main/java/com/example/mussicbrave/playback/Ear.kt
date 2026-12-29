package com.example.mussicbrave.playback

import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.max

/**
 * El micrófono, en trozos de 80 ms. [phone]: que el móvil quite por su cuenta lo que él mismo está sonando, como en una
 * llamada; solo cuando [EchoCleaner] no puede con ello.
 */
class Mic(phone: Boolean = false) : AutoCloseable {
    private val record: AudioRecord? = if (tape != null) null else AudioRecord.Builder()
        .setAudioSource(if (phone) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION)
        .setAudioFormat(AudioFormat.Builder().setSampleRate(SpeechPrint.RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setBufferSizeInBytes(maxOf(AudioRecord.getMinBufferSize(SpeechPrint.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), SpeechPrint.BLOCK * 2 * 12))
        .apply { if (Build.VERSION.SDK_INT >= 30) setPrivacySensitive(false) } // que las demás apps puedan seguir oyendo
        .build()
    private val echo = if (phone) runCatching { AcousticEchoCanceler.create(record!!.audioSessionId)?.apply { enabled = true } }.getOrNull() else null

    init {
        if (record?.state == AudioRecord.STATE_INITIALIZED) record.startRecording()
        if (record != null && record.recordingState != AudioRecord.RECORDSTATE_RECORDING) { close(); error("sin micrófono") }
    }

    fun read(block: ShortArray): Boolean {
        val r = record ?: return tape!!(block)
        var at = 0; val from = System.nanoTime()
        while (at < block.size) { val n = r.read(block, at, block.size - at); if (n <= 0) return false; at += n }
        if (owed > 0 && --owed == 0) naps[taking] = (naps[taking] + if (System.nanoTime() - from > 4_000_000) 2 else -8).coerceIn(0, taking * 80L)
        return true
    }

    /** Cuánto se puede descansar antes de leer tantos trozos: se va ajustando para volver justo cuando ya están. */
    private val naps = LongArray(5) { it * 80L - 20 }
    private var taking = 0
    private var owed = 0

    val silenced: Boolean get() = Build.VERSION.SDK_INT >= 29 && record?.activeRecordingConfiguration?.isClientSilenced == true
    /** Descansar mientras se juntan [n] trozos, hasta cuatro: así el móvil se despierta muchas menos veces. */
    fun rest(n: Int) { taking = n; owed = n; if (record != null) Thread.sleep(naps[n]) }

    override fun close() { runCatching { echo?.release() }; runCatching { record?.stop() }; record?.release() }

    companion object {
        /** En las pruebas, de dónde sale el sonido en vez del micrófono. */
        internal var tape: ((ShortArray) -> Boolean)? = null

        /** Lo fuerte que suena un trozo, en decibelios (0 = lo máximo). */
        fun loud(b: ShortArray): Float { var e = 0.0; for (s in b) e += s.toDouble() * s; return (10 * log10(e / b.size / 1.0737e9 + 1e-10)).toFloat() }
    }
}

/**
 * Lo que se dice después del nombre. Está en memoria solo mientras se habla, para dárselo al reconocimiento de voz del
 * móvil, y sabe si se sigue hablando o ya se ha acabado.
 */
internal class Speech(deaf: Long = 0, @Volatile private var held: Boolean = false) {
    private val blocks = ArrayList<ShortArray>()
    private val start = SystemClock.elapsedRealtime()
    private var ignore = start + deaf
    /** Los trozos con voz que lleva. */
    @Volatile var talk = 0
        private set
    /** Los trozos sin voz que van seguidos. */
    @Volatile var hush = 0
        private set
    /** Ya no entra nada más. */
    @Volatile var over = false
        private set

    /** Hasta aquí era todavía el nombre: no cuenta, ni se le da a nadie. */
    @Synchronized fun restart() { blocks.clear(); talk = 0; hush = 0 }
    /** El nombre ya se ha acabado: lo que hay desde entonces se puede pasar a texto. */
    fun open() { held = false }

    /** Lo que se oiga en este rato es el aviso, no la voz. */
    fun ignore(ms: Long) { ignore = SystemClock.elapsedRealtime() + ms }

    @Synchronized fun add(block: ShortArray, loud: Boolean) {
        if (over) return
        blocks.add(block.copyOf())
        if (SystemClock.elapsedRealtime() < ignore) return
        if (loud) { talk++; hush = 0 } else hush++
    }

    @Synchronized fun end() { over = true }
    @Synchronized private fun at(i: Int) = blocks.getOrNull(i)

    /** Lo va pasando por [to], desde el principio y según llega, hasta que se acaba. */
    fun pour(to: ParcelFileDescriptor) = Thread({
        runCatching {
            ParcelFileDescriptor.AutoCloseOutputStream(to).use { out ->
                val b = ByteBuffer.allocate(SpeechPrint.BLOCK * 2).order(ByteOrder.LITTLE_ENDIAN); var i = 0
                while (true) {
                    val last = over; val s = if (held && !last) null else at(i)
                    if (s == null) { if (last) break; Thread.sleep(15); continue }
                    b.clear(); for (v in s) b.putShort(v); out.write(b.array()); i++
                }
            }
        }
    }, "asistente-voz").start()
}

/**
 * Oye hasta que alguien dice el nombre, y desde ahí guarda lo que se diga para quien lo pase a texto. Si la app está
 * sonando, quita antes la música. [before]: quien tenía el micrófono, para esperar a que lo suelte.
 */
internal class Ear(private val c: Context, val phone: Boolean, private val before: Thread?, private val onName: () -> Unit) : Thread("asistente") {
    @Volatile private var going = true
    /** Espera el nombre. Si no, solo se le habla con el botón. */
    val named = Assistant.waits
    /** Cuándo falló, si ha fallado. */
    @Volatile var failed = -100_000L
        private set
    /** Android no le deja oír nada: ha empezado sin la app delante y sin que nadie se lo permitiera. */
    @Volatile var silenced = false
        private set
    /** Se ha ido porque el micrófono no daba nada. */
    @Volatile private var deaf = false
    private var tried = (before as? Ear)?.deaf == true
    /** Lo que se está diciendo después del nombre. null: esperando el nombre. */
    @Volatile var speech: Speech? = null
        private set
    /** Los segundos que lleva oyéndose la música sin poder quitarla; si quita algo, pero poco, cuentan la mitad. */
    @Volatile var lost = 0f
        private set

    fun quit() { going = false }

    /** Lo que se diga ahora también es para él, sin que lo llamen. */
    fun listen(deaf: Long): Speech = Speech(deaf).also { speech = it }

    /** Vuelta a esperar el nombre. */
    fun rearm() { speech = null }

    override fun run() {
        try {
            before?.join(1000)
            val spotter = if (named) Assistant.spotter(c) else null // apagada solo se le habla con el botón: no hay nombre que esperar
            if (spotter == null && speech == null) return
            SoundTap.wanted = true
            (if (spotter != null) SpeechPrint(c) else null).use { print ->
                Mic(phone).use { mic ->
                    val watch = if (spotter != null && print != null) NameWatch(print, spotter) else null; val cleaner = EchoCleaner(); val floor = Floor(); var read = 0
                    val block = ShortArray(SpeechPrint.BLOCK); var mute = 0; var owed = 0; var tail = 0; var most = 0f
                    val last = ArrayDeque<Pair<ShortArray, Boolean>>() // lo último que se ha oído, y si era voz
                    while (going) {
                        // Con todo en silencio, de cuatro en cuatro trozos; con ruido, los que mira cada vez; hablando con ella, según llegan
                        if (owed == 0) { owed = if (speech != null || watch?.close == true) 1 else if (watch?.idle != false) 4 else NameWatch.STEP; mic.rest(owed) }
                        if (!mic.read(block)) break
                        owed--
                        if (++read == 10) silenced = mic.silenced
                        // Medio minuto de ceros no es una habitación callada: el micrófono se ha quedado colgado. Se abre otra
                        // vez, una sola, y nunca si es que lo está usando otra app
                        if (block.any { it.toInt() != 0 }) { mute = 0; tried = false }
                        else if (++mute == 375 && !tried && c.getSystemService(AudioManager::class.java).activeRecordingConfigurations.size < 2) { deaf = true; return }
                        if (!phone) {
                            val heard = Mic.loud(block); cleaner.clean(block)
                            // Mientras alguien habla parece que quita poco: solo cuenta si nunca llega a quitar bastante
                            if (!cleaner.busy || cleaner.locked && cleaner.gain >= 5) lost = 0f else if (heard > -48) lost += if (cleaner.locked) .04f else .08f
                        }
                        val db = Mic.loud(block); val low = floor.feed(db); val loud = db > max(low + 9, -55f)
                        val now = speech
                        if (now != null) {
                            if (!now.over) Assistant.level = ((db - low - 5) / 28).coerceIn(0f, 1f)
                            // Salta un poco antes de que el nombre acabe: lo que se pide empieza donde más se ha parecido
                            if (watch == null) {} else if (tail > 0) { val s = watch.follow(block); if (s > most) { most = s; now.restart() }; if (--tail == 0) { now.open(); watch.forget() } } else watch.pass(block)
                            now.add(block, loud)
                        } else if (watch != null) {
                            last.addLast(block.copyOf() to loud); if (last.size > NameWatch.STEP) last.removeFirst()
                            // El nombre puede haber acabado un par de trozos antes: lo de después ya es la orden
                            if (watch.hear(block)) { most = watch.level; tail = TAIL - watch.late; speech = Speech(held = true).also { s -> last.takeLast(watch.late + 1).forEach { (b, l) -> s.add(b, l) } }; last.clear(); if (going) onName() }
                        }
                    }
                }
            }
            if (going) failed = SystemClock.elapsedRealtime()
        } catch (e: Exception) { android.util.Log.e("Asistente", "micrófono", e); failed = SystemClock.elapsedRealtime() }
        finally { SoundTap.wanted = false }
    }

    private companion object { const val TAIL = 4 }
}
