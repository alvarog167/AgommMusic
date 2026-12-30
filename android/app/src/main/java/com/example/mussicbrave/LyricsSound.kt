package com.example.mussicbrave

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.Normalizer

/**
 * Cómo se pronuncia una letra que no usa nuestro alfabeto, debajo de cada verso, para poder cantarla: coreano, japonés sin
 * kanji, ruso y los demás cirílicos, y griego. Con reglas, sin preguntar a nadie: vale sin conexión. El mismo archivo en el PC y en el móvil.
 */
object LyricsSound {
    @Volatile private var flag: File? = null
    /** Encendido: se queda así para las siguientes canciones. */
    var on by mutableStateOf(false)
        private set

    fun init(root: File) { flag = File(root, "pronunciation"); on = flag!!.exists() }
    fun turn(v: Boolean) { on = v; runCatching { flag?.let { if (v) it.createNewFile() else it.delete() } } }

    private fun lines(l: Lyrics) = if (l.isSynced) l.synced.map { it.text } else l.plain.lines()

    /** Si merece la pena ofrecerlo: la mayoría de los versos que no se saben leer tienen que poder escribirse. */
    fun offered(l: Lyrics?): Boolean {
        if (l == null) return false
        val odd = lines(l).filter { t -> t.any { it.isLetter() && it.code > 0x36F } }
        return odd.size >= 3 && odd.count { of(it) != null } * 10 >= odd.size * 6
    }

    /** La letra con la pronunciación debajo de cada verso, delante de la traducción si la hay. */
    fun add(l: Lyrics): Lyrics =
        if (l.isSynced) l.copy(synced = l.synced.map { s -> of(s.text)?.let { p -> s.copy(alt = if (s.alt.isEmpty()) p else p + "\n" + s.alt) } ?: s })
        else l.copy(plain = l.plain.lines().joinToString("\n") { t -> of(t)?.let { "$t\n$it\n" } ?: t })

    /** [text] como suena. null: ya se lee, o no se sabe. */
    fun of(text: String): String? {
        val t = Normalizer.normalize(text, Normalizer.Form.NFC); val out = StringBuilder(); var i = 0; var any = false
        while (i < t.length) {
            val c = t[i]; val kind = kind(c)
            if (kind == 0) { if (c.isLetter() && c.code > 0x36F) return null; out.append(c); i++; continue }
            var j = i; while (j < t.length && kind(t[j]) == kind) j++
            val run = t.substring(i, j); any = true
            out.append(when (kind) { 1 -> korean(run); 2 -> kana(run); 3 -> cyrillic(run); else -> greek(run) }); i = j
        }
        return if (any) out.toString().replace('　', ' ').trim() else null
    }

    private fun kind(c: Char): Int = when (c) { in '가'..'힣' -> 1; in 'ぁ'..'ゖ', in 'ァ'..'ヺ', 'ー' -> 2; in 'Ѐ'..'ӿ' -> 3; in 'Ͱ'..'Ͽ' -> if (c.isLetter()) 4 else 0; else -> 0 }

    // ------------------------------------------------------------------ Coreano

    private val first = "g kk n d tt r m b pp s ss - j jj ch k t p h".split(' ')
    private val middle = "a ae ya yae eo e yeo ye o wa wae oe yo u wo we wi yu eu ui i".split(' ')
    /** El final de una sílaba: como suena al cerrar y como pasa a la siguiente si empieza por vocal. */
    private val close = " k k k n n n t l k m l l l p l m p p t t ng t t k t p t".split(' ')
    private val carry = " g kk ks n nj n d r lg lm lb ls lt lp r m b ps s ss ng j ch k t p ".split(' ')

    private fun korean(run: String): String {
        val out = StringBuilder(); var start: String? = null
        for (i in run.indices) {
            val s = run[i] - '가'; val v = s / 28 % 21; val end = s % 28
            out.append(start ?: first[s / 588].let { if (it == "-") "" else it }).append(middle[v]); start = null
            if (end == 0) continue
            val next = run.getOrNull(i + 1)?.minus('가'); val l = next?.let { first[it / 588] }; val y = next?.let { it / 28 % 21 == 20 } == true; val sound = close[end]
            val soft = end == 27 || end == 6 || end == 15 // con ㅎ dentro
            val rest = when (end) { 6 -> "n"; 15 -> "l"; else -> "" }
            when {
                l == null -> out.append(sound)
                l == "-" -> out.append(if (y && end == 7) "j" else if (y && end == 25) "ch" else carry[end])
                soft && l in setOf("g", "d", "j") -> { out.append(rest); start = when (l) { "g" -> "k"; "d" -> "t"; else -> "ch" } }
                soft && l == "s" -> { out.append(rest); start = "ss" }
                soft && end != 27 && l != "n" -> out.append(rest)
                l == "h" && sound in setOf("k", "t", "p") -> { out.append(if (end == 22) "ch" else sound); start = "" }
                l == "r" -> when (sound) { "n", "l" -> { out.append("l"); start = "l" }; else -> { out.append(nasal(sound)); start = "n" } }
                l == "n" && sound == "l" -> { out.append("l"); start = "l" }
                l == "n" || l == "m" -> out.append(nasal(sound))
                else -> out.append(sound)
            }
        }
        return out.toString()
    }
    private fun nasal(s: String) = when (s) { "k" -> "ng"; "t" -> "n"; "p" -> "m"; else -> s }

