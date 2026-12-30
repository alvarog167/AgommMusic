package com.example.mussicbrave

import org.json.JSONObject
import kotlin.random.Random

/**
 * Playlists inteligentes: en vez de canciones guardan una regla («las que más pongo de Quevedo este mes») y se llenan solas
 * con lo tuyo cada vez que se abren. Van con la cuenta ([Extras]). El mismo archivo en el PC y en el móvil.
 */
object Smart {
    /** De dónde salen. En [Rule.from] también puede ir una playlist tuya, por su nombre en la cuenta. */
    const val ALL = "all"; const val LIKED = "liked"; const val LISTS = "lists"; const val HEARD = "heard"
    /** Cuándo han sonado. */
    enum class Time { ANY, WEEK, MONTH, YEAR, NOT_MONTH, NOT_HALF, NEVER }
    /** Cuáles van delante; con un tope, también cuáles entran. */
    enum class By { MOST, LEAST, LAST, RUSTY, RANDOM, TITLE }

    data class Rule(val id: String, val name: String, val from: String = ALL, val artist: String = "", val time: Time = Time.ANY, val by: By = By.MOST, val most: Int = 50, /** Lo que tiene que durar; 0: lo que manda es [most]. */ val minutes: Int = 0)

    /** Lo tuyo, que es de donde se elige. [lists]: por su nombre en la cuenta. */
    class Stock(val liked: List<Song>, val lists: Map<String, List<Song>>, val heard: List<SongStory.Play>)

    val sizes = listOf(25, 50, 100, 200)
    val spans = listOf(30, 60, 90, 120, 180)
    /** «30 min», «1 h», «1 h 30 min». */
    fun span(minutes: Int) = if (minutes >= 60 && minutes % 60 == 0) tr("{0} h", minutes / 60) else spanLabel(minutes * 60)

    /** Las tuyas, la última primero. */
    val all: List<Rule> get() = Extras.of(Extras.SMART).mapNotNull { x -> x.v?.let { read(x.id, it) } }
    fun get(id: String): Rule? = Extras.get(Extras.SMART, id)?.let { read(id, it) }
    fun save(r: Rule) = Extras.put(Extras.SMART, r.id, JSONObject().put("n", r.name.trim().take(80)).put("f", r.from).put("a", r.artist.trim().take(120)).put("t", r.time.name).put("b", r.by.name).put("m", r.most).apply { if (r.minutes > 0) put("d", r.minutes) })
    fun remove(id: String) { KeepNew.stop(keep(id)); Extras.remove(Extras.SMART, id) }
    /** Con qué nombre se apunta en [KeepNew] si se quiere siempre descargada. */
    fun keep(id: String) = "$KEEP$id"
    fun kept(list: String): Rule? = if (list.startsWith(KEEP)) get(list.removePrefix(KEEP)) else null
    private const val KEEP = "auto:"
    fun new(name: String = "") = Rule(java.util.UUID.randomUUID().toString().take(8), name)

    private fun read(id: String, o: JSONObject): Rule? = o.optString("n").ifBlank { return null }.let { n ->
        Rule(id, n, o.optString("f").ifEmpty { ALL }, o.optString("a"), Time.entries.firstOrNull { it.name == o.optString("t") } ?: Time.ANY, By.entries.firstOrNull { it.name == o.optString("b") } ?: By.MOST, o.optInt("m", 50).coerceIn(5, 500), o.optInt("d").coerceIn(0, 600))
    }

    private const val DAY = 86_400_000L

