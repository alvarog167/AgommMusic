import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import com.agomm.music.Jam
import com.agomm.music.Song
import com.agomm.music.ui.Figtree
import com.agomm.music.ui.JamScreen
import java.io.File

/** Fotos de la pantalla del Jam con una sala inventada: JamLookKt <carpeta> */
fun main(args: Array<String>) {
    fun s(id: String, t: String, a: String) = Song(id, t, a, "https://i.ytimg.com/vi/$id/hqdefault.jpg")
    val me = Jam.Member(Jam.me, "Álvaro"); val people = listOf(me, Jam.Member("b", "Lucía"), Jam.Member("c", "Marcos"), Jam.Member("d", "Irene"), Jam.Member("e", "Dani"))
    fun it(s: Song, by: Int, votes: Int) = Jam.Item(s, people[by].id, people[by].name, people.take(votes).map { p -> p.id }.toSet(), 0)
    val room = Jam.Room("Álvaro", people, listOf(
        it(s("kJQP7kiw5Fk", "Despacito", "Luis Fonsi, Daddy Yankee"), 1, 4), it(s("JGwWNGJdvx8", "Shape of You", "Ed Sheeran"), 0, 3),
        it(s("fJ9rUzIMcZQ", "Bohemian Rhapsody", "Queen"), 2, 1), it(s("OPf0YbXqDm0", "Uptown Funk", "Mark Ronson, Bruno Mars"), 3, 1)
    ), s("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley"), true)
    fun shot(name: String, w: Int, h: Int, click: androidx.compose.ui.geometry.Offset? = null) {
        val scene = ImageComposeScene(w, h, Density(1f)) { CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = Figtree)) { JamScreen() } }
        var t = 0L
        if (click != null) { repeat(5) { scene.render(t); t += 100_000_000; Thread.sleep(40) }; scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, click); scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, click); scene.render(t); scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, click) }
        repeat(70) { scene.render(t); t += 100_000_000; Thread.sleep(60) } // que carguen las portadas y acaben los fundidos
        File(args[0], "$name.png").writeBytes(scene.render(t).encodeToData()!!.bytes)
        scene.close()
    }
    Jam.preview(room, "KM4PXR7T", true); shot("jam-pc-sala", 1180, 800)
    com.agomm.music.LibraryStore.apply { val all = room.items.map { i -> i.song }; if (playlists.isEmpty()) { addManyToPlaylist(createPlaylist("Verano"), all); addManyToPlaylist(createPlaylist("Para el gimnasio"), all.reversed().take(3)); likeAll(all.take(2)) } }
    shot("jam-pc-playlist", 1180, 800, androidx.compose.ui.geometry.Offset(640f, 337f))
    Jam.preview(null, "", false); shot("jam-pc-entrada", 1180, 800)
    System.exit(0)
}
