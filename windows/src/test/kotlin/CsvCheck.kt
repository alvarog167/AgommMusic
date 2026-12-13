import com.agomm.music.PlaylistImportResult
import com.agomm.music.SpotifyImporter
import kotlinx.coroutines.runBlocking
import java.io.File

/** Prueba: importar un CSV de Exportify. Uso: CsvCheckKt <archivo.csv> */
fun main(args: Array<String>) = runBlocking {
    val f = File(args[0])
    when (val r = SpotifyImporter.importCsv(f.readText(), f.name) { _, _, _ -> }) {
        is PlaylistImportResult.Success -> { println("OK «${r.title}» ${r.songs.size} canciones · nota: ${r.note}"); r.songs.forEach { println(" - ${it.title} · ${it.artist}") } }
        is PlaylistImportResult.Failure -> println("FALLO: ${r.message}")
    }
}
