package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test

/** Cómo se pronuncia lo que no está en nuestro alfabeto. */
class PronunciarTest {
    private fun all(vararg p: Pair<String, String>) = assertEquals(p.joinToString("\n") { "${it.first} ${it.second}" }, p.joinToString("\n") { "${it.first} ${LyricsSound.of(it.first)}" })

    @Test fun coreano() = all("안녕하세요" to "annyeonghaseyo", "사랑해" to "saranghae", "감사합니다" to "gamsahamnida", "한국어" to "hangugeo", "강남스타일" to "gangnamseutail", "독립" to "dongnip", "신라" to "silla", "설날" to "seollal", "종로" to "jongno",
        "좋아" to "joa", "좋다" to "jota", "같이" to "gachi", "먹는" to "meongneun", "없어" to "eopseo", "축하" to "chuka", "많이" to "mani", "싫어" to "sireo", "오빤 강남스타일, hey!" to "oppan gangnamseutail, hey!", "않는" to "anneun", "못해" to "motae")

    @Test fun japones() = all("さくら" to "sakura", "ありがとう" to "arigatou", "きっと" to "kitto", "まっちゃ" to "matcha", "しゅくだい" to "shukudai", "きょう" to "kyou", "ラーメン" to "raamen", "パーティー" to "paatii", "ファイト" to "faito", "ウィンク" to "winku", "チェック" to "chekku", "じゃあね" to "jaane", "ずっと love you" to "zutto love you")

    @Test fun cirilicoYGriego() = all("Катюша" to "Katyusha", "Привет, мир" to "Privet, mir", "ещё" to "yeschyo", "моё" to "moyo", "ЛЕНА" to "LENA", "Елена" to "Yelena", "объезд" to "obyezd", "дякую" to "dyakuyu", "Калимера" to "Kalimera", "Καλημέρα" to "Kalimera", "ουρανός" to "uranos", "και" to "ke", "αυτό" to "afto", "αύριο" to "avrio", "Μπουζούκι" to "Buzuki", "αγκαλιά" to "angalia", "μαϊμού" to "maimu")

    @Test fun cuandoSeOfrece() {
        for (t in listOf("Despacito", "¿Qué más? Ça va, naïve", "", "123 — «hey»", "夢を見る", "你好", "مرحبا")) assertNull(t, LyricsSound.of(t))
        fun l(vararg t: String) = Lyrics(t.mapIndexed { i, s -> LyricLine(i * 1000L, s) }, "")
        assertTrue(LyricsSound.offered(l("사랑해", "너를", "hey hey", "좋아"))); assertFalse(LyricsSound.offered(l("Hola", "qué tal", "adiós"))); assertFalse(LyricsSound.offered(l("夢を見る", "君の名は", "さくら", "空の下"))); assertFalse(LyricsSound.offered(null))
        val a = LyricsSound.add(l("사랑해", "hey").let { it.copy(synced = it.synced.map { s -> if (s.text == "hey") s else s.copy(alt = "I love you") }) }); assertEquals(listOf("saranghae\nI love you", ""), a.synced.map { it.alt })
        assertEquals("사랑해\nsaranghae\n\nhey", LyricsSound.add(Lyrics(emptyList(), "사랑해\nhey")).plain)
    }
}
