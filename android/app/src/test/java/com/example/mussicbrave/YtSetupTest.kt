package com.example.mussicbrave

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** Los datos de YouTube que llegan del servidor, y lo que se cuenta cuando no suena nada. */
class YtSetupTest {
    private val quick = JSONObject().put("name", "VISIONOS").put("number", "101").put("version", "2.00").put("ua", "Mozilla/5.0 (X)")
        .put("make", "Apple").put("model", "R").put("os", "visionOS").put("osVersion", "27.0")
    private fun file(at: Long = 200, kind: String = "youtube", q: JSONObject = quick) =
        JSONObject().put("kind", kind).put("at", at).put("quick", q).put("music", "1.2").toString()
    private val signed: (String) -> JSONObject? = { JSONObject(it) }

    @Test fun valen() {
        val s = YtSetup.read(file(), signed, 100)!!
        assertEquals("2.00", s.quick.client().getString("clientVersion")); assertEquals("1.2", s.music)
    }

    @Test fun noValen() {
        assertNull("sin firma", YtSetup.read(file(), { null }, 100))
        assertNull("más viejos", YtSetup.read(file(at = 100), signed, 100))
        assertNull("de otra cosa", YtSetup.read(file(kind = "version"), signed, 100))
        assertNull("incompletos", YtSetup.read(file(q = JSONObject(quick.toString()).apply { remove("model") }), signed, 100))
        assertNull("con saltos de línea", YtSetup.read(file(q = JSONObject(quick.toString()).put("ua", "a\nX: b")), signed, 100))
        assertNull("basura", YtSetup.read("<html>", signed, 100))
    }

    @Test fun losDeSerieSonLosDeSiempre() {
        assertEquals("1.02", YtSetup.quick.version); assertEquals("101", YtSetup.quick.number); assertEquals("1.20241023.01.00", YtSetup.music)
    }

    @Test fun elAvisoNoDiceQueCancionEs() {
        val e = IOException("No se ha podido obtener el audio de dQw4w9WgXcQ", IOException("LOGIN_REQUIRED Inicia sesión para ver Mi Canción Secreta"))
        val (title, text) = CrashReport.silence(e)
        assertEquals("No suenan las canciones: LOGIN_REQUIRED", title)
        assertFalse("dQw4w9WgXcQ" in text); assertFalse("Secreta" in text)
        assertEquals("No suenan las canciones: HTTP 403", CrashReport.silence(IOException("HTTP 403 en player")).first)
    }
}
