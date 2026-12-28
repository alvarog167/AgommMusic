package com.example.mussicbrave.recommend

import java.text.Normalizer

/**
 * De las listas que YouTube Music ofrece para lo que se pide («baladas», «canciones de Disney»), la que va con ello. Su primera
 * no siempre vale: para «copla» ofrece pop, y para «Disney», la de Japón.
 */
object MixPicker {
    /** [mine]: la han hecho los editores de YouTube Music; si no, alguien que la comparte. */
    class Offer(val id: String, val title: String, val mine: Boolean)

    private val dull = ("musica music cancion canciones song songs tema temas para for de del la las el los lo un una y en con que mas the of and in to a algo something some lista listas playlist mix the best mejor mejores " +
        "grandes year years ano anos decada top").split(' ').toSet()

    /** Lo que quiere decir lo mismo: «canciones de amor» son «Baladas románticas». */
    private val alike = listOf(
        "relax relajante relajantes relajarse relajarme relajacion relajar relaxing chill chillout calma calm tranquila tranquilas tranquilo tranquilidad suave suaves zen", "triste tristes llorar desamor sad cry crying heartbreak melancolia melancolicas ruptura",
        "amor romantica romanticas romantico romanticos romance love enamorados enamorarse", "infantil infantiles ninos nino peques kids children bebe bebes", "entrenar gimnasio gym workout ejercicio deporte fitness training entrenamiento",
        "correr running run", "fiesta party fiestas", "dormir sleep sueno noche nana nanas cuna lullaby lullabies", "nana nanas cuna lullaby lullabies bebe bebes", "estudiar estudio study studying concentracion concentrarse focus trabajar trabajo", "navidad navidenas navidena navideno navidenos villancicos villancico christmas",
        "exitos exito hits hit exitazos actuales popular populares", "alegre alegres feliz felices happy animada animado animar animarse animo energia buenrollo feelgood good", "conducir coche carretera viaje viajar road driving drive", "cocinar cocina cooking cena cenar dinner",
        "bailar baile dance discoteca club", "balada baladas ballad ballads", "piano pianos", "antigua antiguas antiguo antiguos viejas vieja clasicos clasicas classics classic oldies retro"
    ).map { it.split(' ') }

    /** De otro país o de otra época del año: solo si se ha dicho. */
    private val apart = listOf("mexic", "japan", "japon", "peru", "colomb", "argent", "brasil", "brazil", "corea", "korea", "marru", "moroc", "chile", "ecuad", "venez", "india", "indos", "indon", "turq", "turk", "arab", "alema", "germ", "franc", "frenc", "ital", "polac", "polis", "rusi", "russi",
        "portug", "holand", "dutch", "filip", "tailan", "thai", "vietn", "egip", "israel", "niger", "africa", "austral", "canad", "sertan", "brega", "hallow", "navid", "villanc", "christm", "ramad", "valentin", "cristian", "christian", "bollyw", "haryan", "punjab", "desi", "tamil", "telugu", "janu", "hanuk", "gospel", "presenting", "presentando")

    /** Un estilo o una época que nadie ha pedido estrecha demasiado: para «música triste» no va «Reggaeton triste». */
    private val narrow = ("rock metal rap trap hiphop jazz blues country folk reggae salsa bachata merengue cumbia reggaeton regueton corridos grupero gruperos gruperas banda ranchera rancheras mariachi flamenco techno house electronica electro dance dubstep punk indie soul funk disco gospel " +
        "tropical vallenatos soca kpop anime opera phonk dembow tango turco haryanvi 50 60 70 80 90 00 2000 cincuenta sesenta setenta ochenta noventa").split(' ').toSet()
    /** Esto no cuenta como otra cosa: todas las listas lo dicen. */
    private val usual = "exitos exito hits hit megamix mixes grandes grande todos tiempos nuevo nuevas nuevos lista reproduccion".split(' ').toSet()

