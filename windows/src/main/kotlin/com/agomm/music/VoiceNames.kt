package com.agomm.music

/**
 * El oído escribe los nombres como le suenan: «pon alferi» por «pon al Fary», «jaico» por «Jhayco» o «extremo duro» por
 * «Extremoduro». Aquí se compara el sonido de la frase entera, sin espacios, con tus nombres y con los de artistas conocidos.
 */
object VoiceNames {
    enum class Kind { LIST, ARTIST, SONG }
    /** [own]: es tuyo, y ante la duda gana. */
    class Name(val text: String, val kind: Kind, val own: Boolean) { internal val sound = flat(text); internal val whole = sharp(text) }

    /** Los artistas que conoce sin que los tengas. */
    val famous: List<String> by lazy { VoiceNames::class.java.getResourceAsStream("/artistas.txt")?.bufferedReader()?.use { r -> r.readLines().map { it.trim() }.filter { it.length > 1 } }.orEmpty() }

    private fun flat(t: String) = Voice.sound(t).replace(" ", "")
    /** Con su artículo: «Los Chichos» no es «Chichos» a secas. */
    private fun sharp(t: String) = Voice.sound("pon " + t).removePrefix("pon").replace(" ", "")

    private val verbs = listOf("pon", "ponme", "ponmea", "reproduce", "quiero escuchar", "quiero oir", "escuchar", "toca", "play", "put on", "i want to hear")
    private val music = listOf("musica", "canciones", "algo", "temas", "una cancion", "un tema", "lo mejor", "lo ultimo", "lo nuevo")
    private class Way(val text: String, val kind: Kind?) { val sound = Voice.sound("pon $text").removePrefix("pon").replace(" ", "") }
    private val ways = listOf(Way("", null), Way("a", Kind.ARTIST), Way("al", Kind.ARTIST), Way("la cancion", Kind.SONG), Way("music by", Kind.ARTIST), Way("songs by", Kind.ARTIST), Way("the playlist", Kind.LIST), Way("my playlist", Kind.LIST)) +
        music.flatMap { listOf(Way("$it de", Kind.ARTIST), Way("$it del", Kind.ARTIST), Way("$it de la", Kind.ARTIST), Way("$it de los", Kind.ARTIST)) } +
        listOf("la playlist", "mi playlist", "la lista", "mi lista", "la playlist de", "la lista de").map { Way(it, Kind.LIST) }
    private val starts = verbs.flatMap { v -> val s = Voice.sound("pon $v").removePrefix("pon").replace(" ", ""); ways.map { (s + it.sound) to it } }.distinctBy { it.first to it.second.kind }

    private const val VOWELS = "aeiou"
    private val near = listOf("mn", "bp", "td", "kg", "fb", "sj", "ij", "rl", "sd", "ub").flatMap { listOf(it, it.reversed()) }.toSet()
    private fun swap(a: Char, b: Char) = when { a == b -> 0f; a in VOWELS && b in VOWELS -> .45f; "$a$b" in near -> .5f; else -> 1f }
    private fun drop(c: Char) = if (c in VOWELS || c == 's' || c == 'n') .6f else .9f

    /** Lo que se parecen dos sonidos, de 0 a 1: cambiar una vocal cuenta la mitad que cambiar una consonante. */
    fun like(x: String, y: String): Float {
        if (x.isEmpty() || y.isEmpty()) return 0f
        var row = FloatArray(y.length + 1); for (j in 1..y.length) row[j] = row[j - 1] + drop(y[j - 1])
        for (i in 1..x.length) {
            val next = FloatArray(y.length + 1); next[0] = row[0] + drop(x[i - 1])
            for (j in 1..y.length) next[j] = minOf(row[j] + drop(x[i - 1]), next[j - 1] + drop(y[j - 1]), row[j - 1] + swap(x[i - 1], y[j - 1]))
            row = next
        }
        return 1f - row[y.length] / maxOf(x.length, y.length)
    }

    class Hit(val name: Name, val score: Float)
    private fun best(heard: String, names: List<Name>, kind: Kind?): Hit? {
        if (heard.length < 2) return null
        return names.asSequence().filter { (kind == null || it.kind == kind) && kotlin.math.abs(it.sound.length - heard.length) <= 2 + heard.length / 3 }
            .map { n -> Hit(n, maxOf(like(heard, n.sound), like(heard, n.whole)) + if (n.own) .06f else 0f) }.maxByOrNull { it.score }
    }
    /** Cuanto más corto, más se tiene que parecer. */
    private fun enough(h: Hit, heard: String, bare: Boolean = false) = h.score >= when { bare && !h.name.own -> .8f; heard.length <= 3 -> .8f; heard.length <= 5 -> .74f; else -> .7f }

