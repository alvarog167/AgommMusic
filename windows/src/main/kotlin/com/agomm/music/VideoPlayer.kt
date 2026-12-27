package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import com.sun.jna.Pointer
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder
import org.jetbrains.skia.SamplingMode
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.abs

/** Un vídeo por partes que empiezan en un fotograma completo. */
interface VideoSource {
    val count: Int
    fun indexAt(second: Double): Int
    fun start(index: Int): Double
    fun end(index: Int): Double
    /** Baja la parte [index]. Bloqueante. */
    fun bytes(index: Int): ByteArray
}

/** Avisa de cada fotograma: lo demás que se mueve se dibuja a la vez, sin pintar la ventana de más. */
object VideoBeat {
    val frames = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    @Volatile var lastAt = 0L
}

/**
 * La imagen de un videoclip al compás de la canción. Un hilo descodifica unos fotogramas por delante
 * y la ventana los pinta cuando les toca según el reloj del audio: si se salta o se cambia, lo sigue
 * solo. [file] en lugar de [source] para los que están bajados enteros. [loop]: da vueltas a [file] sin parar,
 * a su aire y solo mientras hay música (las portadas en movimiento).
 */
class VideoPlayer(private val source: VideoSource?, private val file: File? = null, private val loop: Boolean = false) {
    private class Frame(val at: Double, val y: Image, val u: Image, val v: Image) {
        fun close() { y.close(); u.close(); v.close() }
    }

    private val lock = Object()
    private val queue = ArrayDeque<Frame>()
    private var fresh = true // tras un salto, el primero se enseña ya
    private var shown: Frame? = null
    @Volatile private var closed = false

    /** Ha fallado varias veces seguidas (conexión, dirección caducada…). */
    @Volatile var failed: Exception? = null; private set

    /** Cambia con cada fotograma: leerlo al dibujar hace que se vuelva a pintar. */
    var tick by mutableLongStateOf(0L); private set
    val hasImage get() = shown != null
    /** Para las pruebas: segundo del fotograma que se ve y el que marca la canción. */
    val shownAt get() = shown?.at ?: -1.0
    fun now() = clock.now()

    private val clock = if (loop) PlayedClock() else SongClock()

    init { Thread({ runCatching { MediaFoundation.session { if (loop) turn() else decode() } }.onFailure { System.err.println("Vídeo: $it"); failed = it as? Exception ?: java.io.IOException(it) } }, "video").apply { isDaemon = true; start() } }

    fun close() {
        closed = true
        synchronized(lock) { queue.forEach { it.close() }; queue.clear(); lock.notifyAll() }
        shown?.close(); shown = null
    }

    // ------------------------------------------------------------------ Descodificar (en su hilo)

    private val parts = LinkedHashMap<Int, CompletableFuture<ByteArray>>()

    private fun part(index: Int) = parts.getOrPut(index) { CompletableFuture.supplyAsync({ MediaFoundation.plain(source!!.bytes(index)) }, loader) }

    private fun open(index: Int, second: Double): MediaFoundation.Reader {
        if (source == null) return MediaFoundation.video(file!!).also { if (second > 0.5) it.seek(second) }
        val wanted = part(index)
        if (index + 1 < source.count) part(index + 1) // la siguiente, ya de camino
        parts.keys.removeIf { it != index && it != index + 1 && it != index - 1 }
        while (!closed) try { return MediaFoundation.video(wanted.get(200, TimeUnit.MILLISECONDS)) }
        catch (_: TimeoutException) { if (source.indexAt(clock.now()) !in index..index + 1) break } // se ha saltado a otro sitio
        catch (e: ExecutionException) { parts.remove(index); throw e.cause ?: e }
        throw Moved()
    }

    private class Moved : Exception()

