import com.agomm.music.*
import kotlinx.coroutines.runBlocking

/** «Otras versiones» de verdad: qué sale para varias canciones conocidas. */
fun main() {
    YouTubeMusic.init(AppDirs.base)
    listOf("Take On Me" to "a-ha", "Hello" to "Adele", "Bohemian Rhapsody" to "Queen", "La Flaca" to "Jarabe de Palo", "Despacito" to "Luis Fonsi").forEach { (t, a) ->
        val start = System.currentTimeMillis(); val f = runBlocking { YouTubeMusic.versions(Song("x$t", t, a, "")) }
        println("== $t: ${f.line()} (${System.currentTimeMillis() - start} ms)"); f.all.groupBy { it.first }.forEach { (k, l) -> println("   $k: " + l.joinToString(" | ") { it.second.title + " - " + it.second.artist }) }
    }
    println("RAW " + runBlocking { YouTubeMusic.searchSongs("Bohemian Rhapsody Queen live", 20) }.joinToString(" | ") { it.song.title + " - " + it.song.artist })
    Runtime.getRuntime().halt(0)
}
