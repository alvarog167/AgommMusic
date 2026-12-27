package com.example.mussicbrave

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.mussicbrave.playback.OfflineDownloads
import com.example.mussicbrave.playback.VoiceFinder
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Lo que se pide hablando se encuentra: en la biblioteca y fuera (solo emulador, con internet). Lo que sale va al registro. */
@RunWith(AndroidJUnit4::class)
class VozBuscaTest {
    @Test
    fun loEncuentra() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        YouTubeMusic.init(context); OfflineDownloads.init(context)
        Podcasts.init(java.io.File(context.cacheDir, "voz-podcasts.json"))
        val db = PlaylistDatabaseHelper(context); val finder = VoiceFinder(context, db)
        var bad = 0
        suspend fun ask(said: List<String>, what: String, ok: (VoiceFinder.Found) -> Boolean) {
            val t = System.currentTimeMillis(); val f = finder.find(said); val good = f != null && ok(f)
            if (!good) bad++
            android.util.Log.e("VozBusca", "${if (good) "ok " else "MAL"} «${said[0]}» → ${f?.name} (${f?.songs?.size}) ${f?.songs?.take(3)?.joinToString { it.title + " - " + it.artist }} · ${System.currentTimeMillis() - t} ms · $what")
        }
        val mine = db.getAllPlaylists().filter { it.songsCount > 0 }
        val likes = db.getLikedSongs()
        if (likes.isNotEmpty()) ask(listOf("Pon música de la playlist de me gustas"), "tus me gusta") { it.songs.size == likes.size }
        mine.take(3).forEach { p ->
            ask(listOf("Pon la playlist ${p.name}"), "la tuya") { it.name == p.name && it.songs.size == p.songsCount }
            ask(listOf(p.name.lowercase()), "la tuya, a secas") { it.name == p.name }
        }
        mine.firstOrNull { it.name == "Tecno Gym" }?.let { p ->
            ask(listOf("pon tecno gim"), "mal escrita") { it.name == p.name }
            ask(listOf("pon técnico gym", "pon tecno gym"), "a la segunda") { it.name == p.name }
            ask(listOf("pon la Playlist techno", "pon la Playlist techno gym", "pon la Playlist techno-jim"), "casi igual, a la segunda") { it.name == p.name }
            ask(listOf("pon techno", "pon techno gym"), "casi igual, a secas") { it.name == p.name }
            ask(listOf("pon mi playlist tecno gym en aleatorio"), "mezclada") { it.name == p.name && it.mixed }
        }
        ask(listOf("Pon Columbia de Quevedo"), "una canción") { it.songs[0].title.startsWith("Columbia") && "Quevedo" in it.songs[0].artist }
        ask(listOf("Pon a Quevedo"), "un artista") { it.songs.size > 5 && it.songs.count { s -> "Quevedo" in s.artist } > it.songs.size / 2 }
        ask(listOf("música de La Oreja de Van Gogh"), "un artista con artículo") { it.songs.size > 5 && it.songs.all { s -> "Oreja" in s.artist } }
        ask(listOf("pon el disco Un verano sin ti de Bad Bunny"), "un disco") { it.name.equals("Un Verano Sin Ti", true) && it.songs.size > 15 }
        ask(listOf("pon el álbum Motomami"), "un disco a secas") { it.name.startsWith("MOTOMAMI", true) && it.songs.size > 10 }
        ask(listOf("pon el último disco de Rosalía"), "su último disco") { it.songs.size > 5 && it.songs.any { s -> "ROSAL" in s.artist.uppercase() } }
        ask(listOf("pon lo último de Aitana"), "lo último") { it.songs.any { s -> "Aitana" in s.artist } }
        ask(listOf("música para estudiar"), "un momento") { it.songs.size > 5 }
        ask(listOf("algo de rock"), "un estilo") { it.songs.size > 5 }
        ask(listOf("pon la playlist reggaeton viejo"), "una de otra gente") { it.songs.size > 10 }
        ask(listOf("pon el pódcast La Ruina"), "un pódcast") { it.inOrder && it.name.contains("Ruina", true) }
        java.io.File(context.cacheDir, "voz-podcasts.json").delete()
        assertTrue("$bad mal", bad == 0)
    }
}
