package com.example.mussicbrave

/**
 * Arregla las letras que llegan con un espacio de más detrás de cada tilde («m·á ·s», «Mu·é ·strame»): junta el trozo con lo
 * que sigue solo cuando de verdad es una palabra partida («voc·ê ·me» está bien). El mismo archivo en el PC y en el móvil.
 */
object LyricsMend {
    /** Lo que se escribe con una sola sílaba y acaba en tilde: detrás sí va un espacio. */
    private val short = setOf("tú", "mí", "sí", "sé", "té", "dé", "qué", "él", "más", "yá", "fé", "dió", "vió", "fué", "là", "où", "né", "à", "é", "á", "ô", "ó", "lá", "já", "só", "pé", "pá", "cá", "dá", "vá", "há", "nó", "vê", "lê", "crê", "irá", "olé", "así", "ahí")
    /** Con lo que puede empezar una palabra que lleva dos consonantes delante. */
    private val starts = setOf("bl", "br", "cl", "cr", "dr", "fl", "fr", "gl", "gr", "pl", "pr", "tr", "ch", "ll", "ph", "qu", "rh", "th", "sh", "lh", "nh", "ps", "gu")

    fun words(text: String): Set<String> = Regex("""\p{L}+""").findAll(text.lowercase()).map { it.value }.toSet()

    /** [known]: palabras de otra letra de la misma canción, que no trae ese fallo. */
    fun mend(line: LyricLine, known: Set<String> = emptySet()): LyricLine {
        val w = mend(line.words, known); val b = mend(line.backing, known)
        return if (w === line.words && b === line.backing) line else line.copy(words = w, backing = b, text = if (w === line.words) line.text else w.joinToString("") { it.text }.trim())
    }

    private fun mend(all: List<LyricWord>, known: Set<String>): List<LyricWord> {
        if (all.none { lone(it.text) || it.text.trimEnd().endsWith('ñ') } && known.isEmpty()) return all
        val out = all.toMutableList(); var changed = false
        for (i in 0 until out.lastIndex) {
            if (!lone(out[i].text) || out[i + 1].text.firstOrNull()?.isLowerCase() != true) continue
            var from = i; while (from > 0 && out[from - 1].text.lastOrNull()?.isWhitespace() == false) from--
            var to = i + 1; while (to < out.lastIndex && (lone(out[to].text) || !out[to].text.last().isWhitespace())) to++
            val before = letters(out.subList(from, i + 1)); val after = letters(out.subList(i + 1, to + 1))
            if (split(before, after, known)) { out[i] = out[i].copy(text = out[i].text.trimEnd()); changed = true }
        }
        for (i in 0 until out.lastIndex) if (cut(out, i, known)) { out[i] = out[i].copy(text = out[i].text.trimEnd()); changed = true }
        return if (changed) out else all
    }

    /**
     * Una palabra partida por las sílabas («enseñ ·es», «Des ·pa ·cito»): ninguna acaba en «ñ» y, si no, solo si otra letra de la
     * canción la trae entera y no conoce ese trozo suelto.
     */
    private fun cut(all: List<LyricWord>, i: Int, known: Set<String>): Boolean {
        val a = all[i].text
        if (a.lastOrNull()?.isWhitespace() != true || a.trimEnd().lastOrNull()?.isLetter() != true || all[i + 1].text.firstOrNull()?.isLowerCase() != true) return false
        if (a.trimEnd().length > 1 && a.trimEnd().endsWith('ñ')) return true
        if (known.isEmpty()) return false
        // La palabra puede venir ya en varios trozos por delante
        var from = i; while (from > 0 && all[from - 1].text.lastOrNull()?.isWhitespace() == false) from--
        var whole = letters(all.subList(from, i + 1)); if (whole.isEmpty() || whole in known) return false
        for (k in i + 1..minOf(i + 4, all.lastIndex)) {
            if (all[k].text.firstOrNull()?.isLowerCase() != true) return false
            whole += letters(listOf(all[k])); if (whole in known && (k == all.lastIndex || all[k].text.lastOrNull()?.isWhitespace() == true)) return true
        }
        return false
    }

    /** Solo letras con tilde y un espacio detrás: así llega partida. */
    private fun lone(t: String) = t.length > 1 && t.last().isWhitespace() && t.trim().let { c -> c.isNotEmpty() && c.all { it in 'À'..'ÿ' && it.isLetter() } }
    private fun letters(l: List<LyricWord>) = l.joinToString("") { it.text }.lowercase().filter { it.isLetter() }

    private fun split(before: String, after: String, known: Set<String>): Boolean {
        if (before + after in known) return true
        if (before in known && (after in known || known.size > 40)) return false
        val vowel = after.indexOfFirst { it in "aeiouyàáâãäèéêëìíîïòóôõöùúûü" }
        if (before.last() == 'ñ' || vowel < 0) return true // «s», «n»…: sola no es ninguna palabra
        if (vowel >= 2 && after.take(2) !in starts) return true // «ndote», «strame»
        if (before == "só" && after == "lo") return true
        return before !in short && before.count { it in "aeiouàáâãäèéêëìíîïòóôõöùúûü" } == 1 // «mú·sica», «só·lo»
    }
}
