package com.example.mussicbrave

import android.content.Context
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLConnection
import java.net.URLStreamHandler

/** «Borrar toda la biblioteca» con un servidor de mentira y una biblioteca aparte: la de verdad no se toca. */
@RunWith(AndroidJUnit4::class)
class BorrarTest {
    /** La misma app, con su base de datos y sus ajustes en otro sitio. */
    private class Aside(c: Context) : ContextWrapper(c) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences("prueba_$name", mode)
        override fun getDatabasePath(name: String) = super.getDatabasePath("prueba_$name")
        override fun openOrCreateDatabase(name: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?) = super.openOrCreateDatabase("prueba_$name", mode, f)
        override fun openOrCreateDatabase(name: String, mode: Int, f: android.database.sqlite.SQLiteDatabase.CursorFactory?, h: android.database.DatabaseErrorHandler?) = super.openOrCreateDatabase("prueba_$name", mode, f, h)
    }

    companion object {
        /** Lo que contesta el servidor a cada petición; nulo = sin conexión. */
        @Volatile var answer: ((JSONObject) -> JSONObject?)? = null
        private val once by lazy {
            URL.setURLStreamHandlerFactory { p ->
                if (p != "https") null else object : URLStreamHandler() {
                    override fun openConnection(u: URL): URLConnection = object : HttpURLConnection(u) {
                        val sent = ByteArrayOutputStream()
                        val back by lazy { (answer ?: throw IOException("sin red"))(JSONObject(sent.toString().ifBlank { "{}" })) ?: throw IOException("sin red") }
                        override fun connect() {}
                        override fun disconnect() {}
                        override fun usingProxy() = false
                        override fun getOutputStream() = sent
                        override fun getResponseCode(): Int { back; return 200 }
                        override fun getInputStream() = ByteArrayInputStream(back.toString().toByteArray())
                    }
                }
            }
        }
    }

    private val c = Aside(InstrumentationRegistry.getInstrumentation().targetContext)
    private val db = PlaylistDatabaseHelper(c)
    private val full = JSONObject("""{"playlists":[{"id":"pl01","name":"Mia","songs":[{"id":"cancion1","t":"Uno","a":"A","th":"https://i/x.jpg"}]}],"liked":[{"id":"cancion1","t":"Uno","a":"A","th":"https://i/x.jpg"}],"followed":[{"id":"UC1","name":"X","avatar":""}],"history":[]}""")
    private val empty = JSONObject("""{"playlists":[],"liked":[],"followed":[],"history":[]}""")
    private fun reply(snap: JSONObject?) = JSONObject().put("seq", 5).put("pseq", 0).apply { if (snap != null) put("snapshot", JSONObject(snap.toString())) }
    private fun hasClear(o: JSONObject) = o.optJSONArray("ops")?.let { a -> (0 until a.length()).any { a.getJSONObject(it).optString("type") == "clear" } } == true
    private fun left() = Triple(db.getAllPlaylists().size, db.getLikedSongs().size, c.getSharedPreferences("followed_artists", 0).getString("artists", "[]")!!.let { org.json.JSONArray(it).length() })

    private fun start() { assumeTrue("hace falta la cuenta de prueba", CloudAccount.email != null)
        // Al borrarlo todo se van también los pódcasts y las carpetas, y esos sí son los de verdad
        assumeTrue("hay pódcasts o carpetas de verdad", Podcasts.followed.isEmpty() && Podcasts.started.isEmpty() && Folders.all.isEmpty()); once; answer = { reply(full) }; runBlocking { AccountSync.sync(c) }; assertEquals(Triple(1, 1, 1), left()) }

    @After fun clean() { answer = null; db.close(); listOf("account_sync", "followed_artists").forEach { c.getSharedPreferences(it, 0).edit().clear().commit() } }

    @Test fun borra() { start(); answer = { reply(if (hasClear(it)) empty else null) }; assertNull(runBlocking { AccountSync.clearLibrary(c) }); assertEquals(Triple(0, 0, 0), left()) }

    @Test fun sinConexionNoSeTocaNada() { start(); answer = { null }; assertNotNull(runBlocking { AccountSync.clearLibrary(c) }); assertEquals(Triple(1, 1, 1), left()); assertEquals(0, AccountSync.pendingCount) }

    @Test fun seCortaAlBorrar() { start(); answer = { if (hasClear(it)) null else reply(null) }; assertNotNull(runBlocking { AccountSync.clearLibrary(c) }); assertEquals(Triple(1, 1, 1), left()); assertEquals("el borrado no se queda pendiente", 0, AccountSync.pendingCount) }

    @Test fun servidorQueNoSabeBorrar() { start(); answer = { reply(if (it.optBoolean("full")) full else null) }; assertNotNull(runBlocking { AccountSync.clearLibrary(c) }); assertEquals(Triple(1, 1, 1), left()) }
}
