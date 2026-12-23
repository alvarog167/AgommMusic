package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Con la app en inglés, la letra traducida debajo de cada frase; en español no existe ni el botón. Traduce el traductor de Google: recibe solo el texto de la letra (ni
 * quién eres ni qué canción es). Cada canción se traduce una vez y queda guardada. Igual en el PC y en el móvil.
 */
object LyricsTranslator {
    @Volatile private var dir: File? = null
    private const val CHUNK = 1800

    /** Encendido: se queda así para las siguientes canciones. */
    var on by mutableStateOf(false)
        private set

    /** ¿Se enseña el botón, y se traduce? Solo con la app en inglés. */
    val offered: Boolean get() = Lang.en
    val active: Boolean get() = on && offered

    fun init(root: File) { dir = File(root, "translations").apply { mkdirs() }; on = File(dir, "on").exists() }

    fun turn(v: Boolean) { on = v; runCatching { File(dir, "on").let { if (v) it.createNewFile() else it.delete() } } }

    /** La letra con su traducción; la misma si ya está en [lang]; null si no se ha podido. */
    suspend fun add(id: String, lyrics: Lyrics, lang: String = "en"): Lyrics? = withContext(Dispatchers.IO) {
        val source = if (lyrics.isSynced) lyrics.synced.map { l -> (listOf(l.text) + l.backing.joinToString("") { it.text }.trim()).filter { it.isNotBlank() }.joinToString(" · ") } else lyrics.plain.lines()
        val unique = source.map { it.trim() }.filter { t -> t.any { it.isLetter() } }.distinct()
        if (unique.isEmpty()) return@withContext lyrics
        val file = dir?.let { File(it, "$id-$lang.json") }
        val known = HashMap<String, String>()
        runCatching { file?.takeIf { it.exists() }?.readText()?.let { t -> JSONObject(t).let { o -> o.keys().forEach { known[it] = o.getString(it) } } } }
        val missing = unique.filter { it !in known }
        if (missing.isNotEmpty()) {
            for (part in chunks(missing)) {
                val out = runCatching { ask(part, lang) }.getOrNull() ?: return@withContext null
                part.forEachIndexed { i, t -> known[t] = out[i] }
            }
            runCatching { file?.writeText(JSONObject(known as Map<*, *>).toString()) }
        }
        fun of(t: String) = known[t.trim()].orEmpty().takeIf { !same(it, t) }.orEmpty()
        if (lyrics.isSynced) lyrics.copy(synced = lyrics.synced.mapIndexed { i, l -> l.copy(alt = of(source[i])) })
        else lyrics.copy(plain = source.joinToString("\n") { t -> of(t).let { if (it.isEmpty()) t else "$t\n$it\n" } })
    }

    private fun key(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    private fun same(a: String, b: String) = key(a) == key(b)

    fun chunks(lines: List<String>): List<List<String>> {
        val out = ArrayList<MutableList<String>>(); var size = 0
        for (l in lines) {
            if (out.isEmpty() || size + l.length > CHUNK) { out += ArrayList<String>(); size = 0 }
            out.last() += l; size += l.length + 1
        }
        return out
    }

    private fun ask(lines: List<String>, lang: String): List<String> {
        val c = URL("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$lang&dt=t").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8_000; c.readTimeout = 12_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0")
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded;charset=utf-8")
        c.outputStream.use { it.write(("q=" + URLEncoder.encode(lines.joinToString("\n"), "UTF-8")).toByteArray()) }
        check(c.responseCode == 200) { "traductor: ${c.responseCode}" }
        return read(c.inputStream.bufferedReader().readText(), lines)
    }

    /** La respuesta viene en trozos; juntos tienen los mismos renglones que se mandaron. */
    fun read(body: String, lines: List<String>): List<String> {
        val a = JSONArray(body)
        val parts = a.getJSONArray(0)
        val text = (0 until parts.length()).joinToString("") { parts.getJSONArray(it).optString(0).takeIf { t -> t != "null" }.orEmpty() }
        val out = text.trimEnd('\n').split("\n").map { it.trim() }
        check(out.size == lines.size) { "renglones: ${out.size} de ${lines.size}" }
        return out
    }
}
