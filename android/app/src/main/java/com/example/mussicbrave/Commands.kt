package com.example.mussicbrave

import com.example.mussicbrave.Ask.Kind

/**
 * Lo que se pide hablando y no es poner algo: volumen, me gusta, a qué playlist va la que suena, la cola, el temporizador,
 * qué está sonando… En español y en inglés, da igual el idioma de la app. Lee el texto ya sin tildes, mayúsculas ni signos.
 */
internal object Commands {
    // ------------------------------------------------------------------ Números y ratos

    private val words = buildMap {
        "cero un dos tres cuatro cinco seis siete ocho nueve diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte veintiun veintidos veintitres veinticuatro veinticinco veintiseis veintisiete veintiocho veintinueve"
            .split(' ').forEachIndexed { i, w -> put(w, i) }
        "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen twenty".split(' ').forEachIndexed { i, w -> put(w, i) }
        "treinta cuarenta cincuenta sesenta setenta ochenta noventa cien".split(' ').forEachIndexed { i, w -> put(w, 30 + i * 10) }
        "thirty forty fifty sixty seventy eighty ninety hundred".split(' ').forEachIndexed { i, w -> put(w, 30 + i * 10) }
        put("uno", 1); put("una", 1); put("veintiuno", 21); put("veintiuna", 21); put("ciento", 100)
    }
    private val word = words.keys.sortedByDescending { it.length }.joinToString("|")
    private val NUM = "(?:\\d+|(?:$word)(?: (?:y |and )?(?:$word))*)"

    /** Un número con cifras o con letras: «30», «treinta y cinco», «twenty five». */
    fun number(t: String): Int? {
        t.toIntOrNull()?.let { return it }
        var n = 0
        for (w in t.split(' ')) { if (w == "y" || w == "and") continue; val v = words[w] ?: return null; n = if (v == 100 && n in 1..9) n * 100 else n + v }
        return n
    }

    private val spans = listOf(
        Regex("\\btres cuartos de hora\\b") to "45 minutos", Regex("\\b(?:un )?cuarto de hora\\b|\\b(?:a )?quarter of an hour\\b") to "15 minutos",
        Regex("\\bmedia hora\\b|\\bhalf (?:an )?hour\\b") to "30 minutos", Regex("\\bmedio minuto\\b|\\bhalf a minute\\b") to "30 segundos",
        Regex("\\bhora y media\\b|\\bhour and a half\\b") to "hora 30 minutos", Regex("\\bhora y cuarto\\b") to "hora 15 minutos", Regex("\\bminuto y medio\\b|\\bminute and a half\\b") to "minuto 30 segundos",
        Regex("\\ban? (?=hour|hora|minut)") to "1 ", Regex("\\b(?:un )?par de\\b|\\ba couple of\\b") to "2", Regex("^(?=(?:hora|minuto|hour|minute)(?: |$))") to "1 "
    )
    private val span = Regex("(?:^| )($NUM) (horas?|hours?|h|minutos?|minutes?|mins?|segundos?|seconds?|secs?|s)(?: (?:y|and))?(?= |$)")

    /** «Una horita», «diez minutitos». */
    private val little = Regex("\\b(hor|minut|segund)it([oa]s?)\\b")

    /** Un rato, en segundos: «30 minutos», «una hora y media», «half an hour». */
    fun seconds(text: String): Int? {
        var t = text.replace(little, "$1$2"); for ((r, to) in spans) t = t.replace(r, to)
        var sum = 0
        val rest = span.replace(t) { m -> sum += (number(m.groupValues[1]) ?: 0) * when (m.groupValues[2][0]) { 'h' -> 3600; 'm' -> 60; else -> 1 }; "" }
        return sum.takeIf { it > 0 && rest.isBlank() }
    }

    /** Lo que se contesta a «¿de cuánto tiempo?»: «media hora», «de 20 minutos» o «veinte» a secas, que son minutos. */
    fun answer(t: String): Int? = t.replace(Regex("^(?:(?:de|a|en|para|for|in|dentro de|unos|about) )+"), "").let { seconds(it) ?: number(it)?.times(60)?.takeIf { s -> s > 0 } }

    // ------------------------------------------------------------------ Horas

    private const val PART = "(?:(?:de|por|en|in|at) )?(?:(?:la|the) )?(manana|tarde|noche|madrugada|morning|afternoon|evening|night|am|pm|a m|p m)"
    private val clock = Regex("(?:(?:a|sobre|at|for|para) )?(?:las? )?($NUM)(?: horas)?(?:(?: (?:y|con))? (media|cuarto|$NUM)| menos (cuarto|$NUM))?(?: en punto| o clock)?(?: $PART)?")
    private val clockEn = Regex("(?:at |for )?(half|(?:a )?quarter|$NUM)(?: minutes)? (past|after|to|before) ($NUM)(?: $PART)?")

    /** Una hora: los minutos desde medianoche y si ha dicho si es de la mañana o de la tarde. */
    private fun hour(text: String): Pair<Int, Boolean>? {
        if (Regex("(?:(?:a|al|at|for|para) )?(?:el )?(?:mediodia|midday|noon)").matches(text)) return 720 to true
        if (Regex("(?:(?:a|at|for|para) )?(?:la )?(?:medianoche|midnight)").matches(text)) return 0 to true
        fun small(s: String) = when { s.isEmpty() -> 0; s == "media" || s == "half" -> 30; "cuarto" in s || "quarter" in s -> 15; else -> number(s) ?: 99 }
        var h: Int; val m: Int; val part: String
        val en = clockEn.matchEntire(text)?.groupValues
        if (en != null) {
            h = number(en[3]) ?: return null; part = en[4]
            m = if (en[2] == "to" || en[2] == "before") 60 - small(en[1]).also { h = (h + 23) % 24 } else small(en[1])
        } else {
            val g = clock.matchEntire(text)?.groupValues ?: return null; val said = g[1].split(' '); part = g[4]
            h = number(g[1]) ?: return null
            var extra = small(g[2])
            if (h > 24 && said.size > 1) { h = number(said[0]) ?: return null; extra = number(said.drop(1).joinToString(" ")) ?: return null } // «ocho treinta»
            else if (h in 100..2359) { extra = h % 100; h /= 100 } // «830»
            m = if (g[3].isEmpty()) extra else { h = (h + 23) % 24; 60 - small(g[3]) }
        }
        if (h > 24 || m > 59) return null
        val late = part.isNotEmpty() && part.first() in "tnaep" && part !in setOf("am", "a m")
        if (h < 12 && late) h += 12 else if (h == 12 && (part == "noche" || part == "night" || part == "madrugada" || part == "am" || part == "a m")) h = 0
        return (h % 24 * 60 + m) to (part.isNotEmpty() || h > 12)
    }

    // ------------------------------------------------------------------ Las órdenes

    private const val SONG = "(?:cancion|tema|temazo|temon|cancionaza|pista|track|song|tune|one)"
    private const val NOW = "(?:suena|esta sonando|esta puesta|esta puesto|estoy oyendo|estoy escuchando|is playing|s playing)"
    private const val HOW = "(directo|vivo|acustic[oa]|live|acoustic|remix|remezclad[ao]|remixed|instrumental|karaoke|sin (?:voz|letra)|without (?:vocals|voice)|de otr[oa]s? (?:artistas?|cantantes?|grupos?)|by (?:another|other|someone) (?:artists?|bands?|else)|cover)"
    private val another = Regex("\\bversion|\\b(?:pon|toca|dame|quiero|echa|busca|reproduce)(?:la|mela)\\b|\\b(?:play|put|sing) (?:it|this|that)\\b|\\b(?:esta|esa) (?:cancion|misma)\\b|\\b(?:de|of) (?:esta|esa|this|that|it)\\b|\\b(?:esta|this) (?:en|in)\\b")
    private fun how(w: String): String = when {
        w == "directo" || w == "vivo" || w == "live" -> "LIVE"; w.startsWith("acu") || w.startsWith("aco") -> "ACOUSTIC"; w.startsWith("rem") -> "REMIX"
        w == "cover" || w.startsWith("de otr") || w.startsWith("by ") -> "OTHERS"; else -> "INSTRUMENTAL"
    }
    private const val THIS = "(?:est[aeo](?: (?:cancion|tema|musica|pista|misma|mismo))?(?: que $NOW)?|es[aeo](?: (?:cancion|tema|pista))?|la cancion(?: que $NOW)?|el tema(?: que $NOW)?|la que $NOW|lo que $NOW|(?:this|that)(?: (?:song|track|one|tune|music))?|it|the (?:current )?(?:song|track)(?: that $NOW)?)"
    private const val LIKES = "(?:(?:mis|tus|los|las|la|el|my|the|your) )?(?:me gustas?|megusta|favorit[oa]s?|canciones (?:favoritas|que me gustan)|likes|liked songs|liked|favou?rites|favou?rite songs)"
    private const val LIST = "(?:playlists?|play list|listas?(?: de (?:reproduccion|canciones|musica))?)"
    private const val PUT = "(?:pon(?:er|me|nos|le)?|activa(?:r|me)?|quiero|dale a[l]?|turn on|enable|set|play|start)"
    private const val OFF = "(?:quita(?:r|me|le)?|desactiva(?:r)?|apaga(?:r)?|cancela(?:r)?|para(?:r)?|anula|sin|turn off|disable|cancel|stop|no)"
    /** Que se pare él o la música. */
    private const val STOP = "(?:apaga(?:te|la|lo|r)?|para(?:te|la|lo|r)?|pausa(?:la|lo|r)?|quita(?:la|lo|r)?|corta(?:la|lo)?|deten(?:te|la|er)?|calla(?:te)?|duermete|(?:que )?(?:la musica )?(?:se )?(?:pare|apague|calle|detenga|quite)|te (?:apagas|paras|callas|duermes)|(?:turn|shut|switch)(?: (?:it|yourself|the music|everything))? (?:off|down)|stop|pause|(?:go to )?sleep)"
    private const val ALL = "(?:la musica|la cancion|todo|esto|eso|la app|the music|playing|it|everything|sola|solo|yourself)"
    private const val NEVER = "(?: (?:mas|nunca|nunca mas|jamas|otra vez|de nuevo|en la vida|again|anymore|any more|ever|ever again|por favor))*"
    private const val AGAIN = "(?:otra vez|de nuevo|desde (?:el|su) (?:principio|inicio|comienzo)|desde cero|una vez mas|again|over|from the (?:beginning|start|top)|one more time)"
    private const val WHEN = "(?:hoy|ayer|esta semana|este mes|este ano|ultimamente|en total|today|yesterday|this week|this month|this year|lately|in total|so far)"

    private class Rule(pattern: String, val make: (List<String>) -> Ask?) { val regex = Regex(pattern) }
    private fun rule(kind: Kind, vararg patterns: String, what: String = "", n: Int = 0, first: Boolean = false) = Rule(patterns.joinToString("|")) { Ask(kind, what, n = n, first = first) }
    private fun rule(pattern: String, make: (List<String>) -> Ask?) = Rule(pattern, make)
    private fun List<String>.said() = drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()

    /** Lo que se le dice por hablar: qué es y cómo se dice. */
    private val talk = listOf(
        "thanks" to "(?:(?:muchas|muchisimas|mil|vale|ok|okay|genial|perfecto|muy|bien|guay|estupendo|de acuerdo|ah|oh|great|perfect|cool|many|awesome) )*(?:gracias|thanks|thank you|thx|cheers|se agradece|te lo agradezco)(?: (?:melodia|melody|guapa|maja|maquina|crack|reina|cielo|carino|bonita|preciosa|figura|jefa|amor|corazon|bro|hermano|hermana|por todo|a ti|de verdad|a lot|so much|very much|a bunch|a million|tia))*",
        "hello" to "(?:hola|holi|buenas|ey|hey|hi|hello|hiya)(?: (?:hola|buenas|there|que (?:tal|pasa|hay)|melodia|melody|guapa|again|otra vez|como (?:estas|va)))*|que (?:pasa|hay)(?: melodia)?",
        "how" to "(?:y )?que tal(?: (?:estas|vas|todo|andas|el dia|te va|lo llevas))?(?: (?:hoy|tu))*|(?:y )?como (?:estas|te va|vas|andas|lo llevas|te encuentras|va|va todo|va eso|va la cosa|te sientes)(?: (?:hoy|tu|el dia|todo))*|how(?: (?:are|s|is|re|have))? (?:you|it|things|everything|your day)(?: (?:doing|going|today|been))*|what s up|how do you do",
        "who" to "(?:y )?(?:quien|que) eres(?: (?:tu|exactamente))?|como te llamas|(?:cual es )?tu nombre|presentate|hablame de ti|who are you|what(?: is| s) your name|what are you|introduce yourself|(?:tell me )?about yourself",
        "joke" to "(?:(?:cuenta|di|dime|suelta|echa|sabes|sabes contar|conoces|tienes|haz)(?:me|nos)? )?(?:(?:un|algun|otro|mas|unos) )?(?:buen )?chistes?(?: (?:malo|bueno|corto|gracioso|mas|de musica|de musicos))*|hazme reir|(?:di|cuenta)(?:me|nos)? algo (?:gracioso|divertido|que me haga reir)|(?:(?:tell|give|know|got|say)(?: (?:me|us))? )?(?:(?:a|another|some|any|one more) )?(?:good )?jokes?|make me laugh|(?:say|tell me|tell us) something funny",
        "morning" to "(?:muy )?buen(?:os)? dias?(?: melodia)?|(?:good )?morning(?: melody)?",
        "afternoon" to "(?:muy )?buenas tardes(?: melodia)?|good (?:afternoon|evening)(?: melody)?",
        "night" to "(?:muy )?buenas noches(?: melodia)?|(?:me )?(?:voy|vamos) a (?:dormir|la cama|acostar(?:me|nos)?|dormirme)(?: ya)?|a dormir|hasta manana|dulces suenos|(?:good ?night|night night|sweet dreams)(?: melody)?|(?:i m |i am )?(?:going|off) to (?:bed|sleep)|time (?:for bed|to sleep)",
        "love" to "(?:yo )?(?:tambien )?te (?:quiero|amo|adoro)(?: (?:mucho|un monton|melodia|tanto))*|casate conmigo|te (?:quieres casar|casas) conmigo|quieres (?:casarte conmigo|ser mi novi[ao])|i love you(?: (?:melody|so much))*|(?:will you )?marry me",
        "sing" to "(?:sabes |puedes )?canta(?:r|me|nos|rme)?(?: (?:algo|una|una cancion|una cancioncita|un poco|para mi|tu))*|sing(?: (?:me|for me|to me|something|a song|us|for us))*",
        "maker" to "quien te (?:ha )?(?:creado|hecho|creo|hizo|programo|programado|invento|inventado|disenado)|de donde (?:eres|has salido|sales)|who (?:made|created|built|programmed|designed) you|where (?:are you|do you come) from",
        "real" to "eres (?:(?:una|un|de) )?(?:persona|human[oa]|robot|bot|ia|inteligencia artificial|maquina|real|verdad|chica|mujer)(?: (?:real|de verdad))?|tienes sentimientos|cuantos anos tienes|are you (?:(?:a|an) )?(?:human|robot|bot|real|real person|person|ai|machine|alive)|how old are you",
        "taste" to "(?:a ti )?que (?:musica|cancion|canciones|grupo|artista) te (?:gusta|gustan|mola)(?: (?:mas|a ti))*|cual es tu (?:cancion|artista|grupo|musica|cantante) (?:favorit[oa]|preferid[oa])|(?:a ti )?te (?:gusta|mola)(?: (?:$THIS|la musica|a ti))+|do you like (?:$THIS|music)|what(?: s| is)? your favou?rite (?:song|artist|music|band|singer)|what music do you like",
        "bored" to "(?:estoy |me )(?:muy )?(?:aburro|aburrid[oa])(?: mucho)?|que aburrimiento|i m (?:so )?bored",
        "bye" to "(?:adios|hasta (?:luego|pronto|otra|la vista|despues)|chao|chau|ciao|nos vemos|agur|bye|bye bye|good ?bye|see you(?: (?:later|soon))?|see ya)(?: (?:melodia|melody|guapa))?",
        "good" to "(?:eres|has estado|lo haces|lo has hecho) (?:(?:muy|la|el|una|un|lo|super|tan) )*(?:mejor|genial|buen[ao]|list[ao]|maj[ao]|bien|increible|crack|maquina|leche|mas|guap[ao]|simpatic[ao]|inteligente|estupend[ao]|fenomenal|util|rapid[ao])(?: (?:asistente|del mundo|de todas))*|(?:muy|que) bien(?: hecho)?|bien(?: hecho)?|perfecto|genial|estupendo|guay|de lujo|asi me gusta|buen trabajo|bravo|ole|(?:good|great|nice|excellent|amazing) (?:job|work|one|girl)|well done|(?:you re|you are) (?:(?:the|so|very|really) )*(?:best|great|awesome|amazing|smart|good|cool|helpful|funny)|awesome|perfect|cool|nice|great|excellent",
        "bad" to "(?:mira que )?eres (?:(?:muy|una|un|la|lo|mas|tan|super) )*(?:tont[ao]|idiota|inutil|mal[ao]|estupid[ao]|mierda|peor|torpe|imbecil|pesad[ao]|basura|lent[ao]|cort[ao]|sord[ao])(?: .*)?|no (?:sirves|vales) para nada|no (?:te enteras|entiendes|sabes)(?: de)? nada|vete a la (?:mierda|porra)|que (?:mala|inutil|tonta|torpe) eres|(?:you re|you are) (?:(?:so|the|a|an|very|really) )*(?:stupid|dumb|useless|worst|annoying|idiot|bad|terrible|slow|deaf)|you suck",
        "sorry" to "(?:lo siento|perdon|perdona|perdoname|disculpa|i m sorry|sorry|my bad)(?: (?:melodia|melody|mucho))?",
        // De fuera de la app: no lo hace, y lo dice en vez de buscar una canción que se llame así
        "cant" to "(?:que|como) tiempo (?:hace|hara|va a hacer|hay)(?: .*)?|(?:va a|hoy va a) llover(?: .*)?|llama(?:r|le)?(?: por telefono)? al? .+|(?:manda|envia|escribe|lee|contesta|responde)(?:le|me|r|nos)? (?:(?:un|una|el|la|los|las|mis|a|al|mi) )*(?:mensajes?|whatsapps?|correos?|emails?|audio|nota|sms|telegram)(?: .*)?" +
            "|(?:abre|enciende|apaga|cierra|activa|desactiva|conecta)(?:me)? (?:(?:la|el|las|los) )?(?:linterna|luz|luces|tele|television|camara|wifi|bluetooth|calefaccion|aire(?: acondicionado)?|modo avion|gps|navegador|mapas?|google(?: maps)?|youtube|netflix|whatsapp|instagram|spotify|tiktok|facebook|twitter|telegram|chrome|gmail|calculadora|calendario|galeria)(?: .*)?|pon (?:youtube|netflix|whatsapp|instagram|spotify|tiktok|google|la tele|la camara|el (?:navegador|gps))" +
            "|(?:llevame|guiame) (?:a|al|hasta) .+|como (?:llego|se va|voy) (?:a|al|hasta) .+|cuanto (?:falta|tardo|queda) (?:para|en) llegar(?: .*)?|haz(?:me)? (?:una? )?(?:foto|selfi|selfie|captura|video)(?: .*)?|busca(?:me)? en (?:google|internet|wikipedia)(?: .*)?|pon(?:me)? un recordatorio(?: .*)?|recuerdame (?:que|comprar|llamar|ir|hacer|tomar|sacar|pagar|manana|a las|en \\d+) .+" +
            "|pide(?:me)? (?:una pizza|un taxi|un uber|comida)(?: .*)?|traduce(?:me)? .+|como se dice .+ en .+|(?:dime |lee(?:me)? )?las noticias(?: .*)?|que noticias hay(?: .*)?|(?:como|cuanto) (?:va|quedo|ha quedado) el .+|quien (?:gano|ha ganado) .+|cuanto (?:es|son) .+ (?:mas|menos|por|entre) .+" +
            "|(?:how s |what s )?the weather(?: .*)?|will it rain(?: .*)?|call (?:mom|mum|dad|home|my .+|an? (?:taxi|cab|doctor))|(?:send|write|read)(?: (?:an?|my|the|me))* (?:messages?|texts?|emails?|whatsapps?)(?: .*)?|text (?:mom|mum|dad|my .+)|turn (?:on|off) the (?:lights?|flashlight|torch|tv|wifi|bluetooth)(?: .*)?|open (?:youtube|netflix|whatsapp|instagram|spotify|tiktok|google|chrome|gmail|(?:the )?(?:camera|maps|calendar))" +
            "|navigate (?:to .+|home)|(?:get |give me )?directions (?:to .+|home)|take (?:an? |my )?(?:picture|photo|selfie|screenshot)(?: .*)?|remind me (?:to|about|at|in) .+|set a reminder(?: .*)?|order (?:an? )?(?:pizza|taxi|uber|food)(?: .*)?|translate .+|how do you say .+ in .+|(?:search )?google (?:for )?.+|(?:tell me |read )?the news|what(?: s| is) .+ (?:plus|minus|times|divided by) .+"
    ).map { (what, pattern) -> rule(Kind.TALK, pattern, what = what) }

