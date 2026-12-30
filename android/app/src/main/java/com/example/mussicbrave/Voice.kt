package com.example.mussicbrave

import java.text.Normalizer

/**
 * Lo que se ha pedido hablando. [what]: qué; [by]: de quién; [last]: lo último que ha sacado; [mixed]: en aleatorio;
 * [n]: cuánto (tanto por ciento, segundos o, en una alarma, minutos desde medianoche); [first]: justo después de la que suena.
 */
data class Ask(val kind: Kind, val what: String = "", val by: String = "", val last: Boolean = false, val mixed: Boolean = false, val n: Int = 0, val first: Boolean = false) {
    enum class Kind {
        ANYTHING, LIKED, DOWNLOADS, FILES, RECENT, DISCOVER, RADAR, REPEAT, REWIND, MIX, PLAYLIST, ALBUM, ARTIST,
        /** «Música de…»: puede ser un artista («de Quevedo») o un estilo («de los 80»). */
        FROM,
        /** «Música para estudiar», «algo tranquilo». */
        MOOD,
        PODCAST,
        /** Una emisora de radio; vacío, la última. [first]: ha dicho que es una emisora; si no, puede ser otra cosa. */
        STATION, SONG,
        /** Un nombre a secas: puede ser cualquier cosa. */
        FREE, PAUSE, RESUME, NEXT, PREVIOUS,
        // Lo que no es poner algo: lo entiende Commands
        /** «+», «-», «=» o «on», con [n]. */
        VOLUME,
        LIKE, UNLIKE, HIDE,
        /** A una playlist, la que suena o la que diga [by]. */
        ADD, CREATE, QUEUE, SHUFFLE,
        /** «one», «all», «off» o «piece»: los últimos [n] segundos de la que suena. */
        LOOP,
        /** Dentro de [n] segundos, «end» (al acabar la canción), «off», «left» o «ask». */
        TIMER,
        /** «», «who», «next»… Con «bio» y «times», de quién o de qué canción en [by]; vacío, de la que suena. */
        WHAT,
        RESTART, SEEK, SPEED, RADIO, DOWNLOAD, CANCEL, HELP,
        /** Quitar la que suena de una playlist, y vaciar la cola. */
        REMOVE, CLEAR,
        /** Más del mismo «artist» o el «album» entero de la que suena. */
        SAME,
        /** No era esa: la siguiente que se le parezca. */
        OTHER,
        /** Una pantalla de la app; «search», con lo que hay que buscar en [by]. */
        OPEN,
        /** A la hora [n]; [what]: qué días, «off», «in» o «ask»; [by]: con qué música; [last]: ha dicho si es de la mañana o de la tarde; [first]: mañana. */
        ALARM,
        EQ,
        /** Que el asistente deje de escuchar. */
        OFF,
        /** Hablar por hablar: hola, gracias, un chiste… */
        TALK,
        /** Dejarlo como estaba; «play», volver a lo que sonaba. */
        UNDO,
        /** Un ajuste de la app: cuál en [what] y cómo dejarlo en [n] (0 o 1; segundos, calidad) o en [by] (el color). */
        SET,
        /** Seguir ([n] = 1) o dejar de seguir a alguien; vacío, a quien suena. [first]: un pódcast. */
        FOLLOW,
        /** Borrar una playlist. */
        DELETE,
        /** Cambiarle el nombre a una playlist, por [by]. */
        RENAME,
        /** Una playlist arriba en la biblioteca ([n] 1) o ya no (0). */
        PIN,
        /** Guardar el segundo por el que va («save») o poner uno guardado («play»), el último o el de la canción [by]. */
        MOMENT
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

    private val folds = listOf(
        "ph" to "f", "ch(?=[nlrt])" to "k", "qu(?=[ei])" to "k", "q" to "k", "c(?=[eiy])" to "s", "ch" to "#", "c" to "k", "z" to "s", "g(?=[eiy])" to "j", "gu(?=[ei])" to "g", "h" to "", "#" to "ch",
        "ll" to "i", "y" to "i", "v" to "b", "w" to "u", "x" to "s", "(.)\\1+" to "$1"
    ).map { (a, b) -> Regex(a) to b }

    /** Cómo suena, dé igual cómo se escriba: «techno jim» es «Tecno Gym» y «quebedo», «Quevedo». */
    fun sound(t: String): String = folds.fold(bare(plain(t))) { s, (a, b) -> s.replace(a, b) }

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
    private const val WISH = "(?:me +)?(?:puedes|podrias|quiero|quisiera|querria|queria|gustaria|apetece|apeteceria|necesito|tengo ganas de|vuelve(?:me)? a|empieza a) +(?:que +)?(?:me +)?"
    private const val PUT = "(?:me +)?pon(?:er|erme|melo|mela|me|nos|gas|ga|te|es)?|reproduce(?:me)?|reproducir|reproduzcas?"
    /** Con «quiero» o «dame», solo si lo que sigue es música seguro: «Dame tu cosita» es una canción. */
    private const val SOME = "(?=(?:algo|musica|canciones|temas|cosas|un poco de|una? (?:cancion|tema|playlist|lista|disco)|otr[oa]|mas|una de|some|something|music|a song|more|another)\\b)"
    private const val VERB = "(?:(?:$WISH)?(?:$PUT|toca(?:me|r)?|escuchar?|oir|dale (?:cana +)?(?:al?|con(?! todo\\b))|echame(?! (?:una mano|un cable|la culpa|de menos|cuenta|la bronca|agua|las cartas|el lazo)\\b)(?= \\S)|metele(?! (?:al?|con|sazon|candela|bellaco|que|mas|perreo|duro|flow|sabor)\\b)(?= \\S)|(?:tira|suelta|pincha|enchufa|clava)me(?! (?:la|el|al?|un|una|esta|esa)\\b)(?= \\S)|que +suenen?(?! +la +musica)(?= \\S)|hoy +toca|vamos +con)|(?:$WISH|dame +|echa(?:me|nos) +|busca(?:me)? +|empieza (?:con|por) +|sigue con +|vamos con +|ahora +|luego +|ensena(?:me)? +|muestra(?:me)? +|descubre(?:me)? +)$SOME)"
    private const val VERB_EN = "(?:(?:(?:can|could|would|will) (?:you|we|i) +(?:please +|just +)?|i (?:(?:would|d) )?(?:want|like|love|wanna|need)(?: you)? (?:to +)?|let s +|go ahead and +)?(?:play(?: me)?|put on|throw on|listen to|hear|start|blast(?= \\S))|(?:i m|i am) in the mood (?:for|to (?:hear|listen to))|(?:(?:how|what) about|(?:have |do )?(?:you |we )?(?:got|have) any(?!thing)|(?:switch|change)(?: it)? to)(?! (?:you|this|that|it|we|now|a|us)\\b)(?= \\S)|i (?:feel like|fancy) +(?:listening to|hearing|playing|$SOME)|(?:do )?you (?:got|have)(?= anything (?:by|from)\\b)|let (?:me|us) (?:hear|listen to)|lemme hear|(?:(?:give|find|get|hit) me(?: with)?|gimme|(?:i|we) (?:need|want|could use|(?:would|d) like)|let s (?:have|get)|spin|bump|drop|jam to|vibe to|crank up|(?:it s )?time for) +$SOME)"
    private const val OPEN = "(?:abre|abrir|abreme|entra en|open) +(?:la +|the +)?(?:app +|aplicacion +)?(?:de +)?$APP(?: +(?:y|and))?"
    private val chat = Regex("^(?:(?:oye|oyes|hola|vale|venga|anda|mira|a ver(?: si)?|por favor|porfa|please|ok|okay|hey|eh|ahora|pues|bueno|google|gemini|melodia|melody|tia|tio|y|and|que tal si|busca y|abre y|entra y|ve y|uh|um|uy|uf|buf|hm+|mm+|em|well|so|just|actually|(?:pues )?no se|mejor|si|claro|perfecto|genial|bien|entonces|then|now|instead|rather|you know what|guess what|alright|all right|yeah|yes|que(?= (?:me |nos )?(?:pongas?|reproduzcas?))|" +
        "(?:no )*(?:es[ao]|est[aeo]|ese) no|no(?: no)*(?= (?:pon(?:me|nos)?|reproduce|play|put on) )|no (?:not )?(?:this|that)(?: one)?|not (?:this|that)(?: one)?|no wait|no espera|cambia(?: de (?:musica|cancion|tema))?(?: y)?|(?:quita|para|apaga)(?:la|lo)?(?: (?:est[aeo]|es[aeo]|la musica|lo que suena))? y|quita(?:la|lo)? (?:est[aeo]|es[aeo])) +)+(?=(?:$OPEN|$VERB|$VERB_EN)(?: |$|(?<= )))")
    private val open = Regex("^$OPEN(?: +|$)")
    private val here = Regex(" +(?:en|con|desde|in|on|with|from) +(?:la +|the +)?(?:app +|aplicacion +)?(?:de +)?$APP(?= |$)")
    private val thanks = Regex(" +(?:por favor|porfa(?:vor)?|porfi|please|y (?:ya(?: esta)?|listo|punto|fuera)|and that s it)$|(?<! que| donde| quien| como| se| me| te| y| ahi| ella| el) +(?:anda|venga|guapa|tio|tia)$")
    private val ending = Regex("(?<=\\S) +(?:gracias|thanks|thank you)$")
    private val verb = Regex("^$VERB(?: +|$|(?<= ))")
    private val verbEn = Regex("^$VERB_EN(?: +|$|(?<= ))")
    private val sure = Regex("^(?:(?:$WISH)?(?:$PUT)|$WISH(?:escuchar|oir)) +(?=\\S)")
    private val courtesy = Regex("^(?:(?:por favor|porfa|porfi|please) +)+(?=\\S)")

