package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpURLConnection
import java.net.URL

/** La versión de prueba solo le sale a quien está en la lista. Contra wrangler dev (adb reverse tcp:8799) y con -e admin <clave>; en un usuario aparte. */
@RunWith(AndroidJUnit4::class)
class PruebaTest {
    private val args = InstrumentationRegistry.getArguments()
    private fun set(o: JSONObject): Int = (URL(BuildConfig.REL_URL + "/admin/beta").openConnection() as HttpURLConnection).run {
        requestMethod = "POST"; doOutput = true; setRequestProperty("Authorization", "Bearer " + args.getString("admin")); setRequestProperty("Content-Type", "application/json")
        outputStream.use { it.write(o.toString().toByteArray()) }; responseCode
    }

    @Test fun soloLaLista() {
        assumeTrue(BuildConfig.REL_URL.startsWith("http://127.0.0.1") && args.getString("admin") != null)
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        runBlocking {
            assertTrue(Updater.rank(37, 1) < Updater.rank(37, 2) && Updater.rank(37, 2) < Updater.rank(37, 0) && Updater.rank(36, 0) < Updater.rank(37, 1))
            assertNull(CloudAccount.email); assertNull(CloudAccount.trialPath())
            val mail = "movil${System.currentTimeMillis()}@prueba.local"
            CloudAccount.register(c, mail, "prueba-local-1")
            Updater.checkNow(c, true); assertNull("sin estar en la lista", Updater.ready); assertNull(CloudAccount.trialPath())
            assertEquals(200, set(JSONObject().put("email", mail).put("windows", true))); assertNull("solo PC", CloudAccount.trialPath())
            assertEquals(200, set(JSONObject().put("email", mail).put("android", true)))
            Updater.checkNow(c, true)
            assertEquals("3.16 prueba 1", Updater.ready); assertTrue(Updater.notes.isNotBlank())
            println("LISTA " + Updater.ready + " · " + Updater.status)
            CloudAccount.deleteAccount(c, "prueba-local-1")
        }
    }
}
