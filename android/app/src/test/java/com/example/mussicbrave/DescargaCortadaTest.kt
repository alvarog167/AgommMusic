package com.example.mussicbrave

import com.example.mussicbrave.playback.DownloadFiles
import com.example.mussicbrave.playback.StreamResolver
import org.junit.Assert.assertEquals
import org.junit.Test

/** Reconocer las descargas con dos audios mezclados (hasta la 3.14 se paraban al minuto), y que los dos caminos elijan el mismo audio. */
class DescargaCortadaTest {
    private val webm = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
    private val m4a = byteArrayOf(0, 0, 0, 24) + "ftypdash".toByteArray()
    private val ogg = "OggS".toByteArray()
    private fun noise(n: Int, seed: Int) = java.util.Random(seed.toLong()).let { r -> ByteArray(n) { (r.nextInt(255) + 1).toByte() } }
    /** Un trozo de M4A: su número y lo que suena. */
    private fun piece(n: Int) = byteArrayOf(0, 0, 0, 100) + "moof".toByteArray() + byteArrayOf(0, 0, 0, 16) + "mfhd".toByteArray() + ByteArray(4) + byteArrayOf(0, 0, 0, n.toByte()) + noise(3000, n)
    private fun cut(vararg parts: ByteArray) = DownloadFiles.cut(parts.reduce { a, b -> a + b }.inputStream())

    @Test fun webmEntero() = assertEquals(false, cut(webm, noise(1_500_000, 1)))
    @Test fun webmConTrozosDeM4a() = assertEquals(true, cut(webm, noise(1_048_572, 1), noise(700, 2), piece(7), piece(8)))
    @Test fun m4aEntero() = assertEquals(false, cut(m4a, *Array(30) { piece(it + 1) }))
    @Test fun m4aDeDosCalidades() = assertEquals(true, cut(m4a, *Array(17) { piece(it + 1) }, noise(900, 3), piece(7), piece(8)))
    @Test fun oggDudosoSoloSiPesaUnMega() {
        assertEquals(null, cut(ogg, noise(1_114_637, 1))); assertEquals(false, cut(ogg, noise(3_214_452, 1))); assertEquals(false, cut(ogg, noise(400_000, 1)))
    }
    @Test fun vacio() = assertEquals(false, cut(ByteArray(0)))

    @Test fun laCalidadElegida() {
        val old = StreamResolver.quality
        fun best() = StreamResolver.RATES.entries.minByOrNull { StreamResolver.farFrom(it.value) }!!.key
        try {
            StreamResolver.quality = 0; assertEquals(139, best()); StreamResolver.quality = 1; assertEquals(140, best())
            StreamResolver.quality = 2; assertEquals(141, best()); assertEquals(251, listOf(139, 140, 249, 250, 251).minByOrNull { StreamResolver.farFrom(StreamResolver.RATES.getValue(it)) })
        } finally { StreamResolver.quality = old }
    }
}
