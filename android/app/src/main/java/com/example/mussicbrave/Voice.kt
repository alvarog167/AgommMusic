package com.example.mussicbrave

import java.text.Normalizer

/** Lo que se ha pedido hablando. [what]: qué; [by]: de quién; [last]: lo último que ha sacado; [mixed]: en aleatorio. */
data class Ask(val kind: Kind, val what: String = "", val by: String = "", val last: Boolean = false, val mixed: Boolean = false) {
    enum class Kind {
        ANYTHING, LIKED, DOWNLOADS, RECENT, DISCOVER, RADAR, REPEAT, REWIND, MIX, PLAYLIST, ALBUM, ARTIST,
        /** «Música de…»: puede ser un artista («de Quevedo») o un estilo («de los 80»). */
        FROM,
        /** «Música para estudiar», «algo tranquilo». */
        MOOD,
        PODCAST, SONG,
        /** Un nombre a secas: puede ser cualquier cosa. */
        FREE, PAUSE, RESUME, NEXT, PREVIOUS
    }
}

/**
 * Entiende lo que se pide hablando: «pon la playlist Tecno Gym», «música de Quevedo», «el disco Motomami»… Sirve para el
 * micrófono de la app, para cuando la abre Gemini y para el asistente del coche.
 */
object Voice {
    private val marks = Regex("\\p{M}+")
    private val signs = Regex("[^\\p{L}\\p{N}]+")
    private val article = Regex("^(?:la|el|los|las|lo|mis?|tus?|una?|un[ao]s|my|the|your|an?) +(?=\\S)")

    /** Sin tildes, mayúsculas ni signos. */
    fun plain(t: String): String = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(marks, "").replace(signs, " ").trim()

    /** Sin el artículo de delante: «El Canto del Loco» y «canto del loco» son lo mismo. */
    fun bare(t: String): String = t.replace(article, "")

    /** Cuánto se parecen dos nombres, de 0 a 1, sin contar los espacios: «tecno gim» es casi «Tecno Gym». */
    fun alike(a: String, b: String): Float {
        val x = a.replace(" ", ""); val y = b.replace(" ", "")
        if (x.isEmpty() || y.isEmpty()) return 0f
        var row = IntArray(y.length + 1) { it }
        for (i in 1..x.length) {
            val next = IntArray(y.length + 1); next[0] = i
            for (j in 1..y.length) next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
            row = next
        }
        return 1f - row[y.length].toFloat() / maxOf(x.length, y.length)
    }

    // Lo que rodea a lo que se pide. El nombre de la app, como lo escriba el móvil: «agommmusic», «agom music», «a go music»…
    private const val APP = "a ?go ?m* ?m(?:iu|u)s\\w*"
    private const val WISH = "(?:me +)?(?:puedes|podrias|quiero|quisiera|querria|gustaria) +(?:que +)?(?:me +)?"
    private const val PUT = "pon(?:er|erme|me|nos|gas|ga)?|reproduce(?:me)?|reproducir|reproduzcas?"
    private const val VERB = "(?:$WISH)?(?:$PUT|toca(?:me|r)?|escuchar?|oir)"
    private const val VERB_EN = "(?:(?:can|could) you +|i (?:(?:would|d) )?(?:want|like|wanna) (?:to +)?)?(?:play(?: me)?|put on|listen to|hear|start)"
    private const val OPEN = "(?:abre|abrir|abreme|entra en|open) +(?:la +|the +)?(?:app +|aplicacion +)?(?:de +)?$APP(?: +(?:y|and))?"
    private val chat = Regex("^(?:(?:oye|hola|vale|venga|a ver|por favor|please|ok|okay|hey|ahora|pues|google|gemini|y|and) +)+(?=(?:$OPEN|$VERB|$VERB_EN)(?: |$))")
    private val open = Regex("^$OPEN(?: +|$)")
    private val here = Regex(" +(?:en|con|desde|in|on|with|from) +(?:la +|the +)?(?:app +|aplicacion +)?(?:de +)?$APP(?= |$)")
    private val thanks = Regex(" +(?:por favor|porfa|please|gracias|thanks|thank you)$")
    private val verb = Regex("^$VERB(?: +|$)")
    private val verbEn = Regex("^$VERB_EN(?: +|$)")
    private val sure = Regex("^(?:(?:$WISH)?(?:$PUT)|$WISH(?:escuchar|oir)) +(?=\\S)")

    private fun clean(said: String): String {
        var t = plain(said)
        while (true) { val n = t.replace(chat, "").replace(open, "").replace(here, "").replace(thanks, "").trim(); if (n == t) return t; t = n }
    }

