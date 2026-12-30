package com.example.mussicbrave

/** «Esta lista en números»: de quién es, cuáles pones más y cuáles no has puesto nunca. El mismo archivo en el PC y en el móvil. */
object ListNumbers {
    class Data(
        val songs: Int, val plays: Int, val minutes: Long,
        /** Los que más canciones tienen en ella, y cuántos hay en total. */
        val artists: List<Pair<String, Int>>, val allArtists: Int,
        /** Las que más has puesto, con las veces. */
        val top: List<Pair<Song, Int>>,
        val never: List<Song>
    )

    /** null: no hay canciones que contar. [key]: la misma canción aunque esté subida dos veces. */
    fun of(list: List<Song>, all: List<SongStory.Play>, key: (Song) -> String): Data? {
        val songs = list.filter { !Podcasts.isEpisode(it.id) }.distinctBy { it.id }
        if (songs.isEmpty()) return null
        val keys = HashMap<String, String>(); fun k(s: Song) = keys.getOrPut(s.id) { key(s) }
        val inside = songs.mapTo(HashSet()) { k(it) }
        val times = HashMap<String, Int>(); var ms = 0L
        all.forEach { p -> val x = k(p.song); if (x in inside) { times.merge(x, 1, Int::plus); ms += p.ms } }
        val names = LinkedHashMap<String, String>(); val count = HashMap<String, Int>()
        songs.forEach { s -> val name = Fan.clean(primaryArtist(s.artist)); if (name.isNotEmpty()) SongList.plain(name).let { a -> names.putIfAbsent(a, name); count.merge(a, 1, Int::plus) } }
        return Data(
            songs.size, times.values.sum(), ms / 60_000,
            names.entries.sortedByDescending { count.getValue(it.key) }.take(5).map { it.value to count.getValue(it.key) }, names.size,
            songs.distinctBy { k(it) }.mapNotNull { s -> times[k(s)]?.let { s to it } }.sortedByDescending { it.second }.take(3),
            songs.filter { k(it) !in times }
        )
    }
}
