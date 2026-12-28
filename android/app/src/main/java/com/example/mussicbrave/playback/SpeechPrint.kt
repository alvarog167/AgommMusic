package com.example.mussicbrave.playback

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Convierte lo que se oye en huellas: cada 80 ms, [SIZE] números que dicen qué se está diciendo, da igual quién y con qué
 * ruido de fondo. Todo en el móvil. Los modelos son libres: «speech_embedding» de Google (Apache 2.0), en la versión de
 * openWakeWord.
 */
class SpeechPrint(context: Context) : AutoCloseable {
    private val mel = load(context, "melspectrogram")
    private val print = load(context, "embedding_model")
    private val sound = floats(BEFORE + BLOCK)
    private val bands = floats(8 * MEL)
    private val picture = floats(FRAMES * MEL)
    private val out = floats(SIZE)
    private val tail = ShortArray(BEFORE)
    private val seen = FloatArray(LONG * MEL)
    private var ready = 0

    init { mel.resizeInput(0, intArrayOf(1, BEFORE + BLOCK)); mel.allocateTensors() }

    /** [block]: 80 ms de sonido a 16 kHz. null hasta que hay bastante para la primera huella. */
    fun feed(block: ShortArray): FloatArray? { hear(block); return print() }

    /** Apunta 80 ms de sonido. La huella es lo que más cuesta: se pide aparte, cuando hace falta. */
    fun hear(block: ShortArray) {
        sound.rewind()
        for (s in tail) sound.putFloat(s.toFloat())
        for (s in block) sound.putFloat(s.toFloat())
        System.arraycopy(block, BLOCK - BEFORE, tail, 0, BEFORE)
        sound.rewind(); bands.rewind(); mel.run(sound, bands); bands.rewind()
        System.arraycopy(seen, 8 * MEL, seen, 0, (LONG - 8) * MEL)
        for (i in 0 until 8 * MEL) seen[(LONG - 8) * MEL + i] = bands.float / 10 + 2
        if (ready < LONG) ready += 8
    }

    /** La huella de hace [ago] trozos, hasta [BACK]. null: no hay bastante sonido. */
    fun print(ago: Int = 0): FloatArray? {
        val to = LONG - 8 * ago
        if (ready - 8 * ago < FRAMES) return null
        picture.rewind(); for (i in (to - FRAMES) * MEL until to * MEL) picture.putFloat(seen[i])
        picture.rewind(); out.rewind(); print.run(picture, out); out.rewind()
        return FloatArray(SIZE) { out.float }
    }

    fun forget() { ready = 0; tail.fill(0) }

    override fun close() { mel.close(); print.close() }

    companion object {
        const val RATE = 16000
        const val BLOCK = 1280
        const val SIZE = 96
        private const val BEFORE = 480
        private const val MEL = 32
        private const val FRAMES = 76
        const val BACK = 13
        private const val LONG = FRAMES + 8 * BACK
        private fun floats(n: Int): ByteBuffer = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        private fun load(c: Context, name: String) = Interpreter(c.assets.open("voz/$name.tflite").use { it.readBytes() }.let { b -> ByteBuffer.allocateDirect(b.size).order(ByteOrder.nativeOrder()).put(b).also { it.rewind() } }, Interpreter.Options().setNumThreads(1))
    }
}
