package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.CleanDownloads
import com.example.mussicbrave.playback.DownloadFiles
import com.example.mussicbrave.playback.OfflineDownloads
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** «Quitar solas las que no escuchas» en el móvil. Solo borra el episodio que se le pasa en «episodio», bajado para probar. */
@RunWith(AndroidJUnit4::class)
class LimpiarTest {
    private val c = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun limpia() {
        OfflineDownloads.init(c)
        val now = System.currentTimeMillis()
        val all = OfflineDownloads.downloaded.value; val files = DownloadFiles.info(c)
        println("LIMPIAR ${all.size} descargas, ${files.size} archivos: " + files.map { (id, f) -> "$id ${f.bytes / 1024} KB, hace ${(now - f.saved) / 3_600_000} h" })
        assertTrue(all.isNotEmpty() && all.keys.filter { !Podcasts.isEpisode(it) }.all { id -> files[id]?.let { it.bytes > 50_000 && it.saved in 1_600_000_000_000..now + 60_000 } == true })
        // Lo que ha sonado, sin fechas raras
        val heard = PlaylistDatabaseHelper(c).lastHeard()
        println("LIMPIAR oídas: ${heard.size}"); assertTrue(heard.isNotEmpty() && heard.values.all { it in 1_500_000_000_000..now + 60_000 })
        println("LIMPIAR a 1 mes se irían: " + foundLabel(CleanDownloads.look(c, 1)))
        assertTrue(CleanDownloads.look(c, 0).songs.isEmpty())
        // Con todo reciente, la pasada diaria no quita nada
        val before = CleanDownloads.months(c)
        CleanDownloads.change(c, 12); c.getSharedPreferences("downloads", 0).edit().remove("clean_at").commit()
        val old = CleanDownloads.look(c, 12).songs.size
        if (old == 0) { CleanDownloads.run(c); assertEquals(all.keys, OfflineDownloads.downloaded.value.keys) }
        CleanDownloads.change(c, before)
        // Y al limpiar, se va el archivo y nada más
        val id = InstrumentationRegistry.getArguments().getString("episodio") ?: return
        val liked = PlaylistDatabaseHelper(c).getLikedSongs().size; val e = all.getValue(id)
        assertTrue(Podcasts.isEpisode(id) && OfflineDownloads.music.none { it.id == id })
        // Los episodios no se copian a la carpeta de música: están enteros en la copia de la app
        val cache = com.example.mussicbrave.playback.AudioCache.downloads(c); val size = cache.getCachedBytes(id, 0, Long.MAX_VALUE)
        assertTrue(id !in files && size > 1_000_000 && Podcasts.kept.getValue(id).on in now - 86_400_000..now)
        CleanDownloads.clean(c, OldDownloads.Found(listOf(e), size))
        Thread.sleep(1500); assertTrue(cache.getCachedBytes(id, 0, Long.MAX_VALUE) <= 0)
        assertFalse(id in OfflineDownloads.downloaded.value); assertFalse(id in Podcasts.kept); assertNull(DownloadFiles.info(c)[id])
        assertEquals(all.keys - id, OfflineDownloads.downloaded.value.keys); assertEquals(liked, PlaylistDatabaseHelper(c).getLikedSongs().size)
        println("LIMPIAR quitado: ${CleanDownloads.last(c)}")
        c.getSharedPreferences("downloads", 0).edit().remove("clean_count").remove("clean_bytes").commit()
    }
}