    private const val WORST = "(?:me (?:aburre|cansa|raya|agobia|deprime)|es (?:(?:un|una|muy|super|mas) )*(?:rollo|conazo|tostan|mala|malo|fea|aburrid[oa]|pesad[oa]|mierda|basura|horrible)|no me (?:gusta|mola|apetece|va|convence|pega|interesa|dice nada))(?: (?:nada|mucho|ahora|tanto))*"
    private const val GO = "(?:pasa(?:la)?|(?:la )?siguiente|otra|cambia(?:la)?|(?:pon|dame)(?:me)? otra(?: cancion)?|quita(?:la)?|salta(?:la|tela)?|dale a la siguiente|next(?: one)?|skip(?: it| this)?|change it)"

    /** Los ajustes que se encienden y se apagan, y cómo se llama a cada uno. */
    private val switches = listOf(
        "fade" to "(?:fundido|crossfade|cross fade|fade|transicion(?:es)?|mezcla)(?: (?:entre|de|between) (?:las )?(?:canciones|songs|tracks))?",
        "auto" to "(?:reproduccion (?:automatica|continua)|auto ?play|auto play)",
        "private" to "(?:(?:sesion|modo|escucha) (?:privad[oa]|(?:de )?incognito)|incognito(?: mode)?|private (?:session|mode|listening))",
        "level" to "(?:igualar (?:el )?volumen|volumen (?:igualado|parejo)|normalizacion(?: (?:de|del) volumen)?|(?:volume |loudness )?(?:normali[sz]ation|leveling|levelling))",
        "silence" to "(?:saltar(?:se)? (?:los )?silencios|salto de silencios|skip(?:ping)? silences?)",
        "cover" to "(?:(?:portada|caratula)s? (?:en movimiento|animadas?|que se mueven?)|animacion de (?:la |las )?portadas?|(?:moving|animated) (?:covers?|art|artworks?))",
        "wifi" to "(?:descargas? solo (?:con|por) wi ?fi|solo wi ?fi|wi ?fi only(?: downloads?)?|download(?:s|ing)? (?:only )?(?:on|over) wi ?fi(?: only)?)"
    ).map { (what, names) ->
        rule("(?:($PUT|enciende|conecta|habilita|usa|switch on|use)|($OFF|desconecta|deshabilita|switch off|no uses|don t use))(?: (?:el|la|los|las|the|my|mi|un|una|a))? $names(?: (?:de|a|of|to|for) ($NUM) (?:segundos|seconds))?( off| on)?") { g ->
            Ask(Kind.SET, what, n = if (g[2].isNotEmpty() || g[4] == " off") 0 else if (what == "fade") number(g[3])?.coerceIn(1, 12) ?: -1 else 1)
        }
    }
    private val colors = mapOf("verde" to "Verde", "green" to "Verde", "morado" to "Morado", "violeta" to "Morado", "lila" to "Morado", "purple" to "Morado", "violet" to "Morado", "azul" to "Azul", "blue" to "Azul", "rosa" to "Rosa", "pink" to "Rosa", "naranja" to "Naranja", "orange" to "Naranja", "rojo" to "Rojo", "red" to "Rojo")
    private fun quality(t: String) = when { Regex("alt|max|mejor|high|best|buen").containsMatchIn(t) -> 2; Regex("normal|media|medium").containsMatchIn(t) -> 1; else -> 0 }

