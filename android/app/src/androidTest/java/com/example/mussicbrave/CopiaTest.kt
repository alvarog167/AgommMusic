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
}
