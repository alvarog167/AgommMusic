package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

/**
 * «Descubre deslizando»: canciones que no conoces, una detrás de otra, cada una por su estribillo. Las que se guardan por el camino
 * mandan en las siguientes. El mismo archivo en el PC y en el móvil.
 * [more]: canciones nuevas a partir de las que han gustado ahora mismo (o de tus gustos, si aún ninguna). [known]: las que ya tienes.
 */
class Tasting(private val tasted: Tasted, private val known: (Song) -> Boolean, private val key: (Song) -> String, private val more: suspend (liked: List<Song>, turn: Int) -> List<Song>) {
    val songs = mutableStateListOf<Song>()
    var loading by mutableStateOf(true); private set
    private val liked = ArrayList<Song>()
    private var turn = 0
    private var asking = false

    /** Las que haya listas de antes, sin las que ya se enseñaron otro día. */
    fun add(list: List<Song>) {
        val here = songs.mapTo(HashSet()) { key(it) }
        list.forEach { s -> if (!tasted.has(s.id) && !known(s) && !Podcasts.isEpisode(s.id) && here.add(key(s))) songs += s }
    }

    /** Que siempre queden unas cuantas por delante de la que va por [at]. */
    suspend fun fill(at: Int) {
        if (asking || songs.size - at > AHEAD) return
        asking = true
        try {
            var tries = 0
            while (songs.size - at <= AHEAD && tries++ < 3) { val n = songs.size; add(more(liked.takeLast(3), turn++)); if (songs.size == n && tries > 1) break }
        } finally { asking = false; loading = false }
    }

    fun seen(s: Song) = tasted.note(s.id)
    /** Le ha gustado, o se ha arrepentido. */
    fun like(s: Song, on: Boolean) { liked.removeAll { it.id == s.id }; if (on) liked += s }
    val likes: Int get() = liked.size

    companion object {
        const val AHEAD = 4
        const val SPAN = 30_000L
    }
}

/** Las que ya se han enseñado, para no repetirlas: las últimas [MOST]. */
class Tasted(private val file: File?) {
    private val ids = LinkedHashSet<String>().apply { runCatching { file?.readLines()?.filter { it.isNotBlank() }?.let(::addAll) } }
    fun has(id: String) = id in ids
    fun note(id: String) {
        ids.remove(id); ids.add(id)
        while (ids.size > MOST) ids.remove(ids.first())
        runCatching { file?.writeText(ids.joinToString("\n")) }
    }
    companion object { const val MOST = 1_500 }
}
