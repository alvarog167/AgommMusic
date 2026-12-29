import com.agomm.music.*
import kotlinx.coroutines.runBlocking

/** Una playlist guardada en un archivo vuelve igual: comas, comillas, saltos, fórmulas y portadas raras. */
fun main() = runBlocking {
    var bad = 0
    fun ok(c: Boolean, m: String) { println((if (c) "OK   " else "MAL  ") + m); if (!c) bad++ }
    val img = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
    val songs = listOf(
        Song("dQw4w9WgXcQ", "Never, \"Gonna\" Give\nYou Up", "Rick Astley", img), Song("aaaaaaaaaa1", "=1+1", "@algo", img.replace("dQw4w9WgXcQ", "aaaaaaaaaa1")),
        Song("bbbbbbbbb-_", "Canción ñandú 🎵", "Uno, Dos", img.replace("dQw4w9WgXcQ", "bbbbbbbbb-_"))
    )
    val text = ListFile.csv(songs); ok(text.startsWith("\uFEFF"), "con acentos para Excel"); ok("\" =1+1\"" in text && "\" @algo\"" in text, "una fórmula se queda en texto")
    val back = SpotifyImporter.importCsv(text, ListFile.name("Mi: lista / rara?"), { _, _, _ -> })
    ok(back is PlaylistImportResult.Success && back.songs == songs, "vuelven las mismas, sin internet"); ok((back as? PlaylistImportResult.Success)?.title == "Mi lista rara", "y el nombre: ${(back as? PlaylistImportResult.Success)?.title}")
    val evil = SpotifyImporter.importCsv(text.replace(img, "http://malo.example/x.png"), "x.csv", { _, _, _ -> })
    ok(evil is PlaylistImportResult.Success && evil.songs[0].thumbnailUrl == img, "una portada de fuera no se carga")
    ok(ListFile.name("..") == "playlist.csv" && ListFile.name("a/b\\c") == "a b c.csv", "nombres que no valen")
    println(if (bad == 0) "TODO BIEN" else "MAL $bad"); Runtime.getRuntime().halt(0)
}
