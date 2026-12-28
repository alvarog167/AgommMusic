package com.example.mussicbrave.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lo que está sonando la app, para poder restarlo de lo que oye el micrófono. Solo tiene los últimos segundos, en memoria, y
 * solo mientras el asistente escucha. Cada reproductor tiene el suyo.
 */
@OptIn(UnstableApi::class)
class SoundTap : TeeAudioProcessor.AudioBufferSink {
    /** Pausas y saltos: desde el último, lo que se oye ya no va a la misma distancia de lo que se manda sonar. */
    @Volatile var jumps = 0
        private set
    @Volatile private var last = 0L
    val alive: Boolean get() = SystemClock.elapsedRealtime() - last < GAP

    private var rate = 0
    private var channels = 0
    private var float = false
    @Volatile private var tape: Tape? = null

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        if (sampleRateHz <= 0) return
        rate = sampleRateHz; float = encoding == C.ENCODING_PCM_FLOAT
        channels = if (float || encoding == C.ENCODING_PCM_16BIT) channelCount else 0
        tape = null; jumps++
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!wanted || channels == 0) { tape = null; return }
        val now = SystemClock.elapsedRealtime(); val t = tape
        if (t == null || now - last > GAP) { jumps++; if (this !in all) all.add(this) }
        last = now
        (t ?: Tape(rate).also { tape = it }).add(buffer, channels, float)
    }

    /** Las muestras que ha habido hasta ahora, a 8 kHz. */
    val count: Long get() = tape?.ready ?: 0

    /** [n] muestras a 8 kHz desde la [from]; lo que ya no está o aún no ha llegado, en silencio. */
    fun read(from: Long, n: Int, l: FloatArray, r: FloatArray, to: Int = 0) { tape?.read(from, n, l, r, to) ?: run { l.fill(0f, to, to + n); r.fill(0f, to, to + n) } }

    /**
     * Se guarda tal como llega, que no cuesta nada, y se pasa a 8 kHz al leerlo: con auriculares casi nunca hace falta. Lo
     * escribe el reproductor y lo lee solo quien escucha.
     */
    private class Tape(rate: Int) {
        private val sound = ShortArray(2 * SIZE) // izquierda, derecha, izquierda…
        @Volatile private var count = 0L
        private val step = rate / RATE.toDouble()
        private val sieve by lazy { Array(PHASES) { p -> FloatArray(2 * HALF) { j -> sieveAt(j - HALF + 1 - p / PHASES.toDouble(), rate) }.also { h -> val s = h.sum(); for (j in h.indices) h[j] /= s } } }
        private var inL = FloatArray(0)
        private var inR = FloatArray(0)

        val ready: Long get() = ((count - HALF - 1) / step).toLong().coerceAtLeast(0)

        fun add(b: ByteBuffer, channels: Int, float: Boolean) {
            var frames = b.remaining() / (channels * if (float) 4 else 2); var n = count
            if (channels == 2 && !float) {
                val s = b.asShortBuffer(); b.position(b.limit())
                while (frames > 0) { val at = (n and MASK).toInt(); val k = min(frames, SIZE - at); s.get(sound, 2 * at, 2 * k); n += k; frames -= k }
            } else while (frames-- > 0) {
                val at = 2 * (n++ and MASK).toInt()
                for (c in 0 until channels) { val v = if (float) (b.float * 32767).coerceIn(-32768f, 32767f).toInt().toShort() else b.short; if (c < 2) sound[at + c] = v }
                if (channels == 1) sound[at + 1] = sound[at]
            }
            count = n
        }

        fun read(from: Long, n: Int, l: FloatArray, r: FloatArray, to: Int) {
            val start = floor(from * step).toLong() - HALF + 1; val size = (n * step).toInt() + 2 * HALF + 2; val end = count
            if (inL.size < size) { inL = FloatArray(size); inR = FloatArray(size) }
            for (i in 0 until size) {
                val k = start + i
                if (k < 0 || k >= end || k < end - SIZE) { inL[i] = 0f; inR[i] = 0f } else { val j = 2 * (k and MASK).toInt(); inL[i] = sound[j] / 32768f; inR[i] = sound[j + 1] / 32768f }
            }
            for (i in 0 until n) {
                val p = (from + i) * step; val k = floor(p); val h = sieve[((p - k) * PHASES).toInt().coerceAtMost(PHASES - 1)]; val at = (k.toLong() - HALF + 1 - start).toInt()
                var a = 0f; var b = 0f
                for (j in h.indices) { val w = h[j]; a += inL[at + j] * w; b += inR[at + j] * w }
                l[to + i] = a; r[to + i] = b
            }
        }

        private fun sieveAt(t: Double, rate: Int): Float {
            val c = 2 * 3700.0 / rate; val x = PI * c * t
            return ((if (abs(x) < 1e-9) 1.0 else sin(x) / x) * (.54 + .46 * cos(PI * t / HALF))).toFloat()
        }
    }

    companion object {
        const val RATE = SpeechPrint.RATE / 2
        private const val SIZE = 1 shl 18 // cinco segundos y medio
        private const val MASK = SIZE - 1L
        private const val HALF = 80
        private const val PHASES = 64
        /** Sin llegar nada este rato es que se ha parado. */
        private const val GAP = 600L
        private val all = CopyOnWriteArrayList<SoundTap>()
        /** Hay alguien que lo quiere: si no, no se guarda nada. */
        @Volatile var wanted = false
            set(v) { field = v; if (!v) { all.forEach { it.tape = null }; all.clear() } }
        /** El que está sonando ahora. */
        fun playing(before: SoundTap?): SoundTap? = before?.takeIf { it.alive } ?: run { all.removeAll { !it.alive }; all.maxByOrNull { it.last } }
    }
}

