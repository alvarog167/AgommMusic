package com.agomm.music

import com.sun.jna.Function
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.LongByReference
import com.sun.jna.ptr.PointerByReference
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.Channels

/**
 * El descodificador de Windows (Media Foundation), para leer fotogramas y muestras de audio uno a
 * uno. El de JavaFX se queda a veces congelado con los vídeos de YouTube y no hay forma de evitarlo.
 */
internal object MediaFoundation {
    @Suppress("FunctionName")
    private interface Plat : Library {
        fun MFStartup(version: Int, flags: Int): Int
        fun MFCreateMediaType(out: PointerByReference): Int
        fun MFCreateMFByteStreamOnStream(stream: Pointer, out: PointerByReference): Int
    }
    @Suppress("FunctionName")
    private interface ReadWrite : Library {
        fun MFCreateSourceReaderFromURL(url: WString, attributes: Pointer?, out: PointerByReference): Int
        fun MFCreateSourceReaderFromByteStream(stream: Pointer, attributes: Pointer?, out: PointerByReference): Int
    }
    @Suppress("FunctionName")
    private interface Ole : Library { fun CoInitializeEx(reserved: Pointer?, mode: Int): Int; fun CoUninitialize() }
    @Suppress("FunctionName")
    private interface Shell : Library { fun SHCreateMemStream(data: ByteArray, size: Int): Pointer? }

    private val plat by lazy { Native.load("mfplat", Plat::class.java).also { ok(it.MFStartup(0x00020070, 1)) } }
    private val readWrite by lazy { Native.load("mfreadwrite", ReadWrite::class.java) }
    private val ole by lazy { Native.load("ole32", Ole::class.java) }
    private val shell by lazy { Native.load("shlwapi", Shell::class.java) }

    /** Lo que use Media Foundation en un hilo va dentro de aquí. */
    fun <T> session(block: () -> T): T {
        val com = ole.CoInitializeEx(null, 0) >= 0
        try { return block() } finally { if (com) ole.CoUninitialize() }
    }

    /** Llama al método número [slot] de un objeto COM. */
    private fun Pointer.com(slot: Int, vararg args: Any?): Int =
        Function.getFunction(getPointer(0).getPointer(slot * Native.POINTER_SIZE.toLong()), Function.ALT_CONVENTION).invokeInt(arrayOf(this, *args))
    private fun Pointer.release() { com(2) }
    private fun ok(hr: Int) { if (hr < 0) throw IOException("Media Foundation: 0x" + Integer.toHexString(hr)) }

    private val guids = ArrayList<GUID>() // Java no debe llevárselos: Windows recibe su dirección
    private fun guid(s: String) = GUID("{$s}").apply { write() }.also { guids += it }.pointer
    private val MAJOR = guid("48eba18e-f8c9-4687-bf11-0a74c9f96a8f")
    private val SUBTYPE = guid("f7e34c9a-42e8-4714-b74b-cb29d72c35e5")
    private val AUDIO = guid("73647561-0000-0010-8000-00AA00389B71")
    private val VIDEO = guid("73646976-0000-0010-8000-00AA00389B71")
    private val PCM = guid("00000001-0000-0010-8000-00AA00389B71")
    private val NV12 = guid("3231564E-0000-0010-8000-00AA00389B71")
    private val BITS = guid("f2deb57f-40fa-4764-aa33-ed4f2d1ff669")
    private val CHANNELS = guid("37e48bf5-645e-4c5b-89de-ada9e29b696a")
    private val RATE = guid("5faeeae7-0290-4c31-9e8a-c534f68d9dba")
    private val FRAME_SIZE = guid("1652c33d-d6b2-4012-b834-72030849a37d")
    private val APERTURE = guid("d7388766-18fe-48c6-a177-ee894867c8c4")
    private val NULL_GUID = guid("00000000-0000-0000-0000-000000000000")
    private const val FIRST_AUDIO = 0xFFFFFFFD.toInt()
    private const val FIRST_VIDEO = 0xFFFFFFFC.toInt()

    /**
     * MP4 fragmentado (como los da YouTube) → MP4 normal, en memoria: Windows abre algunos de los
     * fragmentados, pero otros los da por vacíos.
     */
    fun plain(data: ByteArray): ByteArray {
        val movie = org.mp4parser.muxer.container.mp4.MovieCreator.build(Channels.newChannel(data.inputStream()), object : org.mp4parser.muxer.RandomAccessSource {
            override fun get(offset: Long, size: Long): ByteBuffer = ByteBuffer.wrap(data, offset.toInt(), size.toInt()).slice()
            override fun close() {}
        }, "agomm")
        val out = java.io.ByteArrayOutputStream(data.size + 8192)
        org.mp4parser.muxer.builder.DefaultMp4Builder().build(movie).writeContainer(Channels.newChannel(out))
        return out.toByteArray()
    }

    fun audio(mp4: ByteArray) = Reader(open(mp4), FIRST_AUDIO)
    /** La imagen en NV12: el brillo de cada punto y, detrás, el color de cada cuadro de 2 × 2. */
    fun video(mp4: ByteArray) = Reader(open(mp4), FIRST_VIDEO)
    fun video(file: File): Reader {
        val ref = PointerByReference()
        plat
        ok(readWrite.MFCreateSourceReaderFromURL(WString(file.absolutePath), null, ref))
        return Reader(ref.value, FIRST_VIDEO)
    }

