package com.example.mussicbrave

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** La copia de seguridad con carpetas, de un móvil a otro: dos bibliotecas aparte, la de verdad no se toca. */
@RunWith(AndroidJUnit4::class)
class CopiaTest {
    private class Aside(c: Context, val pre: String) : ContextWrapper(c) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(pre + name, mode)
        override fun getDatabasePath(name: String) = super.getDatabasePath(pre + name)
        override fun openOrCreateDatabase(name: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?) = super.openOrCreateDatabase(pre + name, mode, f)
        override fun openOrCreateDatabase(name: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?, h: android.database.DatabaseErrorHandler?) = super.openOrCreateDatabase(pre + name, mode, f, h)
    }

    @Test fun carpetas() {
        val real = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("hay carpetas de verdad", Folders.all.isEmpty())
        val one = Aside(real, "copia1_"); val two = Aside(real, "copia2_")
        val a = PlaylistDatabaseHelper(one); val b = PlaylistDatabaseHelper(two)
        fun inside(h: PlaylistDatabaseHelper) = h.getAllPlaylists().associate { p -> p.name to Folders.placed()[h.uids(listOf(p.id)).getValue(p.id)]?.let { f -> Folders.all.first { it.id == f }.name } }
        val want = mapOf("Pierna" to "Gym", "Pecho" to "Gym", "Suelta" to null)
        try {
            val ids = listOf("Pierna", "Pecho", "Suelta").map(a::createPlaylist)
            val gym = Folders.create("Gym"); val car = Folders.create("Coche")
            a.uids(ids).let { u -> ids.take(2).forEach { Folders.put(u.getValue(it), gym.id) } }
            assertEquals(want, inside(a))
            val json = Backup.buildJson(one).first
            // Se pierde todo y se restaura en otro móvil: allí las playlists estrenan id de la cuenta
            Folders.remove(gym.id); Folders.remove(car.id); Folders.create("De más")
            assertEquals(3, runBlocking { Backup.restoreJson(two, json) }.playlists)
            assertEquals(listOf("Coche", "Gym"), Folders.all.map { it.name })
            assertEquals(want, inside(b))
            // Una copia de antes, sin carpetas, no las toca
            runBlocking { Backup.restoreJson(two, JSONObject(json).apply { remove("folders"); remove("placed") }.toString()) }
            assertEquals(want, inside(b))
        } finally {
            Folders.all.forEach { Folders.remove(it.id) }
            a.close(); b.close()
            real.databaseList().filter { it.startsWith("copia") }.forEach(real::deleteDatabase)
            for (p in listOf("copia1_", "copia2_")) for (n in listOf("settings", "followed_artists", "search", "backup")) real.deleteSharedPreferences(p + n)
        }
    }

    /** La que hace el PC (la deja su prueba, CopiaCheck, en /data/local/tmp) y vuelta: el móvil guarda otra para que la lea el PC. */
    @Test fun delPc() {
        val real = InstrumentationRegistry.getInstrumentation().targetContext
        val text = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cat /data/local/tmp/copia-pc.json").let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }
        assumeTrue("falta la copia del PC", text.startsWith("{") && Folders.all.isEmpty())
        val hidden = Hidden.all
        val moments = Moments.all().map { it.id }.toSet()
        val two = Aside(real, "copia2_"); val b = PlaylistDatabaseHelper(two)
        try {
            two.getSharedPreferences("settings", 0).edit().putInt("lo_mio", 7).commit()
            assertEquals(Backup.Summary(3, 1500, 3000), runBlocking { Backup.restoreJson(two, text) })
            val lists = b.getAllPlaylists()
            assertEquals(listOf("Vacía", "Verano", "Clásicos"), lists.map { it.name })
            assertEquals((20..25).map { "cancion%04d".format(it) }, b.getSongsForPlaylist(lists[1].id).map { it.id })
            val uid = b.uids(listOf(lists[1].id)).getValue(lists[1].id)
            assertEquals("Mis cosas", Folders.all.single { it.id == Folders.placed()[uid] }.name)
            assertEquals(true, Pins.has(uid)); assertEquals(2, Hidden.all.size)
            assertEquals("los ajustes del móvil no se tocan", 7, two.getSharedPreferences("settings", 0).getInt("lo_mio", 0))
            assertEquals(true, "Queen" in two.getSharedPreferences("followed_artists", 0).getString("artists", "").orEmpty())
            assertEquals(61_000L, Moments.of("cancion0003").single().ms); assertEquals(Cuts.Cut(5_000, 90_000), Cuts.of("cancion0004"))
            java.io.File(real.filesDir, "copia-movil.json").writeText(Backup.buildJson(two).first)
        } finally {
            Folders.all.forEach { Folders.remove(it.id) }; Hidden.all.forEach(Hidden::show); hidden.asReversed().forEach { Hidden.put(it.isArtist, it.key, it.label) }; Pins.all().forEach { Pins.set(it, false) }
            Moments.all().filter { it.id !in moments }.forEach { Moments.remove(it) }; Cuts.remove("cancion0004")
            b.close()
            real.databaseList().filter { it.startsWith("copia") }.forEach(real::deleteDatabase)
            for (n in listOf("settings", "followed_artists", "search", "backup")) real.deleteSharedPreferences("copia2_" + n)
        }
    }
}