    /** El móvil a veces parte lo que va junto: «quita la de Tecno Gym», «despierta me». */
    private val parted = listOf(
        Regex("\\b(quita|saca|borra|elimina|para|quitar|sacar|borrar)( me)? (la|lo)(?= (?:de|del|ya)\\b|$)"),
        Regex("\\b(anade|agrega|mete|guarda|apunta|manda|pasa|anadir|agregar|meter|guardar)( me)? (la|lo)(?= (?:a|al|en|para)\\b|$)"),
        Regex("\\b(sube|baja|para|pasa|salta|repite|reinicia|pausa|corta|cambia|descarga|quita|apaga|empieza|marca|pon)( me)? (la|lo)(?= (?:otra vez|de nuevo|un poco|un poquito|al|a|hasta|en|mas (?:alt|baj|fuerte|flojo|rapid|lent|despacio)[a-z]*)\\b|$)"),
        Regex("\\b(despierta|cuenta|recomienda|sorprende|avisa|ensena|recuerda|canta|anima|ayuda)() (me)(?= |$)"),
        Regex("\\b(pon)() (me)(?= (?:una?|algo|la|las|los|lo|mi|mis|otr[oa]|musica|canciones|temas)\\b)")
    )

    private fun clean(said: String): String {
        var t = parted.fold(Dialect.plain(plain(said))) { s, r -> s.replace(r) { m -> m.groupValues.drop(1).joinToString("") { it.trim() } } }
        while (true) { val n = t.replace(chat, "").replace(open, "").replace(here, "").replace(thanks, "").trim(); if (n == t) return t; t = n }
    }

    /** «Estoy triste, pon algo alegre»: lo que se pide viene después de decir por qué. En inglés «play» sale en muchos títulos. */
    private val late = Regex("(?<=\\S) (?:(?:y|pues|asi que|mejor|ahora|venga|anda|porfa) )*((?:pon(?:me|nos)?(?! pon\\b)|reproduce(?:me)?|quiero (?:oir|escuchar)|ensename) \\S.*)$")
    private val lateEn = Regex("(?<=\\S) (?:(?:so|and|just|please) )*((?:put on|play(?: me)?) (?:some|something|a|the|my|anything|music)\\b.*)$")
    /** Se corrige a mitad: «pon Columbia, no, mejor pon Quédate», «pon Columbia, digo Quédate», «no, Columbia no, quiero Quédate». */
    private val sorry = Regex("^(?:$VERB|$VERB_EN) *.+? (?:no (?:no )*(?:mejor|espera|perdona?|digo|que va)(?: no)?|(?:o|bueno|espera) (?:no )?mejor|mejor(?= pon)|(?:ay|uy|huy) perdon|(?<!\\b(?:te|lo|la|le|se|me|os|que|como|cuando|yo|si|no|ya|solo|nada) )digo|i mean|no wait|or rather|actually(?= (?:play|put)))(?: (?:pon(?:me)?|quiero|play|put on))? (?!(?:yo|que|nada|no)\\b)(\\S.*)$")
    private val notThat = Regex("^no (?!(?:me|te|se|lo|la|le|quiero|pongas|hay|es|era|puedo|tengo)\\b)(?:\\S+ ){1,4}no (?:quiero|queria|pon(?:me)?|he dicho|digo)(?: (?:a|la de))? (\\S.*)$")
    /** «Lo que tengo descargado, que no hay cobertura». */
    private val excuse = Regex("(?<=\\S) que (?:no (?:hay|tengo|tenemos)|me he quedado sin|estoy sin) (?:cobertura|internet|wifi|wi fi|datos|conexion|linea|senal|red).*$")
    /** «A mi hermana le gusta Tiroteo, ponla». */
    private val putIt = Regex("^(.+?) (?:y |pues )?(?:pon|reproduce)(?:la|lo|las|los|mela|melo|nosla|noslo)$|^(.+?) (?:(?:so|and|just|please) )*(?:play|put) (?:it|that|them)(?: on)?$")
    private val liking = Regex("^.*\\b(?:(?:me|te|le|nos|les) (?:gusta|encanta|mola|flipa|chifla)n?(?: (?:mucho|un monton|tambien))?|conoces|hay una que se llama|se llama|(?:really )?(?:loves?|likes?)|(?:(?:is|s|m|are) )?(?:into|obsessed with)|(?:have )?(?:you )?heard of|do you (?:know|have)|there s (?:a song|one)(?: called)?) (?=\\S)")
    private val while1 = Regex("^un (?:rato|ratito|momento|momentito|poquito) +(?=(?:a|al|de|del|con) )")
    private val again = Regex("^(?:otra vez|de nuevo|una vez mas) +(?!(?:de|del|con|en|a|al|desde) )(?=\\S)")
    // En inglés las cosas van al revés: «Drake's latest album» es «the latest album by Drake», y «put Halo on», «play Halo»
    private const val HEAD = "^((?:$VERB_EN +)?(?:some +(?:of +)?|all +(?:of +)?)?)"
    private val nobodys = "(?!(?:.+ )?(?:today|tonight|let|what|it|that|there|here|who|how|this|(?:this|last) (?:week|year|month|summer)|the (?:day|world|week|year|month)|children|kids?|men|women|valentine|new year) s )"
    private val turned = listOf(
        Regex("^(?:(?:(?:can|could|would|will) you +(?:please +)?|let s +)?(?:put|throw|stick|turn|whack) +)(?!(?:it|this|that|them|me|on|the (?:music|volume|sound))\\b)(.+?) +on$") to "play $1",
        Regex("$HEAD$nobodys(.+?) s +(?:(?:latest|newest|new|last|most recent) +)(?:album|record|ep)$") to "$1the latest album by $2",
        Regex("$HEAD$nobodys(.+?) s +(?:(?:latest|newest|new|last|most recent) +)(?:song|single|track|release|music|stuff|one)$") to "$1the latest song by $2",
        Regex("$HEAD$nobodys(.+?) s +(?:(?:greatest|best|biggest|top|most popular|most famous|own|old|older|other) +)?(?:songs|music|hits|stuff|tracks|tunes|discography|catalog)$") to "$1songs by $2",
        Regex("$HEAD(?:that|this) +(?:song|track|tune) +(?:called +|named +|titled +)?(?!(?:again|on|in|at|from|to|for|by|that|where|which|with|you|i|is|please|now|right|over|next|about|a|of|and|until|till|twice|louder)\\b)(.+)$") to "$1the song called $2",
        Regex("^(?:put|throw) +(?!(?:it|this|that|them|me|the (?:music|volume|sound))\\b)(.+?) +on +(?:shuffle|random)$") to "play $1 on shuffle",
        Regex("$HEAD(?:the +)?(?:a couple(?: of)?|a few|a bunch of|several|a lot of|lots of) +(.+?) +(songs|tracks|tunes|hits)$") to "$1$2 $3",
        Regex("^($VERB_EN +(?!(?:again|one more|once more)\\b).+?) +(?:again|one more time|once more)$") to "$1",
        Regex("(?<=\\S) +instead$") to ""
    )
    private val latestOf = Regex("$HEAD(?:(?:the|that) +)(?:new|newest|latest|most recent) +(.+?) +(song|single|track|album|record)$")
    private fun english(t: String): String {
        latestOf.find(t)?.let { m -> val (head, who, thing) = m.destructured; if (!isStyle(who) && who !in moods) return "${head}the latest ${if (thing == "album" || thing == "record") "album" else "song"} by $who" }
        return turned.fold(t) { s, (r, to) -> r.replace(s, to) }
    }
    /** «What's hot right now? Play it». */
    private val playIt = Regex("^(what s (?:hot|trending|popular|new|good|big|number one)\\b.*?|(?:the )?(?:top|hottest|biggest) .+?) (?:(?:so|and|just|please) )*(?:play|put) (?:it|that|them|some)(?: on)?$")
    /** «Rain sounds». */
    private const val NOISES = "rain|ocean|nature|forest|jungle|thunder(?:storm)?|storm|waves?|water|waterfall|fire(?:place)?|fan|birds?|sea|river|campfire|wind|cafe|coffee shop|crickets?|heartbeat|vacuum(?: cleaner)?|city|night"
    private val noise = Regex("^(?:the |some )?((?:$NOISES)(?: and (?:$NOISES))? (?:sounds?|noises?|ambien(?:ce|t))|sounds? of (?:the )?(?:$NOISES)|(?:white|brown|pink|green) noise)$")

