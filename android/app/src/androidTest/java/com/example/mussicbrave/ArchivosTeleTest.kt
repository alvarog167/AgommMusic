package com.example.mussicbrave

import android.content.Context
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

/** Un archivo del móvil enviado a la tele: el servidor lo da entero y a trozos, y solo a quien sabe la dirección. */
class ArchivosTeleTest {
    @Test fun loSirve() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext; val song = LocalMusic.load(c).firstOrNull { it.title == "Con Altura" }; assumeTrue(song != null); val id = song!!.id
        val k = Class.forName("com.example.mussicbrave.playback.AudioServer"); val s = k.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }.newInstance(c)
        fun call(name: String, vararg a: Any) = k.methods.first { it.name == name }.apply { isAccessible = true }.invoke(s, *a)
        val base = "http://127.0.0.1:${call("getPort")}"; val real = c.contentResolver.openInputStream(LocalMusic.uri(id)!!)!!.use { it.readBytes() }
        fun get(path: String, range: String? = null) = (URL(base + path).openConnection() as HttpURLConnection).apply { range?.let { setRequestProperty("Range", it) } }
        val all = get(call("path", id) as String); assertEquals(200, all.responseCode); assertArrayEquals(real, all.inputStream.readBytes()); Log.e("ArchivosTeleTest", "${all.contentType} ${real.size}")
        val part = get(call("path", id) as String, "bytes=1000-1999"); assertEquals(206, part.responseCode); assertArrayEquals(real.copyOfRange(1000, 2000), part.inputStream.readBytes())
        assertEquals(404, get("/otra/$id").responseCode); call("close")
    }
}
