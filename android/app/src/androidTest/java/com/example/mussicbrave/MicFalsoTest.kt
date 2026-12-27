package com.example.mussicbrave

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.Mic
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Para mirar el asistente a mano sin micrófono: abre la app y le hace oír los sonidos que se vayan pidiendo en
 * /data/local/tmp/voz/di.txt (un nombre por línea; «fin» para acabar). Sin ese archivo, se salta.
 */
@RunWith(AndroidJUnit4::class)
class MicFalsoTest {
    @Test fun abierto() {
        val orders = File("/data/local/tmp/voz/di.txt"); assumeTrue(orders.exists())
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val queue = java.util.concurrent.ConcurrentLinkedQueue<ShortArray>(); val r = java.util.Random(3)
        Mic.tape = { block -> Thread.sleep(80); val b = queue.poll(); for (i in block.indices) block[i] = b?.get(i) ?: (r.nextGaussian() * 25).toInt().toShort(); true }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        var done = 0; val end = System.currentTimeMillis() + 20 * 60_000
        while (System.currentTimeMillis() < end) {
            val lines = runCatching { orders.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
            if (lines.lastOrNull() == "fin") break
            while (done < lines.size) {
                val b = ByteBuffer.wrap(File("/data/local/tmp/voz/in/${lines[done++]}.wav").readBytes()).order(ByteOrder.LITTLE_ENDIAN)
                repeat((b.capacity() - 44) / 2560) { i -> queue.add(ShortArray(1280) { b.getShort(44 + i * 2560 + it * 2) }) }
                repeat(6) { queue.add(ShortArray(1280) { (r.nextGaussian() * 25).toInt().toShort() }) }
            }
            Thread.sleep(200)
        }
        Mic.tape = null
    }
}
