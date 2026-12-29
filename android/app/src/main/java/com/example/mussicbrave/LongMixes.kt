package com.example.mussicbrave

import org.json.JSONObject
import java.io.File

/**
 * Los mixes y las sesiones largas siguen por donde ibas, como los episodios. Solo en este aparato y solo los últimos: una
 * canción normal empieza siempre desde el principio.
 */
object LongMixes {
    const val LONG = 20 * 60_000L
    private const val EDGE = 60_000L // el primer minuto y el último no cuentan
    private const val MOST = 60

    private val at = LinkedHashMap<String, Long>()
    private var file: File? = null

    @Synchronized
    fun init(f: File) {
        if (file != null) return
        file = f
        runCatching { JSONObject(f.readText()) }.getOrNull()?.let { o -> o.keys().asSequence().sortedBy { o.getJSONArray(it).getLong(1) }.forEach { at[it] = o.getJSONArray(it).getLong(0) } }
    }

    @Synchronized
    fun tell(id: String, position: Long, length: Long, ended: Boolean = false) {
        if (length < LONG || !ended && position < 1000) return // corta, o acaba de cargar y aún no ha saltado a su sitio
        val old = at.remove(id)
        if (!ended && position in EDGE..length - EDGE) at[id] = position else if (old == null) return
        while (at.size > MOST) at.remove(at.keys.first())
        save()
    }

    /** Desde dónde seguir (unos segundos antes, para coger el hilo); 0 = desde el principio. */
    @Synchronized
    fun resumeAt(id: String): Long = at[id]?.let { it - 3000 } ?: 0

    @Synchronized
    fun clear() { at.clear(); save() }

    private fun save() {
        val f = file ?: return
        runCatching {
            val o = JSONObject(); at.entries.forEachIndexed { i, (id, ms) -> o.put(id, org.json.JSONArray().put(ms).put(i)) }
            val tmp = File(f.path + ".tmp"); tmp.writeText(o.toString())
            if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
        }
    }
}
