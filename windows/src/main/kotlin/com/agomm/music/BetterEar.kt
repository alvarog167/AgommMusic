package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * El oído bueno del asistente: Whisper (whisper.cpp, licencia MIT), que funciona dentro del PC y sin internet. Windows sigue
 * abriendo el micrófono y notando cuándo acaba la frase; esto la pasa a texto, y [VoiceNames] pone bien los nombres. Se baja
 * una vez, si se pide, de donde lo publican sus autores; se comprueba con su huella y la app nunca lo cambia por otro.
 */
object BetterEar {
    private class Part(val url: String, val size: Long, val sha: String)
    private val model = Part("https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-small-q5_1.bin", 190_085_487, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb")
    private val program = Part("https://github.com/ggml-org/whisper.cpp/releases/download/v1.9.2/whisper-bin-x64.zip", 0, "49dcc16de826f20bd53d44f947a1ae49dfa81f86cad67a64d80820cb192d674a")
    const val MEGAS = 200

    private val dir = File(AppDirs.base, "oido")
    private val exe = File(dir, "whisper-cli.exe")
    private val brain = File(dir, "modelo.bin")
    /** Lo último que se escribe: si está, está todo. */
    private val seal = File(dir, "listo.txt")
    private val mark = model.sha + program.sha

    var ready by mutableStateOf(runCatching { seal.readText() == mark && exe.exists() && brain.length() == model.size }.getOrDefault(false))
        private set
    /** De 0 a 1 mientras se baja; null si no se está bajando. */
    var progress by mutableStateOf<Float?>(null)
        private set
    var failed by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    fun get() {
        if (ready || job?.isActive == true) return
        failed = false; progress = 0f
        job = scope.launch {
            try {
                dir.mkdirs(); seal.delete()
                val zip = File(dir, "programa.zip"); fetch(program, zip) { }
                java.util.zip.ZipFile(zip).use { z ->
                    // Solo lo que hace falta: el programa y sus piezas para cada procesador
                    z.entries().asSequence().filter { !it.isDirectory }.forEach { e ->
                        val n = e.name.substringAfterLast('/')
                        if (n == "whisper-cli.exe" || n == "whisper.dll" || Regex("ggml[a-z0-9-]*\\.dll").matches(n)) z.getInputStream(e).use { i -> File(dir, n).outputStream().use(i::copyTo) }
                    }
                }
                zip.delete()
                fetch(model, brain) { progress = it }
                seal.writeText(mark); ready = true
                withContext(Dispatchers.Main) { com.agomm.music.ui.Nav.toast(tr("El asistente ya tiene el oído mejorado. Prueba a pedirle un artista")) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { println("Oído: $e"); failed = true } finally { progress = null }
        }
    }
    fun cancel() { job?.cancel(); progress = null }
    fun remove() { cancel(); ready = false; failed = false; scope.launch { job?.join(); dir.listFiles().orEmpty().forEach { it.delete() } } }

    private suspend fun fetch(p: Part, to: File, on: (Float) -> Unit) {
        val part = File(to.path + ".part"); val md = MessageDigest.getInstance("SHA-256"); var done = 0L
        http.newCall(okhttp3.Request.Builder().url(p.url).header("User-Agent", "MusicPlayer/1.0").build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val total = if (p.size > 0) p.size else r.body!!.contentLength()
            r.body!!.byteStream().use { s -> part.outputStream().use { o ->
                val b = ByteArray(128 * 1024); var shown = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = s.read(b); if (n < 0) break
                    o.write(b, 0, n); md.update(b, 0, n); done += n
                    if (done > 400_000_000) throw IOException("demasiado grande")
                    if (total > 0 && done - shown > 1_000_000) { shown = done; on(done.toFloat() / total) }
                }
            } }
        }
        if (md.digest().joinToString("") { "%02x".format(it) } != p.sha) { part.delete(); throw IOException("huella distinta") }
        java.nio.file.Files.move(part.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** Donde el oído de Windows deja la frase; se borra en cuanto se ha entendido. */
    val take = File(dir, "frase.wav")

    /** Lo que dice [take]; null si no se ha entendido o no se puede. [names]: los que es más probable que diga. */
    suspend fun hear(names: List<String>, en: Boolean): String? = withContext(Dispatchers.IO) {
        if (!ready || !take.exists()) return@withContext null
        try {
            val seconds = take.length() / 32_000
            val hint = if (en) "Play music by ${names.joinToString(", ")}. Next song. Turn it up." else "Pon música de ${names.joinToString(", ")}. Siguiente canción. Sube el volumen."
            val b = ProcessBuilder(
                exe.path, "-m", brain.name, "-l", if (en) "en" else "es", "-t", (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 8).toString(),
                // Por defecto mira medio minuto; una frase es mucho menos y así tarda la mitad
                "-ac", if (seconds < 9) "512" else "1500", "-nt", "-np", "-sns", "--prompt", hint, "-f", take.name
            ).directory(dir).redirectError(ProcessBuilder.Redirect.DISCARD) // con rutas cortas: no entiende las tildes de la carpeta de usuario
            // Las piezas de Windows que necesita vienen con el Java de la app
            b.environment().let { e -> val k = e.keys.firstOrNull { it.equals("path", true) } ?: "PATH"; e[k] = File(System.getProperty("java.home"), "bin").path + ";" + e[k].orEmpty() }
            val p = b.start(); val out = async { p.inputStream.readBytes().toString(Charsets.UTF_8) }
            if (!p.waitFor(12, TimeUnit.SECONDS)) { p.destroyForcibly(); return@withContext null }
            tidy(out.await())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { println("Oído: $e"); null } finally { take.delete() }
    }

    /** Sin comillas ni punto final. Con ruido a veces repite la lista de nombres que se le ha dado: eso no lo ha dicho nadie. */
    internal fun tidy(t: String): String? = t.lines().joinToString(" ") { it.trim() }.replace(Regex("[\\[(*][^\\])*]*[\\])*]"), " ").replace(Regex("\\s+"), " ")
        .trim { it in " .¡!«»\"“”-…" }.takeIf { s -> s.any(Char::isLetter) && s.count { it == ',' } < 4 }
}
