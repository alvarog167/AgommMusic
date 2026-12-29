package com.example.mussicbrave

import android.content.Context
import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.ui.LibraryState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Quitar varias canciones de golpe y deshacerlo, en una base de datos aparte y sin apuntar nada en la cuenta. */
@RunWith(AndroidJUnit4::class)
class VariasTest {
    private class Aside(c: Context) : ContextWrapper(c) {
        override fun getApplicationContext(): Context = this
        override fun getDatabasePath(name: String) = super.getDatabasePath("varias_$name")
        override fun openOrCreateDatabase(name: String, mode: Int, f: SQLiteDatabase.CursorFactory?) = super.openOrCreateDatabase("varias_$name", mode, f)
        override fun openOrCreateDatabase(name: String, mode: Int, f: SQLiteDatabase.CursorFactory?, h: DatabaseErrorHandler?) = super.openOrCreateDatabase("varias_$name", mode, f, h)
    }

    private val db = PlaylistDatabaseHelper(Aside(InstrumentationRegistry.getInstrumentation().targetContext))
    @Suppress("UNCHECKED_CAST")
    private val muted = AccountSync::class.java.getDeclaredField("muted").apply { isAccessible = true }.get(AccountSync) as ThreadLocal<Boolean>
    private var pending = 0

    @Before fun quiet() { muted.set(true); pending = AccountSync.pendingCount }
    @After fun clean() { db.getAllPlaylists().forEach { db.deletePlaylist(it.id) }; db.close(); muted.set(false); assertEquals("nada para la cuenta", pending, AccountSync.pendingCount) }

    @Test fun quitarYDeshacer() {
        val lib = LibraryState(db)
        val songs = ('a'..'j').map { Song("prueba_$it", "$it", "Prueba", "") }
        val id = lib.importPlaylist("Varias", songs)
        fun now() = lib.songsOf(id).joinToString("") { it.title }
        val undo = lib.removeManyFromPlaylist(id, setOf(0, 4, 5, 9).map { songs[it].id }.toSet())
        assertEquals("bcdghi", now())
        lib.addToPlaylist(id, Song("prueba_z", "z", "Prueba", ""))
        undo()
        assertEquals("abcdefghijz".toSet(), now().toSet())
        assertEquals("abcdefgh", now().take(8))
    }

    @Test fun anadirYDeshacer() {
        val lib = LibraryState(db)
        val songs = ('a'..'d').map { Song("prueba_$it", "$it", "Prueba", "") }
        val id = lib.importPlaylist("Varias", songs.take(2))
        val (n, undo) = lib.addUndoable(id, songs)
        assertEquals(2, n); assertEquals(4, lib.songsOf(id).size)
        undo!!()
        assertEquals("ab", lib.songsOf(id).joinToString("") { it.title })
        assertEquals(0 to null, lib.addUndoable(id, songs.take(1)))
        // Importarla otra vez es la misma, no otra
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(id, lib.alreadyImported(c, "Varias", songs)?.id)
        assertEquals(null, lib.alreadyImported(c, "Varias", songs.drop(2)))
    }

    @Test fun meGustaDeVarias() {
        val lib = LibraryState(db)
        val songs = ('a'..'d').map { Song("prueba_$it", "$it", "Prueba", "") }
        assertEquals(4, lib.likeAll(songs)); assertEquals(0, lib.likeAll(songs))
        lib.unlikeAll(songs.take(3))
        assertEquals(listOf("d"), lib.liked.map { it.title })
        lib.unlikeAll(songs)
    }
}