/** Transformada de Fourier de [n] muestras reales ([n], potencia de 2): da n/2 + 1 frecuencias, y al revés. */
internal class Fft(private val n: Int) {
    private val h = n / 2
    private val c = FloatArray(h + 1) { cos(2 * PI * it / n).toFloat() }
    private val s = FloatArray(h + 1) { sin(2 * PI * it / n).toFloat() }
    private val turn = IntArray(h).also { t -> val bits = Integer.numberOfTrailingZeros(h); for (i in 0 until h) t[i] = if (bits == 0) 0 else Integer.reverse(i) ushr (32 - bits) }
    private val a = FloatArray(h)
    private val b = FloatArray(h)
    /** Los giros de cada vuelta, en el orden en que hacen falta. */
    private val laps = generateSequence(if (Integer.numberOfTrailingZeros(h) % 2 == 0) 4 else 2) { it * 4 }.takeWhile { it < h }.map { m ->
        FloatArray(6 * m) { val j = it / 6; val x = 2 * PI * j * (1 + it % 6 / 2) / (4 * m); (if (it % 2 == 0) cos(x) else -sin(x)).toFloat() }
    }.toList()

    private fun spin() {
        val a = a; val b = b; var i = 0
        // La primera vuelta no tiene nada que multiplicar
        if (Integer.numberOfTrailingZeros(h) % 2 == 0) while (i < h) {
            val r0 = a[i] + a[i + 1]; val i0 = b[i] + b[i + 1]; val r1 = a[i] - a[i + 1]; val i1 = b[i] - b[i + 1]
            val r2 = a[i + 2] + a[i + 3]; val i2 = b[i + 2] + b[i + 3]; val r3 = a[i + 2] - a[i + 3]; val i3 = b[i + 2] - b[i + 3]
            a[i] = r0 + r2; b[i] = i0 + i2; a[i + 2] = r0 - r2; b[i + 2] = i0 - i2; a[i + 1] = r1 + i3; b[i + 1] = i1 - r3; a[i + 3] = r1 - i3; b[i + 3] = i1 + r3
            i += 4
        } else while (i < h) {
            val r0 = a[i]; val i0 = b[i]; val r1 = a[i + 1]; val i1 = b[i + 1]
            a[i] = r0 + r1; b[i] = i0 + i1; a[i + 1] = r0 - r1; b[i + 1] = i0 - i1
            i += 2
        }
        for (w in laps) {
            val m = w.size / 6; var from = 0
            while (from < h) {
                var q = 0
                for (p in from until from + m) {
                    val p1 = p + m; val p2 = p1 + m; val p3 = p2 + m
                    val w1 = w[q]; val v1 = w[q + 1]; val w2 = w[q + 2]; val v2 = w[q + 3]; val w3 = w[q + 4]; val v3 = w[q + 5]; q += 6
                    val r1 = a[p1] * w2 - b[p1] * v2; val i1 = a[p1] * v2 + b[p1] * w2
                    val r2 = a[p2] * w1 - b[p2] * v1; val i2 = a[p2] * v1 + b[p2] * w1
                    val r3 = a[p3] * w3 - b[p3] * v3; val i3 = a[p3] * v3 + b[p3] * w3
                    val r0 = a[p] + r1; val i0 = b[p] + i1; val r4 = a[p] - r1; val i4 = b[p] - i1
                    val r5 = r2 + r3; val i5 = i2 + i3; val r6 = r2 - r3; val i6 = i2 - i3
                    a[p] = r0 + r5; b[p] = i0 + i5; a[p2] = r0 - r5; b[p2] = i0 - i5
                    a[p1] = r4 + i6; b[p1] = i4 - r6; a[p3] = r4 - i6; b[p3] = i4 + r6
                }
                from += 4 * m
            }
        }
    }

