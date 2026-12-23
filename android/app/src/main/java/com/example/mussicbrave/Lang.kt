package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * El idioma de la app: español o inglés. Si no se elige, el del aparato (español también para el catalán, el gallego
 * y el euskera; inglés para los demás). Igual en el PC y en el móvil.
 *
 * Los textos se escriben en español en el código, dentro de `tr("…")`, y el inglés sale de `en.json`, que se hace en
 * AgommRelease/idiomas (`node idiomas.js faltan` dice los que quedan por traducir).
 */
object Lang {
    @Volatile private var file: File? = null
    /** "es", "en" o "" (el del aparato). */
    var chosen by mutableStateOf("")
        private set
    private val spanish = setOf("es", "ca", "gl", "eu")
    val en: Boolean get() = when (chosen) { "en" -> true; "es" -> false; else -> Locale.getDefault().language !in spanish }
    /** Para escribir fechas y cantidades. */
    val locale: Locale get() = if (en) Locale.ENGLISH else Locale.forLanguageTag("es-ES")

    fun init(root: File) { file = File(root, "lang"); chosen = runCatching { file!!.readText().trim() }.getOrDefault("") }
    fun choose(v: String) { chosen = v; runCatching { file?.writeText(v) } }

    private val words: Map<String, String> by lazy {
        runCatching {
            val o = JSONObject(Lang::class.java.getResourceAsStream("/en.json")!!.use { it.readBytes().decodeToString() })
            HashMap<String, String>(o.length() * 2).apply { for (k in o.keys()) put(k, o.getString(k)) }
        }.getOrDefault(emptyMap())
    }
    /** La traducción, con los espacios de los lados tal cual; si no está, el español. */
    internal fun english(s: String): String {
        words[s]?.let { return it }
        val t = s.trim()
        val e = words[t] ?: return s
        val i = s.indexOf(t)
        return s.substring(0, i) + e + s.substring(i + t.length)
    }

    /** La inicial de un día de la semana (L M X J V S D). */
    fun day(d: String) = if (!en) d else when (d) { "L" -> "M"; "M" -> "T"; "X" -> "W"; "J" -> "T"; "V" -> "F"; else -> "S" }
}

private val gap = Regex("\\{(\\d+)\\}")

/** El texto en el idioma de la app; `{0}`, `{1}`… son los huecos que se rellenan con [args]. */
fun tr(s: String, vararg args: Any?): String {
    val t = if (Lang.en) Lang.english(s) else s
    return if (args.isEmpty()) t else gap.replace(t) { m -> args.getOrNull(m.groupValues[1].toInt())?.toString() ?: "" }
}

/** Un texto que se guarda en español y se traduce al enseñarlo, con `tr(…)`. */
fun es(s: String) = s