    private fun open(mp4: ByteArray): Pointer {
        val stream = shell.SHCreateMemStream(mp4, mp4.size) ?: throw IOException(tr("sin memoria para el vídeo"))
        val ref = PointerByReference()
        try {
            ok(plat.MFCreateMFByteStreamOnStream(stream, ref))
            val bytes = ref.value
            try { ok(readWrite.MFCreateSourceReaderFromByteStream(bytes, null, ref)) } finally { bytes.release() }
            return ref.value
        } finally { stream.release() }
    }

    class Reader internal constructor(private val reader: Pointer, private val stream: Int) : Closeable {
        var channels = 0; private set
        var rate = 0; private set
        /** Tamaño con el que descodifica (múltiplo de 16: puede sobrar algo por abajo o por la derecha). */
        var width = 0; private set
        var height = 0; private set
        /** Lo que hay que enseñar de eso; lo demás es relleno (verde). */
        var left = 0; private set
        var top = 0; private set
        var shownWidth = 0; private set
        var shownHeight = 0; private set

        private val ref = PointerByReference()
        private val flags = IntByReference(); private val time = LongByReference()
        private val actual = IntByReference(); private val length = IntByReference()
        private var closed = false

        init {
            try {
                ok(plat.MFCreateMediaType(ref))
                val wanted = ref.value
                try {
                    val sound = stream == FIRST_AUDIO
                    ok(wanted.com(24, MAJOR, if (sound) AUDIO else VIDEO)) // SetGUID
                    ok(wanted.com(24, SUBTYPE, if (sound) PCM else NV12))
                    if (sound) ok(wanted.com(21, BITS, 16)) // SetUINT32
                    ok(reader.com(7, stream, null, wanted)) // SetCurrentMediaType
                } finally { wanted.release() }
                format()
            } catch (e: Throwable) { close(); throw e }
        }

        private fun format() {
            ok(reader.com(6, stream, ref)) // GetCurrentMediaType
            val type = ref.value
            try {
                if (stream == FIRST_AUDIO) {
                    ok(type.com(7, CHANNELS, length)); channels = length.value // GetUINT32
                    ok(type.com(7, RATE, length)); rate = length.value
                } else {
                    val size = LongByReference()
                    ok(type.com(8, FRAME_SIZE, size)) // GetUINT64
                    width = (size.value ushr 32).toInt(); height = size.value.toInt()
                    crop(type)
                }
            } finally { type.release() }
        }

        /** Qué parte de la imagen se ve: lo dice el descodificador o, si no, la medida que trae el propio vídeo. */
        private fun crop(type: Pointer) {
            left = 0; top = 0; shownWidth = width; shownHeight = height
            val area = Memory(16) // MFVideoArea: desde dónde (parte entera en 2 y 6) y qué tamaño
            if (type.com(15, APERTURE, area, 16, length) >= 0) { // GetBlob
                left = area.getShort(2).toInt(); top = area.getShort(6).toInt(); shownWidth = area.getInt(8); shownHeight = area.getInt(12)
            } else if (reader.com(5, stream, 0, ref) >= 0) { // GetNativeMediaType
                val native = ref.value
                try { val size = LongByReference(); if (native.com(8, FRAME_SIZE, size) >= 0) { shownWidth = (size.value ushr 32).toInt(); shownHeight = size.value.toInt() } } finally { native.release() }
            }
            // Medidas imposibles: se enseña todo. El color va de dos en dos puntos
            if (left < 0 || top < 0 || shownWidth !in 2..width - left || shownHeight !in 2..height - top) { left = 0; top = 0; shownWidth = width; shownHeight = height }
            left = left and 1.inv(); top = top and 1.inv()
        }

        /** Salta a [seconds] (al fotograma completo anterior). */
        fun seek(seconds: Double) {
            val at = Memory(24).apply { clear(); setShort(0, 20); setLong(8, (seconds * 1e7).toLong()) } // PROPVARIANT VT_I8
            ok(reader.com(8, NULL_GUID, at)) // SetCurrentPosition
        }

        /**
         * Lo siguiente: su segundo y, si [wanted] dice que interesa, sus datos en [use] (solo valen
         * dentro). Devuelve null al acabar.
         */
        fun next(wanted: (Double) -> Boolean = { true }, use: (Double, Pointer, Int) -> Unit): Double? {
            while (true) {
                check(!closed)
                ref.value = null
                ok(reader.com(9, stream, 0, actual, flags, time, ref)) // ReadSample
                val sample = ref.value
                if (flags.value and 1 != 0) { sample?.release(); throw IOException(tr("Media Foundation: vídeo o audio dañado")) }
                if (sample != null) try {
                    if (flags.value and 0x20 != 0) format() // ha cambiado de tamaño
                    val at = time.value / 1e7
                    if (wanted(at)) {
                        ok(sample.com(41, ref)) // ConvertToContiguousBuffer
                        val buffer = ref.value
                        try {
                            ok(buffer.com(3, ref, null, length)) // Lock
                            try { use(at, ref.value, length.value) } finally { buffer.com(4) }
                        } finally { buffer.release() }
                    }
                    return at
                } finally { sample.release() }
                if (flags.value and 2 != 0) return null
            }
        }

        override fun close() { if (!closed) { closed = true; reader.release() } }
    }
}