    /** Cómo pedir lo que se dice de muchas maneras: con estas palabras, YouTube Music da una buena. */
    private val sayings = listOf(
        "(?:de )?fondo|ambient(?:e|al)" to "jazz coffee shop", "tranquil[oa]s?|suaves?|relajad[oa]s?|para (?:relajar\\w*|desconectar|estar tranquil\\w+)|relax" to "paz acústica", "relajantes?|relajacion|meditacion|meditar|para meditar" to "yoga relajante",
        "movid\\w+|marchos[oa]s?|con (?:ritmo|marcha)|bailables?|animad(?:a|o)s? para bailar" to "fiesta latina", "caner[oa]s?|potentes?|motivador(?:a|es|as)?|con (?:energia|fuerza)|para motivar\\w*" to "música para entrenar",
        "alegres?|feli(?:z|ces)|animad[oa]s?|positiv[oa]s?|buen rollo|(?:de|con) buen rollo|para (?:animar\\w*|subir el animo|alegrar\\w*)" to "éxitos alegres de pop", "tristes?|melancolic[oa]s?|nostalgic[oa]s?|desamor|para (?:llorar|un corazon roto)" to "canciones tristes para llorar en español",
        "lent[oa]s?" to "baladas románticas", "amor|enamorad[oa]s?|para enamorar\\w*|romantic[oa]s?" to "canciones de amor", "antigu[oa]s?|viej[oa]s?|de antes|de siempre|de toda la vida" to "canciones de los 70 en español", "en ingles|inglesa|ingles" to "grandes éxitos del pop", "en espanol|en castellano|espanol(?:a|es|as)?" to "éxitos españoles",
        "(?:para )?(?:conducir|el coche|la carretera|(?:un |el )?viaj(?:e|ar)|un viaje largo)|coche|viaje" to "para cantar en la carretera", "instrumental(?:es)?|sin letra" to "covers de pop instrumentales", "infantil(?:es)?|para (?:(?:los|mis) )?(?:ninos|peques|crios)" to "canciones infantiles", "cuna|para dormir (?:al|a mi) (?:bebe|nino|nina)" to "nanas",
        "dormir" to "música para dormir"
    ).map { (a, b) -> Regex(a) to b }
    fun saying(what: String): String? = sayings.firstOrNull { it.first.matches(what) }?.second

    fun words(t: String): List<String> = Normalizer.normalize(t.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .replace(Regex("\\b(?:19|20)?(\\d0)s\\b"), "$1").replace(Regex("\\blo-?\\s?fi\\b"), "lofi").replace(Regex("\\bhip-?\\s?hop\\b"), "hiphop").replace(Regex("\\bk-?\\s?pop\\b"), "kpop").replace("buen rollo", "buenrollo").replace("dos mil", "2000")
        .split(Regex("[^\\p{L}\\p{N}]+")).map { tens[it] ?: it }.filter { it.isNotEmpty() && it !in dull }.distinct()
    private val tens = mapOf("sesenta" to "60", "setenta" to "70", "ochenta" to "80", "noventa" to "90", "sixties" to "60", "seventies" to "70", "eighties" to "80", "nineties" to "90")

    private fun folded(w: String) = w.replace("ae", "e").replace(Regex("gu(?=[ei])"), "g").replace(Regex("ch(?=[nlr])"), "c").replace(Regex("(.)\\1"), "$1")
    private fun same(a: String, b: String): Boolean {
        if (a == b || alike.any { a in it && b in it }) return true
        val x = folded(a); val y = folded(b)
        return x == y || !x[0].isDigit() && x.commonPrefixWith(y).length >= maxOf(4, minOf(x.length, y.length) - 3)
    }

    /** Lo que se pide. «Éxitos de hip hop» es hip hop: que la lista diga «éxitos» da igual. */
    private fun asked(query: String): List<String> = words(query).let { all -> all.filter { it !in usual }.ifEmpty { all } }

    /** Cuántas de las palabras de [query] están en [title]. */
    fun hits(query: String, title: String): Int { val its = words(title); return asked(query).count { a -> its.any { same(a, it) } } }

    /** Lo que dice [title] que no se ha pedido. */
    fun extra(query: String, title: String): Int { val asked = asked(query); return words(title).count { w -> w !in usual && !years.matches(w) && asked.none { same(it, w) } } }
    private val years = Regex("20[1-9]\\d|\\d{2,3}(?<!\\d0)|100|50|40")
    /** Los años que tiene, si dice de cuándo es: entre «Éxitos de reguetón 2021» y la de este año, la de este. */
    private fun age(query: String, title: String): Int = words(title).filter { Regex("20[1-9]\\d").matches(it) && it !in words(query) }.maxOfOrNull { it.toInt() }?.let { (java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) - it).coerceIn(0, 3) } ?: 0
    private fun narrower(query: String, title: String): Int { val asked = asked(query); return words(title).count { w -> w in narrow && asked.none { same(it, w) } } }