    fun forward(x: FloatArray, re: FloatArray, im: FloatArray, to: Int = 0) {
        for (k in 0 until h) { val r = turn[k]; a[r] = x[2 * k]; b[r] = x[2 * k + 1] }
        spin()
        for (k in 0..h) {
            val i = if (k == h) 0 else k; val j = if (k == 0) 0 else h - k
            val er = (a[i] + a[j]) / 2; val ei = (b[i] - b[j]) / 2; val or = (a[i] - a[j]) / 2; val oi = (b[i] + b[j]) / 2
            re[to + k] = er + oi * c[k] - or * s[k]; im[to + k] = ei - oi * s[k] - or * c[k]
        }
    }

    fun inverse(re: FloatArray, im: FloatArray, x: FloatArray, at: Int = 0) {
        for (k in 0 until h) {
            val xr = re[at + k]; val xi = im[at + k]; val yr = re[at + h - k]; val yi = -im[at + h - k]
            val dr = (xr - yr) / 2; val di = (xi - yi) / 2; val or = dr * c[k] - di * s[k]; val oi = dr * s[k] + di * c[k]
            val r = turn[k]; a[r] = (xr + yr) / 2 - oi; b[r] = -((xi + yi) / 2 + or)
        }
        spin()
        for (k in 0 until h) { x[2 * k] = a[k] / h; x[2 * k + 1] = -b[k] / h }
    }
}

/** Pasa un sonido a la mitad de muestras (de 16 a 8 kHz), y al revés. De cada dos números del filtro, uno es cero: no se cuenta. */
private class Half {
    private val h = FloatArray(SIDE) { k -> val t = 2 * k + 1; (sin(PI * t / 2) / (PI * t) * (.54 + .46 * cos(PI * t / (2 * SIDE)))).toFloat() }.also { h -> val s = 4 * h.sum(); for (k in h.indices) h[k] /= s }
    private val big = FloatArray(LONG + SpeechPrint.BLOCK); private val small = FloatArray(LONG / 2 + SpeechPrint.BLOCK / 2)

    fun down(from: ShortArray, to: FloatArray, at: Int) {
        System.arraycopy(big, from.size, big, 0, LONG); for (i in from.indices) big[LONG + i] = from[i] / 32768f
        for (i in 0 until from.size / 2) { val m = 2 * SIDE + 2 * i; var s = big[m] / 2; for (k in h.indices) s += h[k] * (big[m - 2 * k - 1] + big[m + 2 * k + 1]); to[at + i] = s }
    }

    fun up(from: FloatArray, to: ShortArray) {
        System.arraycopy(small, from.size, small, 0, LONG / 2); System.arraycopy(from, 0, small, LONG / 2, from.size)
        for (i in from.indices) {
            val m = SIDE + i; var s = 0f; for (k in h.indices) s += h[k] * (small[m - k] + small[m + k + 1])
            to[2 * i] = small[m].out(); to[2 * i + 1] = (2 * s).out()
        }
    }

    fun forget() = small.fill(0f)

    private fun Float.out() = (this * 32767).coerceIn(-32768f, 32767f).toInt().toShort()
    private companion object { const val SIDE = 24; const val LONG = 4 * SIDE }
}

/**
 * Quita de lo que oye el micrófono lo que la propia app está sonando, para que se oiga a quien habla por encima. Primero
 * busca con cuánto retraso le llega; después aprende cómo lo cambian el altavoz y la habitación, y lo resta; y al final
 * baja lo que ha quedado. Si no le llega (auriculares) o no es capaz, deja el sonido como estaba.
 *
 * Trabaja a 8 kHz: para reconocer el nombre no hace falta más (y en cuanto lo oye, la música se pausa), y cuesta la mitad.
 */
