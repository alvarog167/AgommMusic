package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.Normalizer

/** Buscar y ordenar canciones sin que cuenten las tildes ni las mayúsculas. El mismo archivo en el PC y en el móvil. */
object SongList {
    const val OWN = 0
    const val TITLE = 1
    const val ARTIST = 2
    const val REVERSED = 3

    private val marks = Regex("\\p{M}+")

    fun plain(text: String): String {
        val low = text.trim().lowercase()
        return if (low.all { it.code < 128 }) low else Normalizer.normalize(low, Normalizer.Form.NFD).replace(marks, "")
    }

    /** Si lo que se importa es una lista que ya se tiene: al menos la mitad de lo que hay en ella viene también ahora. */
    fun sameList(mine: Collection<String>, coming: Collection<String>): Boolean = coming.toSet().let { c -> mine.isNotEmpty() && mine.count { it in c } * 2 >= mine.size }

    /** Todas las palabras de [query] están en alguno de los textos: «bunny titi» encuentra «Tití me preguntó» de Bad Bunny. */
    fun matches(query: String, vararg texts: String): Boolean {
        val words = plain(query).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val all = texts.joinToString(" ") { plain(it) }
        return words.all { it in all }
    }

    fun search(songs: List<Song>, query: String): List<Song> = if (query.isBlank()) songs else songs.filter { matches(query, it.title, it.artist) }

    fun sort(songs: List<Song>, mode: Int): List<Song> = when (mode) {
        TITLE -> songs.map { sortKey(it.title) to it }.sortedBy { it.first }.map { it.second }
        ARTIST -> songs.map { sortKey(it.artist) to it }.sortedBy { it.first }.map { it.second }
        REVERSED -> songs.reversed()
        else -> songs
    }

    /** Sin lo que haya delante de la primera letra: «¿Quién eres?» va con la Q. */
    private fun sortKey(text: String): String = plain(text).let { p -> p.dropWhile { !it.isLetterOrDigit() }.ifEmpty { p } }
}

/** Las canciones que se están eligiendo en una lista para hacer algo con todas a la vez. */
class SongPick {
    /** La lista en la que se está eligiendo (null = en ninguna). */
    var list by mutableStateOf<String?>(null)
        private set
    var ids by mutableStateOf<Set<String>>(emptySet())
        private set
    private var last: String? = null

    fun toggle(list: String, id: String) {
        val before = if (this.list == list) ids else emptySet()
        ids = if (id in before) before - id else before + id
        last = id
        this.list = list.takeIf { ids.isNotEmpty() }
    }

    /** Añade todas las que hay desde la última que se tocó hasta [id], en el orden en que se ven ([shown]). */
    fun reach(list: String, id: String, shown: List<String>) {
        val from = shown.indexOf(last).takeIf { this.list == list && it >= 0 }
        val to = shown.indexOf(id)
        if (from == null || to < 0) { if (this.list != list || id !in ids) toggle(list, id); return }
        ids = ids + shown.subList(minOf(from, to), maxOf(from, to) + 1)
    }

    fun all(list: String, shown: List<String>) {
        if (shown.isEmpty()) return
        this.list = list
        ids = shown.toSet()
    }

    fun clear() {
        list = null
        ids = emptySet()
        last = null
    }
}