    private val rules = listOf(
        rule(Kind.WHAT, "(?:y )?quien(?:es)?(?: (?:la|lo))?(?: (?:ha|han))? (?:escribio|escribieron|escrito|escribe|compuso|compusieron|compuesto|compone)(?: (?:la letra|la musica))?(?: (?:de )?$THIS)?", "(?:quien(?:es)? (?:es|son) )?(?:el|la|los|las) (?:autor|compositor)(?:a|es|as)?(?: de $THIS)?", "who (?:wrote|composed|is the (?:writer|songwriter|composer) of|are the (?:writers|songwriters|composers) of)(?: (?:the (?:lyrics|music) (?:of|to|for) )?$THIS)?", what = "writer"),
        rule(Kind.WHAT, "(?:y )?quien(?:es)?(?: (?:la|lo))?(?: (?:ha|han))? (?:produjo|produjeron|producido|produce)(?: $THIS)?", "(?:quien(?:es)? (?:es|son) )?(?:el|la|los) productor(?:a|es)?(?: de $THIS)?", "who (?:produced|is the producer of|are the producers of)(?: $THIS)?", what = "producer"),
        // «Ponla en directo», «una versión acústica de esta», «otras versiones»
        rule("(?:(?:pon|quiero|dame|echa|busca|reproduce|oir|escuchar|toca|hay)(?:me|la|mela)? )?(?:$THIS )?(?:(?:la|el|una|un|alguna|algun|otra|otro|su|the|a|an) )?(?:version(?:es)? )?(?:en |in )?$HOW(?: version)?(?: (?:de|of) $THIS)?|(?:play|put|find|sing)(?: me)? (?:$THIS |an? |the )?(?:in |on )?$HOW(?: version)?(?: of $THIS)?") { g ->
            // «Acústico» a secas o «pon karaoke» son otra cosa: hace falta hablar de esta o de una versión
            if (!another.containsMatchIn(g[0])) null else Ask(Kind.SAME, "version", how(g[1].ifEmpty { g[2] }))
        },
        rule("(?:(?:pon|quiero|dame|echa|busca|reproduce|oir|escuchar|ensena|hay)(?:me)? )?(?:(?:las|mas|the) )?(?:otras?|other|more|different) (?:version(?:es)?|versions?)(?: (?:de|of) $THIS)?|(?:play|show|find)(?: me)? (?:the )?(?:other|another|more|different) versions?(?: of $THIS)?") { Ask(Kind.SAME, "version") },
        rule(
            Kind.CANCEL, "(?:no )*nada(?: (?:nada|dejalo|gracias|mas|da igual|olvidalo))*", "(?:no )?dejalo(?: (?:estar|ya|asi))*", "da igual", "(?:no )?cancela(?:r|lo)?(?: (?:eso|todo))?", "olvida(?:lo|te)(?: de eso)?", "no importa", "no(?: no)*", "no (?:era|es|quiero|he dicho|pasa|hace falta) nada", "no hac(?:e|ia) falta", "mejor no", "no (?:muchas )?gracias", "no thanks?(?: you)?",
            "me (?:he )?(?:equivocado|confundido|equivoque|confundi)", "no (?:te (?:he )?(?:llamado|llamaba|hablaba|hablo|decia)|hablaba contigo|hablo contigo|(?:va|es|era) (?:contigo|a ti|para ti))(?: a ti)?", "(?:perdon|perdona) no era a ti", "falsa alarma",
            "never ?mind", "(?:no )?cancel(?: (?:that|it))?", "(?:no )?forget (?:it|about it|that)", "(?:no )*nothing(?: (?:thanks|never mind))?", "i (?:wasn t|was not|m not|am not) talking to you", "i didn t (?:call|say) (?:you|anything)", "false alarm", "no need"
        ),
        rule(
            Kind.OFF, "(?:deja|para) de (?:escuchar(?:me|nos)?|oir(?:me|nos)?|espiar(?:me)?)", "(?:ya )?no me (?:escuches|oigas)(?: (?:mas|ya))*", "(?:ya )?no (?:hace falta|quiero) que me escuches(?: mas)?", "desactiva(?:te)?(?: (?:el|al) (?:asistente|microfono))?", "(?:apaga|quita|desconecta) (?:el|al) (?:asistente|microfono)", "desconectate", "vete a dormir",
            "stop listening(?: to (?:me|us))?", "turn yourself off", "(?:turn off|disable|deactivate|switch off) (?:the (?:assistant|mic|microphone)|yourself)", "go to sleep"
        ),
        rule(
            Kind.HELP, "ayuda(?:me)?", "(?:y )?(?:para )?que (?:mas )?(?:cosas )?(?:sirves|haces|(?:sabes|puedes)(?: hacer)?)(?: (?:tu|por mi))?", "que (?:cosas )?(?:te )?puedo (?:pedir|decir|hacer|preguntar)(?:te)?", "que (?:ordenes|cosas|comandos) (?:hay|entiendes|sabes|tienes)", "da(?:me)? (?:ideas|ejemplos)", "como (?:funcionas|funciona esto|se usa esto|te uso)",
            "help(?: me)?", "what (?:else )?(?:can|could|do|should) (?:you|i) (?:do|ask|say|tell you)(?: (?:for|you|here|me))*", "what are you able to do", "give me (?:some )?(?:ideas|examples)", "how (?:do|does) (?:you|this|it) work"
        ),
        // Otra lista de lo mismo
        rule(Kind.OTHER, "(?:(?:pon(?:me)?|quiero|dame|cambia a|busca(?:me)?) )?otra $LIST(?: (?:distinta|diferente|parecida|mejor|de (?:lo mismo|es[eo]|este|esto)(?: (?:estilo|tipo|rollo))?))?", "(?:no )?(?:me gusta )?(?:esta|esa|la) $LIST no(?: (?:me gusta|mola|es|vale))?(?: (?:mejor )?(?:pon(?:me)? )?otra)?", "no me (?:gusta|mola|convence) (?:nada )?(?:esta|esa|la) $LIST(?: (?:mejor )?(?:pon(?:me)? )?otra)?", "cambia(?:me)? (?:de|la|esta) $LIST", "(?:play |give me |put on |find |i want )?(?:another|a different|some other) playlist", "(?:change|switch) (?:the |this )?playlist", "(?:i don t (?:like|want)|not) this playlist", what = "list"),
        rule(
            Kind.OTHER, "(?:no )*(?:esa|ese|esta|este|eso|esto)(?: (?:cancion|tema))? no(?: (?:es|era)(?: la (?:cancion|que .+))?)?(?: (?:la otra|otra|es otra|era otra))?", "no (?:es|era) (?:esa|ese|esta|este|eso|la cancion|la que .+)(?: (?!.*(?:como (?:estaba|antes)|desha)).*)?", "no (?:me referia a|queria|quiero|he pedido|te he pedido) (?:esa|ese|eso)(?: .*)?", "(?:te )?(?:has )?(?:equivocado|confundido|equivocaste|confundiste)(?: de (?:cancion|tema))?", "la otra(?: version)?", "(?:pon(?:me)? )?(?:otra version|la version original|la original)(?: de $THIS)?",
            "(?:no )*not (?:that|this)(?: one| song)?(?: (?:i want |play )?the other(?: one)?)?", "(?:no )*(?:that|this|it)(?: (?:s|is)) (?:not |the |wrong )+(?:one|song|it|right one|right song|what i .+)", "(?:you got the |that s the |it s the )?wrong (?:one|song|track|version|artist|thing)", "(?:no )*(?:that|this|it)(?: (?:s|is|wasn t|isn t|was))(?: not)? (?:the (?:one|song)|what) i (?:wanted|asked for|meant|said|want|mean)(?: to hear)?", "not (?:the|that) (?:one|song)(?: i (?:wanted|asked for|meant|said))?", "(?:no )*i didn t (?:ask for|want|mean|say) (?:that|this)(?: one| song)?", "(?:no )*the other one", "(?:no )*i (?:meant|wanted) (?:the other|another)(?: one)?", "(?:play )?(?:another|a different|the original) version(?: of $THIS)?"
        ),

        // Dejarlo como estaba
        rule(
            Kind.UNDO, "vuelve(?: a)? (?:(?:poner?(?:me)?|pon(?:me)?) )?lo (?:que (?:sonaba|estaba (?:sonando|puest[oa]|oyendo|escuchando)|tenia(?: puesto)?|habia(?: puesto)?)|de antes|anterior)(?: antes)?", "(?:pon|quiero|sigue con)(?:me)?(?: (?:oir|escuchar))?(?: otra vez)? lo que (?:sonaba|estaba (?:sonando|puest[oa]|oyendo|escuchando)|tenia(?: puesto)?|habia(?: puesto)?) antes",
            "(?:go |take me |get )?back to what (?:was (?:playing|on)|i was (?:listening to|playing|hearing))(?: before)?", "(?:play|put(?: back)?(?: on)?) what i was (?:listening to|playing) before", what = "play"
        ),
        rule(
            Kind.UNDO, "(?:no )?me (?:he )?(?:equivocado|confundido|equivoque|confundi) (?:vuelve (?:a )?atras|deshaz(?:lo| eso)?|quita(?:lo|la)?|deja(?:lo|la)? como estaba)", "desh?ac?eso|(?:des ?ha[zscg]\\w{0,2}|deshacer|revierte)(?:lo|la)?(?: (?:eso|esto|todo|lo (?:ultimo|de antes|que (?:has|acabas de) (?:hecho|hacer))|el (?:ultimo )?cambio|la ultima(?: orden)?))?", "(?:no )*(?:vuelve a )?(?:deja|pon|dejar|poner)(?:lo|la)?(?: todo)? como (?:estaba|antes)(?: antes)?", "vuelve a como estaba(?: antes)?",
            "undo(?: (?:that|it|this|the last (?:one|thing|change)|what you did))?", "put (?:it|that|everything) back(?: (?:how|the way|as|like) it was)?", "take (?:that|it) back", "revert(?: (?:that|it))?"
        ),

        // Parar, seguir y cambiar de canción
        rule(
            Kind.PAUSE, "(?:para|pausa|corta|quita|apaga|deten|frena|stop|pause|cut|kill)(?:la|lo|te|me)?(?: (?:ya|un poco))?(?: (?:la musica|la cancion|el tema|esto|eso|todo|the music|the song|it|this|that|everything|playing|playback))?", "(?:pon|deja)(?:la|lo|me)?(?: $THIS| la musica| todo)? en pausa", "da(?:le)? (?:a la |al? )?pausa", "haz (?:una )?pausa", "deja de (?:sonar|tocar|cantar|reproducir|poner musica)", "para el carro",
            "ya (?:vale|basta|esta(?: bien)?)", "(?:es )?suficiente", "silencio(?: total)?", "calla(?:te|os)?(?: ya)?", "espera(?:te)?", "hold (?:on|it|up)", "wait", "(?:put it on|hit|press) pause", "hush", "quiet(?:[oa]|ecit[oa])?", "silence", "(?:that s )?enough", "stop for (?:a|one) (?:second|minute|moment)", "(?:ya )?no (?:quiero|me apetece)(?: (?:oir|escuchar))? (?:mas )?musica(?: (?:mas|ya|ahora))?", "(?:ya )?(?:basta|vale)(?: ya)? de musica", "no more music"
        ),
        rule(
            Kind.RESUME, "(?:start|pick up|carry on|continue|go on|resume|keep going)(?: (?:again|up|it|playing|from))* where (?:we|i|it|you) (?:left off|stopped|were)", "(?:sigue|continua|reanuda)(?: (?:con|tocando|sonando|poniendo|cantando))?(?: (?:la musica|musica|la (?:playlist|lista)|$THIS|lo que (?:estaba (?:sonando|puesto)|sonaba)|lo de antes|(?:por )?donde (?:estaba|iba)))?", "da(?:le)?(?: $AGAIN)? al? (?:play|reproducir)(?: $AGAIN)?", "vuelve a da(?:r)?(?:le)? al play", "quita(?:le)? (?:la pausa|el paus[ea])",
            "(?:pon|vuelve a pon(?:er)?)(?:la|lo)?(?: $AGAIN)? en marcha(?: $AGAIN)?", "vuelve (?:a pon(?:er)?(?:me)?|a|con) (?:la )?musica", "arranca(?: $AGAIN)?", "(?:que )?siga(?: (?:la (?:musica|cancion|fiesta)|sonando))?", "(?:ya )?(?:puedes|podemos) (?:seguir|continuar)(?: (?:con la musica|sonando|tocando))?",
            "(?:un ?pause|resume|continue)(?: (?:it|this|that|the (?:music|song)|playback|playing|music))?", "que siga(?: (?:la (?:musica|cancion|fiesta)|sonando))?", "keep (?:going|playing|it going)(?: (?:the )?music)?", "start (?:the music|playing)(?: again)?", "(?:hit |press )?play(?: (?:it|the music|now))?", "carry on", "go on", "turn the music back on"
        ),
        // Las partes de un episodio; si no tiene, es el episodio
        rule(Kind.SEEK, "(?:(?:pasa|salta|ve|vete|avanza|pon|go|skip|jump|move)(?:me|te)?(?: (?:a|al|de|hasta|to))? )?(?:(?:el|la|the) )?(?:(?:siguiente|proxim[oa]|next) (?:capitulo|parte|tema del podcast|chapter|part)|(?:capitulo|parte) siguiente)", "(?:pasa|salta)(?:te)?(?: (?:de|este|esta|el|la))+ (?:capitulo|parte)", "skip (?:this|the) (?:chapter|part)", what = "chapter", n = 1),
        rule(Kind.SEEK, "(?:(?:vuelve|ve|vete|pon|go|jump)(?:me|te)?(?: (?:a|al|back|to))* )?(?:(?:el|la|the) )?(?:(?:capitulo|parte) (?:anterior|de antes)|previous (?:chapter|part))", what = "chapter", n = -1),
        rule(Kind.NEXT, "(?:(?:pon(?:me)?|cambia|pasa|salta|play|go|switch|change)(?: (?:a|de|to))? )?(?:(?:la|the) )?(?:(?:siguiente|proxima|otra|next|another) (?:emisora|cadena|(?:radio )?station))", "change (?:the )?(?:radio )?station", "cambia(?:me)? (?:de |la )(?:emisora|cadena|radio)"),
        rule(
            Kind.NEXT, "(?:(?:pasa|salta|ve|vete|cambia|dale|tira|avanza|pon|reproduce|vamos|dame|play|go|skip|jump|move|give me)(?:la|lo|le|te|me|tela|mela)?(?: (?:a|al|para|de|on|to|ahead))* )?(?:(?:la|el|the) )?(?:siguiente|proxim[oa]|next)(?: (?:$SONG|de la (?:cola|lista)|up))?",
            "(?:pasa|salta|cambia)(?:la|lo|te|tela|me|mela)?(?: (?:de|a))?(?: (?:$THIS|$SONG|musica|otr[oa](?: $SONG)?))?", "(?:(?:pon|dame|echa|toca|reproduce|play|give|put on)(?:me| me)? )?(?:otr[oa]|another|a different)(?: $SONG)?(?: (?:distint[oa]|diferente|mejor))?", "paso(?: de $THIS)?",
            "(?:$THIS )?$WORST(?: $THIS)? (?:y )?$GO", "(?:fuera|largo) $THIS", "(?:$THIS )?(?:ahora )?no me (?:apetece|pega|va)(?: (?:nada|mucho|ahora|oir|escuchar))*(?: $THIS)?(?: ahora)?", "(?:i m )?not (?:feeling|in the mood for) $THIS(?: right now)?", "$THIS (?:ya )?(?:me (?:aburre|cansa|raya|agobia|satura|tiene hart[oa])|es (?:(?:un|una|muy|super) )*(?:rollo|conazo|aburrid[oa]|pesad[oa]|mierda|basura|horrible|mal[oa]))", "quita(?:la|lo)?(?: $THIS)? y pon(?:me)? otra(?: (?:cosa|cancion))?", "que (?:rollo|aburrimiento|mala|pesadez|mierda|asco|truno|castana|porqueria|conazo|horror|tostan)(?: (?:de )?(?:cancion|tema|$THIS))? $GO",
            "(?:skip|pass|change)(?: (?:$THIS|the (?:song|music|track)|ahead|one))?", "(?:$THIS|this)(?: (?:is|s))? (?:(?:so|really|very) )?(?:boring|bad|terrible|awful|trash|lame)(?: $GO)?", "i (?:don t|do not|didn t) (?:like|want|feel like|love) $THIS $GO", "i m (?:bored|tired|sick) (?:of|with) $THIS(?: $GO)?", "play something else instead(?: of $THIS)?", "(?:remove|drop|take off|turn off|get rid of) $THIS", "take $THIS off"
        ),
        // Antes que «la anterior»: «¿qué ha sonado antes?» pregunta, no manda
        rule(
            Kind.WHAT, "(?:y )?(?:que|cual)(?: (?:cancion|tema))?(?: es)?(?: (?:la|el|lo) que)? (?:ha sonado|sonaba|sono|estaba sonando|has puesto|hemos (?:oido|escuchado)|he (?:oido|escuchado))(?: (?:antes|justo|de $THIS|hace un (?:momento|rato)))+", "(?:y )?(?:que|cual)(?: (?:cancion|tema))?(?: es)?(?: (?:la|el|lo) que)? (?:acaba(?:ba)?s? de (?:sonar|terminar|acabar|poner)|acabo de (?:oir|escuchar)|acabamos de (?:oir|escuchar))",
            "(?:y )?(?:cual (?:es|era|ha sido|fue)|como se (?:llama(?:ba)?|titula(?:ba)?)|quien canta(?:ba)?) (?:$SONG )?(?:(?:la|el) )?(?:$SONG )?(?:(?:de )?antes|anterior|de hace un (?:momento|rato)|que (?:ha sonado|sonaba|sono|estaba|acaba de sonar)(?: antes)?|ultima(?: cancion)?(?: que (?:has puesto|ha sonado|sono|he (?:oido|escuchado|puesto)))?)(?: de $THIS)?",
            "(?:what|which)(?: (?:song|track))?(?: (?:was|is|s))?(?: (?:that|it))? (?:the )?(?:last|previous)(?: (?:song|track|one))?(?: called)?", "what (?:was|did) (?:just )?(?:playing|play|on|i just (?:hear|listen to))(?: (?:before|just now|earlier|a (?:moment|minute) ago))+(?: $THIS)?", "what (?:song )?(?:just played|did i just (?:hear|listen to))", "what was that(?: last)?(?: (?:song|one))?", "what (?:song|track) was (?:that|it|on|playing)(?: before)?", what = "prev"
        ),
        rule(
            Kind.PREVIOUS, "(?:(?:vuelve|devuelve|ve|pasa|pon|reproduce|dale|da|echa|regresa|tira|retrocede|vamos|salta)(?:la|lo|le|me|te)?(?: (?:a|para|hacia|atras|$AGAIN))* )?(?:(?:la|el) )?(?:$SONG )?(?:anterior|de antes|de atras|previa|que acaba(?:ba)? de sonar|que (?:sonaba|estaba sonando|ha sonado|habia|estaba|iba)(?: antes)?)(?: $AGAIN)?",
            "(?:vuelve|ve|tira|pasa|echa)(?:la)?(?: (?:para|hacia))? atras una(?: cancion)?", "una (?:cancion )?(?:para |hacia )?atras", "(?:esa|ese|la (?:de antes|anterior)) (?:(?:me )?(?:molaba|gustaba|encantaba)|estaba (?:bien|guay|chula|mejor)|era (?:buena|mejor|un temazo))(?: mas)?(?: vuelve(?:la)?(?: (?:a|atras|poner(?:la)?|pon(?:la)?|ella|esa))*)?",
            "(?:(?:go|skip|take|jump|play|bring|return)(?: (?:me|back|to|one))* )?(?:the )?(?:previous|last)(?: $SONG)(?: again)?", "(?:go |skip |play )?(?:the )?previous(?: $SONG)?", "(?:go|skip|jump) back (?:one|a)(?: $SONG)?", "(?:(?:play|go back to|back to) )?the (?:one|song|track) (?:from )?before(?: (?:this|that))?(?: one)?", "(?:play )?what was (?:playing|on) before(?: this)?"
        ),

        // El ecualizador
        rule(Kind.EQ, "(?:(?:quiero |con )?mas|sube(?:le)?(?: los| mas los)?|pon(?:le|me)?(?: mas| los)?|dale(?: mas| a los)?|mete(?:le)?(?: mas| los)?|refuerza los|(?:give me )?more|boost(?: the)?|turn up the|add(?: more)?|increase the|pump up the) (?:graves|bajos|bass)(?: a (?:la musica|$THIS))?", "(?:pon|mete)(?:le)? mas bajo a (?:la musica|$THIS)", what = "graves"),
        rule(Kind.EQ, "(?:(?:quiero |con )?mas|sube(?:le)?(?: los)?|pon(?:le|me)?(?: mas| los)?|dale(?: mas)?|(?:give me )?more|boost(?: the)?|turn up the|add(?: more)?) (?:agudos|treble)(?: a (?:la musica|$THIS))?", what = "agudos"),
        rule(Kind.EQ, "(?:quita|desactiva|apaga|turn off|disable)(?:me)? (?:el |the )?(?:ecualizador|equalizer|eq)", "(?:menos|quita(?:le)? los|baja(?:le)? los|less|turn down the) (?:graves|bajos|agudos|bass|treble)", "(?:deja|pon)(?:me)? el (?:sonido|audio) (?:normal|plano|como (?:antes|estaba)(?: antes)?)", "(?:el )?sonido normal", "(?:put|set) the sound back to normal", "normal sound", what = "off"),
        rule("(?:(?:pon|activa|cambia|set|put|switch)(?:me|lo)? )?(?:el |the )?(?:ecualizador|equalizer|eq)(?: (?:en|a|de|para|to|on|modo|mode))* (.+)|(?:pon(?:lo)?|activa)(?: (?:el|en))? modo (graves|voz|pop|rock|regueton|reggaeton|electronica|acustico|noche)") { g -> tones.firstOrNull { g.said() in it.second }?.let { Ask(Kind.EQ, it.first) } },

        // Me gusta
        rule(
            Kind.LIKE, "(?:$THIS )?me (?:gusta|encanta|mola|flipa|chifla)(?: (?:mucho|un monton|bastante|mazo|muchisimo|$THIS))*", "(?:me gusta|me encanta|me mola|me flipa)(?: mucho)? $THIS", "que (?:buen[ao]?|gran|lind[oa]|bonit[oa]|chid[oa]) (?:cancion|tema|temazo|musica)(?: (?:es )?$THIS)?", "que (?:temazo|temon|pasada|bonita|chula|guapa|buena)(?: (?:de cancion|$THIS))?",
            "(?:da|pon)(?:le|la)?(?: (?:un|a|al|el))? (?:me gusta|like|corazon)(?: a $THIS)?", "(?:da|pon)(?:le)? (?:un |el )?(?:me gusta|like|corazon) a $THIS", "(?:anade|agrega|mete|guarda|pon|apunta|marca)(?:la|lo|me)?(?: $THIS)? (?:a|en|entre|como) (?:(?:la|mi) $LIST de )?$LIKES", "(?:guarda|salva)(?:la|lo|me)?(?: $THIS)?", "$THIS me (?:la|lo) (?:guardas|guarda)", "tema(?:zo|on)|temon", "(?:$THIS )?me (?:renta|pone|puede|late|copa|cuadra|fascina|agrada|tripea|vuelve loc[oa])(?: (?:mucho|un monton|mazo|$THIS))*", "$THIS es (?:(?:muy|super|tan|la|una|un|lo|el) )*(?:mejor|leche|hostia|ostia|brutal|increible|pasada|temazo|temon|bestial|genial|buen[ao]|preciosa|bonita|maravilla|fantastica|puta ama)(?: (?:de (?:la historia|todas|todos los tiempos)|del mundo|cancion|tema))*", "(?:esta|es)(?: (?:muy|bien|re|super))? (?:chid[oa]|chevere|bacan[oa]?|padre|copad[oa]|chingon(?:a)?|buenisim[oa]|lind[oa])(?: $THIS)?", "$THIS (?:is|s) (?:(?:totally|really|definitely|like) )?(?:my|one of my) (?:new )?(?:fav|favou?rite|jam)s?(?: (?:song|one|track|tune|songs|tracks))?(?: (?:ever|of all time|right now))?", "$THIS (?:is|s) (?:(?:so|really|such|very|the|a|an) )*(?:fire|lit|awesome|amazing|good|great|banger|best|incredible|beautiful|sick)", "a (?:(?:la|mi) $LIST de )?$LIKES", "$THIS (?:la|lo) quiero (?:guardad[oa] )?(?:en|entre) $LIKES",
            "(?:i )?(?:really |absolutely )?(?:like|love|dig)(?: $THIS)?(?: (?:a lot|so much))?", "(?:save|keep|heart|favou?rite) $THIS", "give $THIS (?:a |my )?(?:like|heart|thumbs up)", "thumbs up", "(?:add|save|put) $THIS (?:to|in|into) $LIKES", "mark $THIS as (?:a )?(?:favou?rite|liked)", "what a (?:tune|song|banger)"
        ),
        rule(
            Kind.UNLIKE, "(?:quita|borra|elimina)(?:le|la|me)? (?:el )?(?:me gusta|like|corazon)(?: (?:a|de) $THIS)?", "(?:quita|saca|borra|elimina)(?:la|lo|me)?(?: $THIS)? de $LIKES", "(?:$THIS )?ya no (?:me (?:gusta|mola|convence|dice nada)|(?:la |lo )?quiero)(?: (?:nada|tanto))?(?: $THIS)?(?: en $LIKES)?", "(?:unlike|unheart|dislike)(?: $THIS)?", "(?:remove|delete|take)(?: $THIS)? (?:from|out of|off) $LIKES", "i don t like $THIS anymore"
        ),
        // Un mes sin ella
        rule(Kind.HIDE, "(?:(?:dame|necesito|quiero) )?(?:un )?descanso de $THIS", "(?:quiero )?descansar? de $THIS", "que descanse(?: $THIS)?", "no me (?:la|lo) pongas (?:en|durante|por) (?:un (?:tiempo|mes|rato largo)|una temporada)", "(?:give me |i need )?a break from $THIS", "snooze $THIS", "(?:rest|pause) $THIS for a (?:month|while)", what = "rest"),
        rule(
            Kind.HIDE, "(?:$THIS )?no me (?:gusta|interesa|mola)(?: nada)?(?: $THIS)?", "(?:$THIS )?no (?:me )?(?:la |lo )?(?:pongas|vuelvas a (?:poner|pon)(?:la|lo|me|mela)?)$NEVER(?: $THIS)?$NEVER", "no quiero (?:volver a )?(?:oir|escuchar|ver)(?:la|lo)?$NEVER(?: $THIS)?$NEVER", "(?:odio|detesto|no soporto|no aguanto|bloquea|oculta|esconde) $THIS", "(?:$THIS )?no (?:la|lo) (?:soporto|aguanto|trago)(?: mas| nada)?", "(?:$THIS )?no (?:la|lo) quiero (?:volver a )?(?:oir|escuchar|ver)$NEVER",
            "i (?:don t|do not) (?:like|want) $THIS", "i (?:never|don t(?: ever)?) want to hear $THIS$NEVER", "(?:i m )?not interested(?: in $THIS)?", "(?:never|don t(?: ever)?) play $THIS$NEVER", "i (?:hate|can t stand) $THIS", "(?:ban|block|hide) $THIS"
        ),

        // El temporizador
        rule(Kind.TIMER, "(?:$OFF|borra|olvida|delete|remove|never ?mind|forget)(?: el| la| the| my)? (?:temporizador|apagado(?: automatico)?|cuenta atras|(?:sleep )?timer)", "(?:ya )?no (?:quiero que |hace falta que )?(?:te |la |lo )?(?:apagues|pares|quites)(?: la musica)?", "don t (?:stop|turn off)(?: the music)?", what = "off"),
        rule(
            Kind.TIMER, "cuanto (?:tiempo )?(?:le |te )?(?:queda|falta)(?: (?:(?:al|de|del|para el|en el) (?:temporizador|apagado)|para (?:que )?(?:(?:te|se) (?:apagues|apague|pares|pare|calles)|apagar(?:te|se)|parar(?:te|se)?)))?", "how (?:long|much time)(?: (?:is )?(?:left|remaining))?(?: on the (?:sleep )?timer| (?:until|till|before) (?:you|it|the music) (?:stops?|turns? off|shuts? off))",
            "(?:a que hora|a que horas|cuando) (?:te |se )?(?:va a )?(?:apaga|para|calla|quita)s?(?:r(?:te|se)?)?(?: (?:la musica|sola|solo|todo|esto))*", "(?:hay|tengo|esta)(?: (?:puesto|algun|un|el))* (?:temporizador|apagado automatico)(?: puesto)?", "when (?:does|will|do|is) (?:the music|it|you)(?: going to)? (?:stop|turn off)", "is (?:there a|the) (?:sleep )?timer(?: (?:on|set))?",
            what = "left"
        ),
        rule(
            Kind.TIMER, "(?:(?:$PUT )?(?:(?:un|el|a|the) )?(?:temporizador|sleep timer|timer)|$STOP)(?: $ALL)? (?:(?:para )?cuando (?:se )?(?:acabe|termine)|al (?:acabar|terminar|final)|when|at the end|after)(?: (?:de|of))? (?:el |este |the |this )?(?:capitulo|parte|chapter)(?: (?:ends|finishes|is over))?",
            "(?:cuando (?:se )?(?:acabe|termine)|al (?:acabar|terminar)) (?:el|este) capitulo $STOP(?: $ALL)?", "(?:when|after) (?:the|this) chapter (?:ends |finishes |is over )?$STOP(?: $ALL)?", what = "chapter"
        ),
        rule(
            Kind.TIMER, "(?:(?:$PUT )?(?:(?:un|el|a|the) )?(?:temporizador|sleep timer|timer)|$STOP)(?: $ALL)? (?:(?:para )?cuando (?:se )?(?:acabe|termine)|al (?:acabar|terminar|final)|when|at the end|after)(?: (?:de|of))?(?: (?:$THIS|la|el|(?:(?:el|este|the|this) )?(?:episodio|podcast|episode)))?(?: (?:ends|finishes|is over|ended))?",
            "(?:cuando (?:se )?(?:acabe|termine)|al (?:acabar|terminar|final))(?: (?:de )?(?:$THIS|(?:el|este) episodio))?(?: $STOP(?: $ALL)?)?", "(?:when|after|at the end of) (?:$THIS|this episode)(?: (?:ends|finishes|is over))?(?: $STOP(?: $ALL)?)?",
            "(?:$THIS (?:es|sera) )?la ultima(?: cancion)? (?:y )?(?:ya|$STOP|a dormir|listo|se acabo)(?: $ALL)?", "$THIS (?:es|sera|va a ser) la ultima(?: cancion)?", "una mas y (?:ya|$STOP|a dormir|listo)", "this is the last (?:one|song)", "(?:last|one more)(?: (?:one|song))? (?:and |then )+$STOP", what = "end"
        ),
        rule("(?:(?:dame|ponme|pon|anade(?:le)?|suma(?:le)?|alarga(?:lo)?|give me|add) )?(.+?) mas(?: (?:de|al|en el) (?:musica|temporizador))?|(?:(?:give me|add) )?(.+? (?:minutes?|hours?)) more(?: (?:to the )?(?:sleep )?timer)?|(?:(?:give me|add) )?(.+?) more minutes?(?: (?:to the )?(?:sleep )?timer)?") { g ->
            later(if (g[3].isNotEmpty()) g[3] + " minutes" else g.said())?.copy(what = "more")
        },
        rule("(?:$PUT )?(?:(?:un|el|a|the) )?(?:temporizador|apagado(?: automatico)?|sleep timer|timer)(?: (?:de|a|para|en|for|to|of|dentro de))* (.+)|(?:set )?(?:a )?(.+?) (?:sleep )?timer") { g -> later(g.said()) },
        rule("$STOP(?: $ALL)?(?: (?:sola|solo))? (?:en|dentro de|al cabo de|despues de|cuando pasen?|a los|in|after) (.+)") { g -> later(g.said()) },
        rule("(?:en|dentro de|in|after) (.+?) $STOP(?: $ALL)?") { g -> later(g.said()) },
        rule("$STOP(?: $ALL)? (?:cuando|when) (?:(?:se )?(?:acaben|terminen|pasen) )?(.+?)(?: (?:end|finish|are over))?") { g -> later(g.said()) },
        rule("(.+?)(?: mas| more)? (?:y|and)(?: then)? (?:$STOP|(?:te )?(?:paras|apagas|callas|apago|paro))(?: $ALL)?") { g -> later(g.said()) },
        rule("(?:deja(?:la|lo|me)?|sigue|quedate|pon(?:me)? musica|play|keep playing|keep going)(?: (?:one more|sonando|puesta|puesto|la musica|music|durante|solo|unos|otros|otra|another|for|for another))* (.+?)(?: mas| more)?") { g -> later(g.said()) },
        // A una hora: «para la música a las once y media», «deja la música hasta la una»
        rule("$STOP(?: $ALL)?(?: (?:sola|solo))? (?:a (?=las? |medio|media)|at |sobre )(.+)|(?:$PUT )?(?:(?:un|el|a|the) )?(?:temporizador|apagado(?: automatico)?|sleep timer|timer) (?:(?:a|para|hasta) (?=las? |medio|media)|(?:at|until|till|for) )(.+)") { g -> hour(g.said())?.let { (at, sure) -> Ask(Kind.TIMER, "at", n = at, last = sure) } },
        rule("(?:deja(?:la|lo|me)?|sigue|quedate|que suene|pon(?:me)? musica|(?:solo )?(?:un rato )?musica|play|play music|keep playing|keep going)(?: (?:sonando|puesta|puesto|la musica|music|playing|it|the music))* (?:hasta|until|till) (.+)|(?:hasta|until|till) (.+)") { g -> hour(g.said())?.let { (at, sure) -> Ask(Kind.TIMER, "at", n = at, last = sure) } },
        rule(Kind.TIMER, "$PUT (?:un |el |a |the )?(?:temporizador|sleep timer|timer)", "temporizador", "sleep timer", "apagado automatico", what = "ask"),

        // El despertador
        rule(Kind.ALARM, "(?:$OFF|borra|elimina|delete|remove)(?: (?:la|el|mi|las|the|my|todas las|all(?: my| the)?))? (?:alarmas?|despertador|alarms?)(?: (?:de|para|for) .+)?", what = "off"),
        rule("(?:(?:$PUT|crea(?:me)?|programa(?:me)?) )?(?:(?:una|la|el|un|an|the|my) )?(?:alarma|despertador|alarm) (.+)|(?:despierta|levanta)(?:me)? (.+)|wake me(?: up)? (.+)") { g -> alarm(g.said()) },
        rule("(?:manana|tomorrow) (?:(?:despierta|levanta)(?:me)?|(?:pon(?:me)?|programa) (?:una |la |el )?(?:alarma|despertador)|wake me(?: up)?|set an alarm(?: for)?) (.+)") { g -> alarm("manana " + g.said()) },
        rule(Kind.ALARM, "$PUT (?:una |la |el |an |the )?(?:alarma|despertador|alarm)", "despierta(?:me)?", "wake me up", what = "ask"),

        // Aleatorio y repetir
        rule(Kind.SHUFFLE, "$OFF (?:el |la |the )?(?:modo |mode )?(?:aleatorio|mezcla|shuffle|random)(?: mode)?", "(?:(?:que )?(?:suene|suenen|vaya|vayan) |pon(?:la|lo|las|los)?(?: todo)? |ponlo )?(?:en|por)(?: su)? orden(?: normal)?", "no (?:mezcles|barajes|shuffle)(?: .+)?", "(?:turn )?shuffle off", "turn shuffle off", "(?:stop|don t) (?:shuffling|shuffle)(?: .+)?", "(?:play )?(?:it |them )?in order", n = 0),
        rule(
            Kind.SHUFFLE, "(?:(?:$PUT|pon(?:la|lo|las|los)|(?:que )?(?:suene|suenen|vaya|vayan)) )?(?:(?:todo|la musica|la cola|(?:la|esta) $LIST|las canciones|$THIS) )?(?:en |en modo |el modo |el |modo )?(?:aleatorio|shuffle|mezclad[oa]s?|desorden)(?: activado)?", "(?:mezcla|baraja|desordena)(?:la|las|lo|los|me)?(?: (?:la (?:cola|musica|$LIST)|las canciones|esto|todo))?",
            "(?:turn on )?shuffle(?: (?:on|mode|it|this|them|everything|(?:the|my) (?:queue|playlist|songs|music)|all))?", "turn shuffle on", "$PUT shuffle(?: mode)?", "(?:put|play|set)(?: (?:it|this|them|everything|my music|the queue|the playlist))? (?:on |in )?(?:shuffle|random)(?: (?:mode|order))?", "mix (?:it|them|things|(?:the|my) (?:songs|music|queue|playlist)) up", "mix(?: up)? (?:it|them|things|(?:the|my) (?:songs|music|queue|playlist))", n = 1
        ),
        // Un trozo de la que suena: el que se acaba de oír
        rule("(?:repite|repiteme|repitemelo|(?:pon|deja)(?:me)? en bucle|repeat|loop)(?: (?:solo|only|just))?(?: en bucle)? (?:(?:este|ese|el|esta|esa|this|that) )(?:ultim[oa] )?(?:trozo|trocito|cacho|parte|pedazo|fragmento|cachito|part|bit|section)(?: (?:de $THIS|sin parar|en bucle|todo el rato|una y otra vez|on a loop|over and over|of $THIS))*") { Ask(Kind.LOOP, "piece", n = 15) },
        rule("(?:repite|repiteme|(?:pon|deja)(?:me)? en bucle|repeat|loop)(?: solo)?(?: en bucle)? (?:los |las |el |the )?(?:ultim[oa]s?|last) (.+?)(?: (?:en bucle|sin parar|todo el rato|on a loop|over and over))?") { g -> seconds(g[1])?.let { Ask(Kind.LOOP, "piece", n = it.coerceIn(3, 600)) } },
        // Los estribillos: de una lista, de la cola, o ir al de la que suena
        rule("(?:(?:$PUT|reproduce|escuchar?|oir|play|hear) )?(?:(?:escuchar|oir|me|solo|solamente|unicamente|only|just) )*(?:los |the )?(?:estribillos|choruses)(?: (?:solo|solamente|nada mas|only))?(?: (?:de|of|from) (?:(?:la|mi|the|my) (?:$LIST) )?(.+))?") { g -> Ask(Kind.LOOP, "chorus", by = if (Regex(LIKES).matches(g[1])) "@likes" else g[1].takeIf { !Regex("(?:la |mi |esta |the |my |this )?(?:cola|lista|playlist|queue|list)").matches(it) }.orEmpty()) },
        rule(Kind.LOOP, "(?:ve|vete|salta|saltate|avanza|pasa|llevame|$PUT|vuelve|go|jump|skip|take me|play)(?: (?:directo|directamente|straight|back))?(?: (?:a|hasta|to))? (?:el|al|the) (?:estribillo|chorus)(?: (?:de|of) $THIS)?", what = "hook"),
        rule(Kind.LOOP, "(?:(?:que )?(?:suenen|vuelvan a sonar)|(?:ponl[ao]s?|quiero oirlas|play them|play it))(?: (?:las canciones|the songs))? (?:enter[oa]s?|complet[oa]s?|in full|whole)", "$OFF (?:(?:lo de |solo )?los |the )?(?:estribillos|choruses)", what = "whole"),
        // Momentos guardados
        rule(Kind.MOMENT, "(?:guarda|guardame|marca|marcame|apunta|apuntame|recuerda|save|mark|bookmark|remember) (?:(?:este|ese|el|this|that|the) )?(?:momento|segundo|instante|punto|minuto|moment|spot|point|second)(?: (?:exacto|de $THIS|of $THIS|in $THIS|on $THIS))*", "(?:guarda|marca|apunta|recuerda) (?:por )?donde (?:va|voy|vamos|esta)(?: $THIS)?", what = "save"),
        // Tu nota de la que suena
        rule(Kind.MOMENT, "(?:que nota (?:tiene|le puse|puse)|que (?:tengo |habia |he |le )?(?:apuntado|apunte|anotado|anote))(?: (?:a|de|en|sobre) $THIS)?", "(?:lee|leeme|dime|ensename) (?:la|mi|su) nota(?: de $THIS)?", "(?:read|show)(?: me)? (?:my|the) note(?: (?:on|about|for) $THIS)?", "what (?:did i write|is my note|s my note)(?: (?:on|about|for) $THIS)?", what = "read"),
        rule(Kind.MOMENT, "(?:quita|quitale|borra|borrale) (?:la|mi|su) nota(?: (?:a|de) $THIS)?", "(?:delete|remove) (?:my|the) note(?: (?:on|from|for) $THIS)?", what = "unnote"),
        rule("(?:apunta|apuntame|anota|anotame)(?: (?:en|de|sobre) $THIS)? que (.+)|(?:pon|ponle|anade|anadele|escribe|escribele|apunta|apuntale)(?: a $THIS)? (?:una |esta |de |como )?nota(?: a $THIS)?(?: que (?:diga|ponga))? (.+)|(?:note|write|jot)(?: down)? that (.+)|(?:add|write|put) (?:a |this )?note(?: (?:to|on|for) $THIS)?(?: (?:saying|that says))?(?: that)? (.+)") { g -> Ask(Kind.MOMENT, "note", g.drop(1).joinToString("")) },
        rule("(?:$PUT|reproduce|ve a|vuelve a|play|go to) (?:(?:mi|el|un|my|the|a) )?(?:ultimo |last )?(?:momento|moment)(?: (?:guardado|que guarde|que he guardado|saved|i saved))?(?: (?:de|en|of|from|in) (?:la cancion |the song )?(.+))?") { g -> Ask(Kind.MOMENT, "play", g[1]) },
        rule(Kind.LOOP, "$OFF (?:la |el |the )?(?:modo )?(?:repeticion|bucle|repetir|repeat|loop)", "(?:deja|para) de repetir(?:la|lo)?(?: $THIS)?", "(?:que )?(?:ya )?no (?:(?:la |lo |se )?(?:repitas?|repita))$NEVER(?: $THIS)?", "(?:turn )?(?:repeat|loop) off", "turn repeat off", "(?:stop|don t) (?:repeating|looping|repeat|loop)(?: $THIS)?$NEVER", what = "off"),
        rule(Kind.LOOP, "(?:(?:que )?se repita|repite|en bucle) (?:todo|tod[ao]s?(?: (?:la|las) .+)?|la (?:$LIST|cola|musica)|el (?:disco|album))(?: enter[oa])?(?: (?:en bucle|sin parar))?", "(?:pon|deja)(?:me)? (?:todo|la (?:$LIST|cola|musica)|el (?:disco|album))(?: enter[oa])? en (?:bucle|repeticion|repeat)", "(?:repeat|loop) (?:all|everything|the (?:whole )?(?:playlist|queue|album))", "repeat mode all", what = "all"),
        rule(
            Kind.LOOP, "(?:repite|pon|deja)(?:la|lo|me)?(?: $THIS)? en (?:modo )?(?:bucle|repeticion|repeat|loop)(?: $THIS)?", "(?:repite(?:la|lo|me)?|(?:que )?se repita)(?: $THIS)?(?: (?:todo el rato|todo el tiempo|siempre|sin parar|una y otra vez|mucho))*", "(?:en )?bucle",
            "(?:(?:keep|start) )?(?:repeat(?:ing)?|loop(?:ing)?)(?: (?:$THIS|one))?(?: (?:on repeat|forever))?", "(?:put|play|keep|set) $THIS on(?: a)? (?:repeat|loop)", what = "one"
        ),

        // Otra vez, adelante, atrás
        rule(
            Kind.RESTART, "(?:(?:empieza|pon|reproduce|toca|repite|vuelve a (?:empezar|empieza|poner|pon|tocar)|oir|escuchar)(?:la|lo|me)?(?: $THIS)? )?$AGAIN(?: $THIS)?", "vuelve a (?:empezar|empieza|poner|pon)(?:la|lo|me|mela)?(?: $THIS)?", "da(?:le)? $AGAIN(?: a $THIS)?", "vuelve al (?:principio|inicio)(?: de $THIS)?",
            "reinicia(?:la)?(?: $THIS)?", "(?:start|play|run|take)(?: $THIS)? (?:back|$AGAIN)", "(?:restart|replay)(?: $THIS)?", "go (?:back )?to the (?:beginning|start)(?: of $THIS)?", "(?:take it )?from the top", "run it back"
        ),
        rule("(?:ve|vete|salta|pon|avanza|adelanta|lleva|pasa|go|skip|jump|move)(?:la|lo|te|me)?(?: $THIS)? (?:al|hasta el|en el|desde el|to)(?: the)? (?:minuto|minute) ($NUM)(?: (?:y |con |and )?(?:($NUM)|(medio|media|a half)))?(?: segundos| seconds)?") { g ->
            Ask(Kind.SEEK, "=", n = (number(g[1]) ?: 0) * 60 + (if (g[3].isNotEmpty()) 30 else number(g[2].ifEmpty { "0" }) ?: 0))
        },
        rule("(?:ve|vete|salta|go|skip|jump) (?:al|hasta el|to)(?: the)? (?:segundo|second) ($NUM)") { g -> Ask(Kind.SEEK, "=", n = number(g[1]) ?: 0) },
        rule("(?:go|jump|skip|move) to (.+)") { g -> seconds(g[1])?.let { Ask(Kind.SEEK, "=", n = it) } },
        rule("(?:retrocede|atrasa(?:la|lo)?|rebobina(?:la|lo)?|vuelve(?: hacia)?(?: atras)?|echa(?:la|lo|te)?(?: (?:para|hacia))?(?: atras)?|tira(?: para)?(?: atras)?|ve(?:te)?(?: (?:para|hacia))? atras|go back|back up|back|skip back(?:wards?)?|jump back|rewind)(?:(?: by)? (.+?))?(?: (?:(?:hacia |para )?atras|back))?") { g -> back(g[0], g.said())?.let { Ask(Kind.SEEK, "-", n = it) } },
        rule("(.+?) (?:(?:hacia |para )?atras|back)") { g -> seconds(g.said())?.let { Ask(Kind.SEEK, "-", n = it) } },
        rule("(?:adelanta(?:la|lo)?|avanza(?:la)?|salta(?:te)?|pasa|ve(?:te)?|echa(?:la|lo)?|tira|skip|go|jump|move|fast|forward)(?: $THIS)?(?: (?:(?:hacia |para )?(?:adelante|delante)|forward|ahead))?(?:(?: by)? (.+?))?(?: (?:(?:hacia |para |mas )?(?:adelante|delante)|forward|ahead))?") { g -> ahead(g[0], g.said())?.let { Ask(Kind.SEEK, "+", n = it) } },
        rule("(.+?) (?:(?:hacia |para )?(?:adelante|delante)|forward|ahead)") { g -> seconds(g.said())?.let { Ask(Kind.SEEK, "+", n = it) } },

        // Velocidad
        // Bajar la voz para cantarla
        rule(Kind.SPEED, "(?:quita|baja)(?:le)? la voz (?:(?:del|de la|de el|al|a la) (?:cantante|vocalista|que canta)|(?:de |a )$THIS)", "(?:$PUT )?(?:el )?modo karaoke", "(?:$PUT|activa) el karaoke", "(?:dejame|quiero) cantarla(?: yo)?(?: sol[oa])?", "(?:(?:dejame|quiero) )?la canto yo",
            "(?:remove|turn down|lower|mute|take out|cut) (?:the )?(?:vocals|singer|voice of the singer)(?: (?:from|on|of) $THIS)?", "(?:turn on )?karaoke mode(?: on)?", "let me sing(?: (?:it|this(?: one)?))?", what = "voice", n = 1),
        rule(Kind.SPEED, "(?:(?:vuelve a poner|pon|devuelve|sube|recupera)(?:le)?) la voz (?:(?:del|de la|al|a la) (?:cantante|vocalista)|(?:de |a )$THIS|otra vez|de nuevo)", "vuelve a ponerle la voz", "devuelvele la voz", "$OFF (?:el )?(?:modo )?karaoke",
            "(?:bring|put|turn) (?:back )?(?:the )?(?:vocals|singer)(?: back)?(?: (?:on|up|in))?", "(?:turn )?karaoke(?: mode)? off", "turn off karaoke(?: mode)?", what = "voice", n = 0),
        // El tono: para cantarla más cómodo
        rule(Kind.SPEED, "(?:sube|subele|ponle|pon)(?: (?:un poco|un pelin|algo))? (?:(?:el|un|medio) )?(?:semi)?tono(?: mas (?:alto|agudo))?(?: (?:a|de) $THIS)?", "(?:(?:ponla|cantala|quiero cantarla) )?(?:un poco |algo )?mas aguda", "(?:raise|turn up|bring up) the (?:key|pitch)(?: of $THIS)?", "(?:a )?higher (?:key|pitch)", what = "tone", n = 1),
        rule(Kind.SPEED, "(?:baja|bajale|quitale)(?: (?:un poco|un pelin|algo))? (?:(?:el|un|medio) )?(?:semi)?tono(?: (?:a|de) $THIS)?", "(?:pon|ponle) (?:un |el )?(?:semi)?tono mas (?:bajo|grave)", "(?:(?:ponla|cantala|quiero cantarla) )?(?:un poco |algo )?mas grave", "(?:lower|turn down|bring down|drop) the (?:key|pitch)(?: of $THIS)?", "(?:a )?lower (?:key|pitch)", what = "tone", n = -1),
        rule(Kind.SPEED, "(?:(?:pon(?:la)?|dejala|vuelve(?: a ponerla)?) )?(?:(?:en |con |a )?(?:su|el)|al) tono(?: (?:original|normal|de siempre))?", "(?:(?:go )?back to )?(?:the |its )?original (?:key|pitch)", what = "tone", n = 0),
        rule(Kind.SPEED, "(?:(?:a |pon(?:lo|la)? (?:a |la )?|vuelve a (?:la )?))?velocidad (?:normal|de siempre|original)", "(?:(?:go )?back to )?(?:a |at )?normal speed", what = "=", n = 100),
        rule(Kind.SPEED, "(?:pon(?:lo|la)? |ve |habla |reproduce(?:lo|la)? )?(?:un poco |algo )?mas (?:rapid[oa]|deprisa)(?: $THIS)?", "acelera(?:lo|la)?(?: $THIS)?", "sube(?:le)? la velocidad", "(?:va|habla[ns]?|esta) (?:muy|demasiado) (?:lent[oa]|despacio)", "(?:go |play (?:it )?|make it )?(?:a (?:bit|little) )?faster", "speed (?:it )?up", what = "+", n = 25),
        rule(Kind.SPEED, "(?:pon(?:lo|la)? |ve |habla |reproduce(?:lo|la)? )?(?:un poco |algo )?mas (?:lent[oa]|despacio)(?: $THIS)?", "(?:reduce|baja(?:le)?) la velocidad", "(?:va|habla[ns]?|esta) (?:muy|demasiado) (?:rapid[oa]|deprisa)", "(?:go |play (?:it )?|make it )?(?:a (?:bit|little) )?slower", "slow (?:(?:it|$THIS) )?down(?: $THIS)?", what = "-", n = 25),
        rule("(?:(?:$PUT |pon(?:lo|la) |reproduce(?:lo|la)? )?(?:a |la |at )?(?:velocidad|speed)(?: (?:a|al|to|at|por|x))?|(?:pon(?:lo|la)?|play(?: it)?|set it) (?:a |at |to )?(?:por |x ?)) ?(doble|double|$NUM)(?: ?(?:x|por))?(?: (?:coma |punto |point |y )?($NUM|medio|media|a half))?(?: speed)?|(?:play it |pon(?:lo|la) |set it )?(?:a |al |at |to )?(?:velocidad |speed )?(?:doble|double|dos por|2 ?x)(?: (?:de )?velocidad| speed)?") { g ->
            speed(g[1].ifEmpty { "2" }, g[2])?.let { Ask(Kind.SPEED, "=", n = it) }
        },
        rule("(?:pon(?:lo|la)? |play(?: it)? |set it )(?:a |al |at |to )(uno|1|one|dos|2|two)(?: (?:coma |punto |point |y |and )?($NUM|medio|media|cuarto|a half))?(?: speed| de velocidad| x)?") { g -> speed(g[1], g[2])?.let { Ask(Kind.SPEED, "=", n = it) } },

        // Preguntas
        rule(Kind.WHAT, "(?:y )?(?:cuando|que dia|en que fecha) (?:fue )?(?:la )?primera vez que (?:la |lo )?(?:he )?(?:escuche|oi|puse|escuchado|oido|puesto)(?: $THIS)?", "(?:y )?cuando (?:la |lo )?(?:he )?(?:escuche|oi|puse|escuchado|oido)(?: $THIS)? (?:por |la )*primera(?: vez)?", "(?:y )?(?:cuando|como) (?:la |lo )?(?:descubri|conoci)(?: $THIS)?", "(?:y )?desde cuando (?:la |lo )?(?:escucho|conozco|oigo|tengo escuchada)(?: $THIS)?",
            "when did i (?:first (?:hear|play|listen to)|discover)(?: $THIS)?", "when was the first time i (?:heard|played|listened to)(?: $THIS)?", "how long have i (?:known|been listening to)(?: $THIS)?", what = "first"),
        rule(Kind.WHAT, "(?:y )?(?:cuando|que dia) (?:fue )?(?:la )?ultima vez que (?:la |lo )?(?:he )?(?:escuche|oi|puse|escuchado|oido|puesto|sono)(?: $THIS)?", "(?:y )?cuando (?:la |lo )?(?:he )?(?:escuche|oi|puse|escuchado|oido)(?: $THIS)? (?:por |la )*ultima(?: vez)?", "(?:y )?(?:hace cuanto|cuanto hace)(?: tiempo)? que no (?:la |lo )?(?:escucho|oigo|escuchaba|oia|pongo|ponia|sonaba)(?: $THIS)?",
            "when did i last (?:hear|play|listen to)(?: $THIS)?", "when was the last time i (?:heard|played|listened to)(?: $THIS)?", "how long (?:has it been )?since i (?:last )?(?:heard|played|listened to)(?: $THIS)?", what = "last"),
        rule(Kind.WHAT, "(?:(?:cual(?:es)?|que)(?: (?:son|es|vienen|hay))? )?(?:las |los )?(?:proxim[oa]s|siguientes)(?: (?:$NUM))? (?:canciones|temas)(?: (?:que vienen|que hay|de la cola|en la cola|de la lista))*", "que (?:canciones|temas) (?:vienen|van|hay|siguen|tocan|suenan)(?: (?:despues|luego|detras|ahora|en la cola|a continuacion|de $THIS))*", "que (?:hay|viene|queda|tengo|tienes|falta)(?: (?:puesto|metido))? en la cola", "(?:what are |tell me )?the next (?:$NUM )?songs(?: in (?:the|my) queue)?", "what(?: s| is) (?:in|on) (?:the|my) queue", "(?:what|which) songs (?:are|come)(?: (?:next|coming|up|in (?:the|my) queue|after $THIS))+", what = "coming"),
        rule(Kind.WHAT, "(?:que|como) (?:has dicho|dices|decias|dijiste|dices que)", "(?:repite|di)(?:me|lo|melo)? (?:lo (?:que has dicho|ultimo|de antes)|eso ultimo)(?: otra vez)?", "no te (?:he )?(?:oido|entendido|escuchado|oi|entendi)(?: (?:bien|nada))?", "como", "what(?: did you say)?", "(?:say (?:that|it)|come) again", "pardon(?: me)?", "i didn t (?:hear|catch|get) (?:you|that)", "repeat what you said", what = "again"),
        rule(
            Kind.WHAT, "(?:the )?(?:name|title) of (?:$THIS|the song)", "(?:the )?song (?:name|title)", "(?:el )?(?:nombre|titulo) de $THIS", "(?:y )?(?:que|cual)(?: (?:cancion|tema|musica|episodio|podcast))?(?: es)? (?:es|suena|sonando|esta sonando|estoy (?:oyendo|escuchando)|se (?:oye|escucha)|has puesto|estas poniendo|tienes puesto|estamos (?:oyendo|escuchando))(?: (?:ahora(?: mismo)?|$THIS|sonando|de fondo))*", "(?:y )?como se (?:llama|titula)(?: $THIS)?", "(?:cual es )?el (?:nombre|titulo)(?: (?:de )?$THIS)?",
            "que es (?:esto|eso|lo)(?: que (?:suena|esta sonando|se oye|estoy oyendo))?", "que $SONG es(?: $THIS)?", "(?:what|which)(?: s| is)?(?: this| the)?(?: song| music| track)?(?: is)?(?: this)? (?:playing|on)(?: (?:now|right now))?", "what(?: s| is) $THIS(?: called)?", "(?:what|which) (?:song|track|music|one) (?:is|s) (?:this|it|that|playing|on)(?: (?:right )?now)?", "what am i (?:listening to|hearing)", "(?:what s |what is )?the (?:name|title) of $THIS", "name $THIS", "(?:do you know|conoces|sabes cual es) $THIS"
        ),
        rule(Kind.WHAT, "(?:y )?(?:quien(?:es)?|que (?:artista|grupo|cantante|banda))(?: (?:es|son|canta|cantan|la canta|lo canta|toca|tocan|hace|ha hecho))+(?: (?:el que canta|el (?:artista|cantante|grupo)|$THIS|est[ea]s?|estos|la de $THIS))?", "(?:y )?de (?:quien|que (?:grupo|artista|cantante|banda)) es(?: $THIS)?", "(?:who|what (?:artist|band|singer)|which (?:artist|band|singer))(?: (?:is|s|sings|plays|made|singing|wrote|the|artist|singer|band))+(?: $THIS)?(?: by)?", what = "who"),
        rule(
            Kind.WHAT, "(?:y )?(?:que|cual)(?: (?:cancion|tema))? (?:viene|va|sigue|toca)(?: (?:despues|luego|a continuacion|ahora|detras|de $THIS|la siguiente))*", "(?:y )?(?:que|cual)(?: (?:cancion|tema))? (?:suena|es|hay)(?: (?:despues|luego|a continuacion|en la cola|detras|ahora despues|la (?:siguiente|proxima)|de $THIS))+(?: cancion)?", "(?:y )?(?:despues|luego)(?: que(?: (?:suena|viene|toca|va))?)?",
            "what(?: s| is)?(?: (?:song|track))?(?: (?:is|s))? (?:up )?(?:next|coming(?: up)?(?: next)?|playing (?:next|after(?: $THIS)?)|after $THIS)", "what comes (?:next|after(?: $THIS)?)", "what (?:are you|will you|you|do you)(?: (?:be|gonna|going to))? (?:play|playing|put on)(?: on)? (?:next|after(?: $THIS)?)", what = "next"
        ),
        rule(Kind.WHAT, "(?:y )?(?:(?:de|en|a) )?(?:que|cual)(?: es el)? (?:disco|album)(?: (?:es|esta|sale|pertenece|viene|salio))?(?: $THIS)?", "(?:como se llama|cual es) (?:el|su) (?:disco|album)(?: (?:de|en el que (?:sale|esta)) $THIS)?", "(?:what|which) album(?: (?:is|s|does|did))?(?: $THIS)?(?: (?:from|on|in|belong to|come from|called))?", what = "album"),
        rule(Kind.WHAT, "(?:y )?(?:(?:de|en) (?:que ano|cuando)|cuando)(?: (?:es|salio|se (?:publico|estreno|hizo|lanzo)|(?:la )?sacaron|(?:la )?(?:saco|hizo|hicieron)))+(?: $THIS)?", "(?:que|cuantos) anos tiene $THIS", "(?:what year|when)(?: (?:is|was|did|s|were))?(?: $THIS)?(?: (?:from|come out|came out|released|made|release|recorded))*", "how old is $THIS", what = "year"),
        rule(
            Kind.WHAT, "cuanto (?:tiempo )?(?:le )?(?:queda|falta)(?: (?:(?:a|de|para)(?: (?:que )?(?:se )?(?:acabe|termine|acabar|terminar|el final|acabarse))?))?(?: (?:a |de )?$THIS)?", "how (?:much|long|much time)(?: time)?(?: (?:is|s))? left(?: (?:of|in|on|for) $THIS)?", "how much longer(?: is $THIS)?", what = "left"
        ),
        rule(Kind.WHAT, "cuant[oa]s?(?: (?:minutos|tiempo|segundos))? (?:dura|es de larg[oa]|tiene)(?: $THIS)?", "how long (?:is|does|s)(?: $THIS)?(?: (?:last|long|go on))?", "what s the (?:length|duration) of $THIS", what = "long"),
        rule(Kind.WHAT, "(?:que|cual es la|la) hora(?: (?:es|son|tienes|tenemos|sera))?", "what time is it", "(?:what s )?the time", "what time do you have", what = "time"),
        rule(Kind.WHAT, "(?:a |en )?que (?:dia|fecha)(?: (?:es|estamos|tenemos|de la semana))*(?: hoy)?", "(?:cual es )?la fecha(?: de hoy)?", "what (?:day|date)(?: is it| s today| is today)?(?: today)?", "(?:what s |what is )?(?:the date|today s date|today)(?: today)?", what = "date"),
        rule(Kind.WHAT, "(?:a )?(?:cuanto|que(?: nivel)?(?: de)? volumen|cual es el volumen|como esta el volumen|cuanto volumen)(?: (?:esta|estas|estamos|hay|tienes|tiene|es))?(?: puesto)?(?: (?:el|de) volumen)?(?: (?:ahora|puesto))*", "(?:what s|what is|how high is) the volume(?: (?:at|level|on))?", "how loud is (?:it|this|the music)", what = "volume"),
        rule(Kind.WHAT, "cuant[oa]s (?:me gustas?|favorit[oa]s|canciones (?:me gustan|favoritas|(?:tengo )?en (?:mis )?(?:me gusta|favorit[oa]s)))(?: tengo)?", "cuantas canciones (?:tengo guardadas|he guardado)", "how many (?:liked songs|likes|favou?rites|songs (?:do i|have i) (?:like|liked|saved?))(?: (?:do i have|have i got))?", what = "likes"),
        rule(Kind.WHAT, "cuant[oa]s (?:descargas|canciones (?:descargadas|tengo descargadas|he descargado))(?: tengo)?", "how many (?:downloads|downloaded songs)(?: do i have)?", what = "downloads"),
        rule(Kind.WHAT, "(?:cuantas|que|cuales(?: son)?)(?: (?:mis|son mis))? $LIST(?: (?:tengo|hay|son|mias|he creado))*", "(?:how many|what|which) playlists (?:do i have|are there|have i got)", "what are my playlists", what = "lists"),
        rule("cuanto (?:tiempo )?dura(?: (?:toda|entera))?(?: (?:la|mi|el|las|mis))? $LIST (?:(?:de|del) )?(.+)|how long is (?:my |the )?(?:playlist (.+)|(.+?) playlist)") { g -> Ask(Kind.WHAT, "count", g.said()) },
        rule(Kind.WHAT, "(?:cuanto|a que hora|cuando|hasta que hora|hasta cuando)(?: (?:tiempo|musica))?(?: (?:le|me|se|hay))?(?: (?:dura|queda|acaba|termina))?(?: (?:a|de|en))? (?:la )?(?:cola|musica)(?: (?:se )?(?:acaba|termina))?", "(?:cuanta|hasta (?:cuando|que hora) (?:hay|tengo)) musica(?: (?:me )?queda)?", "(?:when (?:does|will)|how long (?:is|does|will)|how much is left (?:in|of)) (?:the|my) (?:queue|music)(?: (?:end|last|finish|stop))?", "how much music(?: (?:is|s|do i have))? left(?: in (?:the|my) queue)?", what = "queue"),
        rule("cuantas canciones (?:hay|tiene|tengo|son)(?: (?:en|de))?(?: (?:la|mi|el))?(?: $LIST)?(?: (?:de|del))? (.+)|how many songs (?:are|do i have)(?: there)? (?:in|on)(?: (?:my|the))? (.+?)(?: playlist)?|how many songs does (?:my |the )?(.+?)(?: playlist)? have") { g ->
            when { Regex("(?:la |the |my |en )*(?:cola|queue)").matches(g.said()) -> Ask(Kind.WHAT, "queue"); Regex("(?:en )?$LIKES").matches(g.said()) -> Ask(Kind.WHAT, "likes"); else -> Ask(Kind.WHAT, "count", g.said()) }
        },
        rule(Kind.WHAT, "cuant[oa]s(?: canciones| temas)? (?:quedan|faltan|hay|tengo|vienen)(?: (?:en|por|de))?(?: (?:la cola|sonar|poner|oir))?", "how many(?: songs)?(?: are)?(?: (?:left|coming|there))?(?: in (?:the|my) queue)?(?: left)?", what = "queue"),
        rule("(?:(?:cual|que)(?: es)? )?(?:mi|la) $SONG (?:que )?(?:mas (?:escuchad[oa]|oid[oa]|puest[oa]|repetid[oa])|(?:favorit[oa]|preferid[oa]))(?: mia)?(?: (?:de )?($WHEN))?") { g -> Ask(Kind.WHAT, "topsong", period(g.said())) },
        rule("(?:(?:quien|cual)(?: es)? )?(?:mi|el) (?:artista|cantante|grupo) (?:que )?(?:mas (?:escuchad[oa]|oid[oa])|(?:favorit[oa]|preferid[oa]))(?: mio)?(?: (?:de )?($WHEN))?") { g -> Ask(Kind.WHAT, "topartist", period(g.said())) },
        rule("(?:cual|que)(?: (?:es|ha sido|son))?(?: (?:la|mi|el))?(?: $SONG)?(?: (?:es|ha sido))?(?: (?:la )?que)?(?: (?:mas (?:escucho|he (?:escuchado|oido|puesto)|escuchad[oa]|oigo|pongo|suena|sonado)|(?:escucho|he (?:escuchado|oido|puesto)|oigo|pongo) mas|favorit[oa]|preferid[oa]))(?: ($WHEN))?|(?:what s |what is |which is )?my (?:most (?:played|listened(?: to)?|heard)|top|number one|favou?rite) (?:song|track)(?: ($WHEN))?|(?:what|which) song (?:do|did|have) i (?:play|played|listen(?:ed)? to|heard)(?: the)? most(?: ($WHEN))?") { g -> Ask(Kind.WHAT, "topsong", period(g.said())) },
        rule("(?:a )?(?:quien(?: es)?|cual es|que)(?: (?:mi|el))?(?: (?:artista|cantante|grupo))?(?: (?:es|ha sido))?(?: (?:el|al))?(?: que)? (?:mas (?:escucho|he (?:escuchado|oido)|escuchado|oigo|pongo)|(?:escucho|he (?:escuchado|oido)|oigo|pongo) mas|favorit[oa]|preferid[oa])(?: ($WHEN))?|(?:who|which artist|what artist) (?:do|did|have) i (?:listen(?:ed)? to|play(?:ed)?)(?: the)? most(?: ($WHEN))?|(?:who(?: is| s)|what(?: is| s)) my (?:top|favou?rite|number one|most (?:played|listened(?: to)?)) (?:artist|singer|band)(?: ($WHEN))?") { g -> Ask(Kind.WHAT, "topartist", period(g.said())) },
        rule("cuant[oa]s?(?: (?:musica|tiempo|horas|minutos|rato))?(?: de musica)? (?:he (?:escuchado|oido)|llevo|escucho)(?: (?:escuchando|escuchado|escuchada|oyendo|de))*(?: (?:musica|de musica))?(?: ($WHEN))?(?: (?:escuchando|oyendo)(?: musica)?)?|how (?:much|long|many (?:hours|minutes))(?: (?:music|time))? (?:have i|did i)(?: (?:been|spent))?(?: (?:listen(?:ed|ing)?|play(?:ed|ing)?))?(?: to)?(?: music)?(?: ($WHEN))?") { g -> Ask(Kind.WHAT, "minutes", period(g.said())) },
        rule(
            Kind.WHAT, "(?:(?:a|para) que hora|(?:para )?cuando|cual|que)(?: (?:suena|es|tengo|esta|hay|sera|son))*(?: (?:la|mi|el|mis|las|alguna|una))?(?: proxima)? (?:alarmas?|despertador)(?: (?:puestas?|puesto|para manana|manana|de manana|tengo|hay|activas?))*", "tengo (?:(?:alguna|una|la|el|algun) )?(?:alarmas?|despertador)(?: (?:puestas?|puesto|para manana|manana))*", "(?:a que hora|cuando) me (?:despiertas|despierto|levanto)(?: manana)?", "hay (?:alguna )?alarma(?: puesta)?",
            "when(?: is| s)?(?: my)?(?: next)? alarm(?: set for)?", "what time(?: is| s) my(?: next)? alarm(?: set for)?", "(?:do i have|is there) (?:(?:an|any) )?alarms?(?: set)?", what = "alarm"
        ),

        rule(Kind.WHAT, "(?:y )?(?:$THIS )?(?:la|lo)? ?(?:tengo|he)(?: (?:ya|yo))?(?: $THIS)? (?:guardad[oa]|marcad[oa]|(?:puesto )?en (?:mis )?(?:me gustas?|favorit[oa]s))(?: $THIS)?", "(?:(?:a )?$THIS )?(?:ya )?le (?:he )?(?:dado|puesto|di|puse)(?: ya)?(?: (?:a|al|un|el))? (?:me gusta|like|corazon)(?: a $THIS)?", "(?:$THIS )?esta (?:ya )?(?:en (?:mis )?(?:me gustas?|favorit[oa]s)|guardada)(?: $THIS)?", "(?:do i like|did i like|have i liked|is) $THIS(?: (?:in my (?:likes|liked songs)|liked|saved))?", what = "liked"),
        rule(Kind.WHAT, "(?:y )?(?:$THIS )?(?:la|lo)? ?(?:tengo|he)(?: ya)?(?: $THIS)? (?:descargad[oa]|bajad[oa])(?: $THIS)?", "(?:$THIS )?esta (?:ya )?(?:descargada|bajada)(?: $THIS)?", "(?:is $THIS|have i) downloaded(?: $THIS)?", "is $THIS available offline", what = "kept"),
        rule(Kind.WHAT, "(?:y )?en (?:que|cual(?:es)?)(?: de mis)? $LIST(?: (?:la|lo))?(?: (?:esta|tengo|sale|he (?:metido|guardado|puesto)))*(?: $THIS)?", "(?:in )?(?:which|what) playlists?(?: (?:is|are|do i have|has|have|did i put))*(?: $THIS)?(?: (?:in|on|to))?", what = "where"),

        // Quién es alguien y cuántas veces has oído algo
        rule("(?:y )?(?:quien(?:es)? (?:es|son|era|eran|fue|fueron)|de donde (?:es|son|viene|ha salido)|(?:cuantos anos|que edad) tiene|(?:cuando|donde) nacio) (.+)|(?:cuenta|explica)(?:me|nos)? quien(?:es)? (?:es|son|era|fue) (.+)|(?:(?:cuenta|di|habla)(?:me|nos)?|(?:que |tu )?sabes(?: algo)?|que me (?:cuentas|dices|puedes (?:contar|decir))|informacion|biografia|dame informacion)(?: (?:algo|cosas|mas|mas cosas|un poco|la (?:historia|biografia|vida)))?(?: (?:de|del|sobre|acerca de)) (.+)|(?:la )?(?:historia|vida|biografia) de (.+)|who(?: is| s| are| was| were) (.+)|(?:tell me|talk(?: to me)?|what do you know|(?:give me )?(?:some )?info(?:rmation)?)(?: (?:something|more|a bit|a little|a few things))? about (.+)") { g -> person(g.said()) },
        rule("cuanto (?:tiempo |rato )?(?:he (?:escuchado|oido)|escucho|oigo|llevo (?:escuchado|escuchando|oyendo)) (?:a )(.+)|(?:how much|how long) (?:have i|did i|do i|i ve) (?:listen(?:ed|ing)?|been listening) to (.+)") { g -> Ask(Kind.WHAT, "fan", g.said()) },
        rule("(?:cuantas|cuanta) veces (?:(?:la|lo|los|las|se) )?(?:he |e |ha |has )?(?:escuch(?:ado|ada|e|o|as|a)|oid[oa]|puest[oa])(?: (?:a )?(?:$THIS|(.+?)))?(?: $WHEN)?|how many times (?:have i|did i|i ve|i have) (?:heard?|played?|listen(?:ed)? to)(?: (?:$THIS|(.+?)))?(?: $WHEN)?") { g -> Ask(Kind.WHAT, "times", g.said()) },

        // Los ajustes de la app
        rule(Kind.SET, "iguala(?:me)? el volumen(?: (?:de|entre) (?:todas )?(?:las )?canciones)?", "(?:que )?(?:todas )?(?:las canciones )?(?:suenen|suene todo) (?:igual(?: de (?:alto|fuerte))?|al mismo volumen)", "(?:level|normali[sz]e) the volume", what = "level", n = 1),
        rule(Kind.SET, "salta(?:te)? los silencios", "quita los silencios(?: (?:de|entre) (?:las )?canciones)?", "skip (?:the )?silences?", what = "silence", n = 1), rule(Kind.SET, "no (?:te )?(?:saltes|quites) los silencios", "(?:don t|stop) skip(?:ping)? (?:the )?silences?", what = "silence", n = 0),
        rule(Kind.SET, "(?:que )?no (?:se )?(?:guardes?|apuntes?|cuentes?)(?: (?:en el historial))? lo que (?:escucho|oigo|pongo)(?: ahora)?", "(?:don t|stop) (?:save|track|saving|tracking) what i(?: m)? (?:listen(?:ing)? to|play(?:ing)?)", what = "private", n = 1),
        rule(Kind.SET, "(?:no (?:me )?|deja de |para de )(?:hables|contestes|respondas|hablar(?:me)?|contestar(?:me)?|responder(?:me)?)(?: (?:en voz alta|en alto|hablando|mas|con voz))*", "contesta(?:me)? (?:sin hablar|en silencio|sin voz|por escrito)", "(?:don t|stop) (?:talk(?:ing)?|speak(?:ing)?|answer(?:ing)?)(?: (?:back|out loud|aloud|to me))*", what = "talk", n = 0),
        rule(Kind.SET, "(?:contesta|responde|habla)(?:me)? (?:en voz alta|en alto|hablando|con voz)", "(?:talk|speak|answer)(?: (?:back|to me|me))? (?:out loud|aloud)", "talk back", what = "talk", n = 1),
        rule("(?:$PUT|pon(?:la|lo)|suene|oir(?:la|lo)?|escuchar(?:la|lo)?|play it|sube|baja|cambia|usa|set|use|switch to|change)?(?: ?(?:la|el|the|a|en|al|to|in|con|with))*(?: ?(?:audio|sound|sonido))? ?(?:(?:calidad|quality)(?: (?:de|del))?(?: (?:audio|sonido|la musica|musica))?(?: (?:a|al|en|to))?(?: (?:la|el))? (alta|maxima|mejor|buena|normal|media|baja|minima|high|highest|best|medium|low|lowest)|(maxima|mejor|high|highest|best|normal|medium|low|lowest)(?: (?:audio|sound))? (?:calidad|quality)(?: (?:de )?(?:audio|sonido))?)") { g -> Ask(Kind.SET, "quality", n = quality(g.said())) },
        rule(Kind.SET, "(?:sube|mejora|aumenta|raise|improve)(?: (?:la|the))?(?: (?:audio|sound))? (?:calidad|quality)(?: (?:de|del)(?: la)? (?:audio|sonido|musica))?", what = "quality", n = 2), rule(Kind.SET, "(?:baja|reduce|disminuye|lower)(?: (?:la|the))?(?: (?:audio|sound))? (?:calidad|quality)(?: (?:de|del)(?: la)? (?:audio|sonido|musica))?", what = "quality", n = 0),
        rule(Kind.SET, "(?:que )?(?:las canciones se|se) (?:mezclen|fundan|enlacen|junten)(?: las canciones)?(?: (?:entre (?:ellas|si)|unas con otras|una con otra|(?:al|cuando) (?:se )?(?:acabar?|pasar?|cambiar?|terminar?|acaben|pasen|cambien|terminen)(?: de (?:una a otra|cancion))?))*", what = "fade", n = -1), rule(Kind.SET, "descarga(?:me)? solo (?:con|por|en) (?:el )?wi ?fi", "(?:que )?solo (?:se )?descarg(?:ue|uen|ues|a|as|an)(?: (?:las canciones|la musica|musica))? (?:con|por|en|cuando haya) (?:el )?wi ?fi", "(?:que )?(?:no (?:se )?)?descargu(?:e|en|es)(?: (?:las canciones|la musica|musica|nada))? (?:solo (?:con|por|en)|sin|con (?:los )?datos)(?: (?:el )?wi ?fi)?", "(?:only )?download(?: only)? (?:on|over) wi ?fi(?: only)?", what = "wifi", n = 1),
        rule(Kind.SET, "(?:cuando (?:se )?(?:acaben?|terminen?)|al (?:acabar|terminar)(?:se)?) (?:la (?:$LIST|cola|musica)|el (?:disco|album)|las canciones|todo) (?:que )?(?:sigue|siga|sigan|continua|continue|pon(?:me)?)(?: .*)?(?:mas|otr[ao]s?|parecid[oa]s?|sonando|musica|canciones)", "when (?:the|my) (?:playlist|queue|music|album) (?:ends|finishes|is over|runs out) (?:keep|play|continue|carry on)(?: .*)?", "(?:que )?no se pare la musica(?: al acabar .*| cuando .*)?", what = "auto", n = 1),
        rule(Kind.SET, "ahorra(?:me)? datos", "(?:$PUT )?(?:el )?(?:modo )?ahorro de datos", "(?:gasta|usa) menos datos", "save (?:mobile )?data", "(?:turn on )?data saver", what = "quality", n = 0),
        rule("(?:$PUT|cambia|usa|set|use|make|change|turn)(?:me)?(?: (?:el|la|los|the))? (?:color|colores|colour|app|aplicacion)(?: colou?rs?| theme)?(?: (?:de|del|of)(?: (?:la|el|the))? (?:app|aplicacion|tema))?(?: (?:a|al|en|de|to|in))?(?: color)? (${colors.keys.joinToString("|")})") { g -> Ask(Kind.SET, "color", by = colors.getValue(g[1])) },
        *switches.toTypedArray(),

        // Seguir a alguien
        rule(Kind.FOLLOW, "(?:sigue|suscribete a|suscribeme a|apuntame a)(?: a)? (?:est[ea]|es[ea]) (?:podcast|programa)", "(?:follow|subscribe to) (?:this|that) (?:podcast|show)", n = 1, first = true),
        rule(Kind.FOLLOW, "(?:deja de seguir|quita|borrame de)(?: a)? (?:est[ea]|es[ea]) (?:podcast|programa)", "(?:unfollow|unsubscribe from|stop following) (?:this|that) (?:podcast|show)", n = 0, first = true),
        rule("(?:deja de seguir|ya no sigas|no sigas)(?: mas)? (?:a|al) (.+)|(?:unfollow|stop following) (.+)") { g -> Ask(Kind.FOLLOW, someone(g.said()), n = 0) },
        rule(Kind.FOLLOW, "da(?:le)? (?:a|al boton de) seguir(?: (?:a )?(?:$THIS|(?:est[ea]|el|la) (?:artista|cantante|grupo)))?", "hit follow(?: on $THIS)?", n = 1),
        rule("(?:sigue|empieza a seguir|da(?:le)? a seguir) (?:a|al) (.+)|(?:follow|start following) (.+)") { g -> Ask(Kind.FOLLOW, someone(g.said()), n = 1) },

        // Fijarla arriba en la biblioteca, borrarla o cambiarle el nombre
        rule(Kind.PIN, "(?:deja de fijar|desfija|desancla|quita de arriba) (?:esta|la) $LIST", "unpin this playlist", n = 0),
        rule("(?:deja de fijar|desfija|desancla|quita de arriba)(?: (?:la|mi))? $LIST(?: (?:de|llamada))? (.+)|unpin (?:the |my )?(?:playlist )?(.+?)(?: playlist)?") { g -> Ask(Kind.PIN, g.said(), n = 0) },
        rule(Kind.PIN, "(?:fija|ancla|deja fija)(?:me)? (?:esta|la) $LIST(?: arriba)?", "pin this playlist(?: to the top)?", n = 1),
        rule("(?:fija|ancla|deja fija)(?:me)?(?: arriba)?(?: (?:la|mi))? $LIST(?: (?:de|llamada))? (.+?)(?: arriba)?|pin (?:the |my )?(?:playlist )?(.+?)(?: playlist)?(?: to the top)?") { g -> Ask(Kind.PIN, g.said(), n = 1) },
        rule("(?:borra|elimina|delete|remove)(?:me)?(?: (?:la|mi|the|my))? $LIST(?: (?:de|del|que se llama|llamada|called))? (.+)|(?:delete|remove) (?:my |the )?((?:(?! from ).)+) playlist") { g -> Ask(Kind.DELETE, g.said()) },
        rule(Kind.DELETE, "(?:borra|elimina)(?:me)? (?:esta|la) $LIST", "(?:delete|remove) this playlist"),
        rule("(?:cambia(?:le)? el nombre (?:de |a |del )?|renombra |rename )(?:(?:la|mi|the|my) )?(?:$LIST )?(?:(?:de|del) )?(.+?)(?: playlist)? (?:a|por|como|to|as) (.+)") { g -> Ask(Kind.RENAME, g[1], g[2]) },
        rule(Kind.RENAME, "(?:cambia(?:le)? el nombre (?:de |a )|pon(?:le)? otro nombre a |renombra )(?:esta|la) $LIST", "rename this playlist"),
        rule("(?:cambia(?:le)? el nombre (?:de |a |del )|pon(?:le)? (?:otro |un )?nombre(?: (?:nuevo|distinto))? a |renombra )(?:(?:la|mi) )?(?:$LIST )?(?:(?:de|del) )?(.+)|rename (?:(?:the|my) )?(?:playlist )?(.+?)(?: playlist)?") { g -> Ask(Kind.RENAME, g.said()) },

        // La cola
        rule(Kind.CLEAR, "(?:vacia|borra|limpia|elimina|quita)(?:me)? (?:(?:toda )?la cola|todo (?:lo )?(?:de |que hay en |lo que hay en )?la cola|(?:todas )?las canciones de la cola|lo que viene)", "(?:clear|empty|delete|wipe|reset)(?: out)? (?:the |my )?(?:whole )?queue"),
        rule("(?:(?:anade|agrega|mete|pon|encola|manda)(?:me|le)?) (.+) (?:a|en) la cola|encola (.+)|(?:anade|agrega|mete|pon)(?:me)? (?:a|en) la cola (.+)|add (.+) to (?:the |my )?queue|queue(?: up)? (.+)|put (.+) (?:in|on) (?:the|my) queue") { g -> after(g.said(), false) },
        rule("(?:(?:pon(?:me)?|mete|anade|reproduce|play) )?(?:despues de $THIS|despues|luego|a continuacion|cuando (?:acabe|termine)(?: $THIS)?|al acabar(?: $THIS)?|next|after $THIS|when $THIS (?:ends|finishes))(?: (?:pon(?:me)?|mete|anade|reproduce|play|put on|quiero))? (.+)|(?:que )?(?:la siguiente|lo siguiente|la proxima)(?: cancion)? (?:que )?(?:sea|es|suene) (.+)") { g -> after(g.said(), true) },
        rule("(?:pon(?:me)?|mete|anade|reproduce|play|quiero|put(?: on)?) (.+) (?:despues(?: de $THIS)?|luego|a continuacion|la siguiente|la proxima|de siguiente|cuando (?:acabe|termine)(?: $THIS)?|next|after $THIS|afterwards|later)") { g -> after(g.said(), true) },

        // Playlists
        // La cola entera, o lo que más se escucha, hechas playlist
        rule("(?:guarda|convierte|pasa|mete|haz)(?:me)? (?:(?:toda )?(?:la|esta|mi) cola|(?:todo )?lo que hay en la cola)(?: (?:entera|actual))?(?: (?:en|como|a|de))?(?: (?:una|la))?(?: nueva)?(?: $LIST)?(?: nueva)?(?: (?:que se llame|llamada|con el nombre(?: de)?|de nombre) (.+))?|(?:crea|haz)(?:me)? (?:una )?(?:nueva )?$LIST(?: nueva)? (?:con|de) (?:toda )?(?:la|esta|mi) cola(?: (?:que se llame|llamada|con el nombre(?: de)?|de nombre) (.+))?|(?:save|turn|make) (?:the |my |this )?(?:whole )?queue(?: (?:as|to|into|in))?(?: an?)?(?: new)?(?: playlist)?(?: (?:called|named) (.+))?") { g -> Ask(Kind.CREATE, g.said(), "@queue") },
        rule("(?:guarda|convierte|mete)(?:me)? (?:(?:mis|las) canciones|(?:las|lo|mis)) (?:que )?mas (?:escuchadas|oidas|puestas|escucho|oigo|he (?:escuchado|oido|puesto))(?: (?:en|como))?(?: una)?(?: nueva)?(?: $LIST)?(?: nueva)?(?: (?:que se llame|llamada|con el nombre(?: de)?|de nombre) (.+))?|(?:crea|haz)(?:me)? (?:una )?(?:nueva )?$LIST(?: nueva)? (?:con|de) (?:(?:mis|las) canciones|(?:las|lo|mis)) (?:que )?mas (?:escuchadas|oidas|puestas|escucho|oigo|he (?:escuchado|oido|puesto))(?: (?:que se llame|llamada|con el nombre(?: de)?|de nombre) (.+))?|(?:save|make)(?: me)? (?:a (?:new )?playlist (?:of|with) )?my (?:most (?:played|listened(?: to)?)|top)(?: songs)?(?: (?:as|to|into|in))?(?: an?)?(?: new)?(?: playlist)?(?: (?:called|named) (.+))?") { g -> Ask(Kind.CREATE, g.said(), "@top") },
        rule("(?:crea|haz|genera|prepara|monta|anade)(?:me|nos)?(?: (?:una|la|otra))?(?: nueva)? $LIST(?: (?:nueva|vacia))*(?: (?:que se llame|llamada|titulada|con el nombre(?: de)?|de nombre|para|de))?(?: (.+?))??( con $THIS)?|(?:una )?(?:nueva $LIST|$LIST nueva)(?: (?:que se llame|llamada|para|de))?(?: (.+?))??( con $THIS)?|(?:create|make|build|start)(?: me)?(?: a)?(?: new)? playlist(?: (?:called|named|for|titled))?(?: (.+?))??( with $THIS)?|(?:a )?new playlist(?: (?:called|named))?(?: (.+?))??( with $THIS)?") { g ->
            Ask(Kind.CREATE, g[1] + g[3] + g[5] + g[7], first = (g[2] + g[4] + g[6] + g[8]).isNotEmpty())
        },
        rule("(?:(?:quita|saca|borra|elimina)(?:la|lo)|(?:quita|saca|borra|elimina)(?:me)? $THIS) de(?: (?:la|mi|esta|el))?(?: $LIST)?(?: (?:de|del|llamada))?(?: (.+))?|(?:remove|delete|take|drop) $THIS (?:from|off|out of)(?: (?:my|the|this))?(?: (.+?))?(?: playlist)?") { g -> Ask(Kind.REMOVE, g.said()) },
        rule("(?:(?:anade|agrega|suma|incluye|mete|guarda|pon|apunta)(?:la|lo)|(?:anade|agrega|suma|incluye|mete|guarda|pon|apunta)(?:me)? $THIS)(?: (?:a|en|dentro de)(?: (?:la|mi|una|el|mis|otra|alguna))?(?: $LIST)?(?: (?:de|del|que se llama|llamada))?(?: (.+))?)|(?:anade|agrega|mete|guarda)(?: (?:a|en)(?: (?:la|mi|una|alguna))? $LIST(?: (?:de|del|que se llama|llamada))?(?: (.+))?)") { g -> Ask(Kind.ADD, g.said()) },
        rule("$THIS (?:(?:va|es|la quiero|la meto|me la meto|me la guardas) )?(?:para|a|en) (?:la |mi )?(?:$LIST (?:de )?)?(.+)") { g -> g.said().takeIf { !Regex("(?:$LIKES|.*(?:volumen|cola|tope|aleatorio|bucle|casa|coche|mi|ti|nosotros|siempre|bailar|dormir|correr|llorar)|la .*|el .*)").matches(it) }?.let { Ask(Kind.ADD, it) } },
        rule("(?:add|save|put) $THIS (?:to|in|on|into)(?: (?:my|the|a))? (?:playlist(?: (?:called|named))?(?: (.+))?|(.+?)(?: playlist)?)") { g -> Ask(Kind.ADD, g.said()) },
        rule("(?:anade|agrega|mete|guarda|pon) (.+?) (?:a|en) (?:la |mi )?$LIST(?: (?:de|del|que se llama|llamada))? (.+)|add (.+?) to (?:my |the )?(.+?) playlist") { g -> Ask(Kind.ADD, g[2].ifEmpty { g[4] }, g[1].ifEmpty { g[3] }) },
        rule(Kind.ADD, "(?:anade|agrega|mete)(?:la|lo)", "(?:anade|agrega|mete) $THIS", "add $THIS"),

        // Más de lo mismo
        rule(
            Kind.SAME, "(?:(?:pon|quiero|dame|echa|busca|reproduce|oir|escuchar|toca)(?:me)? )?(?:(?:mas|otr[oa]s?|algo|todo|un[ao]?s?|lo mejor|canciones|musica|temas|cosas|cancion|tema) )*(?:de|del) (?:(?:est[ae]|es[ea]|el|la|mism[oa]) )+(?:artista|cantante|grupo|banda|tio|tia|chic[oa]|mujer|hombre|senora?|pav[oa]|chaval[a]?|duo|gente)", "(?:(?:pon|quiero|dame|echa|busca|oir|escuchar|toca)(?:me)? )?(?:(?:mas|otr[oa]s?|algo mas) )(?:(?:canciones|musica|temas|cosas|cancion|tema) )?(?:de(?:l| la)? (?:est[ae]|mism[oa]|el mismo|la misma|los mismos|las mismas|el|ella|ellos|ellas)|suy[oa]s?)",
            "(?:y )?que mas (?:tiene|canta|ha hecho|ha sacado)(?: (?:est[ae]|el|ella|est[ae] (?:artista|cantante|grupo)))?", "(?:(?:play|give me|put on|find) )?(?:(?:more|another|other|something|one|songs|music|some|song|stuff|else|a) )+(?:by|from|of) (?:(?:this|the same|that|the) (?:artist|singer|band|guy|girl|one)|them|him|her)", what = "artist"
        ),
        rule(Kind.SAME, "(?:(?:pon|reproduce|oir|escuchar)(?:me)? )?(?:(?:el|su|todo el|este|ese|el resto del) )(?:disco|album)(?: (?:enter[oa]|complet[oa]))?(?: (?:de $THIS|en el que (?:sale|esta)(?: $THIS)?|donde (?:sale|esta)(?: $THIS)?|al que pertenece))?", "(?:play |put on )(?:the |this )?(?:whole |full |entire |rest of the )*album(?: (?:of|from|(?:that )?this song is (?:on|from)|it s on))?(?: $THIS)?", what = "album"),
        // La radio de verdad. «La radio de Quevedo» y «la radio de esta canción» son otra cosa: música parecida
        rule(Kind.LIKE, "(?:guarda|anade|apunta)(?:me)? (?:est[ae] |el |su )(?:disco|album)(?: (?:enter[oa]|complet[oa]))?(?: (?:en|a) (?:mi|la) biblioteca)?", "(?:save|add|keep) (?:this |the |its )(?:whole )?(?:album|record)(?: (?:to|in) (?:my )?library)?", what = "album"),
        rule(Kind.LIKE, "(?:guarda|anade|apunta)(?:me)? (?:est[ae] |la )?(?:emisora|cadena|radio)", "(?:save|add|keep) (?:this |the )?(?:radio )?station", what = "station"),
        rule(Kind.STATION, "(?:$TUNE )(?:(?:la|una|the|a|mi|my|mis|las|alguna) )?(?:live )?(?:radio|emisoras?|(?:radio )?stations?)(?: (?:en directo|en vivo|live|favoritas?|guardadas?))?"),
        rule("(?:sintoniza|sintonizame|tune (?:in )?to|tune in)(?: (?:la|el|the))?(?: (?:radio|emisora|cadena|station)(?= (?!100|dial|ser|cope)))? (.+)") { g -> Ask(Kind.STATION, g.said(), first = true) },
        rule(
            Kind.RADIO, "(?:(?:pon(?:me|er)?|quiero(?: oir| escuchar)?|reproduce|busca(?:me)?|dame) )?(?:(?:algo|musica|canciones|temas|cosas|otr[oa]s?|mas) )*(?:parecid[oa]s?|similar(?:es)?|del (?:mismo )?estilo|como (?:$THIS|la que suena))(?: (?:a )?(?:$THIS|la que suena))?", "(?:(?:pon(?:me)?|activa|inicia|quiero) )?(?:(?:la|una) )?radio(?: (?:de|con) $THIS)?",
            "(?:(?:pon(?:me)?|quiero|dame|busca(?:me)?) )?(?:(?:algo|musica|canciones|temas|cosas|mas) )+(?:de|del|en) (?:este|ese|el mismo|mismo|su) (?:estilo|rollo|tipo|palo|genero|plan)", "mas (?:de|como) (?:esto|est[ae])",
            "(?:(?:play|put on|find|give|show) )?(?:me )?(?:(?:more|something|songs|music|stuff|some|a|song) )*(?:like $THIS|similar)(?: (?:songs?|music|stuff|to $THIS))*", "(?:(?:start|play) )?(?:(?:a|the|this) )?(?:(?:song|track) )?radio(?: (?:for|from|of|based on) $THIS)?"
        ),
        rule(Kind.DOWNLOAD, "(?:descarga)(?:te|me|la|lo|mela|tela)?(?: $THIS)?(?: (?:al|en el) movil)?", "baja(?:te|tela|mela)(?: $THIS)?", "bajame est[ae] (?:cancion|tema)(?: al movil)?", "(?:quiero |para )?(?:tener|oir|escuchar)(?:la|lo)?(?: $THIS)? sin (?:conexion|internet|datos|cobertura)", "guarda(?:la|lo)?(?: $THIS)? (?:para (?:escuchar(?:la)? |oir(?:la)? )?)?sin (?:conexion|internet|datos|cobertura)", "download(?: $THIS)?", "(?:save|keep) $THIS (?:for )?(?:offline|on my phone|to my phone)", "make $THIS available offline"),
        rule("(?:descarga|baja)(?:me|te)? (?:la |mi )?$LIST(?: (?:de|del|que se llama|llamada))? (.+)|download (?:my |the )?(.+) playlist") { g -> Ask(Kind.DOWNLOAD, g.said()) },
        rule(Kind.DOWNLOAD, "(?:descarga|baja)(?:me|te)? $LIKES", "download $LIKES", what = "@likes"),
        rule("(?:sigue|continua|reanuda|vuelve|resume|continue|keep playing|retoma|pon(?:me)?|reproduce|play|quiero (?:oir|escuchar)|(?:go )?back to)(?: con| a| listening to| por donde (?:iba|estaba|lo deje|me quede)(?: (?:en|con))?)? (?:el |mi |my |the |un |a |mis )?(?:podcasts?|episodio|capitulo|episode)(?: (?:de antes|por donde iba|que (?:estaba|estoy) (?:oyendo|escuchando)|que (?:deje|tengo) a medias|where i left off|i was listening to))?") { Ask(Kind.PODCAST) },
        rule("(?:sigue|continua|reanuda|retoma|resume|continue|keep playing)(?: con)? (?:el |the |my )?(?:podcast|episodio|capitulo)(?: (?:de|del))? (.+)|(?:resume|continue) (?:the |my )?(.+) podcast") { g -> Ask(Kind.PODCAST, g.said()) },
        rule("(?:pon(?:me)?|reproduce|play) (?:(?:el|los|the|my|mis) )?(?:(?:ultimos?|nuevos?|latest|last|newest|new) (?:episodios?|capitulos?|episodes?)|(?:episodios?|capitulos?) nuevos?|(?:episodio|capitulo) mas reciente)(?: (?:de mis|de los|from my|of my) podcasts?)?") { Ask(Kind.PODCAST, last = true) },
        rule(
            Kind.DISCOVER, "(?:sorprende|descubre|recomienda|aconseja|conocer)(?:me|nos)?(?: (?:algo|musica|canciones|una cancion|temas|con algo|alguna cancion))?(?: (?:nuev[oa]s?|que no (?:conozca|conozco|haya (?:oido|escuchado))(?: (?:nunca|antes))?))?", "que me recomiendas(?: (?:hoy|escuchar))?", "surprise me(?: with something(?: new)?)?",
            "(?:recommend|suggest)(?: me)? (?:something|a song|some (?:new )?music|songs|some songs)(?: new)?", "(?:(?:play|find|give|put on)(?: me)? )?(?:something|music|songs|a song)(?: (?:new|that|i (?:haven t|have never|ve never) (?:heard|listened to)(?: (?:before|yet))?|i don t know))+"
        ),

        // Cómo está o qué va a hacer: lo que pega
        rule("(?:haz(?:me|nos)?|pon(?:me|nos) a|ayuda(?:me|nos)? a|quiero|queremos|a) (bailar|dormir|correr|entrenar|estudiar|llorar|relajar(?:me|nos|se)|meditar|concentrar(?:me|nos|se)|cocinar)") { g -> Ask(Kind.MOOD, "para " + g[1].replace(Regex("(?:me|nos|se)$"), "se")) },
        rule("(?:make|help) (?:me|us) (dance|sleep|cry|focus|relax|study)") { g -> Ask(Kind.MOOD, g[1]) },
        rule("(?:que (?:empiece|comience|siga)|arriba|viva|(?:ya )?es hora de|vamos de|hoy (?:hay|toca)|monta(?:me|nos)?|modo) (?:una |la )?fiesta|(?:let s |time to )?party(?: (?:time|mode))?") { Ask(Kind.MOOD, if (Lang.en) "party" else "fiesta") },
        rule("(?:(?:sigue|continua|pon(?:me)?|dame|quiero) )(?:con )?(?:(?:mas|otras) )?(?:cosas|musica|canciones|temas|algo)(?: mas)? (?:asi|como (?:esa|estas)|de (?:este|ese) (?:rollo|estilo|tipo|palo)|en (?:este|esta) (?:plan|linea|onda))") { Ask(Kind.RADIO) },
        rule("(?:estoy|me siento|i m|i am|i feel)(?: (?:muy|un poco|algo|so|a bit|feeling|really|de))* (triste|bajon|depre|deprimid[oa]|mal|content[oa]|feliz|alegre|enamorad[oa]|estresad[oa]|nervios[oa]|agobiad[oa]|cansad[oa]|sad|down|happy|in love|stressed|nervous|tired)") { g -> Ask(Kind.MOOD, feel(g[1])) },
        rule("(?:(?:me )?(?:voy|vamos|vas) a|estoy|me pongo a|toca|es hora de)(?: (?:hacer|empezar a))? (?:el |la |al |un )?(entrenar|gimnasio|gym|deporte|ejercicio|correr|corriendo|estudiar|estudiando|cocinar|cocinando|conducir|conduciendo|limpiar|limpiando|trabajar|trabajando|duchar(?:me)?|bailar|cenar|cenando|comer|leer|leyendo|meditar|yoga|viajar|viaje|relajar(?:me|nos)?)|(?:i m |i am |we re |let s )?(?:going to |going for |gonna |about to |going to the )?(?:a |the )?(run|running|work out|workout|gym|train|study|studying|cook|cooking|drive|driving|clean|cleaning|work|working|shower|dance|dinner|read|reading|meditate|yoga|relax)") { g -> Ask(Kind.MOOD, doing(g.said())) },

        // Abrir algo de la app
        rule("(?:$SHOW|pon(?:me)?|put(?: up)?|(quita(?:me)?|cierra|esconde|close|hide|remove)) (?:(?:la|las|the) )?(?:(?:floating )?(?:letras?|lyrics)) (?:(?:en el|del|de el|on the|on my|from the) (?:escritorio|desktop)|flotantes?|en la pantalla|encima(?: de (?:todo|otras apps|las apps))?|on top|on (?:the |my )?screen)|(?:show |put on |turn on |(turn off |hide |close |remove ))?(?:the )?floating lyrics") { g -> Ask(Kind.OPEN, "desk", if (g[1].isEmpty() && g[2].isEmpty()) "" else "off") },
        rule(Kind.OPEN, "(?:$SHOW|pon(?:me)?) (?:(?:la|las|the) )?(?:letras?|karaoke|lyrics|words)(?: (?:de|of|to|for) $THIS)?", "(?:la )?letra", "(?:the )?lyrics", "what(?: are| s| is)? the (?:lyrics|words)(?: (?:to|of|for) $THIS)?", "que dice(?: (?:la (?:letra|cancion)|$THIS))?", what = "lyrics"),
        rule(Kind.OPEN, "comparte(?:la|lo|me|le|sela|selo)?(?: $THIS)?(?: (?:con|por|en) .+)?", "(?:manda|envia|pasa)(?:le|sela|selo|la|lo)? $THIS (?:por (?:whatsapp|instagram|telegram|mensaje|correo)|a (?:mi|un|una|mis) (?!tele|ordenador|pc|altavoz|equipo).+)", "share(?: $THIS)?(?: (?:with|on|via|by|to) .+)?", "send $THIS to (?:my|a) (?!tv|computer|pc|speaker).+", what = "share"),
        rule(Kind.OPEN, "(?:$SHOW|empieza|inicia|crea|haz|monta|start|create|join|begin|unete a|unirme a|unir a)(?: (?:el|un|una|a|al|the|my|mi))* jam(?: session)?(?: (?:con|with) .+)?", what = "jam"),
        rule(Kind.OPEN, "(?:$SHOW|empieza|inicia|crea|haz|start|create|make)(?: (?:el|un|una|a|the|my|mi))* blend(?: (?:con|with) .+)?", what = "blend"),
        rule(Kind.OPEN, "$SHOW (?:(?:la|the|my) )?(?:cola|queue)", "$SHOW (?:what s|what is) (?:next|coming(?: up)?|up next)(?: (?:in|on) (?:the|my) queue)?", "$SHOW lo que viene", what = "queue"),
        rule(Kind.OPEN, "$SHOW (?:(?:los|las|la|mis|tus|the|el) )?(?:ajustes|opciones|configuracion|settings|options|preferences)", what = "settings"),
        rule(Kind.OPEN, "$SHOW (?:(?:la|mi|mis|my|the|tu|las) )?(?:biblioteca|$LIST|library)", what = "library"),
        rule(Kind.REWIND, "(?:pon(?:me)?|ponga|reproduce|escucha(?:r)?|play|put on)(?: (?:la musica|las canciones|musica|the music|the songs|music))? (?:de |from )?(?:lo que |que |what |that )?(?:mas )?(?:(?:escuchaba|oia|ponia|sonaba|i (?:was listening to|listened to|played))(?: mas)? )?(?:de )?(?:(?:tal dia como hoy|por estas fechas|around this time)(?: (?:hace|de hace) .+| last year| .+ ago)?|(?:de )?hace (?:un|\\w+) (?:anos?|meses)|(?:a|one|\\w+) (?:years?|months) ago|last year)", what = "memory"),
        rule(Kind.OPEN, "$SHOW (?:(?:mi|mis|my|the|tu|tus|el|la|los|las) )?(?:resumen|estadisticas|logros|stats|statistics|recap|wrapped|year|ano|achievements)(?: (?:musical|del ano|de este ano))?", "$SHOW (?:lo|la|el|los|las)(?: \\w+)? que mas (?:he (?:escuchado|oido|puesto)|escucho|oigo|pongo)(?: $WHEN)?", "$SHOW (?:mis|las|los|my) (?:canciones|artistas|temas) (?:mas (?:escuchad|oid)[oa]s|favorit[oa]s)(?: $WHEN)?", "$SHOW (?:me )?(?:my )?(?:top|most played) (?:songs|artists|tracks)", "$SHOW what i (?:listen to|play)(?: the)? most", what = "stats"),
        rule(Kind.OPEN, "(?:$SHOW |quiero )?(?:el |la |lo de )?(?:descubr(?:e|ir)|discover)(?: (?:musica|music|canciones|songs))? (?:deslizando|by swiping|swiping|swipe)", "quiero (?:descubrir|catar|probar|conocer) (?:musica|canciones|temas)(?: nuev[oa]s?)?", "(?:i want to |let me |let s )(?:discover|taste|try)(?: some)?(?: new)? (?:music|songs)", what = "tasting"),
        rule(Kind.OPEN, "$SHOW (?:(?:el|la|the) )?(?:buscador|busqueda|pagina de buscar|search(?: page| tab)?)", what = "search"),
        rule(Kind.OPEN, "$SHOW (?:(?:el|the) )?(?:ecualizador|equalizer|eq)", what = "equalizer"),
        rule(Kind.OPEN, "$SHOW (?:(?:las|mis|the|my|el) )?(?:alarmas|despertador|alarms)", what = "alarms"),
        rule(Kind.OPEN, "$SHOW (?:(?:los|mis|tus|the|my) )?podcasts?", what = "podcasts"),
        rule(Kind.OPEN, "$SHOW (?:(?:la|las|mis|the|my) )?(?:radio(?: en directo| stations)?|live radio|emisoras|stations)(?: (?:guardadas|de radio))?", what = "radio"),
        rule(Kind.OPEN, "$SHOW (?:(?:los|mis|tus|the|my) )?(?:saved )?(?:momentos|moments)(?: guardados)?", "(?:mis|my) (?:saved )?(?:momentos|moments)(?: guardados)?", what = "moments"),
        rule(Kind.OPEN, "$SHOW (?:(?:el|mi|the|my) )?(?:historial|history)", what = "history"),
        rule(Kind.OPEN, "(?:(?:vamos a |quiero |let s |i want to )?(?:jugar|juguemos|play)(?: a| con| with)?(?: (?:el|un|the|a))? ?)?(?:adivina(?:r|nza)?|acertar|guess)(?: (?:la|una|the|a|mi|my))? (?:cancion|song|musica|music)", "(?:vamos a |quiero |let s |i want to )?(?:jugar|juguemos|play (?:a|the) (?:music |song )?(?:game|quiz))(?: un rato| conmigo| a algo| con mi musica| with my music)?", "$SHOW (?:el |un |the |a )?(?:juego|quiz|trivial|music quiz)(?: de (?:musica|canciones|adivinar))?", what = "quiz"),
        rule(Kind.OPEN, "(?:$SHOW |pon |activa |inicia |start |turn on |enable )(?:(?:el|the) )?(?:modo (?:coche|conduccion|conducir)|(?:car|driving) mode)", what = "car"),
        rule(Kind.OPEN, "$SHOW (?:(?:la|the|los|mis|my) )?(?:dispositivos|altavoces|aparatos|devices|speakers)", "(?:pasa|pon|manda|envia|lleva|saca|play|cast|move|send|switch)(?:la|lo|me)?(?: (?:$THIS|la musica|musica|the music|music))? (?:al?|en|por|to|on|in) (?:(?:el|la|los|las|mi|the|my) )?(?:ordenador|pc|tele|television|tv|altavoz|altavoces|chromecast|computer|speakers?|laptop|portatil)(?: .+)?", what = "devices"),
        rule(Kind.OPEN, "(?:abre|open|show)(?: me)?(?: (?:la|the|el))? (?:app|aplicacion|reproductor|player)", what = "app"),
        rule("(?:busca|encuentra|search|find|look)(?:me)?(?! (?:en )?(?:google|internet|wikipedia)\\b)(?: (?:me|for|up|en la app|canciones de|musica de|canciones|musica|a|songs by|music by|la cancion|el artista))* (.+)") { g -> Ask(Kind.OPEN, "search", g[1]) },
        // «Quita La Perla de Tecno Gym»: lo último, que «de» sale en muchas cosas
        rule("(?:quita|borra|elimina|saca)(?:me)? (?:(?:la|el) (?:cancion|tema) (?:de )?)?(.+?) de (?:(?:la|mi|mis|los|las|el) )?(?:$LIST(?: (?:de|del|que se llama|llamada))? )?(.+)|(?:remove|delete|take|drop) (?:the song )?(.+?) (?:from|off|out of) (?:(?:my|the) )?(.+?)(?: playlist)?") { g ->
            val name = g[1].ifEmpty { g[3] }; val from = g[2].ifEmpty { g[4] }
            if (thing.matches(name) || from in setOf("aqui", "ahi", "encima", "en medio", "here", "there")) null else Ask(Kind.REMOVE, if (Regex("cola|queue|cola de reproduccion").matches(from)) "@queue" else if (Regex(LIKES).matches(from)) "@likes" else from, name)
        }
    )
    /** Lo que se quita y no es una canción. */
    private val thing = Regex("(?:a |al |me |se |lo |(?:la|el|los|las|un|una|the|esa|ese|esta|este) )?(?:(?:musica|sonido|volumen|modo|alarmas?|despertador|temporizador|repeticion|bucle|aleatorio|cola|letra|luz|brillo|pantalla|portada|publicidad|anuncios?|voz|ruido|graves|agudos|cancion|canciones|tema|temas|pista|velocidad|fundido|lo|todo|algo|nada|it|that|this|everything|volume|alarm|timer|music|songs?|like|corazon|me gusta|descarga|estrella)(?: .*)?|.{1,2})|a .+")
    private const val TUNE = "(?:pon(?:me|er)?|enciende(?:me)?|quiero(?: oir| escuchar)?|reproduce|sintoniza(?:me)?|escucha(?:r)?|oir|play|put on|turn on|listen to|tune in to)"
    private const val SHOW = "(?:abre(?:me)?|ensena(?:me)?|muestra(?:me)?|ve a|vete a|lleva(?:me)? a|dejame ver|ver|saca(?:me)?|show(?: me)?|open(?: up)?|go to|take me to|let me see|see|display|pull up)"

