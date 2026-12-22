package com.example.mussicbrave

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.mussicbrave.playback.SongSound
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

/** La letra que sale en el móvil y cuánto la mueve la voz, para comparar con el PC (necesita internet; solo emulador). */
@RunWith(AndroidJUnit4::class)
class LetraTest {
    @Test
    fun letra() = runBlocking {
        for ((id, title, artist) in listOf(
            Triple("BBUrPlgHWMo", "Sensualidad (con Mambo Kingz y DJ Luian)", "Hear This Music, Bad Bunny, Prince Royce, J Balvin"),
            Triple("p_sf9DFRgBE", "Columbia", "Quevedo")
        )) {
            val t = System.currentTimeMillis()
            val voice = SongSound.voice(id)
            val heard = System.currentTimeMillis() - t
            val raw = LyricsRepository.lyricsFor(Song(id, title, artist, ""), (voice?.get(0)?.size ?: 0) / 100f)
            val t2 = System.currentTimeMillis(); val fit = raw?.let { LyricsRepository.fit(Song(id, title, artist, ""), it) { voice } }
            Log.e("LetraTest", "$title: voz ${voice?.get(0)?.size} en $heard ms · palabras=${raw?.byWord} frases=${raw?.synced?.size} · elegida en ${System.currentTimeMillis() - t2} ms · movida ${fit?.synced?.firstOrNull()?.timeMs?.minus(raw.synced[0].timeMs)} · " +
                fit?.synced?.filter { it.text.isNotBlank() }?.drop(8)?.take(2)?.joinToString { "${it.timeMs} ${it.text.take(20)}" })
        }
    }
}
