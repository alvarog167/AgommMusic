import com.agomm.music.Song
import com.agomm.music.YearRecap
import com.agomm.music.ui.ShareArt
import com.agomm.music.ui.ShareImages
import kotlinx.coroutines.runBlocking
import java.io.File

/** Dibuja las imágenes de compartir y las de los enlaces de Jam y Blend: ShareLookKt <carpeta> */
fun main(args: Array<String>) = runBlocking {
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    val songs = listOf(s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee"), s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), s("fJ9rUzIMcZQ", "Bohemian Rhapsody (Official Video Remastered)", "Queen"),
        s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson, Bruno Mars"), s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), s("fJ9rUzIMcZQ", "Don't Stop Me Now", "Queen"))
    val out = File(args[0]).apply { mkdirs() }
    fun save(n: String, b: ByteArray?) = File(out, n).writeBytes(b ?: error("no ha salido $n"))
    save("cancion.png", ShareImages.png(ShareImages.song(songs[1])!!))
    save("playlist.png", ShareImages.png(ShareImages.playlist("Verano en la playa con los de siempre", songs)!!))
    save("previa.jpg", ShareImages.preview("Verano en la playa", songs))
    save("letra.png", ShareImages.png(ShareImages.art(songs[2].thumbnailUrl).lyrics("Canción de prueba", "Artista de prueba", listOf("Primera línea de la letra", "y otra un poco más larga que la primera", "Aquí va la tercera"), emptyList())))
    val year = YearRecap(2026, 34567, 9000, 800, 210, listOf(Triple("Queen", 900L, songs[2].thumbnailUrl), Triple("Ed Sheeran", 700L, songs[1].thumbnailUrl), Triple("Luis Fonsi", 600L, songs[0].thumbnailUrl), Triple("Bruno Mars", 500L, songs[3].thumbnailUrl), Triple("Rick Astley", 400L, songs[4].thumbnailUrl)),
        songs.take(5).map { it to 40 }, List(12) { 10L }, List(24) { 10L }, null, 0, null, emptyMap(), songs)
    save("anio.png", ShareImages.png(ShareImages.year(year)!!))
    val logoOnly = { cover: String -> runBlocking { ShareImages.art(cover) } }
    save("jam.jpg", ShareImages.jpeg(logoOnly(songs[4].thumbnailUrl).wide("Únete a mi Jam", "Añade canciones y vota la siguiente", emptyList())))
    save("blend.jpg", ShareImages.jpeg(logoOnly(songs[3].thumbnailUrl).wide("Hagamos un Blend", "Nuestros gustos en una sola playlist", emptyList())))
    System.exit(0)
}
