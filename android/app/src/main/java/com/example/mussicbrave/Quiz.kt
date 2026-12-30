package com.example.mussicbrave

import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/** «Adivina la canción»: suena un trozo de una canción tuya y hay que decir cuál es. El mismo archivo en el PC y en el móvil. */
object Quiz {
    const val ROUNDS = 8
    const val OPTIONS = 4
    /** Lo que hay para contestar cada una. */
    const val TIME = 12_000L

    class Round(val song: Song, val options: List<Song>)

    /**
     * Las preguntas de una partida, con alguna de más por si una no suena. [heard]: lo escuchado (cuanto más, más sale);
     * [mine]: tus me gusta y tus playlists. [last]: las de la partida anterior, que se dejan para otra. Vacía: aún no hay bastantes.
     */
    fun rounds(heard: List<SongStory.Play>, mine: List<Song>, last: Set<String> = emptySet(), random: Random = Random.Default, key: (Song) -> String): List<Round> {
        val times = HashMap<String, Int>(); val songs = LinkedHashMap<String, Song>()
        fun add(s: Song, n: Int) { if (good(s)) key(s).let { k -> songs.getOrPut(k) { s }; times.merge(k, n, Int::plus) } }
        heard.forEach { add(it.song, 1) }; mine.forEach { add(it, 1) }
        // Dos con el mismo título no se pueden distinguir en las opciones
        val all = songs.entries.distinctBy { name(it.value) }
        if (all.size < ROUNDS) return emptyList()
        // El azar se saca una vez por canción: si cambia mientras se ordena, la app se cierra
        val order = all.map { (k, s) -> s to random.nextDouble().pow(1 / (1 + ln(times.getValue(k).toDouble()))) - if (s.id in last) 1 else 0 }.sortedByDescending { it.second }.map { it.first }
        return order.take(ROUNDS + SPARE).map { s -> Round(s, options(s, order, random)) }
    }
    private const val SPARE = 4

    /** Solo con las de una lista: [name] y sus canciones. */
    class From(val name: String, val songs: List<Song>)
    /** Si con estas canciones se puede jugar. */
    fun enough(songs: List<Song>): Boolean = songs.size >= ROUNDS && songs.filter(::good).distinctBy(::name).size >= ROUNDS

    /** Lo que se manda a un amigo. */
    fun told(right: Int, of: Int, score: String, list: String?): String =
        if (list == null) tr("He acertado {0} de {1} en «Adivina la canción» de AgommMusic: {2} puntos. ¿Me ganas?", right, of, score)
        else tr("He acertado {0} de {1} canciones de «{3}» en «Adivina la canción» de AgommMusic: {2} puntos. ¿Me ganas?", right, of, score, list)

    /** La buena y tres más: una del mismo artista, si la hay, que es lo que hace dudar. */
    private fun options(s: Song, all: List<Song>, random: Random): List<Song> {
        val rest = all.filter { it !== s }.shuffled(random)
        val near = rest.firstOrNull { it.artist.substringBefore(",") == s.artist.substringBefore(",") }
        return (listOfNotNull(near) + rest).distinct().take(OPTIONS - 1).plus(s).shuffled(random)
    }

    private fun good(s: Song) = s.title.isNotBlank() && s.artist.isNotBlank() && !Podcasts.isEpisode(s.id) && !SoundCloud.isOne(s.id) && !LocalMusic.isOne(s.id) && !long.containsMatchIn(s.title)
    /** Mezclas y sesiones: no son una canción. */
    private val long = Regex("""(?i)\b(mix|megamix|sesi[oó]n|session|dj set|full album|[aá]lbum completo|playlist|\d+ ?(hours?|horas?))\b""")
    private fun name(s: Song) = title(s).lowercase().filter(Char::isLetterOrDigit).ifEmpty { s.id }

    /** El título sin «(feat. …)» ni «[Remastered]»: caben mejor y no dan pistas. */
    fun title(s: Song) = s.title.replace(Regex("""\s*[(\[].*"""), "").ifBlank { s.title }

    /** Acertar vale 500, y hasta 500 más por hacerlo pronto. [left]: lo que quedaba, de 0 a 1. */
    fun points(left: Float): Int = 500 + (left.coerceIn(0f, 1f) * 50).toInt() * 10
}
