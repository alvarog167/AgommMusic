package com.example.mussicbrave

import android.os.Debug
import androidx.media3.common.C
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.EchoCleaner
import com.example.mussicbrave.playback.NameSpotter
import com.example.mussicbrave.playback.NameWatch
import com.example.mussicbrave.playback.SoundTap
import com.example.mussicbrave.playback.SpeechPrint
import com.example.mussicbrave.playback.Teacher
import com.example.mussicbrave.playback.VoicePrint
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/**
 * El nombre del asistente, con voces de prueba en /data/local/tmp/voz (si no están, se salta): se le enseña y se le habla,
 * como con el micrófono. En «in», las voces; en «red», lo que sabe del nombre sin haber oído nunca a cada una; en «eco», lo
 * que oiría el micrófono con la app sonando por el altavoz, y lo que está sonando.
 */
@RunWith(AndroidJUnit4::class)
class NombreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File("/data/local/tmp/voz/in"); private val nets = File("/data/local/tmp/voz/red"); private val echo = File("/data/local/tmp/voz/eco")
    private val names = dir.list()?.filter { it.endsWith(".wav") }?.sorted().orEmpty()
    private val hush = List(14) { ShortArray(1280) { ((it * 7919) % 41 - 20).toShort() } }
    private fun log(t: String) { android.util.Log.e("Volcado", t) }
    private fun open(f: File) = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
    private fun blocks(f: File): List<ShortArray> { val b = open(f); return List((b.capacity() - 44) / 2560) { i -> ShortArray(1280) { b.getShort(44 + i * 2560 + it * 2) } } }

    /** Se le enseña el nombre con esa voz, como en Ajustes. */
    private fun taught(voice: String, print: SpeechPrint): VoicePrint {
        val phrases = Teacher.Phrases(); val takes = ArrayList<Array<FloatArray>>()
        for (f in names.filter { it.startsWith(voice + "_toma_") }) for (b in blocks(File(dir, f)) + hush) phrases.feed(b)?.let { NameSpotter.learn(it, print) }?.let(takes::add)
        return VoicePrint("Oye Melodía", synchronized(NameSpotter) { NameSpotter.teach(context, takes) }, takes)
    }
    /** Con lo que sabe del nombre sin haber oído a esa voz, si está; si no, con lo que lleva la app. */
    private fun spotter(voice: String, who: VoicePrint) = File(nets, "$voice.bin").takeIf { it.exists() }?.let { NameSpotter.of(context, who, 1, NameSpotter.Voices(open(it))) } ?: NameSpotter.of(context, who, 1)

    private fun <T, R> each(all: List<T>, work: (T) -> R): List<R> { val pool = Executors.newFixedThreadPool(4); return all.map { pool.submit(Callable { work(it) }) }.map { it.get() }.also { pool.shutdown() } }

    /** En qué trozos salta. */
    private fun NameWatch.over(sound: List<ShortArray>, rest: Int = 25): List<Int> { val at = ArrayList<Int>(); var wait = 0; sound.forEachIndexed { i, b -> if (wait > 0) wait-- else if (hear(b)) { at.add(i); wait = rest; forget() } }; return at }

    /** Cuántas huellas saca por segundo cuando hablan de otra cosa o hay música, y lo que cuesta. */
    @Test fun gasto() {
        val v = names.first { "_toma_" in it }.substringBefore("_"); val who = SpeechPrint(context).use { taught(v, it) }; val s = NameSpotter.of(context, who, 1)
        for (kind in listOf("_neg_", "_musica_")) {
            val l = names.filter { kind in it && !it.startsWith(v) }; var work = 0; var t = 0L; var secs = 0.0; var wrong = 0
            SpeechPrint(context).use { p -> for (f in l) { val b = blocks(File(dir, f)); val w = NameWatch(p, s); val t0 = Debug.threadCpuTimeNanos(); wrong += w.over(b).size; t += Debug.threadCpuTimeNanos() - t0; work += w.work; secs += b.size * .08 } }
            log("$kind: %.0f s · %.1f huellas/s · %.1f ms/s · salta $wrong".format(secs, work / secs, t / 1e6 / secs))
        }
    }

    @Test fun loReconoce() {
        assumeTrue(names.isNotEmpty())
        // Hablando de otra cosa y con música: las huellas son las mismas para todos
        val other = each(names.filter { "_neg_" in it || "_musica_" in it }) { f -> SpeechPrint(context).use { p -> f to blocks(File(dir, f)).mapNotNull(p::feed) } }
        fun wrong(voice: String, s: NameSpotter) = other.filter { !it.first.startsWith(voice) }.sumOf { (_, l) -> var n = 0; var wait = 0; for (i in 10..l.size) if (wait > 0) wait-- else if (s.score(l.subList(i - 10, i)) > s.limit) { n++; wait = 25 }; n }
        fun hours(voice: String) = other.filter { !it.first.startsWith(voice) }.sumOf { it.second.size } * .08 / 3600
        val all = each(names.filter { "_toma_" in it }.map { it.substringBefore("_") }.distinct()) { voice ->
            SpeechPrint(context).use { print ->
                val who = taught(voice, print); val spotter = spotter(voice, who); val old = NameSpotter.of(context, VoicePrint(who.name, who.weights), 1, null); val told = java.util.TreeMap<String, MutableList<Boolean>>(); val late = ArrayList<Int>()
                for (f in names.filter { it.startsWith(voice + "_melodia_") }) {
                    val how = f.substringAfterLast("_").removeSuffix(".wav"); print.forget(); val sound = blocks(File(dir, f)); val at = NameWatch(print, spotter).over(hush + sound + hush)
                    told.getOrPut(how) { ArrayList() }.add(at.isNotEmpty())
                    print.forget(); val seen = (hush + sound + hush).mapNotNull(print::feed); told.getOrPut("$how-antes") { ArrayList() }.add((10..seen.size).any { old.score(seen.subList(it - 10, it)) > old.limit })
                    if (how == "limpio" && at.isNotEmpty()) { val db = sound.flatMap { b -> List(8) { k -> var e = 1.0; for (i in k * 160 until k * 160 + 160) e += b[i].toDouble() * b[i]; Math.log10(e) * 10 } }; late.add((at[0] - hush.size + 1) * 80 - (db.indexOfLast { it > db.max() - 24 } + 1) * 10) }
                }
                val wrong = wrong(voice, spotter); val before = wrong(voice, old)
                log("$voice tomas ${who.takes.size} listón %.1f · ".format(spotter.limit) + told.entries.joinToString { (k, l) -> "$k ${l.count { it }}/${l.size}" } + " · falsas $wrong (sin la red, $before) · salta ${late.sorted().let { "${it.first()}…${it[it.size / 2]}…${it.last()}" }} ms después del nombre")
                Triple(told, wrong / hours(voice), before / hours(voice))
            }
        }
        val sum = all.flatMap { it.first.entries }.groupBy { it.key }.mapValues { (_, l) -> l.flatMap { it.value } }; val wrong = all.map { it.second }.average()
        log("TOTAL " + sum.entries.joinToString { (k, l) -> "$k ${l.count { it }}/${l.size}" } + " · falsas %.1f por hora (sin la red, %.1f)".format(wrong, all.map { it.third }.average()))
        assertTrue(sum.getValue("limpio").let { l -> l.count { it } >= l.size * 9 / 10 }); assertTrue(wrong < 6)
    }

    /** Con la app sonando por el altavoz: lo que oye el micrófono pasa por quien le quita la música. */
    @Test fun conMusica() {
        val scenes = echo.listFiles()?.sortedBy { it.name }.orEmpty(); assumeTrue(scenes.isNotEmpty()); SoundTap.wanted = true
        val who = each(scenes.map { it.name.split("_")[1] }.distinct()) { v -> SpeechPrint(context).use { v to taught(v, it) } }.toMap()
        class Seen(val kind: String, val raw: Int, val at: List<Int>, val blocks: Int, val gain: Float, val locked: Int, val sharp: Float, val clean: Double, val name: Double, val secs: Double, val work: Int, val steady: Double, val best: Float)
        val seen = each(scenes) { f ->
            val b = open(f); val rate = b.int; val ahead = b.int; val mic = ShortArray(b.int) { b.short }; val ref = ByteBuffer.wrap(b.array(), b.position(), b.remaining()).slice().order(ByteOrder.LITTLE_ENDIAN)
            val tap = SoundTap(); tap.flush(rate, 2, C.ENCODING_PCM_16BIT); val cleaner = EchoCleaner { tap.takeIf { it.count > 0 } }; val (kind, voice) = f.name.split("_"); val step = rate * 80 / 1000 * 4
            fun play(n: Int) { val to = minOf(ref.position() + n, ref.capacity()); if (to > ref.position()) { ref.limit(to); tap.handleBuffer(ref) } }
            play(step * ahead)
            SpeechPrint(context).use { print ->
                val s = spotter(voice, who.getValue(voice)); val raw = List(mic.size / 1280) { i -> mic.copyOfRange(i * 1280, i * 1280 + 1280) }; val clean = ArrayList<ShortArray>(); var locked = -1; var c = 0L; var calm = 0L; var calms = 0; val gains = ArrayList<Float>()
                raw.forEachIndexed { i, r -> play(step); val o = r.copyOf(); val t = Debug.threadCpuTimeNanos(); val on = cleaner.locked; cleaner.clean(o); val took = Debug.threadCpuTimeNanos() - t; c += took; if (on) { calm += took; calms++ }; if (cleaner.locked && locked < 0) locked = i; if (cleaner.locked) gains.add(cleaner.gain); clean.add(o) }
                val watch = NameWatch(print, s); val t = Debug.threadCpuTimeNanos(); val hits = watch.over(clean); val n = Debug.threadCpuTimeNanos() - t; print.forget(); tap.flush(rate, 2, C.ENCODING_PCM_16BIT)
                val every = clean.mapNotNull(print::feed); val best = if (kind.startsWith("m")) (10..every.size).maxOf { s.score(every.subList(it - 10, it)) } - s.limit else 0f; print.forget()
                Seen(kind, NameWatch(print, s).over(raw).size, hits, raw.size, gains.sorted().getOrElse(gains.size / 2) { 0f }, locked, cleaner.sharp, c / 1e6, n / 1e6, raw.size * .08, watch.work, calm / 1e6 / (calms * .08).coerceAtLeast(.08), best)
            }
        }
        for ((k, l) in seen.groupBy { it.kind }) log("$k: ${l.size} · sin quitar la música ${l.count { it.raw > 0 }} (${l.sumOf { it.raw }}) · quitándola ${l.count { it.at.isNotEmpty() }} (${l.sumOf { it.at.size }}: ${l.flatMap { s -> s.at.map { it - s.blocks } }.groupingBy { it }.eachCount().toSortedMap()}) · quita %.0f dB · engancha ${l.count { it.locked >= 0 }}, a los %.1f s · claridad %.0f a %.0f · por segundo oído: limpiar %.1f ms, nombre %.1f ms, huellas %.1f · ya enganchado limpiar %.1f ms · margen %.2f".format(
            l.map { it.gain }.sorted()[l.size / 2], l.map { it.locked * .08 }.sorted()[l.size / 2], l.minOf { it.sharp }, l.maxOf { it.sharp }, l.sumOf { it.clean } / l.sumOf { it.secs }, l.sumOf { it.name } / l.sumOf { it.secs }, l.sumOf { it.work } / l.sumOf { it.secs }, l.map { it.steady }.average(), l.map { it.best }.average()))
        SoundTap.wanted = false
    }
}