class EchoCleaner(private val playing: (SoundTap?) -> SoundTap? = { SoundTap.playing(it) }) {
    /** Está restando la música. */
    var locked = false
        private set
    /** Suena algo: hay que estar encima. */
    val busy: Boolean get() = tap != null
    /** Cuánta música quita, en decibelios. */
    var gain = 0f
        private set

    private var tap: SoundTap? = null
    private var jumps = 0
    private var heard = 0L // muestras del micrófono
    private val mic = FloatArray(SEEN) // las últimas, para buscar el retraso
    private val half = Half()
    private val clean = FloatArray(SpeechPrint.BLOCK / 2)
    private var full = 0
    private var wait = 0
    private var fails = 0
    private var level = 0f // lo fuerte que se oye
    private var tried = 0f // y lo fuerte que se oía la última vez que se buscó
    private var loaded = Long.MIN_VALUE
    private var offset = 0L // la muestra k del micrófono se corresponde con la k + offset de lo que se manda sonar

    // El filtro: PARTS trozos de 16 ms por canal
    private val fft = Fft(2 * HOP)
    private val xr = FloatArray(2 * PARTS * BINS); private val xi = FloatArray(xr.size)
    private val wr = FloatArray(xr.size); private val wi = FloatArray(xr.size)
    private val v = FloatArray(xr.size) { 1f }
    private var head = 0
    private var turn = 0
    private val left = FloatArray(2 * HOP); private val right = FloatArray(2 * HOP)
    private val time = FloatArray(2 * HOP)
    private val er = FloatArray(BINS); private val ei = FloatArray(BINS)
    private val yr = FloatArray(BINS); private val yi = FloatArray(BINS)
    private val noise = FloatArray(BINS); private val den = FloatArray(BINS)
    private var first = true
    private val d = FloatArray(HOP); private val e = FloatArray(HOP); private val y = FloatArray(HOP)
    private var sumD = 0f; private var sumE = 0f

    // Lo que baja el resto
    private val window = FloatArray(2 * HOP) { sqrt(.5 - .5 * cos(2 * PI * it / (2 * HOP))).toFloat() }
    private val oldE = FloatArray(HOP); private val oldY = FloatArray(HOP); private val tail = FloatArray(HOP)
    private val se = FloatArray(BINS); private val sy = FloatArray(BINS); private val leak = FloatArray(BINS) { .05f }

    /** Un trozo del micrófono, que queda ya limpio. */
    fun clean(block: ShortArray) {
        val n = block.size / 2; heard += n
        val t = playing(tap)
        if (t == null) { tap = null; locked = false; return } // no suena nada: no hay nada que hacer
        System.arraycopy(mic, n, mic, 0, SEEN - n); half.down(block, mic, SEEN - n); full = min(full + n, SEEN)
        if (t !== tap || t.jumps != jumps) { tap = t; jumps = t.jumps; locked = false; full = 0; wait = 0; fails = if (fails < 12) 0 else 12; return } // si con la de antes no le llegaba (auriculares), sin prisa
        if (!locked) {
            var p = 0f; for (i in SEEN - n until SEEN) p += mic[i] * mic[i]
            level += .2f * (p / n - level)
            if (wait > 5 && level > 4 * tried) { wait = 0; fails = 6 } // ahora se oye bastante más
            if (full < FIRST || wait-- > 0) return
            val found = find(t); tried = level
            if (found == null) { wait = if (++fails < 12) 5 else min(60 shl min(fails - 12, 3), 375); return } // no le llega: probar cada vez más de tarde en tarde
            offset = found + HOP; locked = true; loaded = Long.MIN_VALUE; fails = 0; v.fill(1f); sumD = 0f; sumE = 0f; first = true; tail.fill(0f); oldE.fill(0f); oldY.fill(0f); se.fill(0f); sy.fill(0f); half.forget()
            refill(t, heard - n)
        }
        val from = heard - n
        for (k in 0 until n / HOP) {
            System.arraycopy(mic, SEEN - n + k * HOP, d, 0, HOP)
            subtract(t, from + k * HOP); soften(k * HOP)
        }
        half.up(clean, block)
        gain = 10 * kotlin.math.log10((sumD + 1e-9f) / (sumE + 1e-9f))
        // Lo que sale es más fuerte que lo que entra: ya no va con lo que suena
        if (sumE > sumD * 1.3f && sumD > 5e-5f) { locked = false; full = 0; wait = 0; wr.fill(0f); wi.fill(0f); v.fill(1f) } else if (turn % 128 == 0) center(t, heard)
    }

