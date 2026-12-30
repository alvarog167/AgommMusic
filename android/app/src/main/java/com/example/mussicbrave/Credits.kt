package com.example.mussicbrave

import org.json.JSONArray
import org.json.JSONObject

/** Quién hizo una canción (quién la canta, la escribe y la produce), como lo cuenta YouTube Music en el idioma de la app. El mismo archivo en el PC y en el móvil. */
object Credits {
    class Row(val title: String, val names: List<String>)
    /** [source]: quién da esos datos. Sin [rows], no se sabe. */
    class Sheet(val rows: List<Row>, val source: String)

    /** De los apartados «título → texto» de la página de créditos. */
    fun of(sections: List<Pair<String, String>>): Sheet {
        val (from, rows) = sections.partition { (t, _) -> SOURCE.containsMatchIn(t) }
        return Sheet(
            rows.map { (t, x) -> Row(t.trim(), x.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()) }.filter { it.title.isNotEmpty() && it.names.isNotEmpty() },
            from.firstOrNull()?.second?.trim().orEmpty()
        )
    }
    private val SOURCE = Regex("(?i)metadat|provided by|proporcionad")

    fun writers(s: Sheet?) = names(s, "escri|compu|compos|writ")
    fun producers(s: Sheet?) = names(s, "produc")
    private fun names(s: Sheet?, how: String) = Regex("(?i)$how").let { r -> s?.rows?.firstOrNull { r.containsMatchIn(it.title) }?.names.orEmpty().take(5) }

    fun text(s: Sheet): String = JSONObject().put("s", s.source).put("r", JSONArray().apply { s.rows.forEach { put(JSONObject().put("t", it.title).put("n", JSONArray(it.names))) } }).toString()
    fun read(raw: String): Sheet? = runCatching {
        val o = JSONObject(raw); val r = o.getJSONArray("r")
        Sheet((0 until r.length()).map { i -> r.getJSONObject(i).let { x -> val n = x.getJSONArray("n"); Row(x.getString("t"), (0 until n.length()).map(n::getString)) } }, o.optString("s"))
    }.getOrNull()
}

/** «Sobre el artista»: casi siempre es el principio de su página de la Wikipedia, y entonces [url] es esa página. */
class Bio(val text: String, val url: String) {
    companion object {
        /** [link]: el de su página, al que a veces se le pega el paréntesis de cierre de la frase. */
        fun of(raw: String, link: String) = Bio(raw.replace(TAIL, "").trim(), if (link.count { it == ')' } > link.count { it == '(' }) link.dropLast(1) else link)
        private val TAIL = Regex("""(?s)\s*\n\s*(?:Fuente|Source|From)\b[^\n]*Wikipedia.*$""")
        fun text(b: Bio): String = JSONObject().put("t", b.text).put("u", b.url).toString()
        fun read(raw: String): Bio? = runCatching { JSONObject(raw).let { Bio(it.getString("t"), it.optString("u")) } }.getOrNull()
    }
}
