package com.example.mussicbrave

/**
 * «Otras versiones» de una canción: en directo, acústica, remezclada, sin voz, otras tomas y las de otros artistas.
 * Cuentas sin red: lo que ha salido al buscar, repartido. El mismo archivo en el PC y en el móvil.
 */
object Versions {
    enum class Kind { ORIGINAL, LIVE, ACOUSTIC, REMIX, INSTRUMENTAL, TAKE, OTHERS }
    /** Como mucho, tantas de cada clase. */
    private const val EACH = 10

    private val kinds = listOf(
        Kind.INSTRUMENTAL to "karaoke|instrumental|backing track|sin voz|no vocals|minus one",
        Kind.REMIX to "remix|rmx|remezcla|mashup|bootleg|sped up|slowed|nightcore|extended|club mix|dub mix|dance mix|radio mix|vip mix",
        Kind.LIVE to "live|en vivo|en directo|directo|unplugged|concert|concierto|ao vivo|tour|sessions?|festival",
        Kind.ACOUSTIC to "acoustic|acustic[ao]|piano|stripped|orchestral|orquestal|symphonic|a ?cappella|acapella|guitar",
        Kind.TAKE to "demo|alternate|alternative|early|outtake|take \\d+|rehearsal|version|unreleased|spanish|english|en espanol|en ingles|reprise|original mix"
    ).map { (k, r) -> k to Regex("\\b($r)\\b") }
    private val brackets = Regex("""\s*[(\[][^)\]]*[)\]]"""); private val after = Regex("""\s+[-–—|]\s+.*$""")
    /** La de siempre, dicha de otra manera. */
    private val usual = Regex("\\b(album|single|original|remastered|video|official|lyrics?) version\\b")
    private val filler = Regex("\\b(originally per\\w+|made (popular|famous)|in the style|workout|ringtone|tono|8 bit|lullaby|ai)\\b")
    private val tribute = Regex("\\b(cover|tribute|tributo|originally|made famous|in the style|homenaje|version de)\\b")

    private fun plain(t: String) = SongList.plain(t).map { if (it.isLetterOrDigit()) it else if (it == '\'' || it == '’') '\u0000' else ' ' }.filter { it != '\u0000' }.joinToString("").split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    /** El título pelado: sin paréntesis, sin «- Remastered 2011» y sin «Queen - » delante. */
    internal fun base(s: Song): String {
        val t = s.title.replace(brackets, ""); val parts = t.split(Regex("""\s+[-–—]\s+"""), limit = 2)
        val who = who(s)
        return if (parts.size == 2 && who.isNotEmpty() && plain(parts[0]).startsWith(who)) parts[1].replace(after, "").trim() else t.replace(after, "").trim()
    }

    /** Lo que se busca: pocas, que YouTube se cansa. La de siempre, solo si se parte de otra versión. */
    fun queries(s: Song): List<String> = base(s).let { t -> Fan.clean(primaryArtist(s.artist)).let { a -> listOf("$t $a live", "$t $a acoustic", "$t $a remix", "$t cover") + if (isVersion(s)) listOf("$t $a") else emptyList() } }
    private fun isVersion(s: Song) = kindOf(" ${plain(s.title)} ".replaceFirst(" ${plain(base(s))} ", " | ").replace(usual, " ")) != null

    private fun who(s: Song) = plain(Fan.clean(primaryArtist(s.artist)))

    private fun kindOf(extra: String): Kind? = kinds.firstOrNull { it.second.containsMatchIn(extra) }?.first

    /** Qué versión de [seed] es [s]. null: ninguna, o la misma. */
    internal fun kind(seed: Song, s: Song): Kind? {
        val want = plain(base(seed)); val title = plain(s.title); val who = who(seed)
        if (want.isEmpty() || s.id == seed.id) return null
        if (!" $title ".contains(" $want ")) return null
        // Lo que añade al título: «Live and Let Die» no es un directo
        val extra = " $title ".replaceFirst(" $want ", " | ").replace(usual, " "); val kind = kindOf(extra)
        // Uno de los que la firman; «Queen Machine» no es Queen
        val same = who.isNotEmpty() && (splitArtists(s.artist) + s.artist).any { plain(Fan.clean(it)) == who }
        if (same) return kind ?: Kind.ORIGINAL.takeIf { plain(base(s)) == want && isVersion(seed) }
        // De otro: tiene que decir de quién es o llamarse igual, y con una sola palabra hay demasiadas que se llaman igual
        val told = who.isNotEmpty() && " $extra ".contains(" $who ") || tribute.containsMatchIn(extra) || tribute.containsMatchIn(plain(s.artist))
        if (!told && !(plain(base(s)) == want && ' ' in want)) return null
        if (kind == Kind.INSTRUMENTAL || "karaoke" in plain(s.artist)) return Kind.INSTRUMENTAL
        // Las de relleno, hechas para que las encuentre quien busca la de verdad
        if (filler.containsMatchIn("$extra ${plain(s.artist)}")) return null
        return if (kind == Kind.REMIX) kind else Kind.OTHERS
    }

    /** [failed]: no se ha podido buscar, que no es lo mismo que no haber ninguna. */
    data class Found(val seed: Song, val all: List<Pair<Kind, Song>>, val failed: Boolean = false) {
        val songs: List<Song> get() = all.map { it.second }
        /** Las de una clase, por su nombre; vacío, todas. */
        fun only(kind: String): List<Song> = if (kind.isEmpty()) songs else all.filter { it.first.name == kind }.map { it.second }
        /** «3 en directo · 2 acústicas · 5 de otros artistas». */
        fun line(): String = Kind.entries.mapNotNull { k -> all.count { it.first == k }.takeIf { it > 0 }?.let { name(k, it) } }.joinToString(" · ")
    }

    private fun name(k: Kind, n: Int) = when (k) {
        Kind.ORIGINAL -> tr("La de siempre")
        Kind.LIVE -> tr("{0} en directo", n)
        Kind.ACOUSTIC -> if (n == 1) tr("1 acústica") else tr("{0} acústicas", n)
        Kind.REMIX -> if (n == 1) tr("1 remix") else tr("{0} remixes", n)
        Kind.INSTRUMENTAL -> tr("{0} sin voz", n)
        Kind.TAKE -> if (n == 1) tr("1 toma distinta") else tr("{0} tomas distintas", n)
        Kind.OTHERS -> tr("{0} de otros artistas", n)
    }

    /** Lo encontrado, por clases y sin repetir la misma grabación subida dos veces. */
    fun of(seed: Song, found: List<Song>): Found {
        val seen = HashSet<String>()
        val all = found.distinctBy { it.id }.mapNotNull { s -> kind(seed, s)?.let { it to s } }.filter { (_, s) -> seen.add(plain(primaryArtist(s.artist)) + "|" + plain(s.title)) }
        return Found(seed, Kind.entries.flatMap { k -> all.filter { it.first == k }.sortedBy { (_, s) -> if (splitArtists(s.artist).any { plain(Fan.clean(it)) == who(seed) }) 0 else 1 }.take(when (k) { Kind.ORIGINAL -> 1; Kind.INSTRUMENTAL -> 5; else -> EACH }) }, found.isEmpty())
    }
}