    private fun decode() {
        var reader: MediaFoundation.Reader? = null
        var index = 0; var base = 0.0; var last = 0.0
        var first = true // primer fotograma de la parte
        var queuedAt = 0L; var errors = 0
        try {
            while (!closed) try {
                val now = clock.now()
                val head = synchronized(lock) { queue.firstOrNull()?.at } ?: last
                val end = source?.end(index) ?: Double.MAX_VALUE
                // Atrás, o tan adelante que no vale la pena descodificar lo de en medio
                val jump = reader == null || now < head - 0.4 || (now >= end && last < now) || now > last + 8
                if (jump) {
                    val at = source?.indexAt(now) ?: 0
                    val ended = source != null && now >= source.end(source.count - 1)
                    if (ended && reader == null && at == index && last > 0 && now > last) { Thread.sleep(100); continue }
                    reader?.close(); reader = null
                    synchronized(lock) { queue.forEach { it.close() }; queue.clear(); fresh = true }
                    index = at; last = now
                    reader = open(index, now); first = true
                }
                val full = synchronized(lock) { if (queue.size >= AHEAD && !closed) { lock.wait(100); true } else false }
                if (full) continue
                var made: Frame? = null
                val r = reader!!
                val read = r.next({ t ->
                    if (first) { first = false; base = if (source == null) 0.0 else source.start(index) - t }
                    // Los que ya llegan tarde no se preparan (pero que se vea algo aunque el ordenador no dé más)
                    t + base > clock.now() - 0.05 || System.currentTimeMillis() - queuedAt > 400 && !fresh
                }) { t, data, size -> made = frame(t + base, data, size, r) }
                errors = 0
                if (read == null) {
                    // Se acabó la parte: la siguiente sigue justo detrás
                    reader.close(); reader = null
                    if (source == null || index + 1 >= source.count) { last = Double.MAX_VALUE / 4; waitBack(); last = 0.0; continue }
                    index++; reader = open(index, source.start(index)); first = true
                    continue
                }
                last = read + base
                made?.let { f ->
                    queuedAt = System.currentTimeMillis()
                    synchronized(lock) { if (closed) f.close() else queue.addLast(f) }
                }
            } catch (_: Moved) { reader?.close(); reader = null }
            catch (e: java.io.IOException) {
                reader?.close(); reader = null
                System.err.println("Vídeo: $e")
                if (++errors >= 5) { failed = e; return }
                Thread.sleep(200L * errors)
            }
        } finally { reader?.close() }
    }

    /** Una vuelta detrás de otra, sin corte: la siguiente se prepara mientras se ve el final de esta. */
    private fun turn() {
        MediaFoundation.video(file!!).use { r ->
            var base = 0.0; var last = 0.0; var step = 0.04; var any = false
            while (!closed) {
                if (synchronized(lock) { if (queue.size >= AHEAD && !closed) { lock.wait(100); true } else false }) continue
                var made: Frame? = null
                val read = r.next { t, data, size -> made = frame(t + base, data, size, r) }
                if (read == null) {
                    if (!any) throw java.io.IOException("vídeo vacío")
                    base = last + step; any = false
                    r.seek(0.0)
                    continue
                }
                if (any) step = (read + base - last).coerceIn(0.005, 0.2)
                any = true; last = read + base
                made?.let { f -> synchronized(lock) { if (closed) f.close() else queue.addLast(f) } }
            }
        }
    }

    /** Terminado: espera a que se vuelva atrás. */
    private fun waitBack() {
        val end = source?.end(source.count - 1) ?: clock.now()
        while (!closed && clock.now() >= end - 0.5) Thread.sleep(50)
        // Los últimos fotogramas aún se están viendo
        while (!closed && clock.now() >= (synchronized(lock) { queue.firstOrNull()?.at } ?: end) - 0.5 && clock.now() < end && synchronized(lock) { queue.isNotEmpty() }) Thread.sleep(50)
    }

    private var yBytes = ByteArray(0); private var uvBytes = ByteArray(0); private var uBytes = ByteArray(0); private var vBytes = ByteArray(0)

    private fun frame(at: Double, data: Pointer, size: Int, r: MediaFoundation.Reader): Frame {
        val height = r.height; val stride = size * 2 / 3 / height
        if (yBytes.size != stride * height) { yBytes = ByteArray(stride * height); uvBytes = ByteArray(stride * (height / 2)); uBytes = ByteArray(uvBytes.size / 2); vBytes = ByteArray(uvBytes.size / 2) }
        data.read(0, yBytes, 0, yBytes.size)
        data.read(yBytes.size.toLong(), uvBytes, 0, uvBytes.size)
        // El color viene mezclado (U, V, U, V…) y Skiko no sabe leerlo así: se separa
        for (i in uBytes.indices) { uBytes[i] = uvBytes[2 * i]; vBytes[i] = uvBytes[2 * i + 1] }
        // Se descodifica con medidas redondeadas (1080 → 1088, 1350 → 1360): el relleno, que es verde, no se enseña
        val w = minOf(r.shownWidth, stride - r.left); val h = r.shownHeight; val x = r.left; val y = r.top
        val half = stride / 2; val from = y / 2 * half + x / 2
        return Frame(at, gray(yBytes, w, h, stride, y * stride + x), gray(uBytes, (w + 1) / 2, (h + 1) / 2, half, from), gray(vBytes, (w + 1) / 2, (h + 1) / 2, half, from))
    }

    private fun gray(bytes: ByteArray, w: Int, h: Int, stride: Int, from: Int) = ImageInfo(ColorInfo(ColorType.GRAY_8, ColorAlphaType.OPAQUE, null), w, h).let { info ->
        if (from == 0) Image.makeRaster(info, bytes, stride) else Image.makeRaster(info, bytes.copyOfRange(from, bytes.size), stride)
    }