    private val tones = listOf(
        "graves" to setOf("graves", "bajos", "bass"), "potentes" to setOf("graves potentes", "graves fuertes", "heavy bass", "strong bass"), "agudos" to setOf("agudos", "treble"), "voz" to setOf("voz", "voces", "vocal", "vocals", "voice"),
        "pop" to setOf("pop"), "rock" to setOf("rock"), "regueton" to setOf("regueton", "reggaeton", "regeton"), "electronica" to setOf("electronica", "electronic", "tecno", "techno"), "acustico" to setOf("acustico", "acustica", "acoustic"),
        "noche" to setOf("noche", "night"), "off" to setOf("plano", "normal", "flat", "off")
    )

    private fun period(t: String) = when (t) { "hoy", "today" -> "day"; "ayer", "yesterday" -> "yesterday"; "esta semana", "this week", "ultimamente", "lately" -> "week"; "este mes", "this month" -> "month"; "este ano", "this year" -> "year"; else -> "" }
    /** Lo que se busca para cada ánimo. En inglés, sin «para». */
    private fun feel(t: String) = when {
        Regex("triste|bajon|depre.*|mal|sad|down").matches(t) -> if (Lang.en) "feel good" else "para subir el animo"
        Regex("content.|feliz|alegre|happy").matches(t) -> if (Lang.en) "happy" else "alegre"
        Regex("enamorad.|in love").matches(t) -> if (Lang.en) "love" else "de amor"
        else -> if (Lang.en) "relaxing" else "para relajarse"
    }
    private fun doing(t: String): String {
        val i = plans.indexOfFirst { Regex(it.first).matches(t) }.coerceAtLeast(0)
        return if (Lang.en) plans[i].third else "para " + plans[i].second
    }
    private val plans = listOf(
        Triple("entrenar|gimnasio|gym|deporte|ejercicio|work out|workout|train", "entrenar", "workout"), Triple("corr.*|run.*", "correr", "running"), Triple("estudi.*|stud.*", "estudiar", "study"), Triple("cocin.*|cook.*", "cocinar", "cooking"),
        Triple("conduc.*|viaj.*|driv.*", "conducir", "road trip"), Triple("limpi.*|clean.*", "limpiar la casa", "cleaning"), Triple("trabaj.*|work.*", "trabajar", "focus"), Triple("duch.*|shower", "la ducha", "shower"),
        Triple("bail.*|dance", "bailar", "dance party"), Triple("cen.*|comer|dinner", "cenar", "dinner"), Triple("le.*|read.*", "leer", "reading"), Triple("medit.*|yoga|relaj.*|relax", "relajarse", "relaxing")
    )

