package com.example.mussicbrave

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

/** Lo que dura una lista: cómo se suma, cómo se pregunta y que solo se pregunte una vez. */
class DuracionTest {
    private val old = Lengths.ask
    private val dir = File(System.getProperty("java.io.tmpdir"), "duracion${System.nanoTime()}").apply { mkdirs() }
    private fun songs(n: Int, from: Int = 0) = List(n) { Song("id" + (from + it).toString().padStart(9, '0'), "t$it", "a", "") }

    @Before fun start() { Lang.choose("es"); Lengths.forget(); Lengths.init(dir) }
    @After fun end() { Lengths.ask = old; Lengths.forget(); dir.deleteRecursively() }

    @Test fun suma() = runBlocking {
        val l = songs(120); var asked = 0
        Lengths.ask = { ids -> asked++; assertTrue(ids.size <= 50); ids.associateWith { 180 } }
        assertNull(Lengths.total(l)); assertEquals("120 canciones", Lengths.label(l))
        Lengths.learn(l)
        assertEquals(3, asked); assertEquals(120 * 180, Lengths.total(l)); assertEquals("120 canciones · 6 h 0 min", Lengths.label(l))
        Lengths.learn(l); assertEquals("no se vuelve a preguntar", 3, asked)
        Lengths.forget(); Lengths.init(dir); assertEquals("se guarda", 120 * 180, Lengths.total(l))
    }

    @Test fun faltaUna() = runBlocking {
        val l = songs(40); val gone = l[17].id; var asked = 0
        Lengths.ask = { ids -> asked++; if (gone in ids) null else ids.associateWith { 200 } }
        Lengths.learn(l)
        assertEquals("la que falta, como las demás", 40 * 200, Lengths.total(l)); assertNull(Lengths.of(gone)); assertTrue("$asked", asked <= 14)
        val n = asked; Lengths.learn(l); assertEquals(n, asked)
    }

    @Test fun faltanMuchas() {
        val l = songs(10); l.take(8).forEach { Lengths.note(it.id, 200_400) }
        assertEquals(200, Lengths.of(l[0].id)); assertNull(Lengths.total(l)); assertNull(Lengths.total(emptyList()))
        Lengths.note(l[8].id, 100_000); assertEquals(1700 + 188, Lengths.total(l))
        Lengths.note(l[9].id, 0); assertNull(Lengths.of(l[9].id))
    }

    @Test fun ordena() {
        val l = songs(4); Lengths.note(l[0].id, 200_000); Lengths.note(l[1].id, 90_000); Lengths.note(l[3].id, 3_723_000)
        assertEquals(listOf(1, 0, 3, 2).map { l[it] }, SongList.sort(l, SongList.SHORT)); assertEquals(listOf(3, 0, 1, 2).map { l[it] }, SongList.sort(l, SongList.LONG))
        assertEquals("1:30", Lengths.clock(l[1].id)); assertEquals("1:02:03", Lengths.clock(l[3].id)); assertNull(Lengths.clock(l[2].id))
    }

    @Test fun muchas() {
        File(dir, "lengths.txt").writeText((1..41_000).joinToString("") { "v$it 100\n" }); Lengths.forget(); Lengths.init(dir)
        assertNull(Lengths.of("v1")); assertEquals(100, Lengths.of("v41000")); assertEquals(25_000, File(dir, "lengths.txt").readLines().size)
        Lengths.keep(mapOf("v41000" to 5, "nueva" to 61, "mala" to 0)); assertEquals(100, Lengths.of("v41000")); assertEquals("1:01", Lengths.clock("nueva")); assertNull(Lengths.of("mala"))
        assertEquals(25_001, File(dir, "lengths.txt").readLines().size)
    }

    @Test fun sinRed() = runBlocking {
        var asked = 0; Lengths.ask = { asked++; throw IOException("no contesta") }
        Lengths.learn(songs(200)); Lengths.learn(songs(200)); assertEquals("si no contesta, se le deja en paz", 1, asked)
    }

    @Test fun hablando() {
        fun ask(t: String) = Voice.parse(t, false, true).let { it.kind to (it.what + "|" + it.by) }
        for (t in listOf("cuánto dura la playlist Clásicos", "cuánto dura mi lista clásicos", "cuánto tiempo dura la playlist de clásicos", "how long is my clasicos playlist", "how long is the playlist clasicos"))
            assertEquals(t, Ask.Kind.WHAT to "count|clasicos", ask(t))
        for (t in listOf("cuánto queda de cola", "cuánta música queda", "cuándo acaba la música", "a qué hora se acaba la cola", "hasta qué hora hay música", "cuánto dura la cola", "how much music is left", "when does the queue end", "how long is the queue"))
            assertEquals(t, Ask.Kind.WHAT to "queue|", ask(t))
        assertEquals("long|", ask("cuánto dura").second); assertEquals("left|", ask("cuánto queda").second); assertEquals("long|", Voice.parse("how long is this song", true, true).let { it.what + "|" })
    }

    @Test fun lee() {
        fun v(id: String, t: String) = """{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":{"playlistPanelVideoRenderer":{"videoId":"$id","lengthText":{"runs":[{"text":"$t"}]}}}}}"""
        assertEquals(mapOf("a" to 214, "b" to 3723), Lengths.read(JSONObject("""{"queueDatas":[${v("a", "3:34")},${v("b", "1:02:03")},${v("c", "")}]}""")))
    }
}
