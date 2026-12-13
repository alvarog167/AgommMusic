import com.agomm.music.*
import java.io.File
import javax.swing.SwingUtilities

fun main() {
    YouTubeMusic.init(AppDirs.base)
    SwingUtilities.invokeAndWait { Player.init() }
    val weird = Song("dQw4w9WgXcQ", "Never: Gonna / Give? *You* \"Up\" <x>|%PATH%.", "Rick\\Astley", "")
    val same = Song("kJQP7kiw5Fk", "Never: Gonna / Give? *You* \"Up\" <x>|%PATH%.", "Rick\\Astley", "")
    println("nombre: " + Downloads.fileName(weird) + " | CON -> " + Downloads.fileName(Song("a", "CON", "", "")) + " | vacio -> " + Downloads.fileName(Song("abc123", "???", "", "")))
    // una antigua para migrar
    val old = File(AppDirs.base, "downloads").apply { mkdirs() }
    Downloads.download(listOf(weird, same))
    val end = System.currentTimeMillis() + 90_000
    while (System.currentTimeMillis() < end && Downloads.songs.size < 2) Thread.sleep(300)
    println("carpeta " + Downloads.dir + ": " + Downloads.dir.listFiles()?.map { it.name + " " + it.length() / 1024 + " KB" })
    println("se encuentran: " + listOf(weird, same).map { Downloads.fileFor(it.id)?.name })
    val f = Downloads.fileFor(weird.id)!!
    File(old, weird.id + ".m4a").let { f.copyTo(it, true) }; f.delete()
    Downloads.migrate(); Thread.sleep(2000)
    println("tras migrar la antigua: " + Downloads.fileFor(weird.id) + " | queda en la vieja: " + old.list()?.size)
    Downloads.remove(listOf(same)); println("tras quitar una: " + Downloads.dir.list()?.toList())
    Runtime.getRuntime().halt(0)
}
