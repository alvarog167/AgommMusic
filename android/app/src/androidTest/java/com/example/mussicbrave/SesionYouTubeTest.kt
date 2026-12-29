package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith

/** Vincular (con una sesión de mentira) y desvincular YouTube Music. Con «-e deja 1» se queda vinculada, para mirar el botón en Ajustes. */
@RunWith(AndroidJUnit4::class)
class SesionYouTubeTest {
    @Test fun seDesvincula() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val store = YtMusicStore(c)
        YtMusicAccount.open(store)
        assumeFalse("Hay una sesión de verdad: no se toca", YtMusicAccount.isSignedIn)
        assertTrue(YtMusicAccount.start("SID=a; SAPISID=de-mentira; __Secure-3PAPISID=de-mentira"))
        assertTrue(YtMusicAccount.isSignedIn); assertTrue("de-mentira" in store.read()!!)
        if (InstrumentationRegistry.getArguments().getString("deja") == "1") return Thread.sleep(1000) // que llegue al disco
        YtMusicAccount.forget()
        assertFalse(YtMusicAccount.isSignedIn); assertNull(store.read())
    }
}