    // ------------------------------------------------------------------ Enseñar (en el hilo de la ventana)

    /** Va poniendo cada fotograma a su hora, hasta que falla. */
    suspend fun present(visible: () -> Boolean) {
        while (failed == null && !closed) {
            if (!visible()) { delay(200); continue }
            val now = clock.now()
            var next: Frame? = null
            val wait = synchronized(lock) {
                while (queue.isNotEmpty() && (fresh || queue.first().at <= now + 0.006)) { next?.close(); next = queue.removeFirst(); fresh = false }
                if (next != null) lock.notifyAll()
                queue.firstOrNull()?.let { ((it.at - now) * 1000).toLong() } ?: 8
            }
            next?.let {
                val old = shown
                shown = it
                tick++; shownFrames++; active = this
                old?.close()
                VideoBeat.lastAt = System.currentTimeMillis()
                VideoBeat.frames.tryEmit(Unit)
            }
            delay(if (Player.isPlaying) wait.coerceIn(1, 40) else 40)
        }
    }

    /** Pinta el fotograma actual ocupando [w] × [h], sin deformarlo. */
    fun draw(canvas: org.jetbrains.skia.Canvas, w: Float, h: Float) {
        val f = shown ?: return
        val scale = minOf(w / f.y.width, h / f.y.height)
        // Por menos de un punto de diferencia, sin franja
        val sx = if (abs(w - f.y.width * scale) < 2.5f) w / f.y.width else scale
        val sy = if (abs(h - f.y.height * scale) < 2.5f) h / f.y.height else scale
        val planes = listOf(f.y, f.u, f.v).map { it.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, null) }
        val builder = RuntimeShaderBuilder(toRgb)
        listOf("luma", "blue", "red").forEachIndexed { i, name -> builder.child(name, planes[i]) }
        val shader = builder.makeShader(null)
        val paint = Paint().apply { this.shader = shader }
        canvas.save()
        canvas.translate((w - f.y.width * sx) / 2, (h - f.y.height * sy) / 2)
        canvas.scale(sx, sy)
        canvas.drawRect(Rect.makeWH(f.y.width.toFloat(), f.y.height.toFloat()), paint)
        canvas.restore()
        paint.close(); shader.close(); builder.close(); planes.forEach { it.close() }
    }

    companion object {
        /** Para las pruebas. */
        @Volatile var active: VideoPlayer? = null; private set
        @Volatile var shownFrames = 0L; private set

        /** Fotogramas preparados de más (3 MB cada uno a 1080p). */
        private const val AHEAD = 6
        private val loader = Executors.newCachedThreadPool { r -> Thread(r, "video-red").apply { isDaemon = true } }

        /** NV12 (BT.709, como lo da YouTube) → RGB, en la tarjeta gráfica. */
        private val toRgb by lazy {
            RuntimeEffect.makeForShader("""
                uniform shader luma;
                uniform shader blue;
                uniform shader red;
                half4 main(float2 p) {
                    float y = 1.164384 * (luma.eval(p).r - 0.0627451);
                    float2 c = float2(blue.eval(p * 0.5).r, red.eval(p * 0.5).r) - 0.5019608;
                    return half4(clamp(half3(y + 1.792741 * c.y, y - 0.213249 * c.x - 0.532909 * c.y, y + 2.112402 * c.x), 0.0, 1.0), 1.0);
                }""")
        }
    }
}

/** El segundo que está sonando, seguido y sin tirones: el reproductor avanza a pasos pequeños. */
open class SongClock {
    private var value = 0.0; private var valueAt = 0L

    /** En el instante [t], que puede ser de hace un momento. */
    @Synchronized open fun now(t: Long = System.nanoTime()): Double {
        val playing = Player.isPlaying && !Player.isLoading
        val real = Player.preciseMs - if (playing) (System.nanoTime() - t) / 1e6 else 0.0
        val passed = ((t - valueAt) / 1e6).coerceAtLeast(0.0)
        val mine = value + if (playing) passed else 0.0
        val off = real - mine
        // Las diferencias pequeñas se corrigen poco a poco
        value = if (abs(off) > 120) real else mine + off * (passed / 300).coerceIn(0.0, 1.0)
        valueAt = t
        return value / 1000
    }
}

/** El tiempo que lleva sonando la música desde que se creó, para lo que se mueve a su aire. */
class PlayedClock : SongClock() {
    private var value = 0.0; private var valueAt = System.nanoTime()
    @Synchronized override fun now(t: Long): Double {
        if (Player.isPlaying) value += ((t - valueAt) / 1e9).coerceIn(0.0, 0.25) // tras un parón (ventana oculta) sigue donde iba
        valueAt = t
        return value
    }
}