    /** Las canciones que tocan ahora. [key]: la misma canción aunque esté subida dos veces. */
    fun songs(r: Rule, s: Stock, key: (Song) -> String, now: Long = System.currentTimeMillis(), long: (String) -> Int? = Lengths::of): List<Song> {
        val from = when (r.from) {
            LIKED -> s.liked
            LISTS -> s.lists.values.flatten()
            HEARD -> s.heard.map { it.song }
            ALL -> s.liked + s.lists.values.flatten() + s.heard.map { it.song }
            else -> s.lists[r.from].orEmpty()
        }
        val names = r.artist.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val keys = HashMap<String, String>(); fun k(x: Song) = keys.getOrPut(x.id) { key(x) }
        val picked = Hidden.filter(from.distinctBy { it.id }.filter { x -> !Podcasts.isEpisode(x.id) && (names.isEmpty() || names.any { SongList.matches(it, x.artist) }) }).distinctBy(::k)
        val plays = HashMap<String, Int>(); val last = HashMap<String, Long>()
        // «Más puestas» de este mes son las de este mes, no las de siempre
        val since = when (r.time) { Time.WEEK -> now - 7 * DAY; Time.MONTH -> now - 30 * DAY; Time.YEAR -> now - 365 * DAY; else -> 0 }
        s.heard.forEach { p -> val x = k(p.song); last.merge(x, p.at, ::maxOf); if (p.at >= since) plays.merge(x, 1, Int::plus) }
        val fit = picked.filter { x ->
            val at = last[k(x)] ?: 0
            when (r.time) {
                Time.ANY -> true
                Time.WEEK, Time.MONTH, Time.YEAR -> at >= since
                Time.NOT_MONTH -> at < now - 30 * DAY
                Time.NOT_HALF -> at < now - 182 * DAY
                Time.NEVER -> at == 0L
            }
        }
        // Al azar, pero la misma mezcla todo el día: si cambiara al volver a abrirla, no se podría seguir
        fun day(seed: Int) = fit.shuffled(Random(now / DAY * 31 + r.id.hashCode() + seed))
        return when (r.by) {
            By.MOST -> fit.sortedByDescending { plays[k(it)] ?: 0 }
            By.LEAST -> fit.sortedBy { plays[k(it)] ?: 0 }
            By.LAST -> fit.sortedByDescending { last[k(it)] ?: 0 }
            By.RUSTY -> fit.sortedBy { last[k(it)] ?: 0 }
            By.RANDOM -> day(0)
            By.TITLE -> day(1) // con un tope, unas cuantas cualesquiera; luego se ordenan
        }.let { if (r.minutes > 0) fill(it, r.minutes * 60, long) else it.take(r.most) }.let { if (r.by == By.TITLE) SongList.sort(it, SongList.TITLE) else it }
    }

    /** Las primeras que caben en [seconds]: si la que toca se pasa, se prueba con las siguientes para clavarlo. */
    private fun fill(songs: List<Song>, seconds: Int, long: (String) -> Int?): List<Song> {
        val out = ArrayList<Song>(); var sum = 0; var over = 0
        for (s in songs) {
            val d = long(s.id) ?: USUAL
            if (sum + d <= seconds + 30) { out += s; sum += d } else over++
            if (sum >= seconds - 60 || over > 40 || out.size >= 500) break
        }
        return out
    }
    /** Lo que se le cuenta a una canción que aún no se sabe cuánto dura. */
    private const val USUAL = 210

    fun from(id: String, listName: (String) -> String?): String = when (id) {
        ALL -> tr("Toda tu música"); LIKED -> tr("Tus me gusta"); LISTS -> tr("Tus playlists"); HEARD -> tr("Lo que has escuchado"); else -> listName(id) ?: tr("Una playlist que ya no está")
    }
    fun label(t: Time) = when (t) {
        Time.ANY -> tr("Da igual"); Time.WEEK -> tr("Esta semana"); Time.MONTH -> tr("Este mes"); Time.YEAR -> tr("Este año")
        Time.NOT_MONTH -> tr("Sin sonar hace un mes"); Time.NOT_HALF -> tr("Sin sonar hace medio año"); Time.NEVER -> tr("Nunca")
    }
    fun label(b: By) = when (b) {
        By.MOST -> tr("Las más puestas"); By.LEAST -> tr("Las menos puestas"); By.LAST -> tr("Las últimas que oíste"); By.RUSTY -> tr("Las más olvidadas"); By.RANDOM -> tr("Al azar, otras cada día"); By.TITLE -> tr("Por título")
    }

    /** En una línea, lo que hace: «Tus me gusta · Quevedo · Este mes · Las más puestas». */
    fun about(r: Rule, listName: (String) -> String?): String =
        listOfNotNull(from(r.from, listName), r.artist.trim().ifEmpty { null }, label(r.time).takeIf { r.time != Time.ANY }?.let { if (r.time == Time.NEVER) tr("Nunca puestas") else it }, label(r.by), span(r.minutes).takeIf { r.minutes > 0 }).joinToString(" · ")

    /** Para empezar sin pensar. */
    fun ideas(): List<Rule> = listOf(
        new(tr("Lo más puesto del mes")).copy(time = Time.MONTH), new(tr("Mis olvidadas")).copy(from = LIKED, time = Time.NOT_HALF, by = By.RUSTY),
        new(tr("Me gustan y nunca las pongo")).copy(from = LIKED, time = Time.NEVER, by = By.RANDOM), new(tr("Mezcla del día")).copy(by = By.RANDOM, most = 100),
        new(tr("Una hora para salir")).copy(by = By.RANDOM, minutes = 60)
    )
}
