package com.example.mussicbrave

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** La sesión de Spotify se guarda cifrada, y la que había sin cifrar se cifra sola. Con unos ajustes de prueba, no los de verdad. */
@RunWith(AndroidJUnit4::class)
class SesionSpotifyTest {
    private val prefs = InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("prueba_spotify", Context.MODE_PRIVATE)

    @Test fun seCifra() {
        prefs.edit().clear().putString("sp_dc", "la-de-antes").commit()
        assertTrue(SpotifyAccount.kept(prefs))
        assertEquals("la-de-antes", SpotifyAccount.read(prefs))
        assertNull(prefs.getString("sp_dc", null))
        assertFalse(prefs.all.values.any { "la-de-antes" in it.toString() })
        assertEquals("la-de-antes", SpotifyAccount.read(prefs)); assertTrue(SpotifyAccount.kept(prefs))
        SpotifyAccount.write(prefs, "la-nueva"); assertEquals("la-nueva", SpotifyAccount.read(prefs))
        SpotifyAccount.write(prefs, null); assertFalse(SpotifyAccount.kept(prefs)); assertNull(SpotifyAccount.read(prefs))
        // La de otro móvil no se puede abrir: como si no hubiera
        prefs.edit().putString("session", "A".repeat(40)).commit(); assertNull(SpotifyAccount.read(prefs))
        prefs.edit().clear().commit()
    }
}
