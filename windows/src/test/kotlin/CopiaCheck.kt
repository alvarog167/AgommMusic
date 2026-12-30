import com.agomm.music.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.prefs.Preferences

/** La copia de seguridad del PC. Uso: CopiaCheckKt <carpeta> guarda | recupera [archivo]. Datos de prueba. */
fun main(args: Array<String>) {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name && System.getenv("AGOMM_TEST") == "1") { "faltan los datos de prueba" }
    check(LibraryStore.playlists.isEmpty() && LibraryStore.liked.isEmpty()) { "la biblioteca de prueba no está vacía" }
    Extras.init(File(AppDirs.data, "extras.json"), { false }) { 500 to null }
    var bad = 0; fun ok(b: Boolean, w: String) { println((if (b) "ok   " else "MAL  ") + w); if (!b) bad++ }
    fun s(i: Int) = Song("cancion%04d".format(i), "Canción $i \"rara\" ñ", "Artista ${i % 7}", "https://i.ytimg.com/vi/cancion%04d/hqdefault.jpg".format(i))
    fun wait() = javax.swing.SwingUtilities.invokeAndWait {} // la biblioteca avisa a la pantalla en su hilo
    val file = File(args[0], "copia-pc.json")
    if (args[1] == "guarda") {
        val a = LibraryStore.createPlaylist("Clásicos"); LibraryStore.addManyToPlaylist(a, (1..30).map(::s))
        val b = LibraryStore.createPlaylist("Verano"); LibraryStore.addManyToPlaylist(b, (20..25).map(::s)); LibraryStore.createPlaylist("Vacía")
        val uid = LibraryStore.cloudId(b)!!; val f = Folders.create("Mis cosas"); Folders.put(uid, f.id); Pins.set(uid, true); Faces.set(uid, s(22).thumbnailUrl)
        val t = System.currentTimeMillis(); LibraryStore.likeAll((1..1500).map(::s)); val ms = System.currentTimeMillis() - t; wait()
        ok(LibraryStore.liked.size == 1500 && LibraryStore.liked.first().id == s(1).id, "1500 me gusta de una vez, en orden ($ms ms)"); ok(ms < 3000, "y rápido")
        LibraryStore.follow(RelatedArtist("UCqueen", "Queen", null, ""), true); Hidden.hideArtist("Pesado"); Hidden.hide(s(999))
        Moments.add(s(3), 61_000); Notes.set(s(3).id, "nota"); Cuts.set(s(4).id, 5_000, 90_000, 200_000)
        PlayLog.keep((1..3000).map { PlayLog.Entry(s(it % 40), 1_760_000_000_000L + it * 200_000L, 150_000, 200_000) })
        ok(PlayLog.entries().size == 3000, "3000 escuchas"); wait(); file.writeText(Backup.text())
        wait(); val c = Backup.read(file.readText())!!; ok(Backup.missing(c).nothing, "recién hecha no falta nada: ${Backup.missing(c)}")
        ok(Backup.read("hola") == null && Backup.read("{}") == null && Backup.read("[1,2]") == null, "un archivo cualquiera no cuela")
        // Se borra algo y se cambia algo
        LibraryStore.deletePlaylist(b); LibraryStore.removeFromPlaylist(a, s(5).id); LibraryStore.addToPlaylist(a, s(77)); LibraryStore.toggleLike(s(9)); wait()
        val m = Backup.missing(c); ok(m == Backup.Missing(1, 1, 1, 0, 0, 0, 0), "sabe lo que falta: $m")
        Backup.add(c); wait(); ok(Backup.missing(c).nothing, "añadido, ya no falta nada")
        ok(LibraryStore.playlists.count { it.name == "Clásicos" } == 1 && LibraryStore.playlists.first { it.name == "Clásicos" }.songs.let { l -> l.any { it.id == s(77).id } && l.any { it.id == s(5).id } && l.size == 31 }, "lo nuevo sigue y no hay repetidas")
    } else if (args[1] == "grande") {
        fun r(s: Song) = JSONObject().put("song_id", s.id).put("title", s.title).put("artist", s.artist)
        val tables = JSONObject().put("playlists", JSONArray((1..150).map { JSONObject().put("id", it).put("name", "Lista $it") })).put("playlist_songs", JSONArray((1..15000).map { r(s(it % 6000)).put("id", it).put("playlist_id", it % 150 + 1) })).put("liked_songs", JSONArray((1..3000).map { r(s(it)).put("timestamp", it) }))
        val c = Backup.read(JSONObject().put("format", "agommmusic-backup").put("tables", tables).toString())!!; val t = System.currentTimeMillis(); Backup.add(c); wait(); val ms = System.currentTimeMillis() - t
        ok(LibraryStore.playlists.size == 150 && Backup.missing(c).nothing, "150 playlists y 15000 canciones en $ms ms"); ok(ms < 8000, "sin eternizarse")
    } else {
        val c = Backup.read(File(args.getOrNull(2) ?: file.path).readText())!!; println("     falta: ${Backup.missing(c)}")
        val t = System.currentTimeMillis(); Backup.add(c); wait(); println("     recuperada en ${System.currentTimeMillis() - t} ms: ${LibraryStore.playlists.map { it.name + " " + it.songs.size }}, ${LibraryStore.liked.size} me gusta, ${PlayLog.entries().size} escuchas, sigue a ${LibraryStore.followed.map { it.name }}")
        ok(Backup.missing(c).nothing, "no falta nada"); val n = LibraryStore.playlists.size; Backup.add(c); wait(); ok(LibraryStore.playlists.size == n, "dos veces no la repite")
        if (args.size < 3) {
            val v = LibraryStore.playlists.first { it.name == "Verano" }; val uid = LibraryStore.cloudId(v.id)!!
            ok(LibraryStore.playlists.map { it.name } == listOf("Vacía", "Verano", "Clásicos") && v.songs.map { it.id } == (20..25).map { s(it).id }, "las playlists, en su orden")
            ok(Folders.all.single().let { it.name == "Mis cosas" && Folders.placed()[uid] == it.id } && Pins.has(uid) && Faces.of(uid) == s(22).thumbnailUrl, "carpeta, fijada y portada")
            ok(LibraryStore.liked.size == 1500 && LibraryStore.liked.take(3).map { it.id } == (1..3).map { s(it).id }, "me gusta, en su orden")
            ok(Hidden.all.map { it.isArtist to it.label }.toSet().size == 2 && Notes.of(s(3).id) == "nota" && Moments.of(s(3).id).single().ms == 61_000L && Cuts.of(s(4).id) == Cuts.Cut(5_000, 90_000), "ocultas, momentos y recortes")
        }
    }
    println(if (bad == 0) "TODO BIEN" else "$bad MAL"); Runtime.getRuntime().halt(bad)
}