    /** Lo que se mandó sonar en los trozos de antes del que empieza en [at]. */
    private fun refill(t: SoundTap, at: Long) {
        for (p in 0 until PARTS) {
            val slot = (head + PARTS - p) % PARTS
            load(t, at + offset - (p + 1) * HOP, slot)
        }
    }

    private fun load(t: SoundTap, from: Long, slot: Int) {
        // La mitad ya se leyó la vez anterior
        if (from == loaded + HOP) { System.arraycopy(left, HOP, left, 0, HOP); System.arraycopy(right, HOP, right, 0, HOP); t.read(from, HOP, left, right, HOP) } else t.read(from - HOP, 2 * HOP, left, right)
        loaded = from
        fft.forward(left, xr, xi, slot * BINS); fft.forward(right, xr, xi, (PARTS + slot) * BINS)
    }

    private fun subtract(t: SoundTap, at: Long) {
        head = (head + 1) % PARTS; turn++
        load(t, at + offset, head)
        yr.fill(0f); yi.fill(0f); den.fill(0f)
        for (c in 0..1) for (p in 0 until PARTS) {
            val x = (c * PARTS + (head + PARTS - p) % PARTS) * BINS; val w = (c * PARTS + p) * BINS
            for (k in 0 until BINS) {
                val a = xr[x + k]; val b = xi[x + k]
                yr[k] += a * wr[w + k] - b * wi[w + k]; yi[k] += a * wi[w + k] + b * wr[w + k]
                den[k] += (a * a + b * b) * v[w + k]
            }
        }
        fft.inverse(yr, yi, time)
        var pd = 0f; var pe = 0f
        for (i in 0 until HOP) { y[i] = time[HOP + i]; e[i] = d[i] - y[i]; pd += d[i] * d[i]; pe += e[i] * e[i] }
        sumD = sumD * .985f + pd; sumE = sumE * .985f + pe
        time.fill(0f, 0, HOP); System.arraycopy(e, 0, time, HOP, HOP)
        fft.forward(time, er, ei)
        for (k in 0 until BINS) { val p = er[k] * er[k] + ei[k] * ei[k]; noise[k] = if (first) p else .7f * noise[k] + .3f * p; den[k] = 1 / (.5f * den[k] + noise[k] + 5e-7f) }
        first = false
        for (c in 0..1) for (p in 0 until PARTS) {
            val x = (c * PARTS + (head + PARTS - p) % PARTS) * BINS; val w = (c * PARTS + p) * BINS
            for (k in 0 until BINS) {
                val a = xr[x + k]; val b = xi[x + k]; val g = v[w + k] * den[k]
                wr[w + k] += g * (a * er[k] + b * ei[k]); wi[w + k] += g * (a * ei[k] - b * er[k])
                v[w + k] = KEEP * (1 - .5f * g * (a * a + b * b)) * v[w + k] + (1 - KEEP) * (wr[w + k] * wr[w + k] + wi[w + k] * wi[w + k])
            }
        }
        // Que cada trozo del filtro no se salga de su sitio. Por turnos: es lo que más cuesta
        for (c in 0..1) for (p in turn % SHARE until PARTS step SHARE) {
            val w = (c * PARTS + p) * BINS
            fft.inverse(wr, wi, time, w); time.fill(0f, HOP, 2 * HOP); fft.forward(time, wr, wi, w)
        }
    }

    /** Baja lo que ha quedado de música, y deja el sonido en [clean], 16 ms por detrás. */
    private fun soften(at: Int) {
        for (i in 0 until HOP) { time[i] = oldE[i] * window[i]; time[HOP + i] = e[i] * window[HOP + i] }
        fft.forward(time, er, ei)
        for (i in 0 until HOP) { time[i] = oldY[i] * window[i]; time[HOP + i] = y[i] * window[HOP + i] }
        fft.forward(time, yr, yi)
        System.arraycopy(e, 0, oldE, 0, HOP); System.arraycopy(y, 0, oldY, 0, HOP)
        for (k in 0 until BINS) {
            se[k] = .6f * se[k] + .4f * (er[k] * er[k] + ei[k] * ei[k]); sy[k] = .6f * sy[k] + .4f * (yr[k] * yr[k] + yi[k] * yi[k])
            if (sy[k] > 5e-8f) { val q = se[k] / sy[k]; leak[k] = if (q < leak[k]) leak[k] + .1f * (q - leak[k]) else min(leak[k] * 1.004f, 1f) }
            val g = max(.1f, 1 - 2 * leak[k] * sy[k] / (se[k] + 1e-12f))
            er[k] *= g; ei[k] *= g
        }
        fft.inverse(er, ei, time)
        for (i in 0 until HOP) { clean[at + i] = tail[i] + time[i] * window[i]; tail[i] = time[HOP + i] * window[HOP + i] }
    }

