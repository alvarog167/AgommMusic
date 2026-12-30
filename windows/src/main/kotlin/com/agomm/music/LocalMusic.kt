package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * La música que ya está en este PC como archivos, en la carpeta que se elija. Suena como cualquier canción, pero solo existe
 * aquí: no se puede guardar en tus listas ni en Me gusta, que van a tus otros aparatos, ni cuenta en tu resumen. Los archivos
 * solo se leen: nunca se cambian ni se borran.
 */
object LocalMusic {
    private const val MARK = "local-pc-"
    private val prefs = java.util.prefs.Preferences.userRoot().node("agommmusic")
    /** Lo que sabe tocar el reproductor de Windows. */
    private val kinds = setOf("mp3", "m4a", "wav", "aif", "aiff")
    private const val MOST = 20_000

    // El móvil marca las suyas con «local-»: ninguna de las dos suena en otro aparato
    fun isOne(id: String?) = id != null && id.startsWith("local-")

    var folder: File? by mutableStateOf(prefs.get("local_folder", "").takeIf { it.isNotEmpty() }?.let(::File))
        private set
    /** Las que hay, por carpetas y por nombre; null = sin mirar aún. */
    var songs by mutableStateOf<List<Song>?>(null)
        private set
    @Volatile private var files = emptyMap<String, File>()

    private val index get() = File(AppDirs.data, "local.json")
    private val covers get() = File(AppDirs.base, "local_covers")

    fun file(id: String): File? = files[id]?.takeIf { it.exists() }
    /** Un archivo tuyo (todo lo que no ha creado la aplicación): no se toca. */
    fun owns(f: File) = !f.path.startsWith(AppDirs.base.path + File.separator) && !Downloads.made(f)

    fun choose(f: File?) {
        folder = f; songs = null; files = emptyMap()
        if (f == null) { prefs.remove("local_folder"); index.delete(); covers.deleteRecursively() } else prefs.put("local_folder", f.path)
    }

    /** Mira qué hay en la carpeta. Lo que ya se conocía y no ha cambiado no se vuelve a leer. Fuera del hilo principal. */
    @Synchronized fun load(): List<Song> {
        val dir = folder ?: return emptyList()
        val old = runCatching { JSONObject(index.readText()) }.getOrDefault(JSONObject())
        if (songs == null && old.length() > 0) publish(old) // lo de la última vez, mientras se mira
        val now = JSONObject()
        dir.walkTopDown().maxDepth(12).onEnter { !it.isHidden || it == dir }.filter { it.isFile && it.extension.lowercase() in kinds && !it.isHidden && !Downloads.made(it) }.take(MOST).forEach { f ->
            val stamp = "${f.lastModified()}-${f.length()}"
            now.put(f.path, old.optJSONObject(f.path)?.takeIf { it.optString("s") == stamp } ?: read(f).put("s", stamp))
        }
        if (folder != dir) return emptyList() // se ha elegido otra mientras tanto
        if (!now.similar(old)) runCatching { index.writeText(now.toString()) }
        return publish(now)
    }