    /** «Ponme esto, ¿puedes?»: con «could you… for me», lo del final sobra. */
    private val forMe = Regex("^(?:can|could|would|will) you .+ for me$")

    /** Si es una orden («pon…», «reproduce…») y no algo que buscar. [en]: también en inglés. */
    fun isOrder(said: String, en: Boolean = false): Boolean = clean(said).let { t -> sure.containsMatchIn(t) || en && verbEn.find(t)?.let { it.range.last + 1 < t.length } == true }

    private val controls = listOf(
        Ask.Kind.PAUSE to setOf("pausa", "pausala", "para", "parala", "parar", "pausar", "para la musica", "para la cancion", "pausa la musica", "quita la musica", "silencio", "callate", "ya", "ya para", "para un rato", "basta", "para ya", "detente", "apaga", "apagala", "apaga la musica", "pausa la cancion", "para esto", "stop", "stop it", "pause", "pause it", "pause the music", "stop the music", "shut up", "be quiet", "stop playing", "shut it off", "turn it off", "switch it off", "cut it off", "turn off the music", "cut the music", "kill the music", "silence"),
        Ask.Kind.RESUME to setOf("sigue", "seguir", "continua", "continuar", "reanuda", "reanudar", "sigue con la musica", "continua la musica", "sigue por donde iba", "lo que estaba sonando", "lo de antes", "donde lo deje", "por donde iba", "dale al play", "dale", "sigue sonando", "sigue asi", "vuelve a la musica", "quita la pausa", "play", "resume", "continue", "keep playing", "go on", "unpause", "resume playback", "resume the music", "continue the music"),
        Ask.Kind.NEXT to setOf("siguiente", "la siguiente", "siguiente cancion", "la siguiente cancion", "pasa", "pasala", "pasa la cancion", "pasa de cancion", "pasa esta", "salta", "salta esta", "salta la cancion", "otra", "otra cancion", "otra distinta", "pon otra", "pon otra cancion", "el siguiente", "siguiente tema", "pasa a la siguiente", "salta a la siguiente", "ve a la siguiente", "cambia", "cambiala", "cambia de cancion", "cambia la cancion", "quita esta", "quitala", "quita esta cancion", "no quiero esta", "la que sigue", "el que sigue", "pasa a la otra", "salta a la otra", "cambia a la otra", "ve a la otra", "vamos a la otra", "cambia a la que sigue", "pasa a la que sigue", "siguiente episodio", "el siguiente episodio", "next", "next song", "next one", "next track", "the next song", "next episode", "skip", "skip it", "skip this", "skip this song", "skip song", "change the song", "another song", "another one"),
        Ask.Kind.PREVIOUS to setOf("anterior", "la anterior", "cancion anterior", "la cancion anterior", "vuelve a la anterior", "la de antes", "pon la de antes", "la cancion de antes", "vuelve a la de antes", "episodio anterior", "tema anterior", "previous", "previous song", "the previous song", "previous one", "previous track", "previous episode", "go back", "last song", "go to the previous song", "go back to the previous song")
    )
    private val filler = setOf(
        "canciones", "musica", "temas", "lista", "listas", "playlist", "playlists", "todas", "todo", "todos", "la", "el", "los", "las", "lo", "mi", "mis", "tu", "tus", "un", "una", "algo",
        "de", "del", "que", "con", "a", "reproduccion", "my", "the", "your", "all", "of", "i", "songs", "music", "some"
    )
    private val lists = listOf(
        Ask.Kind.ANYTHING to setOf(
            "", "whatever", "una cancion", "cancion", "alguna cancion", "cualquier cancion", "cualquier cosa", "cualquiera", "sea", "quieras", "apetezca", "me guste", "me gusten", "otra cosa", "otras cosas", "otra musica", "otra", "distinto", "distinta", "diferente", "chulo", "chula", "guay", "bueno", "buena", "buenas", "guapo", "guapa", "bonito", "bonita", "decente", "mole", "este bien", "interesante", "ya", "maestro", "cool", "good", "nice", "musiquita", "un poco", "poco", "elige", "escoge", "decide", "cosas", "temazos", "temazo",
            "a song", "something", "anything", "whatever you want", "whatever you like", "you want", "you like", "anything you want", "something else", "else", "something different", "tunes", "something good", "something nice", "something cool", "something fun", "anything good", "anything nice", "chido", "chida", "chidas", "chevere", "bacano", "bacana", "bacan", "copado", "copada", "padre", "piola", "lindo", "linda", "chingon", "chingona", "vaina", "cualquier vaina", "good tunes", "nice tunes", "jams", "good jams", "beats", "bangers", "you choose", "you pick", "you decide", "surprise"
        ),
        Ask.Kind.LIKED to setOf(
            "tengo en me gusta", "tengo guardadas", "guardadas", "he guardado", "en me gusta", "me molan", "gustan mucho", "mas me gustan", "like most", "love", "saved", "me gusta", "me gustas", "me gustan", "megusta", "gusta", "gustan", "favoritos", "favoritas", "favorita", "favorito", "preferidas", "like", "likes", "liked", "favorites", "favourites", "favorite", "favourite"),
        Ask.Kind.DOWNLOADS to setOf("descarga", "descargas", "descargada", "descargadas", "descargado", "tengo descargada", "tengo descargadas", "tengo descargado", "sin conexion", "sin internet", "download", "downloads", "downloaded", "offline"),
        Ask.Kind.FILES to setOf("movil", "este movil", "tengo en movil", "tengo en este movil", "telefono", "este telefono", "tengo en telefono", "archivos", "archivos movil", "archivos telefono", "mp3", "mp3s", "mp3 movil", "phone", "this phone", "on phone", "on this phone", "files", "files on phone", "files on this phone"),
        Ask.Kind.RECENT to setOf("escuche ayer", "estaba escuchando ayer", "estuve escuchando", "escuchaba ayer", "ultimo escuche", "ultimo puse", "ultimo", "he escuchado hoy", "listened to yesterday", "was listening to yesterday", "recientes", "recientemente", "escuchado recientemente", "escuchadas recientemente", "historial", "ultimas escuchadas", "ultimo escuchado", "ultimo he escuchado", "recent", "recently played", "history"),
        Ask.Kind.DISCOVER to setOf("nuevo", "nueva", "nuevas", "nuevos", "no conozca", "no conozco", "no haya oido", "no haya escuchado", "no haya oido nunca", "no haya escuchado nunca", "nunca haya oido", "nunca haya escuchado", "nunca he oido", "something new", "new", "new music", "descubrimiento semanal", "descubrimiento", "descubrimientos", "descubrimientos semanales", "discover weekly"),
        Ask.Kind.RADAR to setOf("nuevo artistas", "nuevo de mis artistas", "novedades artistas", "ultimas novedades", "ultimos lanzamientos", "lanzamientos", "nuevos lanzamientos", "ha salido nuevo", "ha salido nuevo artistas", "hay nuevo", "hay nuevo artistas", "hay nuevo esta semana", "han sacado artistas", "han sacado nuevo artistas", "novedades hay", "ha sacado gente sigo", "ha sacado sigo", "han sacado sigo", "ha sacado nuevo gente sigo", "novedades semana", "novedades hoy", "novedades mes", "novedades esta semana", "nuevo semana", "nuevo esta semana", "ha salido esta semana", "ha salido", "new releases from artists", "latest releases", "what s new", "what s new this week", "what s new today", "what came out", "what came out this week", "what dropped this week", "anything new this week", "new music friday", "new this week", "new songs this week", "new music this week", "radar", "radar novedades", "novedades", "release radar", "new releases"),
        Ask.Kind.REPEAT to setOf("mas escuchado", "mas he escuchado", "escucho mas", "mas oigo", "suelo escuchar", "escucho siempre", "de siempre", "most played", "top", "listen to the most", "en repeticion", "repeticion", "mas escuchadas", "mas escucho", "on repeat", "listen to most"),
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
    private val song = Regex("^(?:cancion|tema|song|track)(?! +(?:by|from) +(?!the +(?:movie|film|show|series)\\b))(?: es[ae])?$CALLED(?: +(?:de|from))?(?: +(?:la|the) +(?:pelicula|peli|serie|movie|film|show|series)(?: +de)?)? +(.+)$")
    private val ofFilm = Regex(" (?:de la|from the|of the) (?:pelicula|peli|serie|movie|film|show|series) \\S")
    /** La música de una película, una serie o un juego: en [Ask.by] va [FILM]. */
    const val FILM = "@film"
    /** Lo que se ha dicho es un trozo de su letra. */
    const val WORDS = "@words"
    private val film = Regex("^(?:(?:la|una) +)?(?:bandas? sonoras?(?: original)?|bso|soundtrack|ost) +(?:de +la +(?:pelicula|peli|serie) +(?:de +)?|del +(?:juego|videojuego|anime) +(?:de +)?|de +|del +)(.+)$" +
        "|^(?:(?:la|las) +)?(?:musica|canciones) +(?:de +la +(?:pelicula|peli|serie)|del +(?:juego|videojuego|anime)) +(?:de +)?(.+)$" +
        "|^(?:the +)?(?:original +)?(?:soundtrack|ost|score) +(?:of|from|to|for) +(?:the +(?:movie|film|show|series|game) +)?(.+)$|^(?:the +)?(?:music|songs) +(?:of|from) +(?:the +)?(?:movie|film|show|series|game) +(.+)$|^(?:the +)?(.+?) +(?:original +)?(?:soundtrack|ost)$")
    /** «Una balada», «un bolero»: de eso, no una que se llame así. */
    private val oneStyle = Regex("^(?:una?|algun[ao]?|otr[oa]|an?|another) +(?:buen[ao]? +|good +)?(balada|bachata|salsa|ranchera|cumbia|rumba|sevillana|bolero|merengue|tango|vals|regueton|reggaeton|rock|rap|trap|dembow|perreo|flamenco|techno|tecno|house|blues|jazz|rocanrol|pasodoble|jota|copla|villancico|nana|buleria|corrido|fado|fandango|ballad)(?: +(.+))?$")
    /** «Some Coldplay songs»: Coldplay. Con cualquiera de estas no es de alguien. */
    private val manner = ("good great nice cool new old random funny different similar more other another same best top fast slow loud quiet soft hard hot cold classic modern spanish english french latin italian german american british mexican korean japanese summer winter spring autumn fall party romantic sad happy chill calm " +
        "relaxing upbeat energetic angry love dance dancing workout gym running study studying sleep sleeping kids children baby christmas halloween wedding birthday road trip driving car morning night evening sunday friday weekend background instrumental acoustic live piano guitar violin epic motivational inspirational feel movie film disney anime game video popular famous trending viral recent latest favorite favourite liked saved downloaded breakup heartbreak " +
        "traditional folk religious worship christian gospel holiday beach pool shower cooking dinner lunch breakfast coffee focus concentration meditation yoga spa nature rain my your the a an of for to in with and all some any this that these those").split(' ').toSet()
    private fun isWho(t: String) = !isStyle(t) && t !in moods && t.split(' ').none { it in manner || it in genres || Regex("\\d+s?").matches(it) }
    private val whoseEn = Regex("^(?:(?:a|an|one|some|any|another) +)?(.+?) +(?:songs?|tracks?|tunes?|music|hits)$")
    private const val FEEL = "triste|alegre|feliz|lent[ao]|romantic[ao]|movid(?:a|o|ita|ito)|marchos[ao]|relajante|relajad[ao]|tranquil(?:a|o|ita|ito)|suave|animad[ao]|potente|caner[ao]|motivadora?|melancolic[ao]|nostalgic[ao]|infantil|naviden[ao]|antigu[ao]|viej[ao]|clasic[ao]|pegadiz[ao]|bailable|sad|happy|slow|romantic|love|upbeat|relaxing|calm|chill|party|old|classic|christmas|kids|dance"
    private val oneFeel = Regex("^(?:una?|algun[ao]?|otr[ao]) +(?:buen[ao]? +)?(?:cancion|tema|temazo|cancioncita) +(?:muy +|mas +|bien +|un poco +|algo +)?($FEEL|(?:para|en) .+)$|^(?:an? +|another +)?(?:really +|very +|good +)?($FEEL) +(?:song|track|tune)$")
    private const val PLACE = "espana|mexico|argentina|colombia|chile|peru|ecuador|venezuela|uruguay|bolivia|estados unidos|francia|italia|alemania|inglaterra|reino unido|brasil|portugal|spain|the us|the uk"
    private const val NOW = "momento|ahora(?: mismo)?|hoy(?: en dia)?|actualidad|semana|este mes|mes|este ano|ano|radio|spotify|youtube|right now|now|today|this week|this month|this year|the moment"
    private const val WORLD = "mundo|mundial(?:es)?|global(?:es)?|the world|worldwide"
    private const val MOST = "(?:que +)?mas (?:suenan?|escuchad[oa]s?|oid[oa]s?|sonad[oa]s?|popular(?:es)?|viral(?:es)?|famos[oa]s?|se (?:escuchan?|oyen?|llevan?))"
    /** Lo que más se oye ahora, aquí o fuera. */
    private val hot = Regex("^(?:(?:el|la|los|las|lo|the) +)?(?:(?:lista +de +)?exitos|exitazos|hits|temazos|canciones|musica|temas|numeros? uno|top(?: +\\d+)?|$MOST|virales|charts|songs|music)(?: +(?:canciones|temas|exitos|$MOST))? +(?:(?:de|del|en|por|in|of|from) +)?(?:(?:el|la) +)?(?:($PLACE)|($WORLD)|(?:$NOW)|(tiktok))$")
    private val hotNow = Regex("^(?:(?:el|la|los|las|lo|the) +)?(?:top(?: +(?:hits|songs|charts|canciones))?(?: +\\d+)?(?: +(?:hits|songs|canciones))?|top (?:hits|songs|charts)|(?:que +)?mas (?:suenan?|viral(?:es)?|popular(?:es)?|sonad[oa]s?|se (?:escuchan?|oyen?|llevan?))|virales|exitos(?: +actuales)?|exitazos|numeros? uno|charts|hits|to ?day ?s (?:(?:top|biggest|hottest) )?(?:hits|songs|tracks|music)|(?:latest|current|biggest|hottest) (?:hits|songs|tracks)(?: right now| now| today)?|what s (?:hot|popular|trending)(?: right now| now| today)?|trending(?: songs| music| now)?)$")
    /** «Algo parecido a Vetusta Morla»: en [Ask.by] va [LIKE]. */
    const val LIKE = "@like"
    private val current = Regex("(?:est|es)[aeo](?: (?:cancion|tema|misma))?|la que (?:suena|esta sonando)|lo que (?:suena|esta sonando)|this(?: (?:song|one|track))?|that(?: (?:song|one|track))?")
    private const val THINGS = "(?:algo|musica|canciones|temas|cosas|grupos|artistas|cantantes|gente|something|music|songs|artists|bands|stuff)"
    private val near = Regex("^$THINGS(?: +(?:de +)?$THINGS)? +(?:que +(?:se +)?(?:parezcan?|parecen?|suenen?|suenan?) +(?:al?|como)|parecid[oa]s? +al?|similar(?:es)? +al?|(?:del|al|con el) +estilo +(?:del?|a)|en +la +(?:linea|onda) +de|(?:al +)?estilo) +(.+)$" +
        "|^(?:la +|una +)?radio +(?:del? +)(?:artista +|grupo +)?(.+)$|^$THINGS +(?:similar +to|like|in +the +style +of|that +sounds? +like) +(.+)$|^(?:the +)?(?!.*\\b(?:la|the|my|mi|una|a|on|in|your|tu|en|love|no) +radio$)(.+?) +radio$")
    /** Una emisora: «la emisora Dial» lo dice seguro; «la radio los 40», «Kiss FM» o «Cadena 100», casi. Radio Futura y Radio Ga Ga son música. */
    private val station = Regex("^(?:(?:la|una|the|a) +)?(?:emisora|radio +station|station)(?: +(?:de|llamada|que +se +llama|called))? +(.+?)(?: +(?:en +directo|en +vivo|live))?$")
    private val onRadio = Regex("^(?:la +radio +(?!(?:del?|con|para|que|como) )(.+?)|(?:la +|el +|the +)?(cadena +(?:100|dial|ser|cope|energia)|radio +nacional(?: +de +espana)?|radio +(?!(?:del?|ga|gaga|futura|tarifa|macande|song|edit|for|from|based|of|en|con|para)\\b)[^ ]+(?: +[^ ]+)?|[^ ]+(?: +[^ ]+)? +fm|onda +cero|rne(?: *\\d)?|cope))(?: +(?:en +directo|en +vivo|live))?$")
    /** «Un remix de Columbia», «la versión acústica de Shallow»: el nombre y, detrás, cómo. */
    private val inWay = Regex("^(?:(?:el|la|un|una|algun|the|a|an) +)?(?:cancion +)?((?:version +|directo|remix|acoustic +version|live +version|remix(?:ed)? +version|cover)(?:en +)?(?:directo|vivo|acustic[oa]|instrumental|salsa|bachata|flamenc[oa]|original|larga|lenta)?) +(?:de|del|of) +(?=\\S)(.+)$")
    /** «Música de películas»: de las películas, no de alguien. */
    private val screens = Regex("(?:las |los )?(?:pelis?|peliculas?|cine|series?|videojuegos?|juegos|anime|dibujos(?: animados)?|anuncios|musicales|movies|films|tv shows|video games|musicals)(?: .*)?")
    /** «Mi lista esa de Tecno Gym». */
    private val thatOne = Regex("^(?:es[ae]|est[ae]|mia) +(?:(?:de|del|que se llama|llamada) +)?(?=\\S)")
    /** «Tecno Gym, que es una lista mía». */
    private val mine = Regex("^(.+?) +que +(?:es|son)(?: +(?:una|la|mi|un|de))*(?: +(?:una|la))? +(?:lista|playlist)s?(?: +(?:mia|que tengo|de las mias|de reproduccion|que hice).*)?$")
    /** «Esa de Quevedo que se llama Columbia». */
    private val titled = Regex("^(?:(?:la|el|una?|es[ae]|est[ae])(?: +(?:cancion|tema))?|cancion|tema|algo) +(?:de|del) +(.+?) +(?:que +se +(?:llama|titula)|llamad[ao]|titulad[ao]) +(.+)$")
    /** «Música de Estopa para el coche»: Estopa. */
    private val purpose = Regex(" +para +(?:(?:el|la|los|las|mi|un|una|ir +(?:en|al|a la)) +)*(?:coche|viaje|carretera|fiesta|cena|gimnasio|gym|ducha|playa|camino|trabajo|\\w+(?:ar|er|ir)(?:me|nos|se)?)$")
    /** «Motomami entero»: el disco, no la canción. */
    private val whole = Regex("^(?:(?:el +)?(?:disco|album|cd) +)?(.+?) +(?:al +complet[oa]|enter[oa]|enterit[oa]|complet[oa]|de principio a fin|del tiron)$|^(?:el +)?(?:disco|album|cd) +(?:enter[oa]|complet[oa]) +(?:de +)?(.+)$|^(?:the +)?(?:whole|entire|full|complete) +(?:(?:album|record) +)?(.+?)(?: +album| +record)?$")
    private val news = Regex("(?:(?:las|unas|the|el) +)?(?:(?:ultimas +)?noticias|(?:latest +)?news|telediario|informativo|parte)(?: +de +(?:hoy|la (?:manana|noche|tarde)|espana|ultima hora)| +today)?")
    private val works = Regex("^(?:tod[ao] +)?(?:(?:la|the) +)?(?:discografia|discography)(?: +complet[ao]| +enter[ao])? +$OF +(.+)$")
    /** Se sabe lo que dice, no cómo se llama. */
    private val lyric = Regex("^(?:(?:la|una|el|esa|ese|the|that) +)?(?:(?:cancion|tema|song|one|track) +)?(?:(?:esa|ese) +)?(?:que|that|which) +(?:dice|hace|empieza|va|canta|goes|says|starts)(?: +(?:asi(?: como)?|como|algo asi como|lo de|eso de|por|like|with))* +(.+)$")
    /** «La de Despacito», «una que se llama Despacito». */
    private val theOne = Regex("^(?:la|el|una|esa|ese|the one) +(?:de|que se llama|llamada|titulada|called) +(.+)$")
    private val from = Regex("^(?:tod[ao]s? +)?(?:(?:las|los|la|lo|the) +)?(?:un poco de +|some +|all +)?(?:musica|canciones|temas|(?:grandes +)?exitos|temazos|mejor(?:es(?: +(?:canciones|temas|exitos))?)?|mas (?:escuchado|famoso|popular)|algo(?: mas)?|cosas|todo|anything|everything|stuff|all(?: the)? (?:songs|music)|(?:un[ao]s?|otr[oa]s?|algun[ao]s?|mas)(?: +(?:canciones|cancion|temas?|musica|cosas|temazos?))?|best|music|songs|something|(?:greatest +)?hits|tracks|(?:another|more|one|a|other)(?: +(?:one|song|songs|music|track))?) +$OF +(.+)$")
    private val mood = Regex("^(?:algo +de +|un poco de +|some +)?(?:musica|canciones|algo|music|songs|something) +(.+)$|^(.+?) +(?:music|songs)$")

    /** Si dice que se ponga algo («pon», «quiero escuchar», «play»), o solo el nombre. */
    fun hasVerb(said: String): Boolean = clean(said).let { verb.containsMatchIn(it) || verbEn.containsMatchIn(it) }

    /** Que pide que se ponga algo, aunque lo diga después de otra cosa: «estoy triste, pon algo alegre». */
    fun asks(said: String, en: Boolean = false): Boolean = hasVerb(said) || clean(said).let { late.containsMatchIn(it) || putIt.matches(it) || notThat.containsMatchIn(it) || en && (lateEn.containsMatchIn(it) || playIt.matches(it) || english(it) != it) }

    private val name = Regex("(?:(?:oye|oy|hoy|hey|ay|o|oi) ?)?(?:me ?lo ?dia|melodias?|melody|melodi|mi lo dia|melo dia)")
    private val piece = Regex("(?:e?lo ?dia|o?dia|[ldv]?ia|dias?|ya|ella|mira|ahi|ay|hay|e?lody|o?dy|lady|body|dee|the|di|[ade])")

    /** Con estas sí que puede empezar una orden: «a tope», «the next song». */
    private val real = setOf("a", "e", "d", "the", "ya")

    /** Sin lo que haya quedado del nombre del asistente: «día pon Columbia». */
    fun unnamed(said: String): String {
        fun isOrder(s: String) = hasVerb(s) || parse(s, true, true).kind !in setOf(Ask.Kind.FREE, Ask.Kind.CANCEL)
        val words = said.trim().split(Regex("\\s+")); val whole = isOrder(said)
        for (k in minOf(5, words.size) downTo 1) {
            val start = plain(words.take(k).joinToString(" ")); val rest = words.drop(k).joinToString(" ")
            if (name.matches(start) || piece.matches(start) && rest.isNotEmpty() && isOrder(rest) && (!whole || start !in real && parse(rest, true, true) == parse(said, true, true))) return rest.replaceFirstChar { it.uppercase() }
        }
        return said.trim()
    }

    /** Un rato, en segundos, dicho a secas. */
    fun span(said: String): Int? = Commands.answer(clean(said))

    /** Una hora dicha a secas, como alarma: «a las ocho y media». */
    fun clock(said: String): Ask? = Commands.alarm(clean(said))

    /** Como se ha dicho [what], con sus tildes y mayúsculas: las palabras de [said] que lo forman. */
    fun written(said: String, what: String): String {
        val words = said.trim().trimEnd('.', '?', '!', ',').split(Regex("\\s+")); val n = what.split(' ').size
        for (i in 0..words.size - 1) for (k in i + 1..minOf(words.size, i + n)) if (plain(words.subList(i, k).joinToString(" ")) == what) return words.subList(i, k).joinToString(" ").trim('«', '»', '"', ',').replaceFirstChar { it.uppercase() }
        return what.replaceFirstChar { it.uppercase() }
    }

    /** «Todo de ti» es una canción, no alguien. */
    private val whom = setOf("ti", "mi", "vos", "ella", "el", "nosotros", "you", "me", "us", "her", "him", "dos", "tres", "mil", "tantas", "esas", "esos", "esas noches", "la una")

    private val genres = ("rock pop regueton reggaeton regeton rap trap tecno techno house electronica electro salsa bachata merengue cumbia flamenco flamenquito jazz blues clasica clasicos metal heavy punk indie soul funk disco kpop dembow soundtracks classical cumbias salsas bachatas merengues tangos vallenato vallenatos sinaloense milongas cuarteto cuartetos huapangos corridos rancheras ranchera boleros bolero " +
        "lofi ambient latino latina latin urbano country reggae ska rnb edm dubstep trance hardstyle hardcore phonk afrobeat afrobeats villancicos baladas tango folk grunge drill rumba rumbas sevillanas bandas sonoras hiphop nanas copla coplas jotas bulerias soleares fandangos pasodobles saetas mariachi mariachis fado fados gospel opera sardanas muneiras muineiras perreo eighties nineties seventies sixties ballads lullabies oldies 80 90 70 60 80s 90s 70s 60s 2000s ochenta noventa setenta sesenta ochentera noventera ochentero noventero").split(' ').toSet()
    private val eras = ("de del los las la el y en para anos ano the of and from antiguo antigua antiguos viejo vieja clasico clasica nuevo nueva actual espanol espanola ingles tranquilo tranquila suave duro dura bueno buena 50 2000 2010 50s cincuenta dos mil old school new classic good hits exitos hip hop lo fi k r b drum bass bossa nova romantico romantica romanticos romanticas flamencos flamencas infantiles tristes alegres lentos lentas " +
        "nacional nacionales argentino mexicano mexicana colombiano banda duranguense tumbados tumbado beats movie film norteno nortena nortenas pal rico ricas progresivo alternativo comercial melodico instrumental remix fiesta relajante fusion chill acustico acustica").split(' ').toSet()
    /** Un estilo que se dice con el nombre de sus canciones: «baladas», «boleros antiguos». */
    fun isOne(t: String) = isStyle(t) && t.split(' ').first().let { it.endsWith("s") && it.length > 4 }
    /** Un estilo o una época y nada más: «rock de los 80», «reguetón antiguo». */
    fun isStyle(t: String) = t.split(' ').let { w -> w.all { it in genres || it in eras } && (w.any { it in genres } || Regex("hip hop|lo fi|k pop|r b|drum and bass|bossa nova|2000|2010|dos mil").containsMatchIn(t)) }
    private val moods = setOf(
        "fiesta", "despecho", "asado", "parrillada", "playa", "previa", "baile", "bailar", "relax", "relajacion", "meditacion", "meditar", "estudio", "estudiar", "concentracion", "dormir", "amor", "desamor", "cuna", "verano", "navidad", "gimnasio", "gym", "entrenar", "entrenamiento", "cena", "ambiente", "fondo", "buen rollo", "chill", "discoteca", "piano", "party", "dance", "sleep", "study", "love", "christmas", "summer", "workout", "halloween", "cumpleanos", "boda", "coche", "viaje", "playa"
    )

    /**
     * [en]: la app está en inglés, así que «play» y compañía también son órdenes. [orders]: también vale lo que no es poner
     * algo (subir el volumen, me gusta…); si no, es que se está buscando qué poner.
     */
    fun parse(said: String, en: Boolean = false, orders: Boolean = false): Ask {
        val heard = clean(said).let { c -> c.replace(excuse, "").let { s -> (sorry.find(s) ?: notThat.find(s))?.let { "pon " + it.groupValues.last { g -> g.isNotEmpty() } } ?: s } }
        fun control(s: String) = controls.firstOrNull { s in it.second }?.first
        control(heard)?.let { return Ask(it) }
        // «A mi hermana le gusta Tiroteo, ponla», «my mom loves Shallow, play it»
        putIt.find(heard)?.groupValues?.drop(1)?.first { it.isNotEmpty() }?.takeIf { liking.containsMatchIn(it) }?.replace(liking, "")?.takeIf { !current.matches(it) && it !in setOf("it", "esa", "esta", "el", "ella", "them", "him", "her") }?.let { return parse("pon $it", en, orders) }
        if (en) playIt.find(heard)?.let { return parse("play " + it.groupValues[1], true, orders) }
        if (orders) Commands.parse(heard, ::control)?.let { return it }
        val t = if (en) english(heard) else heard
        val order = (if (en) verbEn.find(t) else null) ?: verb.find(t)
        if (order == null) putIt.find(t)?.let { return parse("pon " + it.groupValues.drop(1).first { g -> g.isNotEmpty() }.replace(liking, ""), en, orders) }
        if (order == null) (late.find(t) ?: if (en) lateEn.find(t) else null)?.let { m ->
            val ask = parse(m.groupValues[1], en, orders)
            // «Estoy estudiando, ponme algo»: algo para estudiar
            return (if (ask.kind == Ask.Kind.ANYTHING) parse(t.substring(0, m.range.first), en, true).takeIf { it.kind == Ask.Kind.MOOD } else null) ?: ask
        }
        var rest = (if (order == null) t else t.substring(order.range.last + 1).trim()).let { if (order == null) it else it.replace(again, "").replace(while1, "").let { r -> if (Regex("(?:melo|mela) *$").containsMatchIn(order.value)) r.replace(Regex("^(?:algo +)?de +(?=\\S)"), "") else r } }.let { if (forMe.matches(t)) it.removeSuffix(" for me") else it }.replace(courtesy, "").let { if (order == null) it else it.replace(ending, "") }
        control(rest)?.let { return Ask(it) }
        val whole = rest
        rest = rest.replace(mixAtEnd, "").replace(mixAtStart, "").trim()
        val mixed = rest != whole
        val core = rest.split(' ').filter { it !in filler }.joinToString(" ")
        if (rest == "love songs") return Ask(Ask.Kind.MOOD, "love", mixed = mixed)
        lists.firstOrNull { core in it.second || rest in it.second }?.let { return Ask(it.first, mixed = mixed) }
        val ask = named(rest) ?: rest.replace(Regex("^al +"), "el ").replace(Regex("^(?:a|some|unas|unos|algunas|algunos|pur[oa]s?|varias|varios|mucha|mucho) +(?=\\S)"), "").let { s -> (if (s == rest) null else named(s)) ?: Ask(Ask.Kind.FREE, s) }
        return if (mixed) ask.copy(mixed = true) else ask
    }

    /** Una de las cosas que pide y las palabras con que la pide. */
    class Part(val ask: Ask, val said: String)

    private val blank = Regex("\\s+")
    private val also = setOf("y", "and", "luego", "then", "despues")
    /** Lo que puede ir detrás de otra cosa: «pon Quevedo y sube el volumen». */
    private val second = setOf(
        Ask.Kind.VOLUME, Ask.Kind.LIKE, Ask.Kind.UNLIKE, Ask.Kind.ADD, Ask.Kind.CREATE, Ask.Kind.QUEUE, Ask.Kind.SHUFFLE, Ask.Kind.LOOP, Ask.Kind.TIMER, Ask.Kind.DOWNLOAD, Ask.Kind.SPEED, Ask.Kind.NEXT, Ask.Kind.PREVIOUS, Ask.Kind.OPEN, Ask.Kind.ALARM, Ask.Kind.EQ, Ask.Kind.REMOVE, Ask.Kind.SET, Ask.Kind.FOLLOW
    )
    /** Lo que se dice de un tirón, sin «y»: «me gusta, añádela a Verano». */
    private val loose = setOf(Ask.Kind.LIKE, Ask.Kind.VOLUME, Ask.Kind.SHUFFLE, Ask.Kind.LOOP, Ask.Kind.DOWNLOAD)

    /** «Búscame Columbia y ponla». */
    private val seek = Regex("^(?:busca|encuentra|search|find|look)(?:me)?(?: (?:for|up))? (.+) (?:y|and) (?:pon|reproduce|play|start)(?:la|lo|las|los|me|mela|melo)?(?: it| them)?$")

    /** Todo lo que pide en una frase, en orden. */
    fun orders(said: String, en: Boolean = false): List<Part> {
        seek.find(clean(said))?.let { return listOf(Part(parse("pon " + it.groupValues[1], en), said)) }
        val words = said.trim().split(blank)
        fun exact(s: String) = clean(s).let { t -> controls.firstOrNull { t in it.second }?.let { Ask(it.first) } ?: Commands.exact(t) { r -> controls.firstOrNull { r in it.second }?.first } }
        // Sin una «y» de por medio, solo si junto no significa nada
        val run by lazy { !hasVerb(said) && exact(said) == null }
        for (i in 1 until words.size) {
            val joined = plain(words[i]).let { it == "y" || it == "and" }
            if (!joined && !run) continue
            val left = words.take(i).joinToString(" "); val right = words.drop(i).dropWhile { joined && plain(it) in also }.joinToString(" ")
            if (right.isEmpty()) continue
            val b = exact(right)
            if (joined) {
                val plays = b == null && hasVerb(right) && parse(right, en).let { it.kind != Ask.Kind.FREE || it.what.isNotEmpty() }
                if (b?.kind !in second && !plays) continue
                val a = exact(left)
                if (a == null && !hasVerb(left)) continue
                // «Quita esto y pon a Rosalía»: solo lo segundo
                if (plays && a?.kind in setOf(Ask.Kind.NEXT, Ask.Kind.PAUSE, Ask.Kind.OTHER, Ask.Kind.CANCEL)) return orders(right, en)
                // «Crea la playlist Coche y añádela»
                if (a?.kind == Ask.Kind.CREATE && b?.kind == Ask.Kind.ADD && b.what.isEmpty()) return listOf(Part(a.copy(first = true), left))
                if (exact(said).let { it != null && it.kind !in named }) continue
                return orders(left, en) + orders(right, en)
            } else if (b != null && b.kind in second && b.kind != Ask.Kind.NEXT) {
                val a = exact(left)
                if (a != null && a.kind in loose && a.kind != b.kind) return listOf(Part(a, left)) + orders(right, en)
            }
        }
        return listOf(Part(parse(said, en, true), said))
    }
    /** Las que llevan un nombre: se quedarían también con lo que va detrás de la «y». */
    private val named = setOf(Ask.Kind.FOLLOW, Ask.Kind.DELETE, Ask.Kind.PIN, Ask.Kind.RENAME, Ask.Kind.CREATE, Ask.Kind.ADD, Ask.Kind.QUEUE, Ask.Kind.REMOVE, Ask.Kind.DOWNLOAD, Ask.Kind.OPEN, Ask.Kind.ALARM, Ask.Kind.PODCAST, Ask.Kind.STATION)

    /** Lo que ya dice qué es: «la playlist…», «el disco…», «música de…». */
    private fun named(rest: String): Ask? {
        val b = bare(rest)
        station.find(rest)?.let { return Ask(Ask.Kind.STATION, it.groupValues[1], first = true) }
        onRadio.find(rest)?.let { m -> return Ask(Ask.Kind.STATION, m.groupValues.drop(1).first { it.isNotEmpty() }) }
        mine.find(rest)?.let { return Ask(Ask.Kind.PLAYLIST, bare(it.groupValues[1]).replace(Regex("^(?:de|del) +(?=\\S)"), "")) }
        titled.find(rest)?.let { m -> return Ask(Ask.Kind.FREE, m.groupValues[2] + " de " + m.groupValues[1]) }
        fun got(r: Regex, s: String = b) = r.find(s)?.groupValues?.drop(1)
        got(lyric, rest)?.let { return Ask(Ask.Kind.SONG, it[0], by = WORDS) }
        got(film, rest)?.let { g -> return Ask(Ask.Kind.ALBUM, g.first { it.isNotEmpty() }, by = FILM) }
        got(near, rest)?.let { g -> g.first { it.isNotEmpty() }.replace(Regex("^(?:la|las|los|lo|el|a)(?: +(?:musica|canciones|estilo))? +del? +"), "").takeIf { it !in setOf("la", "el", "mi", "una") }?.let { return if (current.matches(it)) Ask(Ask.Kind.RADIO) else Ask(Ask.Kind.FROM, it, by = LIKE) } }
        got(inWay, rest)?.let { (way, name) -> return Ask(Ask.Kind.SONG, "$name ${way.trim()}") }
        if (rest in setOf("la cancion del verano", "cancion del verano")) return Ask(Ask.Kind.MOOD, "verano")
        if (news.matches(rest)) return Ask(Ask.Kind.PODCAST, "noticias", last = true)
        got(works, rest)?.let { return Ask(Ask.Kind.ARTIST, it[0]) }
        got(whole, rest)?.first { it.isNotEmpty() }?.takeIf { it.substringAfterLast(' ') !in setOf("vida", "noche", "mundo", "dia", "corazon", "ano") }?.let { w -> return named(w)?.takeIf { it.kind == Ask.Kind.PLAYLIST || it.kind == Ask.Kind.ALBUM } ?: Ask(Ask.Kind.ALBUM, w) }
        got(hot, rest)?.let { (place, world, net) -> return Ask(Ask.Kind.MOOD, if (place.isNotEmpty()) "exitos $place" else if (world.isNotEmpty()) "exitos mundiales" else if (net.isNotEmpty()) "exitos $net" else "exitos") }
        if (hotNow.matches(rest)) return Ask(Ask.Kind.MOOD, "exitos")
        got(oneStyle, rest)?.let { (style, more) ->
            val all = if (style == "mariachi") style else style + "s"; val of = Regex("^$OF +(.+)$").find(more)?.groupValues?.get(1)
            if (of != null && !isStyle(of) && of !in moods) return Ask(Ask.Kind.FROM, of)
            if (more.isEmpty() || of != null || isStyle("$all $more") || Regex(FEEL).matches(more)) return Ask(Ask.Kind.MOOD, "$all $more".trim())
        }
        got(oneFeel, rest)?.let { g -> return Ask(Ask.Kind.MOOD, g.first { it.isNotEmpty() }) }
        if (rest in setOf("romanticas", "tristes", "alegres", "movidas", "movidos", "lentas", "viejitas", "bailables", "relajantes", "tranquilas", "suaves", "marchosas", "para bailar", "para llorar")) return Ask(Ask.Kind.MOOD, rest)
        got(noise, rest)?.let { return Ask(Ask.Kind.MOOD, it[0]) }
        purpose.find(rest)?.let { m -> if (isStyle(rest.substring(0, m.range.first))) return Ask(Ask.Kind.MOOD, rest) } // «cumbias para bailar»
        if (isStyle(rest)) return if (Regex("(?:la|el) \\S+").matches(rest)) null else Ask(Ask.Kind.MOOD, rest) // «La Bachata» es una canción
        got(mix)?.first()?.let { n -> (n.toIntOrNull() ?: (numbers.indexOfFirst { n in it } + 1)).takeIf { it in 1..9 } }?.let { return Ask(Ask.Kind.MIX, "$it") }
        got(playlist)?.let { g -> return Ask(Ask.Kind.PLAYLIST, g.first { it.isNotEmpty() }.replace(thatOne, "")) }
        got(album)?.let { g ->
            val name = g[0].ifEmpty { g[1] + g[2] }
            Regex("^$OF +(.+)$").find(name)?.let { return Ask(Ask.Kind.ALBUM, by = it.groupValues[1], last = true) }
            return Ask(Ask.Kind.ALBUM, name, split.find(name)?.groupValues?.get(2).orEmpty())
        }
        got(artist)?.let { return Ask(Ask.Kind.ARTIST, it[0]) }
        got(episode)?.let { return Ask(Ask.Kind.PODCAST, it[1], last = it[0].isNotEmpty()) }
        got(podcast)?.let { g -> return Ask(Ask.Kind.PODCAST, g.first { it.isNotEmpty() }) }
        got(newest)?.let { return Ask(Ask.Kind.ARTIST, it[0], last = true) }
        got(song)?.let { return Ask(if (it[0] in moods && rest != b) Ask.Kind.MOOD else Ask.Kind.SONG, it[0], by = if (ofFilm.containsMatchIn(b)) FILM else "") } // «una canción de amor»
        got(from, rest)?.let { g -> if (g[0] !in whom) { val who = purpose.find(g[0])?.let { g[0].substring(0, it.range.first) }?.takeIf { !isStyle(it) && it !in moods } ?: g[0]; return named(who) ?: if (screens.matches(who)) Ask(Ask.Kind.MOOD, "canciones de $who") else Ask(if (who in moods) Ask.Kind.MOOD else Ask.Kind.FROM, who) } }
        got(whoseEn, rest)?.let { g -> if (isWho(g[0])) return Ask(Ask.Kind.FROM, g[0]) }
        got(mood, rest)?.let { g -> return Ask(Ask.Kind.MOOD, g.first { it.isNotEmpty() }) }
        got(theOne, rest)?.let { return named(it[0]) ?: Ask(Ask.Kind.FREE, it[0]) }
        return null
    }
}
