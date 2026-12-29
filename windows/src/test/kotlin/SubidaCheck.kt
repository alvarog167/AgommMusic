import com.agomm.music.*

/** Con una versión anterior de mentira (-PagommCode=36 -PagommName=3.15), que encuentre la publicada y la baje entera. */
fun main() {
    println("soy ${AppRelease.name} (${AppRelease.code})")
    Updater.checkNow(); val end = System.currentTimeMillis() + 100_000
    while (Updater.available == null && System.currentTimeMillis() < end) Thread.sleep(200)
    println("ofrece: ${Updater.available} · ${Updater.notes.take(60)}… · se puede instalar: ${Updater.canInstall}")
    val dir = java.io.File(AppDirs.data.parentFile ?: AppDirs.data, "."); println(dir.walkTopDown().filter { it.isFile && it.length() > 1_000_000 }.map { it.name + " " + it.length() }.toList())
    Runtime.getRuntime().halt(0)
}