    private fun publish(o: JSONObject): List<Song> {
        val found = o.keySet().sortedWith(String.CASE_INSENSITIVE_ORDER).map { path -> val e = o.getJSONObject(path); Song(MARK + sha(path.toByteArray()), e.optString("t"), e.optString("a"), e.optString("c")) to File(path) }
        files = found.associate { (s, f) -> s.id to f }
        val list = found.map { it.first }
        if (list != songs) songs = list
        return list
    }

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).take(8).joinToString("") { "%02x".format(it) }

    private fun read(f: File): JSONObject {
        val t = runCatching { Tags.of(f) }.getOrNull()
        val (title, artist) = names(t?.title?.ifBlank { null } ?: f.nameWithoutExtension, t?.artist.orEmpty())
        val cover = t?.cover?.let { b -> runCatching { File(covers.apply { mkdirs() }, sha(b) + ".jpg").also { if (!it.exists()) it.writeBytes(b) }.toURI().toString() }.getOrNull() }
        return JSONObject().put("t", title).put("a", artist).put("c", cover.orEmpty())
    }

    /** Muchos archivos no dicen quién canta y lo llevan en el nombre: «Artista - Canción». */
    internal fun names(title: String, artist: String): Pair<String, String> {
        val t = title.replace('_', ' ').trim(); val known = artist.trim().takeUnless { it.isEmpty() || it.equals("<unknown>", true) }
        if (known != null) return t to known
        val clean = t.replace(Regex("""^\d{1,3}\s*[.\-)]\s+"""), "")
        val cut = clean.indexOf(" - ")
        return if (cut > 0 && cut < clean.length - 3) clean.substring(cut + 3).trim() to clean.substring(0, cut).trim() else clean to tr("Artista desconocido")
    }

    /** El título, quién canta y la portada que lleva dentro un archivo: MP3 (ID3v2) y M4A. */
    internal class Tags(val title: String?, val artist: String?, val cover: ByteArray?) {
        companion object {
            private const val BIG = 12_000_000

            fun of(f: File): Tags? = RandomAccessFile(f, "r").use { r ->
                val head = ByteArray(12).also { if (r.length() < 12) return null; r.readFully(it) }
                if (String(head, 0, 3, Charsets.ISO_8859_1) == "ID3") id3(r, head) else if (String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp") m4a(r) else null
            }

            private fun num(b: ByteArray, at: Int, n: Int, bits: Int = 8) = (0 until n).fold(0) { x, i -> (x shl bits) or (b[at + i].toInt() and 0xFF) }
            private fun image(b: ByteArray) = b.takeIf { it.size in 100..BIG && (it[0] == 0xFF.toByte() && it[1] == 0xD8.toByte() || it[0] == 0x89.toByte() && it[1] == 'P'.code.toByte()) }

            private fun id3(r: RandomAccessFile, head: ByteArray): Tags? {
                val v = head[3].toInt(); val size = num(head, 6, 4, 7)
                if (v !in 2..4 || size !in 1..BIG || size > r.length()) return null
                val b = ByteArray(size).also { r.seek(10); r.readFully(it) }
                var at = if (v > 2 && head[5].toInt() and 0x40 != 0) (if (v == 4) num(b, 0, 4, 7) else num(b, 0, 4) + 4) else 0
                var title: String? = null; var artist: String? = null; var cover: ByteArray? = null
                val h = if (v == 2) 6 else 10
                while (at >= 0 && at + h < size && b[at] != 0.toByte()) {
                    val id = String(b, at, if (v == 2) 3 else 4, Charsets.ISO_8859_1)
                    val n = if (v == 2) num(b, at + 3, 3) else num(b, at + 4, 4, if (v == 4) 7 else 8)
                    if (n <= 0 || n > size - at - h) break
                    val x = b.copyOfRange(at + h, at + h + n)
                    when (id) { "TIT2", "TT2" -> title = text(x); "TPE1", "TP1" -> artist = text(x); "APIC", "PIC" -> if (cover == null) cover = picture(x) }
                    at += h + n
                }
                return Tags(title, artist, cover)
            }

            private fun text(x: ByteArray): String {
                val set = when (x[0].toInt()) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
                return String(x, 1, x.size - 1, set).trim('\u0000', ' ', '\uFEFF').replace("\u0000", ", ") // varios artistas van separados por un cero
            }

            /** Delante de la imagen van su tipo y su nombre, que no hacen falta: empieza donde empieza un JPG o un PNG. */
            private fun picture(x: ByteArray): ByteArray? {
                val at = (1 until minOf(x.size - 3, 400)).firstOrNull { x[it] == 0xFF.toByte() && x[it + 1] == 0xD8.toByte() && x[it + 2] == 0xFF.toByte() || x[it] == 0x89.toByte() && x[it + 1] == 'P'.code.toByte() && x[it + 2] == 'N'.code.toByte() }
                return at?.let { image(x.copyOfRange(it, x.size)) }
            }

            /** Las cajas de un M4A: moov, udta, meta, ilst y, dentro, cada dato. */
            private fun m4a(r: RandomAccessFile): Tags? {
                var from = 0L; var to = r.length(); val h = ByteArray(8)
                fun find(name: String): Boolean {
                    var at = from
                    while (at + 8 <= to) {
                        r.seek(at); r.readFully(h)
                        val n = num(h, 0, 4).toLong() and 0xFFFFFFFFL; val real = if (n == 1L) r.readLong() else if (n == 0L) to - at else n
                        if (real < 8 || real > to - at) return false
                        if (String(h, 4, 4, Charsets.ISO_8859_1) == name) { to = at + real; from = at + (if (n == 1L) 16 else 8) + if (name == "meta") 4 else 0; return true }
                        at += real
                    }
                    return false
                }
                if (listOf("moov", "udta", "meta", "ilst").any { !find(it) }) return null
                fun data(name: String): ByteArray? { val (a, z) = from to to; val ok = find(name) && find("data"); val b = if (ok && to - from - 8 in 1..BIG) ByteArray((to - from - 8).toInt()).also { r.seek(from + 8); r.readFully(it) } else null; from = a; to = z; return b }
                return Tags(data("©nam")?.let { String(it) }, data("©ART")?.let { String(it) }, data("covr")?.let(::image))
            }
        }
    }
}
