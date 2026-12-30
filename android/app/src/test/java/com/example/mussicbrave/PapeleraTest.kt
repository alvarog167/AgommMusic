package com.example.mussicbrave

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Las playlists borradas hace poco. */
class PapeleraTest {
    private val day = 24 * 3600_000L
    private fun songs(n: Int) = (1..n).map { Song("id%09d".format(it), "Canción «$it»", "Artista", "https://i.ytimg.com/vi/x/$it.jpg") }

    @Test fun todo() {
        val f = File.createTempFile("papelera", ".json").also { it.delete() }
        Trash.init(f); val now = System.currentTimeMillis()
        Trash.put("Vacía", emptyList()); assertTrue(Trash.all.isEmpty())
        Trash.put("Vieja", songs(3), now - 31 * day); Trash.init(f); assertTrue("caducada", Trash.all.isEmpty())
        Trash.put("Casi", songs(2), now - 29 * day - day / 2); Trash.put("Verano", songs(1200), now)
        assertEquals(listOf("Verano", "Casi"), Trash.all.map { it.name }); assertEquals(30, Trash.left(Trash.all[0], now)); assertEquals(1, Trash.left(Trash.all[1], now))
        // Al abrir la app sigue ahí, con todo
        Trash.init(f); assertEquals(songs(1200), Trash.all[0].songs)
        // El mismo borrado, otra vez: solo uno. Y «Deshacer» la quita de aquí
        Trash.put("Verano", songs(1200), now + 5); assertEquals(2, Trash.all.size); Trash.back("Verano", songs(1200)); assertEquals(listOf("Casi"), Trash.all.map { it.name })
        Trash.back("Otra", songs(1)); assertEquals(1, Trash.all.size)
        val undo = Trash.remove(Trash.all[0]); assertTrue(Trash.all.isEmpty()); assertFalse(f.exists()); undo(); Trash.init(f); assertEquals("Casi", Trash.all.single().name)
        repeat(60) { Trash.put("Lista $it", songs(1), now + it) }; assertEquals(40, Trash.all.size); assertEquals("Lista 59", Trash.all[0].name)
        // Un archivo estropeado no impide abrir la app
        f.writeText("{mal"); Trash.init(f); assertTrue(Trash.all.isEmpty()); Trash.clear(); f.delete()
    }
}
