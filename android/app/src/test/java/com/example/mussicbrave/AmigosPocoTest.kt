package com.example.mussicbrave

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Collections

/** Amigos pregunta poco al servidor: cada rato, nada si la app no se ve, y no otra vez al volver si hace poco. */
class AmigosPocoTest {
    private val asked = Collections.synchronizedList(ArrayList<String>())
    private fun start() {
        asked.clear(); val f = File.createTempFile("amigos", ".json").apply { delete() }
        Friends.init(f, { true }) { p, _ -> asked += p; 200 to JSONObject().put("friends", JSONArray().put(JSONObject().put("id", 2).put("user", "ana").put("name", "Ana"))).put("share", true) }
        Friends.forget(); Friends.calm = 400; Friends.close = 200; Friends.speak = 500
    }
    @After fun back() { Friends.calm = 10 * 60_000L; Friends.close = 2 * 60_000L; Friends.speak = 5 * 60_000L; Friends.playing(null); Friends.forget() }

    @Test fun aLaVista() = runBlocking {
        start()
        val app = launch(Dispatchers.Default) { Friends.watch(false) }; delay(1000)
        assertEquals(listOf("/acc/friends", "/acc/friends/new", "/acc/friends/new"), asked.toList()) // al abrir, todo; luego, solo si hay algo nuevo
        app.cancelAndJoin(); val n = asked.size; delay(900); assertEquals("minimizada, nada", n, asked.size)
        // Volver muchas veces seguidas no pregunta cada vez
        repeat(5) { val j = launch(Dispatchers.Default) { Friends.watch(false) }; delay(30); j.cancelAndJoin() }
        assertTrue("$asked", asked.size <= n + 1)
    }

    @Test fun enSuPantalla() = runBlocking {
        start(); Friends.refresh(); asked.clear()
        val s = launch(Dispatchers.Default) { Friends.watch(true) }; delay(100)
        assertEquals("acaba de traerse: espera", 0, asked.size); delay(420); s.cancelAndJoin()
        assertTrue("$asked", asked.size in 1..2 && asked.all { it == "/acc/friends" })
    }

    @Test fun botonMuchasVeces() {
        start(); repeat(8) { Friends.again() }
        assertEquals(1, asked.size)
    }

    @Test fun loQueSuena() = runBlocking {
        start(); Friends.refresh(); asked.clear()
        repeat(6) { Friends.playing(Song("tema%07d".format(it), "T$it", "A", ""), 1); delay(60) }
        assertEquals(1, asked.count { it.endsWith("/now") }); delay(500); assertEquals("y la última, después", 2, asked.count { it.endsWith("/now") })
    }
}
