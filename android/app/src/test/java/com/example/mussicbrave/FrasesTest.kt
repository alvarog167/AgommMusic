package com.example.mussicbrave

import org.junit.Assert.assertTrue
import org.junit.Test

/** Cuántas frases de verdad entiende el asistente. Cada línea de frases-*.txt: lo que tiene que entender y cómo se dice. */
class FrasesTest {
    private val music = setOf("FREE", "ARTIST", "FROM", "SONG")

    private fun fits(want: String, got: Ask): Boolean {
        val kind = want.substringBefore(':'); val what = want.substringAfter(':', "")
        val it = if (got.kind.name in music) "MUSIC" else got.kind.name
        if (kind != it) return false
        return when (kind) {
            "VOLUME", "SEEK", "SPEED" -> what.isEmpty() || got.what == what.take(1) && (what.length == 1 || got.n == what.drop(1).toInt())
            "TIMER", "ALARM" -> what.toIntOrNull()?.let { n -> got.what.isEmpty() && got.n == n } ?: (got.what == what)
            "SHUFFLE" -> got.n == what.toInt()
            "WHAT", "TALK", "LOOP", "SAME", "EQ", "OPEN", "SET" -> got.what == what
            "MOOD", "ALBUM" -> what.isEmpty() || got.what == what
            "MUSIC" -> Voice.bare(got.what) == Voice.bare(Voice.plain(what))
            "ADD", "CREATE", "REMOVE", "QUEUE", "PLAYLIST", "FOLLOW", "DELETE", "RENAME" -> Voice.bare(got.what) == what
            else -> what.isEmpty() || got.what == what
        }
    }

    private fun measure(file: String): Pair<Int, Int> {
        var good = 0; var all = 0; var en = false; val bad = ArrayList<String>()
        for (line in java.io.File("src/test/resources/$file").readLines()) {
            if (line.startsWith("#")) { if (line == "# en") en = true; continue }; if (line.isBlank()) continue
            val (want, said) = line.split('|'); all++
            val parts = want.replace(Regex(":([+-])\\+"), ":$1&").replace(Regex("(?<![:+])\\+(?=[A-Z])"), "&").split('&')
            val got = Voice.orders(said, en).map { it.ask }
            if (got.size == parts.size && parts.indices.all { fits(parts[it], got[it]) }) good++ else bad.add("$want | $said → " + got.joinToString(" + ") { "${it.kind}:${it.what}${if (it.n != 0) " ${it.n}" else ""}" })
        }
        println("$file: $good de $all"); java.io.File("build/$file.mal").writeText(bad.joinToString("\n"))
        return good to all
    }

    @Test fun lasDeLasReglas() { val (good, all) = measure("frases-a.txt"); assertTrue("$good de $all, mira build/frases-a.txt.mal", good >= all * .97) }
    @Test fun lasQueNoSeHanMirado() { val (good, all) = measure("frases-b.txt"); assertTrue("$good de $all, mira build/frases-b.txt.mal", good >= all * .8) }
    @Test fun lasDeOtroDia() { val (good, all) = measure("frases-c.txt"); assertTrue("$good de $all, mira build/frases-c.txt.mal", good >= all * .8) }
    @Test fun lasDeDespues() { val (good, all) = measure("frases-d.txt"); assertTrue("$good de $all, mira build/frases-d.txt.mal", good >= all * .8) }
    @Test fun lasDeHablar() { val (good, all) = measure("frases-f.txt"); assertTrue("$good de $all, mira build/frases-f.txt.mal", good >= all * .8) }
    @Test fun lasDeHablarOtraVez() { val (good, all) = measure("frases-g.txt"); assertTrue("$good de $all, mira build/frases-g.txt.mal", good >= all * .8) }
    @Test fun lasDeLaCalle() { val (good, all) = measure("frases-h.txt"); assertTrue("$good de $all, mira build/frases-h.txt.mal", good >= all * .8) }
    @Test fun lasDeInglesDeAndarPorCasa() { val (good, all) = measure("frases-i.txt"); assertTrue("$good de $all, mira build/frases-i.txt.mal", good >= all * .8) }
    @Test fun lasDeAmerica() { val (good, all) = measure("frases-j.txt"); assertTrue("$good de $all, mira build/frases-j.txt.mal", good >= all * .8) }
    @Test fun lasDeAmericaOtraVez() { val (good, all) = measure("frases-k.txt"); assertTrue("$good de $all, mira build/frases-k.txt.mal", good >= all * .8) }
    @Test fun lasDeEstilos() { val (good, all) = measure("frases-e.txt"); assertTrue("$good de $all, mira build/frases-e.txt.mal", good >= all * .8) }
}