    private val singer = Regex("(?:$THIS|(?:(?:est[ea]|es[ea]|estos|el|la|los|las|the|this|that|these) )?(?:artista|cantante|grupo|banda|que (?:canta|suena|esta sonando)|singer|artist|band|guy|girl)(?: que .*| de $THIS)?|el|ella|ellos|ellas|him|her|them|they|he|she)")
    private val nobody = setOf("ti", "ti misma", "ti mismo", "tu", "mi", "yo", "you", "yourself", "me", "i", "eso", "nada", "todo", "musica", "algo", "it", "music", "melodia", "melody")
    /** Vacío: quien canta lo que suena. */
    private fun someone(t: String) = if (singer.matches(t)) "" else t.replace(Regex("^(?:el|la|los) (?:cantante|artista|grupo|banda) "), "")
    private fun person(t: String): Ask? = if (t in nobody) null else Ask(Kind.WHAT, "bio", someone(t))

    private fun later(t: String): Ask? = seconds(t)?.let { Ask(Kind.TIMER, n = it) }
        ?: several.matchEntire(t)?.let { m -> number(m.groupValues[1])?.takeIf { it in 1..100 }?.let { Ask(Kind.TIMER, "songs", n = it) } }
    /** «Para dentro de tres canciones», contando la que suena. */
    private val several = Regex("(?:(?:de |que |se )?(?:acaben |terminen |pasen )?(?:las )?(?:proximas |the next |next )?)?($NUM) (?:canciones|cancion|temas|tema|temazos|songs?|tracks?)")
    private fun after(what: String, first: Boolean): Ask? = what.trim().replace(Regex("^(?:algo |alguna |una |otra )?de (?=\\S)"), "").takeIf { it.isNotEmpty() && !Regex(THIS).matches(it) }?.let { Ask(Kind.QUEUE, it, first = first) }

