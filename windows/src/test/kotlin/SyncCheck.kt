import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import java.io.File

/** Encaja la letra de varias canciones en sus videoclips y da los tiempos. Uso: SyncCheckKt <carpeta> */
fun main(a: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base)
    val extra = listOf("ESKELETO" to "SAIKO", "Monaco" to "Bad Bunny", "Playa del Inglés" to "Quevedo", "Potra Salvaje" to "Isabel Aaiún", "Thriller" to "Michael Jackson").mapNotNull { (t, a) -> YouTubeMusic.searchSongs("$t $a", 3).firstOrNull()?.let { Triple(it.song.id, it.song.title, it.song.artist) } }
    for ((id, title, artist) in extra + listOf(Triple("p_sf9DFRgBE", "Columbia", "Quevedo"), Triple("QguqESND8pk", "Como Camarón", "Estopa"), Triple("d-4hcL6S57s", "Caminando por la vida", "Melendi"))) {
        val v = VideoStreams.find(id).await() ?: run { println("$title: sin vídeo"); null } ?: continue
        println("$title: ${v.id} forma ${v.aspect} propio=${v.ownAudio}"); if (!v.ownAudio) continue
        listOf(id, v.id).forEach { x -> File(AppDirs.audio, "$x.m4a").let { f -> if (!f.exists()) AudioFetcher.downloadParallel(VideoStreams.audioUrl(x)!!, f) } }
        val song = File(AppDirs.audio, "$id.m4a"); val clip = File(AppDirs.audio, "${v.id}.m4a")
        if (!song.exists() || !clip.exists()) { println("$title: faltan audios ${song.exists()} ${clip.exists()}"); continue }
        val lyrics = LyricsRepository.lyricsFor(Song(id, title, artist, ""), v.songSeconds.toFloat())
        val t = System.nanoTime(); val fa = AudioSync.features(song); val fb = AudioSync.features(clip); val t2 = System.nanoTime()
        val o = if (fa != null && fb != null) AudioSync.offsets(fa, fb) else null
        println("  medidas ${fa?.get(0)?.size} ${fb?.get(0)?.size}  ${fa?.map { it.average() }}")
        println("$title canción ${v.songSeconds} s, videoclip ${v.seconds.toInt()} s: leer ${(t2 - t) / 1_000_000} ms, encajar ${(System.nanoTime() - t2) / 1_000_000} ms, letra ${lyrics?.synced?.size}, ${if (o == null) "NO encaja" else "encaja"}")
    }
    Runtime.getRuntime().halt(0)
}
