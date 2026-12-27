package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.NameSpotter
import com.example.mussicbrave.playback.NameWatch
import com.example.mussicbrave.playback.SpeechPrint
import com.example.mussicbrave.playback.Teacher
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** El nombre del asistente, con voces de prueba en /data/local/tmp/voz/in (si no están, se salta): se le enseña y se le habla, como con el micrófono. */
@RunWith(AndroidJUnit4::class)
class NombreTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dir = File("/data/local/tmp/voz/in")
    private fun log(t: String) { android.util.Log.e("Volcado", t) }
    private fun blocks(f: File): List<ShortArray> { val b = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN); return List((b.capacity() - 44) / 2560) { i -> ShortArray(1280) { b.getShort(44 + i * 2560 + it * 2) } } }

    @Test fun loReconoce() {
        val all = dir.list()?.filter { it.endsWith(".wav") }?.sorted().orEmpty(); assumeTrue(all.isNotEmpty())
        val print = SpeechPrint(context); val hush = List(14) { ShortArray(1280) { ((it * 7919) % 41 - 20).toShort() } }
        var right = 0; var asked = 0; var wrong = 0
        // Hablando de otra cosa y con música
        val other = all.filter { "_neg_" in it || "_musica_" in it }; val heard = other.map { f -> print.forget(); blocks(File(dir, f)).mapNotNull(print::feed) }; val hours = heard.sumOf { it.size } * .08 / 3600
        for (voice in all.filter { "_toma_" in it }.map { it.substringBefore("_") }.distinct()) {
            val phrases = Teacher.Phrases(); val takes = ArrayList<Array<FloatArray>>()
            for (f in all.filter { it.startsWith(voice + "_toma_") }) for (b in blocks(File(dir, f)) + hush) phrases.feed(b)?.let { NameSpotter.learn(it, print) }?.let(takes::add)
            val alike = takes.map { t -> takes.count { it !== t && NameSpotter.same(context, t, it) } }
            val t0 = System.nanoTime(); val w = NameSpotter.teach(context, takes); val ms = (System.nanoTime() - t0) / 1_000_000
            fun hits(f: String): Int { print.forget(); val watch = NameWatch(print, NameSpotter(w, 7f)); var n = 0; var rest = 0; for (b in hush + blocks(File(dir, f)) + hush) { if (rest > 0) rest-- else if (watch.hear(b)) { n++; rest = 25 } }; return n }
            val told = HashMap<String, MutableList<Int>>()
            for (f in all.filter { it.startsWith(voice + "_melodia_") }) told.getOrPut(f.substringAfterLast("_").removeSuffix(".wav")) { ArrayList() }.add(hits(f))
            var no = 0; for (l in heard) { val s = NameSpotter(w, 7f); var rest = 0; for (p in l) if (s.hear(p) && rest <= 0) { no++; rest = 25 } else rest-- }
            wrong += no; told["limpio"]!!.let { l -> right += l.count { it > 0 }; asked += l.size }
            log("$voice tomas ${takes.size} parecidas $alike · aprender $ms ms · " + told.entries.sortedBy { it.key }.joinToString { (k, l) -> "$k ${l.count { it > 0 }}/${l.size}" } + " · falsas $no")
        }
        log("en silencio $right/$asked · falsas ${"%.1f".format(wrong / hours / 11)} por hora")
        assertTrue(right >= asked * 9 / 10); assertTrue(wrong / hours / 11 < 6)
    }
}
