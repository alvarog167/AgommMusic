import com.agomm.music.*
import java.io.File
import java.nio.*

/** El audio de un archivo, izquierda y derecha a un cuarto de la frecuencia, en crudo (float). args: "entrada|salida" */
fun main(args: Array<String>) {
    val (from, to) = args[0].split('|')
    val out = java.io.ByteArrayOutputStream(); val b = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN); var l = 0f; var r = 0f; var k = 0
    MediaFoundation.session { MediaFoundation.audio(MediaFoundation.plain(File(from).readBytes())).use { a -> println("${a.rate} ${a.channels}")
        while (a.next { _, d, size -> val s = d.getByteBuffer(0, size.toLong()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); var i = 0
            while (i + a.channels <= size / 2) { l += s.get(i); r += s.get(i + a.channels - 1); i += a.channels; if (++k == 4) { b.clear(); b.putFloat(l / 131072f).putFloat(r / 131072f); out.write(b.array()); l = 0f; r = 0f; k = 0 } } } != null) Unit } }
    File(to).writeBytes(out.toByteArray())
}
