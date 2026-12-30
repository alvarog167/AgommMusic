package com.agomm.music

import java.net.InetSocketAddress
import java.net.Socket

/** Cuentas de la cola del reproductor, sin tocar nada (ver [Player]). Devuelven la cola y dónde queda la que suena. */
object QueueRules {
    /**
     * Baraja: lo ya escuchado ([heard]) queda detrás de la actual y todo lo demás, delante, también lo que en
     * la lista iba antes de la que has elegido.
     */
    fun shuffled(queue: List<Song>, now: Int, heard: Set<String>): Pair<List<Song>, Int> {
        val cur = queue[now]
        val (past, rest) = queue.filterIndexed { i, _ -> i != now }.partition { it.id in heard && it.id != cur.id }
        return (past + cur + Shuffle.songs(rest, cur)) to past.size
    }

    /**
     * Vuelve al orden de la lista ([original]) sin perder lo que has añadido a la cola ni devolver lo que has
     * quitado: lo añadido por ti va detrás de la que suena y lo que se añadió solo ([auto]), al final.
     */
    fun unshuffled(queue: List<Song>, now: Int, original: List<Song>, auto: Set<String>): Pair<List<Song>, Int> {
        val cur = queue[now]
        val left = queue.mapTo(HashSet()) { it.id }
        val list = original.filter { it.id in left }
        val known = original.mapTo(HashSet()) { it.id }
        // Si la que suena la has añadido tú, se sigue por la última de la lista que ha sonado
        val anchor = (now downTo 0).firstOrNull { queue[it].id in known }?.let { a -> list.indexOfFirst { it.id == queue[a].id } } ?: -1
        val own = if (cur.id in known) emptyList() else listOf(cur)
        val (alone, mine) = queue.drop(now + 1).filter { it.id !in known }.partition { it.id in auto }
        return (list.take(anchor + 1) + own + mine + list.drop(anchor + 1) + alone) to anchor + own.size
    }

    /** [songs] justo después de la que suena; las que ya venían más adelante se adelantan en vez de repetirse. */
    fun next(queue: List<Song>, now: Int, songs: List<Song>): List<Song> {
        val ids = songs.mapTo(HashSet()) { it.id }
        return queue.take(now + 1) + songs + queue.drop(now + 1).filter { it.id !in ids }
    }
}

/** ¿Hay internet? Se mira de verdad, abriendo una conexión: Windows a veces dice que sí con la Wi-Fi colgada. */
object Online {
    internal var probe: () -> Boolean = {
        listOf("www.youtube.com", "music.youtube.com").any { host ->
            runCatching { Socket().use { it.connect(InetSocketAddress(host, 443), 3000) }; true }.getOrDefault(false)
        }
    }

    fun check(): Boolean = probe()
}
