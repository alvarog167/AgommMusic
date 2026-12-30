package com.example.mussicbrave

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Cada ejemplo de «Qué puedes pedir» lo tiene que entender el asistente, en español y en inglés. */
class IdeasTest {
    /** Las que sí son un nombre a secas o una lista por su nombre. */
    private val loose = setOf(Ask.Kind.FREE, Ask.Kind.SONG)

    @Test fun seEntienden() {
        val en = org.json.JSONObject(File("src/main/assets/idiomas/en.json").takeIf { it.exists() }?.readText() ?: File("../../AgommRelease/idiomas/en.json").readText())
        val ideas = com.example.mussicbrave.ui.assistantIdeas().map { it.second }
        val bad = ArrayList<String>()
        for (t in ideas) {
            Regex("«([^»]+)»").findAll(t).forEach { val a = Voice.parse(it.groupValues[1], false, true); println("es ${it.groupValues[1]} → $a"); if (a.kind in loose && "Columbia" !in t) bad += "${it.groupValues[1]} → $a" }
            Regex("“([^”]+)”").findAll(en.getString(t)).forEach { val a = Voice.parse(it.groupValues[1], true, true); println("en ${it.groupValues[1]} → $a"); if (a.kind in loose && "Columbia" !in t) bad += "${it.groupValues[1]} → $a" }
        }
        assertTrue(bad.joinToString("\n", "\n"), bad.isEmpty())
    }
}