    private val days = listOf(
        "daily" to Regex(" ?\\b(?:todos los dias|cada dia|a diario|every ?day|daily)\\b"), "weekdays" to Regex(" ?\\b(?:entre semana|de lunes a viernes|los dias de diario|(?:on )?weekdays|monday to friday)\\b"), "weekend" to Regex(" ?\\b(?:los fines de semana|el fin de semana|(?:on )?(?:the )?weekends?)\\b")
    )
    /** «Las ocho y media con Quevedo», «7 30 todos los días». */
    fun alarm(said: String): Ask? {
        val text = said.replace(Regex("^(?:(?:para|for) )?(?:manana|tomorrow) | tomorrow\\b|(?<! la) manana(?= (?:con|with|y) |$)"), " ").trim(); val tomorrow = text != said
        val repeat = days.firstOrNull { it.second.containsMatchIn(text) }; val t = (if (repeat == null) text else text.replace(repeat.second, "")).trim()
        val (time, music) = Regex("^(.+?) (?:con|with|y pon(?:me)?|to) (.+)$").find(t)?.takeIf { hour(it.groupValues[1]) != null }?.let { it.groupValues[1] to it.groupValues[2] } ?: (t to "")
        val (at, sure) = hour(time) ?: return seconds(t.replace(Regex("^(?:en|dentro de|in) "), ""))?.let { Ask(Kind.ALARM, "in", n = it) }
        return Ask(Kind.ALARM, repeat?.first.orEmpty(), music, last = sure, n = at, first = tomorrow)
    }

