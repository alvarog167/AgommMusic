package com.example.mussicbrave

import org.json.JSONObject
import java.text.Collator

/**
 * Carpetas para tus playlists (Gym, Coche…). Van con la cuenta ([Extras]) y a las playlists ni las tocan: quitar una
 * carpeta solo las devuelve a la biblioteca. A una playlist se la conoce por su id de la cuenta.
 */
object Folders {
    data class Folder(val id: String, val name: String)

    val all: List<Folder> get() {
        Extras.version // quien lo pinte se entera de los cambios
        val order = Collator.getInstance(Lang.locale)
        return Extras.of(Extras.FOLDER).mapNotNull { x -> x.v?.optString("name")?.ifBlank { null }?.let { Folder(x.id, it) } }.sortedWith { a, b -> order.compare(a.name, b.name) }
    }

    /** En qué carpeta está cada playlist: la de una carpeta que ya no existe está suelta. */
    fun placed(): Map<String, String> {
        val here = all.mapTo(HashSet()) { it.id }
        return Extras.of(Extras.PLACED).mapNotNull { x -> x.v?.optString("dir")?.takeIf { it in here }?.let { x.id to it } }.toMap()
    }

    fun create(name: String): Folder = Folder(java.util.UUID.randomUUID().toString().replace("-", ""), name.trim().take(80)).also { Extras.put(Extras.FOLDER, it.id, JSONObject().put("name", it.name)) }
    /** Al restaurar una copia: la carpeta vuelve con su id. */
    fun restore(id: String, name: String) = Extras.put(Extras.FOLDER, id, JSONObject().put("name", name))
    fun rename(id: String, name: String) { if (name.isNotBlank()) Extras.put(Extras.FOLDER, id, JSONObject().put("name", name.trim().take(80))) }

    /** Quita la carpeta; sus playlists se quedan. Devuelve cómo deshacerlo. */
    fun remove(id: String): () -> Unit {
        val name = all.firstOrNull { it.id == id }?.name ?: return {}
        val inside = placed().filterValues { it == id }.keys
        inside.forEach { Extras.remove(Extras.PLACED, it) }
        Extras.remove(Extras.FOLDER, id)
        return { Extras.put(Extras.FOLDER, id, JSONObject().put("name", name)); inside.forEach { put(it, id) } }
    }

    /** Pone la playlist en esa carpeta; null: la saca. */
    fun put(playlist: String, folder: String?) {
        val now = Extras.get(Extras.PLACED, playlist)?.optString("dir")
        if (now == folder) return
        if (folder == null) Extras.remove(Extras.PLACED, playlist) else Extras.put(Extras.PLACED, playlist, JSONObject().put("dir", folder))
    }
}

/** «1 playlist», «4 playlists» */
fun listsLabel(n: Int): String = if (n == 1) tr("1 playlist") else tr("{0} playlists", n)
