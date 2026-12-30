package com.example.mussicbrave

import org.json.JSONObject

/** Lo que apuntas de una canción: dónde la oíste, a quién te recuerda… Va con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil. */
object Notes {
    const val MAX = 300

    private var version = -1L
    private var all = emptyMap<String, String>()

    /** La nota de una canción. Se pregunta mucho (al buscar, por cada una): solo se lee cuando ha cambiado algo. */
    @Synchronized
    fun of(songId: String?): String? {
        val v = Extras.version
        if (v != version) {
            all = Extras.of(Extras.NOTE).mapNotNull { x -> x.v?.optString("n")?.trim()?.take(MAX)?.ifEmpty { null }?.let { x.id to it } }.toMap()
            version = v
        }
        return all[songId]
    }

    /** La descripción de una playlist se guarda como una nota más, con su identificador delante. */
    fun key(list: String) = "pl:$list"
    fun ofList(list: String?): String? = list?.let { of(key(it)) }

    /** Vacía: se quita. */
    fun set(songId: String, text: String) {
        val t = text.trim().take(MAX)
        if (t == of(songId).orEmpty()) return
        if (t.isEmpty()) Extras.remove(Extras.NOTE, songId) else Extras.put(Extras.NOTE, songId, JSONObject().put("n", t))
    }
}