    /** Si es una orden («pon…», «reproduce…») y no algo que buscar. [en]: también en inglés. */
    fun isOrder(said: String, en: Boolean = false): Boolean = clean(said).let { t -> sure.containsMatchIn(t) || en && verbEn.find(t)?.let { it.range.last + 1 < t.length } == true }

    private val controls = listOf(
        Ask.Kind.PAUSE to setOf("pausa", "pausala", "para", "parala", "parar", "pausar", "para la musica", "para la cancion", "pausa la musica", "quita la musica", "silencio", "callate", "stop", "pause", "pause the music", "stop the music"),
        Ask.Kind.RESUME to setOf("sigue", "seguir", "continua", "continuar", "reanuda", "reanudar", "sigue con la musica", "continua la musica", "sigue por donde iba", "lo que estaba sonando", "lo de antes", "donde lo deje", "por donde iba", "dale al play", "play", "resume", "continue", "keep playing"),
        Ask.Kind.NEXT to setOf("siguiente", "la siguiente", "siguiente cancion", "la siguiente cancion", "pasa", "pasala", "pasa la cancion", "pasa de cancion", "pasa esta", "salta", "salta esta", "salta la cancion", "otra", "otra cancion", "next", "next song", "skip", "skip this", "skip this song"),
        Ask.Kind.PREVIOUS to setOf("anterior", "la anterior", "cancion anterior", "la cancion anterior", "vuelve a la anterior", "previous", "previous song", "the previous song", "go back")
    )
    private val filler = setOf(
        "canciones", "musica", "temas", "lista", "listas", "playlist", "playlists", "todas", "todo", "todos", "la", "el", "los", "las", "lo", "mi", "mis", "tu", "tus", "un", "una", "algo",
        "de", "del", "que", "con", "a", "reproduccion", "my", "the", "your", "all", "of", "i", "songs", "music", "some"
    )
    private val lists = listOf(
        Ask.Kind.ANYTHING to setOf("", "una cancion", "alguna cancion", "cualquier cancion", "cualquier cosa", "cualquiera", "sea", "quieras", "a song", "something", "anything", "whatever"),
        Ask.Kind.LIKED to setOf("me gusta", "me gustas", "me gustan", "megusta", "gusta", "gustan", "favoritos", "favoritas", "favorita", "favorito", "preferidas", "like", "likes", "liked", "favorites", "favourites", "favorite", "favourite"),
        Ask.Kind.DOWNLOADS to setOf("descarga", "descargas", "descargada", "descargadas", "descargado", "tengo descargada", "tengo descargadas", "tengo descargado", "sin conexion", "sin internet", "download", "downloads", "downloaded", "offline"),
        Ask.Kind.RECENT to setOf("recientes", "recientemente", "escuchado recientemente", "escuchadas recientemente", "historial", "ultimas escuchadas", "ultimo escuchado", "ultimo he escuchado", "recent", "recently played", "history"),
        Ask.Kind.DISCOVER to setOf("descubrimiento semanal", "descubrimiento", "descubrimientos", "descubrimientos semanales", "discover weekly"),
        Ask.Kind.RADAR to setOf("radar", "radar novedades", "novedades", "release radar", "new releases"),
        Ask.Kind.REPEAT to setOf("en repeticion", "repeticion", "mas escuchadas", "mas escucho", "on repeat", "listen to most"),
        Ask.Kind.REWIND to setOf("capsula tiempo", "capsula", "time capsule", "repeat rewind")
    )
    private val numbers = listOf(listOf("uno", "one"), listOf("dos", "two"), listOf("tres", "three"), listOf("cuatro", "four"), listOf("cinco", "five"), listOf("seis", "six"))