    private fun other(query: String, title: String): Boolean { val asked = words(query); return words(title).any { w -> apart.any { w.startsWith(it) } && asked.none { same(it, w) } } }

    fun score(query: String, o: Offer, at: Int): Double = hits(query, o.title) * 10 - minOf(extra(query, o.title), 3) * 1.5 - minOf(narrower(query, o.title), 2) * 3 - age(query, o.title) - at * .5 + if (o.mine) 1 else 0

    /**
     * La que va con [query]: la que tiene todo lo que se pide ([whole]) y menos de otra cosa. Con [whole] a false, vale que tenga
     * algo de ello, si es de las primeras. null: ninguna.
     */
    fun pick(query: String, offers: List<Offer>, whole: Boolean = true): Offer? {
        val asked = asked(query).size
        return offers.take(8).withIndex().filter { (i, o) ->
            !other(query, o.title) && if (asked == 0) o.title.isNotEmpty() else if (whole) hits(query, o.title) == asked && (!o.mine || extra(query, o.title) <= 2) else i < 3 && hits(query, o.title) > 0
        }.maxByOrNull { (i, o) -> score(query, o, i) }?.value
    }

    /** El nombre de una lista de la gente, presentable: sin dibujos, solo la parte que dice lo que se pide y sin gritar. */
    fun tidy(title: String, query: String = ""): String {
        val cut = title.trim().split(Regex(" [|\\-–—•] |[♫♪★►]|\\s\\(|\\s\\[|[^\\p{L}\\p{N}\\p{P}\\p{Z}]")).map { it.trim().trim('-', '|', ',', ':', '"', '*', '~', '.').trim() }.filter { it.length > 3 }.maxByOrNull { hits(query, it) } ?: return title.trim()
        val letters = cut.filter { it.isLetter() }
        if (letters.count { it.isUpperCase() } < letters.length * .6) return cut.replaceFirstChar { it.uppercase() }
        val small = setOf("de", "del", "la", "el", "los", "las", "lo", "en", "para", "por", "y", "e", "con", "a", "al", "the", "of", "and", "for", "to")
        return cut.lowercase().split(Regex("\\s+")).mapIndexed { i, w -> if (i > 0 && w in small) w else w.replaceFirstChar { it.uppercase() } }.joinToString(" ")
    }

    private val clutter = Regex("\\s*[(\\[][^)\\]]*\\b(?:official|oficial|v[ií]deo(?:clip)?|lyrics?|letra|audio|visuali[sz]er|4k|hd|hq)\\b[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)
    private val tail = Regex("(?:\\s+[-–|])?\\s+(?:official (?:music |lyrics? |hd )?video|v[ií]deo(?:clip)? oficial|lyrics? video|official (?:audio|visuali[sz]er)|audio oficial)$", RegexOption.IGNORE_CASE)
    private val kept = Regex("\\b(?:live|en directo|en vivo|directo|ac[uú]stic[oa]|acoustic|unplugged|remix|karaoke|instrumental)\\b", RegexOption.IGNORE_CASE)

    /** Los vídeos se llaman como el vídeo: «Juanes - Es Por Ti (Official Video)» es «Es Por Ti». Que sea un directo o un remix se queda. */
    fun song(title: String, artist: String): String {
        val t = title.substringBefore(" | ").replace(clutter) { m -> kept.find(m.value)?.let { " (" + it.value.replaceFirstChar { c -> c.uppercase() } + ")" }.orEmpty() }.replace(tail, "").trim()
        fun flat(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }
        val who = (artist.split(Regex("\\s*(?:,|&| y | x | con )\\s*")) + artist).map(::flat).filter { it.length > 1 }
        val parts = t.split(Regex("\\s+[-–—]\\s+"), limit = 2)
        val (left, right) = if (parts.size == 2) parts else return t.ifEmpty { title }
        return (if (who.any { flat(left).startsWith(it) }) right else if (flat(right) in who) left else t).ifBlank { title }
    }

    /** Si [o] es justo eso y nada más, o basta con que sea de ese estilo ([style]): no hace falta mirar más. */
    fun sure(query: String, o: Offer, style: Boolean) = style || extra(query, o.title) == 0
}
