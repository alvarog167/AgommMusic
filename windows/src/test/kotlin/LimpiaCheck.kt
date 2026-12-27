import androidx.compose.foundation.layout.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.Density
import com.agomm.music.*
import com.agomm.music.ui.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.prefs.Preferences
import javax.swing.SwingUtilities.invokeAndWait

/** «Limpiar la biblioteca» con YouTube de verdad y una biblioteca aparte (ver ClipAudio.kt). */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean) { println((if (yes) "ok   " else "MAL  ") + name); if (!yes) bad++ }
    YouTubeMusic.init(AppDirs.base)
    val real = runBlocking { listOf("bad bunny", "quevedo", "rosalia", "estopa", "queen", "melendi", "aitana", "saiko", "coldplay", "the weeknd", "dua lipa", "shakira").flatMap { YouTubeMusic.searchSongs(it, 20).map { t -> t.song } } }.distinctBy { it.id }
    val dead = Song("4WgT9gy4zQA", "Tarot (Official Video)", "Bad Bunny", ""); val lost = Song("AAAAAAAAAAA", "Zzqx no existe", "Nadie Zzqx", "")
    val normal = Song("jNQXAC9IVRw", "Me at the zoo", "jawed", "") // suena, aunque YouTube Music lo dé por bloqueado
    val twin = real[2].copy(id = "9bZkp7q19f0", title = real[2].title + " (Official Audio)")
    // Los cambios, desde el hilo de la pantalla, como en la app
    var id = 0L
    invokeAndWait { id = LibraryStore.createPlaylist("Prueba"); LibraryStore.addManyToPlaylist(id, real.take(40) + dead + real.drop(40) + lost + normal + twin); LibraryStore.toggleLike(dead) }
    val shelves = LibraryStore.playlists.map { LibraryCleaner.Shelf(it.id, it.name, it.songs) } + LibraryCleaner.Shelf(null, "Me gusta", LibraryStore.liked)
    val t = System.currentTimeMillis()
    val r = runBlocking { LibraryCleaner.look(shelves, { false }, LibraryStore::isLiked, { q -> YouTubeMusic.searchSongs(q, 6).map { it.song } }) { _, _ -> } }
    println("${LibraryStore.playlists[0].songs.size} canciones en ${System.currentTimeMillis() - t} ms; sin mirar ${r.unchecked}; repetidas: ${r.repeated.map { it.extra.title }}")
    ok("encuentra las dos caídas y ninguna más", r.gone.map { it.song.id }.toSet() == setOf(dead.id, lost.id))
    ok("le busca otra a la que tiene", r.gone.first { it.song.id == dead.id }.other?.title == "Tarot" && r.gone.first { it.song.id == lost.id }.other == null)
    ok("encuentra la repetida", r.repeated.any { it.extra.id == twin.id && it.kept.id == real[2].id })
    val before = LibraryStore.playlists[0].songs.size
    invokeAndWait { LibraryStore.clean(r.repeated, r.gone.filter { it.other != null }) }
    val after = LibraryStore.playlists[0].songs; val other = r.gone.first { it.other != null }.other!!
    ok("la cambia en su sitio", other.id in real.map { it.id } || after.indexOfFirst { it.id == other.id } in 30..40)
    ok("y en Me gusta", LibraryStore.liked.map { it.id } == listOf(other.id))
    ok("quita solo lo repetido", after.size == before - r.repeated.size - (if (other.id in real.map { it.id }) 1 else 0) && after.any { it.id == lost.id } && after.none { it.id == twin.id || it.id == dead.id })
    val order = LibraryStore.playlists[0].songs.map { it.id }
    invokeAndWait { LibraryStore.removeFromPlaylist(id, order[0])(); LibraryStore.removeFromPlaylist(id, order[7])(); LibraryStore.removeFromPlaylist(id, order.last())() }
    ok("deshacer la deja en su sitio", LibraryStore.playlists[0].songs.map { it.id } == order)
    invokeAndWait { val undo = LibraryStore.removeFromPlaylist(id, order[5]); LibraryStore.removeFromPlaylist(id, order[4]); undo() }
    ok("aunque entretanto falte la de delante", LibraryStore.playlists[0].songs.map { it.id } == order - order[4])
    val two = LibraryStore.playlists[0].songs
    val gone = listOf(3, 9).map { LibraryCleaner.Gone(two[it], Song("nueva$it", "Nueva $it", "", "")) }
    invokeAndWait { LibraryStore.clean(emptyList(), gone) }
    ok("dos caídas en la misma lista, cada una en su sitio", LibraryStore.playlists[0].songs.map { it.id }.let { it[3] == "nueva3" && it[9] == "nueva9" && it.size == two.size })
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(bad)
}