    // ------------------------------------------------------------------ Japonés

    private val kana: Map<Char, String> = HashMap<Char, String>().apply {
        "あいうえお a i u e o|かきくけこ ka ki ku ke ko|さしすせそ sa shi su se so|たちつてと ta chi tsu te to|なにぬねの na ni nu ne no|はひふへほ ha hi fu he ho|まみむめも ma mi mu me mo|やゆよ ya yu yo|らりるれろ ra ri ru re ro|わゐゑをん wa i e o n|がぎぐげご ga gi gu ge go|ざじずぜぞ za ji zu ze zo|だぢづでど da ji zu de do|ばびぶべぼ ba bi bu be bo|ぱぴぷぺぽ pa pi pu pe po|ゔゎゕゖ vu wa ka ke"
            .split('|').forEach { row -> val p = row.split(' '); p[0].forEachIndexed { i, c -> put(c, p[i + 1]) } }
    }
    private const val SMALL_Y = "ゃゅょ"
    private const val SMALL = "ぁぃぅぇぉ"

    private fun kana(run: String): String {
        val out = ArrayList<String>(); var twice = false
        for (raw in run) {
            val c = if (raw in 'ァ'..'ヶ') raw - 0x60 else raw; val last = out.lastOrNull().orEmpty()
            when {
                c == 'っ' -> { twice = true; continue }
                c == 'ー' -> last.lastOrNull()?.takeIf { it in "aiueo" }?.let { out += it.toString() }
                c in SMALL_Y && last.length > 1 && last.endsWith("i") -> out[out.lastIndex] = last.dropLast(1) + (if (last.endsWith("shi") || last.endsWith("chi") || last.endsWith("ji")) "" else "y") + "auo"[SMALL_Y.indexOf(c)]
                c in SMALL_Y -> out += "y" + "auo"[SMALL_Y.indexOf(c)]
                c in SMALL -> "aiueo"[SMALL.indexOf(c)].let { v ->
                    if (last == "u" && v != 'u') out[out.lastIndex] = "w$v"
                    else if (last.length > 1 && last.last() != v) out[out.lastIndex] = last.dropLast(1) + v
                    else out += v.toString()
                }
                else -> { val k = kana[c] ?: continue; out += if (twice) (if (k.startsWith("ch")) "t" else k.take(1).filter { it !in "aiueon" }) + k else k }
            }
            twice = false
        }
        return out.joinToString("")
    }

    // ------------------------------------------------------------------ Cirílico y griego

    private val russian: Map<Char, String> = "а a б b в v г g д d е e ё yo ж zh з z и i й y к k л l м m н n о o п p р r с s т t у u ф f х kh ц ts ч ch ш sh щ sch ъ - ы y ь - э e ю yu я ya і i ї yi є ye ґ g ў w ј y љ ly њ ny ћ ch ђ dj џ dzh ѓ gj ќ kj ѕ dz".split(' ').chunked(2).associate { (a, b) -> a[0] to if (b == "-") "" else b }

    private fun cyrillic(run: String): String {
        val out = StringBuilder()
        run.forEachIndexed { i, c ->
            val low = c.lowercaseChar(); val before = run.getOrNull(i - 1)?.lowercaseChar()
            val s = if (low == 'е' && (before == null || before in "аеёиоуыэюяъь")) "ye" else russian[low] ?: c.toString()
            out.append(cased(s, c, run))
        }
        return out.toString()
    }

    private val hellenic: Map<Char, String> = "α a β v γ g δ d ε e ζ z η i θ th ι i κ k λ l μ m ν n ξ x ο o π p ρ r σ s ς s τ t υ i φ f χ h ψ ps ω o".split(' ').chunked(2).associate { (a, b) -> a[0] to b }

    private fun greek(run: String): String {
        fun split(c: Char) = Normalizer.normalize(c.lowercaseChar().toString(), Normalizer.Form.NFD)
        val out = StringBuilder(); var i = 0
        while (i < run.length) {
            val a = split(run[i]); val b = run.getOrNull(i + 1)?.let(::split)
            // Con acento en la primera o diéresis en la segunda, cada una suena por su cuenta
            val two = if (b == null || a.length > 1 || '\u0308' in b) null else when ("${a[0]}${b[0]}") {
                "αι" -> "e"; "ει", "οι", "υι" -> "i"; "ου" -> "u"
                "αυ", "ευ" -> hellenic.getValue(a[0]) + if (run.getOrNull(i + 2)?.let(::split)?.get(0).let { it == null || it in "θκξπσςτφχψ" }) "f" else "v"
                "μπ" -> if (i == 0) "b" else "mb"; "ντ" -> if (i == 0) "d" else "nd"; "γκ" -> if (i == 0) "g" else "ng"; "γγ" -> "ng"; "γχ" -> "nh"
                else -> null
            }
            out.append(cased(two ?: hellenic[a[0]] ?: run[i].toString(), run[i], run)); i += if (two != null) 2 else 1
        }
        return out.toString()
    }

    private fun cased(s: String, c: Char, run: String) = if (!c.isUpperCase()) s else if (run.length > 1 && run.all { it.isUpperCase() }) s.uppercase() else s.replaceFirstChar { it.uppercaseChar() }
}
