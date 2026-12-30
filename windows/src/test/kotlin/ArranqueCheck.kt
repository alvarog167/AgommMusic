import androidx.compose.runtime.State
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.StateObject
import com.agomm.music.*
import java.io.File
import java.util.prefs.Preferences
import kotlin.concurrent.thread

/** El fallo de la 3.18 al abrir: un objeto con estado que otro hilo crea mientras se dibuja no se puede leer. Con [States] ya están todos. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name)
    // Cómo pasaba: se empieza a dibujar, otro hilo crea la cuenta, y al leerla…
    val drawing = Snapshot.takeMutableSnapshot()
    thread { Account.available; Account.email }.join()
    val broke = runCatching { drawing.enter { Account.email } }.exceptionOrNull(); drawing.dispose()
    check("created after the snapshot" in broke?.message.orEmpty()) { "no se reproduce: $broke" }; println("reproducido")

    // Todos los objetos con estado del programa, sacados de lo compilado
    val root = File(Account::class.java.protectionDomain.codeSource.location.toURI())
    val names = if (root.isDirectory) root.walk().filter { it.extension == "class" }.map { it.relativeTo(root).path.removeSuffix(".class").replace(File.separatorChar, '.') }.toList()
        else java.util.zip.ZipFile(root).use { z -> z.entries().asSequence().map { it.name }.filter { it.endsWith(".class") }.map { it.removeSuffix(".class").replace('/', '.') }.toList() }
    val holders = names.filter { it.startsWith("com.agomm.music") }.mapNotNull { runCatching { Class.forName(it, false, Account::class.java.classLoader) }.getOrNull() }.filter { c ->
        val f = runCatching { c.declaredFields.toList() }.getOrDefault(emptyList())
        f.any { it.name == "INSTANCE" && it.type == c } && f.any { State::class.java.isAssignableFrom(it.type) || StateObject::class.java.isAssignableFrom(it.type) }
    }.map { it.name }.toSet()
    val t = System.nanoTime(); States.create(); println("crearlos: ${(System.nanoTime() - t) / 1_000_000} ms")
    val made = States.all.map { it.javaClass.name }.toSet()
    println("${holders.size} con estado; faltan ${holders - made}")
    check(holders.size > 30 && (holders - made).isEmpty())
    // Y con todos creados, dibujar y leer a la vez va bien
    val s = Snapshot.takeMutableSnapshot(); thread { Account.email; Updater.toString() }.join(); s.enter { Account.email; Account.mustChange }; s.dispose()
    println("TODO BIEN"); Runtime.getRuntime().halt(0)
}