    private val bit = setOf("", "un poco", "un poquito", "poco", "algo", "a bit", "a little")
    private fun back(all: String, t: String): Int? = if (t in bit) 15.takeIf { !Regex("(?:tira|echa|echate|back)(?: para)?").matches(all) } else seconds(t)
    /** «Salta» a secas es pasar de canción; «adelanta», unos segundos. */
    private fun ahead(all: String, t: String): Int? = if (t.isEmpty()) 30.takeIf { Regex("adelanta.*|avanza.*|.*(?:adelante|delante|forward|ahead)").matches(all) } else if (t in bit) 30 else seconds(t)
    /** «1.5» llega como «1 5»; en tanto por ciento. */
    private fun speed(a: String, b: String): Int? {
        val whole = if (a == "doble" || a == "double") 2 else number(a) ?: return null
        val part = when (b) { "" -> 0; "medio", "media", "a half" -> 50; "cuarto" -> 25; else -> (number(b) ?: return null).let { if (it < 10) it * 10 else it } }
        return (whole * 100 + part).takeIf { it in 50..300 }
    }

    // ------------------------------------------------------------------ Volumen

    private const val SOUND = "(?:(?:el |la |the |this |that )?(?:volumen|musica|sonido|voz|volume|music|sound)|la cancion|eso|esto|todo)"
    private const val MUCH = "(?: (?:un (?:poco|poquito|pelin|pelo)|un poco mas|poco|mucho|bastante|algo|mas|a (?:bit|little|lot|notch|tad)|some|more|another))*"
    private const val TOO = "(?:muy|demasiado|super|tan|un poco|bastante|mazo|too|so|very|really|way too|a bit|a little)"
    private val TO = "(?: (al|a|hasta(?: el)?|en(?: el)?|to|at|por|un|by) ((?:$NUM)|maximo|max|maximum|full|tope|todo(?: volumen)?|la mitad|half|minimo|minimum)(?: ?(?:por ciento|percent|%))?)?"
    private val up = Regex("(?:(?:sub(?:e|ir|ele|elo|ela|eme)|aumenta(?:r|lo|la)?|raise|increase|boost)$MUCH(?: $SOUND)?|(?:turn|crank|pump|bump|bring|jack|push)(?: (?:it|this|that|$SOUND))? up(?: $SOUND)?|(?:pump|crank|blast) (?:it|$SOUND)|$SOUND up|(?:pon(?:lo|la|er|erlo|erla|me|le)?(?: $SOUND)? |dale |mete(?:le)? |make it |play it )?(?:un poco |mucho |algo |a (?:bit|little|lot) )?(?:mas (?:de )?(?:alto|alta|fuerte|volumen|voz|cana|potencia)|louder|more volume))$MUCH$TO")
    private val down = Regex("(?:(?:baj(?:a|ar|ale|alo|ala|ame)|disminuye|reduce|lower|decrease)$MUCH(?: (?:it|$SOUND))?|(?:turn|bring|tone|keep)(?: (?:it|this|that|$SOUND))? down(?: $SOUND)?|$SOUND down|(?:pon(?:lo|la|er|erlo|erla|me)?(?: $SOUND)? |make it |play it )?(?:un poco |mucho |algo |a (?:bit|little|lot) )?(?:mas (?:bajo|baja|bajito|bajita|floj[oa]|flojit[oa]|suave|suavecito)|menos (?:volumen|alto|alta|fuerte|ruido|cana)|quieter|softer|less (?:loud|volume|noise)))$MUCH$TO")
    private val fixed = Regex("(?:(?:pon(?:er|me|lo|la|le)?|set|put|sube|baja|cambia|deja) )?(?:$SOUND )?(?:al?|en(?: el)?|to|at)? ?($NUM|(?:al )?maximo|max|maximum|full|a?l? ?tope|la mitad|half|(?:al )?minimo|minimum)(?: ?(?:por ciento|percent))?(?: (?:de )?(?:volumen|volume))?")
    private val about = Regex("volum|sonido|(?:musica|music|sound) (?:al?|to|at) |\\b(?:al?|to|at) (?:maximo|max|tope|full|minimo|minimum)|^tope$")
    private val hush = Regex("silencia(?:la|lo|te)?(?: $SOUND)?|mute(?: (?:it|this|$SOUND))?|(?:quita|sin|apaga)(?:le)? (?:el |la )?(?:volumen|sonido|voz)|no (?:volume|sound)|en silencio|pon(?:lo|la)?(?: $SOUND)? en (?:silencio|mute)")
    private val loud = Regex("unmute(?: (?:it|$SOUND))?|(?:quita|desactiva) el silencio|(?:devuelve|vuelve a poner|pon)(?:le)? el (?:volumen|sonido)")
    /** Quejas de que no se oye, de que está muy alto y de todo lo que da. */
    private val faint = Regex(
        "(?:casi |es que )?no (?:(?:la|lo|te|se|le) )?(?:oigo|oye|escucho|escucha|siento)(?: (?:nada|bien|casi|apenas|mucho|la musica|la cancion|$THIS))*|apenas (?:(?:la|lo|se) )?(?:oigo|oye|escucho|escucha)(?: .+)?|(?:(?:$THIS|$SOUND) )?(?:esta|suena|se (?:oye|escucha)|va|(?:la|lo) (?:oigo|escucho))(?: $TOO)* (?:baj[oa]|bajit[oa]|floj[oa]|flojit[oa]|poco|poquito|poquisimo|bajisim[oa]|lejos|mal)" +
            "|(?:da|mete)(?:le|me)? (?:un poco )?(?:(?:de|mas) )?(?:cana|volumen|voz|fuerte|duro|potencia|marcha)(?: (?:al volumen|a la musica|a $THIS))?|(?:i )?(?:(?:can(?:no| )?t|can not)(?: (?:really|even|barely))?|can (?:barely|hardly)|barely) hear(?: (?:it|this|that|anything|a thing|the music|you|the song))?(?: (?:well|very well|at all|properly))?|(?:(?:it|that|this|the (?:music|volume|song))(?: (?:is|s))? )?(?:$TOO )+(?:quiet|low|soft)"
    )
    private val noisy = Regex(
        "(?:(?:$THIS|$SOUND) )?(?:(?:esta|suena|se (?:oye|escucha)|va|(?:la|lo) (?:oigo|escucho)) )?(?:$TOO )+(?:alt[oa]|fuerte)|(?:(?:$THIS|$SOUND) )?(?:esta )?altisim[oa]|(?:(?:la|lo) (?:quiero|pongas) )?no (?:(?:la|lo) (?:quiero|pongas) )?tan (?:alt[oa]|fuerte)|(?:me )?(?:vas? a |estas )?(?:dejar|dejas|dejando|quedar)(?:me)? sord[oa]|que (?:ruido|escandalo)" +
            "|(?:(?:it|that|this|the (?:music|volume|song))(?: (?:is|s))? )?(?:$TOO )+loud|not (?:so|that|too) loud"
    )
    private val full = Regex("(?:(?:sube|pon|da|dale|turn|play|mete)(?:lo|la|le|me| it)?(?: $SOUND)? )?(?:a tope|a todo (?:volumen|trapo|lo que da|gas)|a toda (?:leche|pastilla|mecha|ostia|hostia|castana|voz)|al maximo|todo el volumen|all the way up|full blast|as loud as (?:possible|it goes|you can))(?: (?:de volumen|la musica))?")

