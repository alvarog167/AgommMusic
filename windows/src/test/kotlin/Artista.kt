import com.agomm.music.*
import kotlinx.coroutines.*

/** Buscar un artista por su nombre, como hacen los enlaces de las canciones. args: "nombre;nombre…" */
fun main(args: Array<String>) = runBlocking {
    YouTubeMusic.init(AppDirs.base)
    println("Main = ${Dispatchers.Main} (${Dispatchers.Main.javaClass.name})")
    val ran = withTimeoutOrNull(3000) { withContext(Dispatchers.Main) { Thread.currentThread().name } }; println("se ejecuta en: $ran")
    for (n in args[0].split(';')) println("$n -> ${YouTubeMusic.searchArtists(n).take(3).map { it.name + " " + it.channelId }}")
    println("canciones: " + YouTubeMusic.searchSongs("prueba ${System.currentTimeMillis() % 1000} rock", 3).take(2).map { it.song.title })
    println("discos: " + YouTubeMusic.searchAlbums(args[0].split(';')[0] + " " + System.currentTimeMillis() % 10).take(2).map { it.title })
    Runtime.getRuntime().halt(0)
}
