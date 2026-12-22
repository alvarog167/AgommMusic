import com.agomm.music.*
import kotlinx.coroutines.*

/** Qué vídeo se elige y cuánto tarda (la segunda vez, ya con todo a punto). Uso: VideoFindKt <videoId>... */
fun main(a: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base)
    for (id in a) {
        val t = System.currentTimeMillis()
        val v = VideoStreams.find(id).await()
        println("$id -> ${v?.id ?: if (VideoStreams.hasNone(id)) "NO TIENE" else "FALLO"} ${v?.seconds?.toInt()} s, ${System.currentTimeMillis() - t} ms")
    }
    System.exit(0)
}
