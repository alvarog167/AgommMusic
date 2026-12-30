package com.example.mussicbrave

import org.json.JSONObject

/**
 * Los discos (y las playlists de otros) que has guardado en tu biblioteca. Solo se apunta cuál es: las canciones se piden al
 * abrirlo. Van con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil.
 */
object Discs {
    /** [src]: su nombre en YouTube Music (MPRE…) o el de su lista en YouTube (OLAK…, PL…). */
    data class Disc(val src: String, val name: String, val artist: String, val cover: String?) {
        /** Cada aplicación llega al mismo disco por un sitio distinto: lo que no cambia es cómo se llama y de quién es. */
        val id: String get() = (SongList.plain(name).ifBlank { name }.trim() + "|" + SongList.plain(artist.substringBefore(',')).trim()).take(180)
        val isList: Boolean get() = !src.startsWith("MPRE") && !src.startsWith("OLAK")
        val about: String get() = if (artist.isBlank()) (if (isList) "Playlist" else tr("Álbum")) else if (isList) tr("Playlist · {0}", artist) else tr("Álbum · {0}", artist)
    }

    /** Los tuyos, el último primero. */
    val all: List<Disc> get() = Extras.of(Extras.DISC).mapNotNull { x -> x.v?.let(::read) }
    fun has(d: Disc) = Extras.get(Extras.DISC, d.id) != null
    fun save(d: Disc) = Extras.put(Extras.DISC, d.id, JSONObject().put("s", d.src).put("n", d.name.take(200)).put("a", d.artist.take(200)).put("c", d.cover?.take(600).orEmpty()))
    fun remove(d: Disc) = Extras.remove(Extras.DISC, d.id)

    private fun read(o: JSONObject): Disc? = Disc(o.optString("s").ifEmpty { return null }, o.optString("n").ifEmpty { return null }, o.optString("a"), o.optString("c").ifEmpty { null })
}