    private val called = Regex("^\\W*(?:(?:oye|oyes|hey|hola|eh|ey)\\W+)?(?:melod[ií]as?|melody)\\W+(?=\\p{L}+\\W+\\p{L}|\\p{L}{6})", RegexOption.IGNORE_CASE)
    /** Palabras corrientes que no son el nombre de nadie. */
    private val plain = setOf("radio", "la radio", "una radio", "mi radio", "una emisora", "la emisora", "musica", "algo", "una cancion", "otra cancion", "otra", "lo que quieras", "la musica", "un podcast", "podcast", "the radio", "music", "something")
    private val open = setOf(Ask.Kind.FREE, Ask.Kind.ARTIST, Ask.Kind.SONG, Ask.Kind.PLAYLIST, Ask.Kind.FROM)
    /** Lo que se ha querido decir, lo más probable primero. Las órdenes, los estilos y lo demás no se tocan. */
    fun said(whole: String, names: List<Name>, en: Boolean): List<String> {
        val heard = whole.replace(called, "")
        val a = Voice.parse(heard, en); val w = Voice.plain(a.what)
        // «Pon música delferi» parece un estilo: solo si suena casi igual que un artista
        if (a.kind == Ask.Kind.MOOD && !Voice.isStyle(w)) return listOfNotNull(fix(heard, names, true), heard)
        if (a.kind !in open || a.by == Voice.WORDS || a.by == Voice.FILM || a.by == Voice.LIKE || w.isEmpty() || w in plain || Voice.isStyle(w)) return listOf(heard)
        return listOfNotNull(fix(heard, names), heard).distinct()
    }

    /** La frase con el nombre que más suena a lo oído; null si no se parece a ninguno (será algo que no tienes). */
    fun fix(heard: String, names: List<Name>, strict: Boolean = false): String? {
        val t = Voice.sound("pon $heard").removePrefix("pon").replace(" ", "")
        if (strict) return begin(t).filter { it.second.kind == Kind.ARTIST && it.second.text.length > 2 }.mapNotNull { (n, _) -> best(t.drop(n), names, Kind.ARTIST) }.maxByOrNull { it.score }?.takeIf { it.score >= .85f }?.name?.let(::order)
        // «Columbia de Quevedo»: cada mitad, con lo suyo
        Regex("^(.+) de(l)? (.+)$").find(Voice.plain(heard))?.let { m ->
            val left = start(flatAll(m.groupValues[1])).filter { it.second.kind == null || it.second.kind == Kind.SONG }.map { flatAll(m.groupValues[1]).drop(it.first) }
            val who = best(flatAll(m.groupValues[3]), names, Kind.ARTIST)?.takeIf { enough(it, flatAll(m.groupValues[3])) } ?: return@let
            if (left.isEmpty()) return@let
            if (ways.any { w -> w.kind == Kind.ARTIST && left.any { it + "de" == w.sound || it + "del" == w.sound } }) return@let
            val song = left.mapNotNull { l -> best(l, names, Kind.SONG)?.takeIf { enough(it, l) } }.maxByOrNull { it.score }
            val said = Voice.plain(heard).removeSuffix(" de${m.groupValues[2]} ${m.groupValues[3]}")
            return (if (song != null) "pon ${song.name.text}" else said) + " de " + who.name.text
        }
        fun pick(from: List<Pair<Int, Way>>) = from.mapNotNull { (n, w) -> t.drop(n).let { r -> best(r, names, w.kind)?.takeIf { enough(it, r, w.kind == null) } } }.maxByOrNull { it.score }?.name?.let(::order)
        return pick(start(t)) ?: pick(begin(t)) // «pong» solo si «pon» no da con nadie
    }
    private fun flatAll(t: String) = Voice.sound("pon $t").removePrefix("pon").replace(" ", "")
    private fun start(t: String) = starts.filter { (s, _) -> t.length > s.length && t.replace('m', 'n').startsWith(s.replace('m', 'n')) }.map { it.first.length to it.second }.distinct()

    /** Con ruido, «pon» se oye «con», «por», «pun» o «pong». */
    private val blurred = Regex("^[pkftb][oui](?:ng|nk|n|m|r|s)(?=.{3})")
    private fun begin(t: String) = start(t).ifEmpty { blurred.find(t)?.let { m -> start("pon" + t.drop(m.value.length)).map { (n, w) -> n - 3 + m.value.length to w } }.orEmpty() } +
        (if (t.startsWith("pong")) start("pon" + t.drop(4)).map { (n, w) -> n + 1 to w } else emptyList())

    private fun order(n: Name) = when (n.kind) { Kind.LIST -> "pon la playlist ${n.text}"; Kind.ARTIST -> "pon música de ${n.text}"; Kind.SONG -> "pon la canción ${n.text}" }
}