    /** Con el tiempo lo que suena y lo que se oye se van separando un poco (con Bluetooth): el filtro se mueve con ello. */
    private fun center(t: SoundTap, at: Long) {
        val power = FloatArray(PARTS) { p -> var s = 0f; for (c in 0..1) { val w = (c * PARTS + p) * BINS; for (k in 0 until BINS) s += wr[w + k] * wr[w + k] + wi[w + k] * wi[w + k] }; s }
        val top = power.indices.maxBy { power[it] }
        if (top == 0) {
            for (c in 0..1) { for (p in PARTS - 1 downTo 1) copy(c, p - 1, p); clear(c, 0) }
            offset += HOP
        } else if (top >= PARTS / 2) {
            for (c in 0..1) { for (p in 0 until PARTS - 1) copy(c, p + 1, p); clear(c, PARTS - 1) }
            offset -= HOP
        } else return
        refill(t, at)
    }

    private fun copy(c: Int, from: Int, to: Int) { for (a in arrayOf(wr, wi, v)) System.arraycopy(a, (c * PARTS + from) * BINS, a, (c * PARTS + to) * BINS, BINS) }
    private fun clear(c: Int, p: Int) { val i = (c * PARTS + p) * BINS; wr.fill(0f, i, i + BINS); wi.fill(0f, i, i + BINS); v.fill(1f, i, i + BINS) }

    /** Con cuánto retraso se oye lo que se manda sonar: donde más se parecen las dos cosas. null: no se oye. */
    private fun find(t: SoundTap): Long? {
        val n = 1 shl 15; val f = seeker ?: Fft(n).also { seeker = it }; val len = full
        val x = FloatArray(n); val from = SEEN - full; var power = 0f
        for (i in 0 until len) { val a = mic[from + i]; x[i] = a; power += a * a }
        if (power / len < 3e-6f) return null // casi no se oye nada: no molesta
        val end = t.count; val l = FloatArray(n); val r = FloatArray(n)
        for (i in 0 until n step 4096) t.read(end - n + i, 4096, l, r, i) // cuatro segundos: en un coche sin cable, el sonido puede llegar dos y medio tarde
        val ar = FloatArray(n / 2 + 1); val ai = FloatArray(n / 2 + 1); f.forward(x, ar, ai)
        for (i in 0 until n) x[i] = l[i] + r[i]
        val br = FloatArray(n / 2 + 1); val bi = FloatArray(n / 2 + 1); f.forward(x, br, bi)
        val a0 = (250f * n / RATE).toInt(); val a1 = (3600f * n / RATE).toInt()
        for (k in 0..n / 2) {
            if (k < a0 || k > a1) { br[k] = 0f; bi[k] = 0f; continue }
            val p = ar[k] * br[k] + ai[k] * bi[k]; val q = ar[k] * bi[k] - ai[k] * br[k]; val m = 1 / (sqrt(p * p + q * q) + 1e-9f)
            br[k] = p * m; bi[k] = q * m
        }
        f.inverse(br, bi, x)
        val most = n - len; var at = 0; var s = 0.0
        for (i in 0 until most) { if (abs(x[i]) > abs(x[at])) at = i; s += x[i] * x[i] }
        sharp = abs(x[at]) / sqrt(s / most).toFloat()
        if (sharp < SHARP) return null
        return end - n + at - (heard - full)
    }

    private var seeker: Fft? = null
    /** Lo claro que está el retraso, para las pruebas. */
    internal var sharp = 0f
        private set

    internal companion object {
        const val RATE = SoundTap.RATE
        const val HOP = 128
        const val BINS = HOP + 1
        const val PARTS = 8
        /** De qué parte de los trozos del filtro se ocupa cada vez. */
        const val SHARE = 4
        const val KEEP = .9995f * .9995f
        const val SEEN = 640 * 19 // un segundo y medio
        const val FIRST = 640 * 10
        const val SHARP = 12f
    }
}