    private const val OF = "(?:de|del|by|from|of)"
    private const val CALLED = "(?: +(?:llamad[oa]|que se llama|titulad[oa]|called|named))?"
    private val mixAtEnd = Regex("(?:^| +)(?:(?:en|in|on) +)?(?:modo +|orden +)?(?:aleatori[oa]|aleatoriamente|mezclad[oa]s?|shuffled?)$")
    private val mixAtStart = Regex("^(?:en +)?(?:modo +)?(?:aleatorio|shuffle) +(?=\\S)")
    private val mix = Regex("^(?:daily +|diario +)?mix(?: +diario| +daily)?(?: +numero| +number)? +(\\w+)$")
    private val playlist = Regex("^(?:playlists?|play list|lista(?: de (?:reproduccion|canciones|musica))?)$CALLED(?: +de| +del)? +(.+)$|^(.+?) +(?:playlist|play list)$")
    private val album = Regex("^(?:(?:ultimo|nuevo|latest|newest|new) +)?(?:album|disco|elepe|cd)(?: +nuevo| +mas reciente)?$CALLED +(.+)$|^(.+?) +album(?= |$)( +by +.+)?$")
    private val split = Regex("^(.*) $OF (.+?)$")
    private val artist = Regex("^(?:artista|cantante|grupo|banda|artist|band|singer)$CALLED +(.+)$")
    private val episode = Regex("^(ultimo +|nuevo +|latest +|last +|newest +|new +)?(?:episodio|capitulo|programa|episode)(?: +nuevo| +mas reciente)? +$OF +(?:(?:el|la|the) +)?(?:podcast +(?:de +)?)?(.+)$")
    private val podcast = Regex("^(?:podcasts?|poscast|postcast|potcast)$CALLED(?: +de)? +(.+)$|^(.+?) +podcast$")
    private val newest = Regex("^(?:ultim[oa]s?|nuev[oa]s?|latest|newest|new)(?: +(?:cancion|canciones|temas?|single|lanzamiento|musica|songs?|release|music))? +$OF +(.+)$")
    private val song = Regex("^(?:cancion|tema|song|track)$CALLED(?: +de)? +(.+)$")
    private val from = Regex("^(?:tod[ao]s? +)?(?:(?:las|los|la|lo|the) +)?(?:un poco de +|some +|all +)?(?:musica|canciones|temas|(?:grandes +)?exitos|mejor(?:es canciones)?|mas (?:escuchado|famoso|popular)|algo|cosas|todo|best|music|songs|something|(?:greatest +)?hits|tracks) +$OF +(.+)$")
    private val mood = Regex("^(?:algo +de +|un poco de +|some +)?(?:musica|canciones|algo|music|songs|something) +(.+)$|^(.+?) +(?:music|songs)$")

    /** [en]: la app está en inglés, así que «play» y compañía también son órdenes. */
    fun parse(said: String, en: Boolean = false): Ask {
        val t = clean(said)
        fun control(s: String) = controls.firstOrNull { s in it.second }?.first
        control(t)?.let { return Ask(it) }
        val order = (if (en) verbEn.find(t) else null) ?: verb.find(t)
        var rest = if (order == null) t else t.substring(order.range.last + 1).trim()
        control(rest)?.let { return Ask(it) }
        val whole = rest
        rest = rest.replace(mixAtEnd, "").replace(mixAtStart, "").trim()
        val mixed = rest != whole
        val core = rest.split(' ').filter { it !in filler }.joinToString(" ")
        lists.firstOrNull { core in it.second || rest in it.second }?.let { return Ask(it.first, mixed = mixed) }
        val ask = named(rest) ?: Ask(Ask.Kind.FREE, rest.replace(Regex("^al +"), "el ").replace(Regex("^a +(?=\\S)"), ""))
        return if (mixed) ask.copy(mixed = true) else ask
    }

    /** Lo que ya dice qué es: «la playlist…», «el disco…», «música de…». */
    private fun named(rest: String): Ask? {
        val b = bare(rest)
        fun got(r: Regex, s: String = b) = r.find(s)?.groupValues?.drop(1)
        got(mix)?.first()?.let { n -> (n.toIntOrNull() ?: (numbers.indexOfFirst { n in it } + 1)).takeIf { it in 1..9 } }?.let { return Ask(Ask.Kind.MIX, "$it") }
        got(playlist)?.let { g -> return Ask(Ask.Kind.PLAYLIST, g.first { it.isNotEmpty() }) }
        got(album)?.let { g ->
            val name = g[0].ifEmpty { g[1] + g[2] }
            Regex("^$OF +(.+)$").find(name)?.let { return Ask(Ask.Kind.ALBUM, by = it.groupValues[1], last = true) }
            return Ask(Ask.Kind.ALBUM, name, split.find(name)?.groupValues?.get(2).orEmpty())
        }
        got(artist)?.let { return Ask(Ask.Kind.ARTIST, it[0]) }
        got(episode)?.let { return Ask(Ask.Kind.PODCAST, it[1], last = it[0].isNotEmpty()) }
        got(podcast)?.let { g -> return Ask(Ask.Kind.PODCAST, g.first { it.isNotEmpty() }) }
        got(newest)?.let { return Ask(Ask.Kind.ARTIST, it[0], last = true) }
        got(song)?.let { return Ask(Ask.Kind.SONG, it[0]) }
        got(from, rest)?.let { return named(it[0]) ?: Ask(Ask.Kind.FROM, it[0]) }
        got(mood, rest)?.let { g -> return Ask(Ask.Kind.MOOD, g.first { it.isNotEmpty() }) }
        return null
    }
}
