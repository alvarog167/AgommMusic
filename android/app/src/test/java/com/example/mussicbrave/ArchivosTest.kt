package com.example.mussicbrave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArchivosTest {
    @Test fun quienCantaCuandoElArchivoNoLoDice() {
        assertEquals("Con Altura" to "Rosalía", LocalMusic.names("03 - Rosalía - Con Altura", "<unknown>"))
        assertEquals("T.N.T." to "AC/DC", LocalMusic.names("AC/DC - T.N.T.", ""))
        assertEquals("grabacion casa" to "Artista desconocido", LocalMusic.names("grabacion_casa", "<unknown>"))
        assertEquals("Uno - Dos" to "Quien sea", LocalMusic.names("Uno - Dos", " Quien sea ")) // si lo dice, se respeta
        assertEquals("7 rings" to "Artista desconocido", LocalMusic.names("7 rings", ""))
        assertEquals("Algo -" to "Artista desconocido", LocalMusic.names("Algo - ", ""))
    }
    @Test fun seDistinguenDeLasDemas() { assertTrue(LocalMusic.isOne("local-12")); assertFalse(LocalMusic.isOne("dQw4w9WgXcQ")); assertFalse(LocalMusic.isOne(null)) }
}
