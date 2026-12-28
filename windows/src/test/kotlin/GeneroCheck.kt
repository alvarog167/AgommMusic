import com.agomm.music.YouTubeMusic
import kotlinx.coroutines.runBlocking

/** Qué lista sale en cada género. */
object GeneroCheck {
    @JvmStatic fun main(a: Array<String>) = runBlocking {
        for (q in a.joinToString(" ").split("|")) {
            val t = System.currentTimeMillis(); val m = YouTubeMusic.mix(q.trim())
            println("$q  →  ${m?.first} · ${m?.second?.size} · ${m?.second?.take(3)?.joinToString { it.title.take(22) + " / " + it.artist.take(16) }} (${System.currentTimeMillis() - t} ms)")
        }
    }
}
