package com.example.mussicbrave

/**
 * El español de América, dicho como lo entiende [Voice]: «poné», «súbele» y «una rola» son «pon», «sube» y «una canción».
 * Lo que también es de aquí («pone», «hace») solo cuenta al empezar, que es donde va una orden.
 */
object Dialect {
    /** Estas no son otra cosa en ningún sitio de la frase. */
    private val always = map(
        "poneme ponme", "ponelo ponlo", "ponela ponla", "ponelos ponlos", "ponelas ponlas", "ponemelo ponmelo", "ponemela ponmela", "mostrame muestrame", "mostramelo muestrame", "contame cuentame", "decime dime", "haceme hazme", "hacela hazla", "abrime abreme",
        "repetila repitela", "repetilo repitelo", "repetimela repitela", "recomendame recomiendame", "despertame despiertame", "reproducila reproducela", "reproducime reproduceme", "seguila siguela", "seguilo siguelo", "encendela enciendela", "volveme vuelveme",
        "rola cancion", "rolas canciones", "rolita cancion", "rolitas canciones", "rolon temazo", "rolones temazos", "tantito un_poco", "tranqui tranquilo", "tranquis tranquilas",
        "podes puedes", "queres quieres", "tenes tienes", "colocar poner", "colocarme ponerme", "colocarle poner"
    )
    private val first = map(
        "pone pon", "ponele pon", "ponle pon", "pongale pon", "ponga pon", "pongan pon", "pongame ponme", "ponganme ponme", "coloca pon", "colocame ponme", "coloque pon", "coloqueme ponme", "colocale pon", "prende pon", "prendeme ponme", "prendele pon", "toque toca", "toqueme tocame",
        "reproduci reproduce", "segui sigue", "siguele sigue", "seguile sigue", "sigale sigue", "volve vuelve", "abri abre", "hace haz", "deci di", "deshace deshaz", "encende enciende", "cerra cierra", "elegi elige", "descubri descubre", "subele sube", "subile sube", "subale sube", "bajale baja", "bajele baja",
        "cambiale cambia", "cambiele cambia", "parale para", "parele para", "pausale pausa", "apagale apaga", "apaguele apaga", "quitale quita", "brinca salta", "brincale salta", "brincate salta", "saltale salta", "adelantale adelanta", "pasale pasa", "pasele pasa", "repitele repite", "repetile repite", "mezclale mezcla", "revuelve mezcla", "revolve mezcla"
    )
    private fun map(vararg pairs: String) = pairs.associate { it.substringBefore(' ') to it.substringAfter(' ').replace('_', ' ') }

    private val before = setOf("y", "che", "favor", "porfa", "porfis", "fa", "ya", "despues", "vos", "oye", "ey", "hey", "bueno", "mejor", "vale", "ok", "wey", "guey", "parce", "mira", "luego", "ahora", "me", "pero")
    private val turns = listOf(
        Regex("^(?:che|wey|guey|parce|parcero|compa|pana|mijo|mija) (?=\\S)") to "", Regex("^(\\S+ \\S+.*?) (?:wey|guey|parce|parcero|boludo|compa|carnal|nomas|pues)$") to "$1",
        Regex("^(\\S+ \\S+.*?) (?:por fa|de volada|de una|al tiro|al toque|ahorita|ahoritita|rapidito|en caliente)$") to "$1", Regex("\\bme (?:re )?(?:late|copa|cuadra|tripea)\\b") to "me gusta", Regex("\\bme (?:re|rre|super) (?=gusta|encanta|mola)") to "me ",
        Regex("^(?:dale|pon(?:le|ele)) (?:play|pley|plei) (?:al?|con) (?=\\S)") to "pon ", Regex("^dale (?=(?:\\w+(?:me|la|lo|le)|pon|pone|sigue|segui|continua|reanuda|pausa|cambia|pasa|sube|baja|apaga) ?\\b)(?!(?:la|lo|le|me|al) )") to "", Regex("\\bquitale a (?=est[ae]\\b)") to "quita ",
        Regex("^(?:(?:subi?e?le|pon(?:lo|elo|le|ela|la)) )?(?:un poco |un poquito )?mas duro$") to "mas alto", Regex("^(?:(?:baja?le|pon(?:lo|elo|le|ela|la)) )?(?:un poco |un poquito )?(?:mas )?(?:quedito|quedo|bajito)$") to "mas bajo",
        Regex("^dale (?:un )?(?:play|pley|plei)$|^pon(?:le|ele) play$") to "play", Regex("^(?:dale|pon(?:le|ele)) (?:stop|pausa)$") to "pausa", Regex("^dale (?:next|skip|siguiente)$") to "siguiente",
        Regex("^(?:regresale|regresate|devolvete|devuelvete|devuelvase|volvete)(?: (?:una|uno|a la|la))?$") to "anterior",
        // «Súbele a la música»: súbela
        Regex("\\b(sub[ei]|baj[ae]|paus[ae]|apaga|apague|par[ae]|quit[ae]|cort[ae])le (?:al|a la|a el) (?=(?:volumen|musica|cancion|rola|sonido|tema|radio)\\b)") to "$1le la ", Regex("\\b(\\w+le) la (?=volumen|sonido|tema)") to "$1 el ",
        Regex("^pon(?:le|ele) (?=(?:al|a) (?:\\d+|cero|cinco|diez|quince|veinte|treinta|cuarenta|cincuenta|sesenta|setenta|ochenta|noventa|cien|maximo|minimo)\\b)") to "ponlo ",
        Regex("\\b(para|pa|de) ((?:la |el |una? |las )?)(?:antro|boliche)\\b") to "$1 $2discoteca", Regex("\\b(para|pa|de) ((?:la |el |una? |las )?)(?:pachanga|parranda|farra)\\b") to "$1 $2fiesta", Regex("\\b(para|pa) manejar\\b") to "para conducir",
        Regex("(?<=\\S )(para|pa|en|por) (?:el|mi) (?:carro|auto)\\b") to "$1 el coche", Regex(" pa (?=(?:\\w+(?:ar|er|ir)|el|la|los|las|una?)\\b)") to " para ", Regex("\\bun (?:toque|cachito|chin|pelin|pelo|chance)$") to "un poco"
    )

    /** [t]: sin tildes ni signos. */
    fun plain(t: String): String {
        val words = turns.fold(t) { s, (r, to) -> r.replace(s, to) }.split(' ')
        return words.withIndex().joinToString(" ") { (i, w) -> always[w] ?: first[w]?.takeIf { i == 0 && words.size > 1 || i == 0 && w !in lonely || i > 0 && words[i - 1] in before } ?: w }
    }
    /** A secas, son otra cosa. */
    private val lonely = setOf("pone", "hace", "coloca", "prende", "ponga", "toque")
}