    /** «Ponlo al setenta»: del 5 para abajo es otra cosa (la velocidad). */
    private val bare = Regex("(?:pon|sube|baja|deja)(?:lo|la) (?:al?|en(?: el)?) (?!(?:uno|1|dos|2) )($NUM)(?: por ciento)?|(?:(?:put|set|turn|keep) (?:it )?)?(?:al?|to|at) ($NUM) (?:por ciento|percent)|(?:put|set|turn|keep) it (?:to|at) ($NUM)")

    private fun level(t: String): Int? = when {
        "max" in t || "tope" in t || "full" in t || t.startsWith("todo") -> 100
        "mitad" in t || "half" in t -> 50
        "min" in t -> 10
        else -> number(t.trim())?.takeIf { it in 0..100 }
    }

    private val half = Regex("(?:pon|deja|baja|sube)(?:lo|la|me|le)?(?: (?:el volumen|la musica))? (?:a|por|hasta) (?:la )?mitad(?: de volumen)?")
    private fun volume(t: String): Ask? {
        if (hush.matches(t)) return Ask(Kind.VOLUME, "=", n = 0)
        if (half.matches(t)) return Ask(Kind.VOLUME, "=", n = 50)
        if (loud.matches(t)) return Ask(Kind.VOLUME, "on")
        if (full.matches(t)) return Ask(Kind.VOLUME, "=", n = 100)
        for ((r, sign) in listOf(up to "+", down to "-")) r.matchEntire(t)?.let { m ->
            val (how, to) = m.groupValues.takeLast(2)
            if (to.isNotEmpty()) return level(to)?.let { Ask(Kind.VOLUME, if (how in setOf("un", "por", "by") && it < 100) sign else "=", n = it) }
            return Ask(Kind.VOLUME, sign, n = if (Regex("poc[oa]|poquito|pelin|pelo|bit|little|algo|notch|tad").containsMatchIn(t)) 8 else if (Regex("mucho|bastante|lot").containsMatchIn(t)) 30 else 15)
        }
        if (faint.matches(t)) return Ask(Kind.VOLUME, "+", n = 15)
        if (noisy.matches(t)) return Ask(Kind.VOLUME, "-", n = 15)
        bare.matchEntire(t)?.let { m -> number(m.groupValues.drop(1).first { g -> g.isNotEmpty() })?.takeIf { it in 5..100 }?.let { return Ask(Kind.VOLUME, "=", n = it) } }
        // «Volumen al 40»; un número a secas, no
        if (about.containsMatchIn(t)) fixed.matchEntire(t)?.let { m -> level(m.groupValues[1])?.let { return Ask(Kind.VOLUME, "=", n = it) } }
        return null
    }

    // ------------------------------------------------------------------ Lo que rodea a la orden

    /** Lo que se dice antes de pedir algo, y lo que se dice detrás. */
    private val lead = Regex(
        "^(?:(?:ya(?= (?:puedes|podrias|quiero|me puedes))|oye|eh|ey|em|mm+|hola|vale|venga|anda|mira|escucha|a ver(?: si)?|por favor|porfa(?:vor)?|porfi|porfis|please|ok|okay|hey|ahora|pues|bueno|y|and|so|well|tia|tio|nena|joder|jo|uf|buf|ay|ah|oh|melodia|melody|just|rapido|es que|que|uh|um|uy|huy|ups|oops|nah|nope|(?:no )*hombre no|(?:no )*tio no|(?:pues )?no se|mejor|claro|perfecto|genial|bien|esta bien|ya esta|actually|then|now|right|entonces|si|you can|you know what|guess what|yeah|(?:no )*(?:wait|hold on|hang on)(?! (?:a (?:sec|second|minute|moment|bit)|up)$)(?: (?:a (?:sec|second|minute|moment)|up))?|sorry|alright|all right|hmm+|dale(?= que )|" +
            "no(?: no)*(?= (?:desha\\w+|vuelve|quita|pon|sube|baja|sigue|deja(?:lo|la)|siguiente|otra|la (?:siguiente|otra|anterior|de antes)|undo|go back|skip|next|the (?:next|other|previous|last))(?:la|lo|me)?\\b)|(?:no )*(?:esa|esta|ese|este|eso|esto) no|(?:no )*not (?:this|that)(?: one)?|no (?:this|that) one|no (?:espera|wait)" +
            "|(?:(?:me|te|nos) )?(?:puedes|podrias|podras|puede|podria|importa|importaria)(?: que)?|(?:me |te )?(?:gustaria|encantaria|apetece|apeteceria|pido)(?: que)?|(?:quiero|quisiera|querria|queria|necesito)(?: que)?|(?:tengo|tenia) ganas de(?: que)?|(?:haz(?:me)?|me haces) el favor de|(?:serias|eres) capaz de|que tal si|vamos a|busca y" +
            "|(?:can|could|would|will) you(?: (?:mind|please))?|(?:i )?(?:want|need|d like|would like|d love|would love|wanna)(?: you)?(?: to)?|(?:i m|i am) gonna|go ahead(?: and)?|let s|lets|how about|why don t you|try to) )+(?=\\S)"
    )
    private val wonder = Regex("^(?:(?:dime|di|me (?:dices|sabes decir|dirias)|sabes(?: decirme)?|sabrias(?: decirme)?|decir(?:me)?|tell me|do you know|know|you know) )+(?=\\S)")
    private val tail = Regex("(?: (?:por favor|porfa(?:vor)?|porfi|porfis|please|gracias|thanks|thank you|anda|venga|vale|ya|tia|tio|guapa|melodia|melody|ahora(?: mismo)?|now|right now|un (?:momento|momentito|segundo|segundito|ratito|rato)|for a (?:second|sec|moment|minute|bit)|(?:just )?(?:a|one) (?:second|sec|moment)|for me|real quick|eh|si puedes|cuando puedas|si quieres|(?:can|could|would|will) you|de una vez|tambien|too|as well))+$")
    private val courtesy = Regex("^(\\S+) (?:por favor|porfa|porfi|please) ")

    /** Todas las formas de cada verbo son la misma orden: «añadir», «añadas» y «añada» son «añade». */
    private val verbs = buildMap {
        for (line in listOf(
            "pon poner pongas ponga pone pones", "sube subir subas suba subi subes", "baja bajar bajes baje bajas", "quita quitar quites quite quitas", "para parar pares pare paras", "pasa pasar pases pase pasas", "salta saltar saltes salte", "cambia cambiar cambies cambie cambias",
            "apaga apagar apagues apague apagas", "pausa pausar pauses", "repite repetir repitas repites", "anade anadir anadas anada anades", "agrega agregar agregues agregue", "mete meter metas meta metes", "guarda guardar guardes guarde guardas", "saca sacar saques saque sacas",
            "apunta apuntar apuntes apunte apuntas", "crea crear crees cree creas", "haz hacer hagas haga haces", "descarga descargar descargues descargue descargas", "adelanta adelantar adelantes", "avanza avanzar avances avance", "retrocede retroceder retrocedas", "atrasa atrasar atrases", "rebobina rebobinar rebobines",
            "vuelve volver vuelvas vuelva vuelves", "sigue seguir sigas sigues", "continua continuar continuas", "activa activar actives activas", "desactiva desactivar desactives desactive desactivas", "mezcla mezclar mezcles mezcle mezclas", "silencia silenciar silencies silencie", "empieza empezar empieces empiece empiezas",
            "reinicia reiniciar reinicies reinicie", "cancela cancelar canceles cancele", "reproduce reproducir reproduzcas reproduzca reproduces", "da dar des", "deja dejar dejes deje dejas", "encola encolar encoles", "marca marcar marques marque", "busca buscar busques busque buscas", "abre abrir abras abra abres",
            "ensena ensenar ensenes ensene ensenas", "muestra mostrar muestres muestre muestras", "lleva llevar lleves lleve", "despierta despertar despiertes despierte despiertas", "borra borrar borres borre borras", "elimina eliminar elimines elimine", "vacia vaciar vacies vacie", "limpia limpiar limpies limpie", "cuenta contar cuentes cuente cuentas",
            "acelera acelerar aceleres", "aumenta aumentar aumentes aumente", "reduce reducir reduzcas reduzca", "echa echar eches eche echas", "deten detener detengas detenga", "corta cortar cortes corte cortas", "programa programar programes programe", "recomienda recomendar recomiendes recomiende recomiendas", "sorprende sorprender sorprendas sorprenda sorprendes", "descubre descubrir descubras descubra descubres", "habla hablar hables hable hablas", "comparte compartir compartas comparta compartes", "renombra renombrar renombres renombre", "calla callar calles"
        )) line.split(' ').let { w -> for (f in w) put(f, w[0]) }
    }
    private val forms = verbs.keys.sortedByDescending { it.length }.joinToString("|")
    private val infinitive = Regex("^($forms)(?:me|te|se|nos)??(la|lo|las|los|le|me)?(?= |$)")
    private val wish = Regex("^(?:(?:me|te|se|nos) )?(?:(la|lo|las|los|le) )?($forms)(?= |$)")
    /** «Apágate» y «cállate» no son «apaga». */
    private val itself = Regex("^(?:apagate|callate|parate|desactivate|pasate|bajate|descargate|bajatela|bajamela|saltate|saltatela|vete|detente|despiertame|dejame|dame|hazme|quedate)(?= |$)")

    /** El verbo de delante, en su forma más simple, con su «la» o su «lo» pegado: «que me la añadas» es «añádela». */
    private fun simple(t: String): String {
        if (itself.containsMatchIn(t)) return t
        infinitive.find(t)?.let { m -> return verbs.getValue(m.groupValues[1]) + m.groupValues[2] + t.substring(m.range.last + 1) }
        wish.find(t)?.let { m -> if (m.range.last + 1 < t.length || m.groupValues[1].isNotEmpty()) return verbs.getValue(m.groupValues[2]) + m.groupValues[1] + t.substring(m.range.last + 1) }
        return t
    }

    /** «Esta canción, ¿cómo se llama?», «esta guárdala». */
    private val topic = Regex("^(?:y )?(?:(?:de|a|en|con) )?$THIS (?:y )?((?:como|de (?:quien|que|cuando)|a (?:quien|que)|quien|cual|cuando|cuanto|cuantas|en que|que|who|when|how|what|which) .+|(?:(?:me|te) )?(?:la|lo) (?:$forms)(?: .+)?|(?:$forms)(?:me|te|se)?(?:la|lo)(?: .+)?)")

    private val twice = Regex("(.+?)(?: \\1)+")
    private val stutter = Regex("\\b(\\w+)(?: \\1)+\\b")

    /** Las maneras de leer lo que ha dicho, de más a menos literal. */
    private fun readings(heard: String): Sequence<String> = sequence {
        val t = heard.replace(app, "$1 app")
        yield(t)
        yield(simple(t))
        val core = t.replace(courtesy, "$1 ").replace(lead, "")
        yield(core); yield(simple(core))
        val short = core.replace(tail, "")
        yield(short); yield(simple(short))
        val asked = short.replace(wonder, "")
        yield(asked); yield(simple(asked))
        // «Para, para, para»
        twice.matchEntire(t)?.groupValues?.get(1)?.let { yield(it); yield(simple(it)) }
        topic.matchEntire(short)?.groupValues?.get(1)?.let { yield(it); yield(simple(it)) }
    }.filter { it.isNotEmpty() }.distinct()

    /** «La app», como la oye el móvil. */
    private val app = Regex("\\b(la|the) (?:apa|apas|ap|aps|apps|hapa|up)\\b")
    private val order = Regex("^(?:cambia|activa|desactiva|quita|borra|elimina|abre|cierra|configura|ajusta|enciende|apaga|deja|haz|dime|cuenta|ensena|muestra|manda|envia|sube|baja|pasa|crea|guarda|anade|mete|mueve|renombra|comparte|descarga)(?:me|la|lo|melo|mela)? .+|^(?:change|turn|delete|remove|open|close|show|tell|set|send|move|rename|share|download|add|make|create) .+")

    /** Manda hacer algo («cambia…», «quita…»), se sepa hacer o no. */
    fun orders(said: String) = order.matches(Voice.plain(said))

    /** Tal cual, sin contar lo que rodea a la orden. [control]: lo que ya se entiende por sí solo («para», «siguiente»). */
    fun exact(t: String, control: (String) -> Kind?): Ask? {
        for (r in readings(t)) {
            control(r)?.let { return Ask(it) }
            volume(r)?.let { return it }
            for (rule in rules) rule.regex.matchEntire(r)?.let { m -> rule.make(m.groupValues)?.let { return it } }
            for (rule in talk) if (rule.regex.matches(r)) return rule.make(emptyList())
        }
        return null
    }

    private val because = Regex(" (?:que|porque|pero|para que|para (?:el|la|los|las|mi|no|luego|despues|cuando|escuchar\\w*|oir\\w*|tener\\w*)|pa que|ya que|because|cause|cuz|since|but|so) ")
    /** Por aquí empieza un comentario: «no oigo nada, sube el volumen», «esta me aburre, pasa». */
    private val remark = setOf("no", "me", "esta", "este", "esto", "que", "es", "uf", "buf", "ya", "vaya", "hay", "tengo", "nos", "casi", "ay", "quita", "uy", "esa", "ese", "eso", "i", "it", "this", "that", "boring", "meh", "ew", "yuck", "nah", "bleh", "aburrida", "aburrido", "wow", "oh", "ugh", "man", "my", "skip", "estoy", "la", "se")
    /** Lo de detrás no es una orden: «esta ya no | me mola», «al | pasar». */
    private val negation = setOf("no", "ni", "nunca", "tampoco", "sin", "al", "para", "not", "don", "t", "never", "without", "to")
    /** Lo que se puede entender aunque lo rodeen otras cosas: nada que no se pueda deshacer. */
    private val safe = setOf(Kind.NEXT, Kind.PREVIOUS, Kind.VOLUME, Kind.LIKE, Kind.ADD, Kind.SHUFFLE, Kind.LOOP, Kind.TIMER, Kind.PAUSE, Kind.RESTART, Kind.DOWNLOAD, Kind.OPEN, Kind.RADIO, Kind.QUEUE, Kind.UNDO, Kind.UNLIKE, Kind.HIDE, Kind.RESUME, Kind.MOMENT)

    /** Las órdenes más corrientes, para cuando el móvil escribe otra cosa que suena casi igual: «besaceso» es «deshaz eso». */
    internal val usual by lazy {
        listOf(
            "deshaz eso", "siguiente canción", "pasa a la siguiente", "canción anterior", "vuelve a la anterior", "para la música", "sigue con la música", "sube el volumen", "baja el volumen", "me gusta esta canción", "ya no me gusta", "repite esta canción", "quita esta canción",
            "qué está sonando", "quién canta esta canción", "quién es este artista", "sigue a este artista", "pon algo parecido", "pon algo nuevo", "modo aleatorio", "descarga esta canción", "comparte esta canción", "abre la cola", "enséñame la letra",
            "cuántas veces he escuchado esta canción", "en qué playlist está esta canción", "cuáles son las próximas canciones", "de qué disco es esta canción", "cuánto le queda a esta canción", "qué alarmas tengo", "cuéntame un chiste",
            "pon un temporizador", "quita el temporizador", "pon una alarma", "quita la alarma", "añádela a una playlist", "deja de escuchar",
            "undo that", "next song", "previous song", "stop the music", "turn it up", "turn it down", "i like this song", "i don't like this song", "repeat this song", "remove this song", "what's playing", "who sings this", "who is this artist",
            "play something similar", "play something new", "shuffle my songs", "download this song", "share this song", "open the queue", "show me the lyrics", "how many times have i heard this song", "which playlist is this song in", "what are the next songs", "what album is this song from", "tell me a joke", "set a sleep timer", "cancel the timer", "set an alarm", "stop listening"
        ).map { it to Voice.sound(it) }
    }

    /** La orden corriente que más suena a lo que ha escrito el móvil, si se parece lo bastante. */
    fun near(said: List<String>, least: Float): String? = said.map(Voice::sound).filter { it.length > 5 }.flatMap { s -> usual.map { (order, sound) -> order to Voice.alike(s, sound) } }.maxByOrNull { it.second }?.takeIf { it.second >= least }?.first

    /** null: no es ninguna de estas. */
    fun parse(t: String, control: (String) -> Kind?): Ask? {
        exact(t, control)?.let { return it }
        // «Sube el volumen, que no oigo»: lo de detrás sobra
        for (m in because.findAll(t)) exact(t.substring(0, m.range.first), control)?.takeIf { it.kind in safe }?.let { return it }
        // «No oigo nada, sube el volumen»: sobra lo de delante
        val words = t.replace(stutter, "$1").split(' '); val open = words.first() in remark
        if (open || !Voice.hasVerb(t)) for (i in 1 until words.size) {
            if (words[i - 1] in negation || !open && words.size - i < 3) continue
            val rest = words.drop(i).joinToString(" ")
            exact(rest, control)?.takeIf { (it.kind in safe || it.kind == Kind.WHAT && words.size - i >= 3) && (words.size - i > 1 || it.kind == Kind.NEXT || it.kind == Kind.LIKE || it.kind == Kind.VOLUME) }?.let { return it }
        }
        return null
    }
}
