package com.agomm.music

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Datos de esta versión y de dónde salen las siguientes (los pone la compilación). */
object AppRelease {
    private val o = runCatching { JSONObject(AppRelease::class.java.getResource("/release.json")!!.readText()) }.getOrDefault(JSONObject())
    val code = o.optInt("code")
    val name: String = o.optString("name", "1.0")
    /** Número de la versión de prueba; 0, la de todos. */
    val trial = o.optInt("beta")
    /** «3.17», sin decir si es una prueba: para el servidor. */
    val plain = name.substringBefore(' ')
    /** Para comparar: la prueba 2 de la 3.17 es más nueva que la 1, y la 3.17 definitiva, más que todas sus pruebas. */
    fun rank(code: Int, trial: Int) = code * 1000 + (if (trial in 1..998) trial else 999)
    val rank get() = rank(code, trial)
    val url: String = System.getenv("AGOMM_RELEASE_URL")?.takeIf { System.getenv("AGOMM_TEST") != null } ?: o.optString("url")
    val path: String = o.optString("path")
    val key: String = System.getenv("AGOMM_RELEASE_KEY")?.takeIf { System.getenv("AGOMM_TEST") != null } ?: o.optString("key")
    val pub: String = o.optString("pub")
}

/**
 * Actualizaciones: se descargan solas y se ponen al volver a abrir la app (o con «Reiniciar»).
 * Solo se acepta lo firmado con la clave del autor, y nunca una versión más vieja.
 */
object Updater {
    var status by mutableStateOf("")
        private set
    var ready by mutableStateOf<String?>(null)
        private set
    var notes by mutableStateOf("")
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    /** Versión nueva encontrada en el servidor (aunque aún no esté descargada). */
    var available by mutableStateOf<String?>(null)
        private set
    /** El aviso de versión nueva se ha cerrado con «Luego» en esta sesión. */
    var dismissed by mutableStateOf(false)
    /** Has pulsado «Actualizar»: en cuanto termine de bajar, se reinicia y se pone. */
    var installing by mutableStateOf(false)
        private set
    /** ¿Puede ponerse sola? (solo en la app instalada) */
    val canInstall: Boolean get() = lib != null
    @Volatile private var busy = false

    private val dir by lazy { File(AppDirs.base, "update").apply { mkdirs() } }
    private val pending get() = File(dir, "pending.txt")
    /** Carpeta de los .jar instalados (null si no es la app instalada: entonces no se actualiza). */
    private val lib: File? by lazy {
        runCatching { File(Updater::class.java.protectionDomain.codeSource.location.toURI()) }.getOrNull()
            ?.takeIf { it.name == "AgommMusicDesktop-1.0.0.jar" && File(it.parentFile.parentFile, "AgommMusic.exe").exists() }?.parentFile
    }

    fun start() {
        Thread({
            // Ha arrancado bien: se da por buena la versión recién puesta. Se quita también la copia de la
            // anterior: si se quedaba, un «a prueba» viejo podía volver a ponerla y entrar en bucle
            // (actualizar → volver atrás → actualizar…)
            Thread.sleep(6_000)
            File(dir, "trial.txt").delete()
            File(dir, "anterior.jar").delete()
            runCatching { if (File(dir, "bad.txt").readText().trim().toInt() <= AppRelease.rank) File(dir, "bad.txt").delete() }
        }, "updater-trial").apply { isDaemon = true }.start()
        Thread({
            // Al abrir la app se busca enseguida; luego cada 6 horas
            Thread.sleep(3_000)
            readReady()
            while (true) {
                runCatching { check() }
                Thread.sleep(6 * 3600_000L)
            }
        }, "updater").apply { isDaemon = true }.start()
    }

    private fun readReady() {
        val p = runCatching { JSONObject(pending.readText()) }.getOrNull() ?: return
        if (p.optInt("code") > AppRelease.rank) {
            ready = p.optString("name"); notes = p.optString("notes"); available = ready
        } else pending.delete()
    }

    /** Botón «Actualizar» del aviso: si ya está descargada se pone ya; si no, se baja y luego se pone. */
    fun updateNow() {
        if (!canInstall) return
        installing = true
        if (ready != null) restart() else checkNow()
    }

    /** Aviso de Windows (junto al reloj) si la ventana no está delante: al pulsarlo se abre la app. */
    private fun notifyNew(name: String) {
        if (windowFocused) return
        runCatching { trayIcon?.displayMessage(tr("AgommMusic {0} disponible", name), tr("Pulsa para abrir y actualizar"), java.awt.TrayIcon.MessageType.INFO) }
    }

    /** Lo que contesta el asistente, si la ventana no se ve y no lo dice en alto. */
    internal fun tell(text: String) {
        if (windowFocused) return
        runCatching { trayIcon?.displayMessage("AgommMusic", text, java.awt.TrayIcon.MessageType.NONE) }
    }

    @Volatile private var lastOpen = 0L

    /** La ventana se acaba de abrir (al arrancar, desde la bandeja o al dejar de estar minimizada):
     *  el aviso vuelve a salir aunque antes pulsaras «Luego» y se busca otra vez si hay versión nueva. */
    fun onOpen() {
        dismissed = false
        val now = System.currentTimeMillis()
        val first = lastOpen == 0L
        lastOpen = now
        if (!first) checkNow() // al arrancar ya busca start()
    }

    fun checkNow() = Thread({ runCatching { check() }.onFailure { status = tr("No se ha podido comprobar") } }, "updater-now").apply { isDaemon = true }.start()

    @Synchronized
    private fun check() {
        if (busy || AppRelease.url.isBlank()) { if (AppRelease.url.isBlank()) status = tr("Las actualizaciones aún no están activadas"); return }
        busy = true
        try {
            status = tr("Buscando…")
            val all = verify(String(get(AppRelease.url + "/" + AppRelease.path + "/version.json", 512 * 1024))) ?: run { status = tr("No se ha podido comprobar"); return }
            Discord.know(all.optString("discord"))
            // A quien el autor ha apuntado para probar, además, la versión de prueba. Gana la más nueva de las dos
            val test = trial()
            fun rankOf(o: JSONObject?) = o?.optJSONObject("windows")?.let { AppRelease.rank(it.optInt("code"), it.optInt("beta")) } ?: 0
            val isTest = rankOf(test?.second) > rankOf(all)
            val m = if (isTest) test!!.second else all
            val folder = if (isTest) test!!.first else AppRelease.path
            val w = m.optJSONObject("windows")
            val code = rankOf(m)
            val bad = runCatching { File(dir, "bad.txt").readText().trim().toInt() }.getOrDefault(-1)
            if (w == null || code <= AppRelease.rank || code == bad) { status = tr("Tienes la última versión (") + AppRelease.name + ")"; return }
            val isNew = available != w.optString("name")
            available = w.optString("name")
            notes = (m.optString("notes_en").takeIf { Lang.en && it.isNotBlank() } ?: m.optString("notes"))
            if (isNew) { dismissed = false; notifyNew(w.optString("name")) }
            val libs = lib ?: run { status = tr("Hay una versión nueva (") + w.optString("name") + ")"; return }
            if (runCatching { JSONObject(pending.readText()).optInt("code") }.getOrDefault(0) >= code) {
                readReady(); status = tr("Lista para instalar")
                if (installing) restart()
                return
            }
            // Si solo cambia nuestro código basta con 1,5 MB; si no, el instalador entero
            val small = w.getString("base") == baseHash(libs)
            val part = w.getJSONObject(if (small) "app" else "full")
            val out = File(dir, if (small) "app.jar" else "full.exe")
            download(part, out, w.optString("name"), folder)
            pending.writeText(
                JSONObject().put("code", code).put("name", w.optString("name")).put("notes", (m.optString("notes_en").takeIf { Lang.en && it.isNotBlank() } ?: m.optString("notes")))
                    .put("type", if (small) "app" else "full").put("sha256", part.getString("sha256")).toString()
            )
            readReady()
            status = tr("Lista para instalar")
            if (installing) restart()
        } catch (e: Exception) {
            if (installing) { installing = false; status = tr("No se ha podido descargar la actualización") }
            throw e
        } finally {
            progress = null
            busy = false
        }
    }

    /** Solo vale si la firma es del autor. */
    fun verify(text: String): JSONObject? = runCatching {
        val o = JSONObject(text)
        val raw = Base64.getDecoder().decode(o.getString("m"))
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(AppRelease.pub)))
        val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(raw); verify(Base64.getDecoder().decode(o.getString("s"))) }
        if (ok) JSONObject(String(raw)) else null
    }.getOrNull()

    /**
     * Huella de todo lo que no es nuestro .jar. RUNTIME cambia cuando hay que repartir también la carpeta
     * runtime o el lanzador (p. ej. "rt2": el AgommMusic.exe del Administrador de tareas): así las
     * versiones anteriores ven una huella distinta y bajan el instalador completo una vez.
     */
    private const val RUNTIME = "rt4"

    private fun baseHash(lib: File): String {
        val list = lib.listFiles().orEmpty().filter { it.name.endsWith(".jar") && !it.name.startsWith("AgommMusicDesktop") }.sortedBy { it.name }.joinToString("\n") { it.name + ":" + it.length() }
        return hex(MessageDigest.getInstance("SHA-256").digest((RUNTIME + "\n" + list).toByteArray()))
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    private fun connect(u: String): HttpURLConnection = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "AgommMusic")
    }

    /** Los datos para entrar en YouTube que haya puesto el autor (ver [YtSetup]); null si no hay. */
    internal fun youtube(): String? = if (AppRelease.url.isBlank()) null else connect(AppRelease.url + "/" + AppRelease.path + "/youtube.json").run { if (responseCode == 200) inputStream.use { it.readNBytes(64 * 1024).decodeToString() } else null }

    private fun get(u: String, max: Int): ByteArray = connect(u).inputStream.use { it.readNBytes(max) }

    /** La carpeta de las pruebas y lo que hay en ella, o null si a esta cuenta no le tocan. */
    private fun trial(): Pair<String, JSONObject>? = runCatching {
        val path = Account.trialPath()?.takeIf { Regex("p[0-9a-f]{48}").matches(it) } ?: return null
        val m = verify(String(get(AppRelease.url + "/" + path + "/version.json", 512 * 1024)))
        m?.takeIf { it.optString("kind") == "beta" }?.let { path to it }
    }.getOrNull()

    private fun download(part: JSONObject, out: File, name: String, folder: String) {
        val size = part.getLong("size")
        require(size in 1..400_000_000)
        val parts = part.getJSONArray("parts")
        val tmp = File(dir, out.name + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        var done = 0L
        tmp.outputStream().use { o ->
            for (i in 0 until parts.length()) {
                val n = parts.getString(i)
                require(Regex("[a-z0-9.]+").matches(n))
                connect(AppRelease.url + "/" + folder + "/" + n).inputStream.use { s ->
                    val b = ByteArray(128 * 1024)
                    while (true) {
                        val r = s.read(b)
                        if (r < 0) break
                        done += r
                        require(done <= size)
                        o.write(b, 0, r)
                        md.update(b, 0, r)
                        progress = done.toFloat() / size
                        status = tr("Descargando ") + name + "… " + (done * 100 / size) + " %"
                    }
                }
            }
        }
        if (done != size || hex(md.digest()) != part.getString("sha256")) {
            tmp.delete()
            status = tr("La descarga no es válida")
            throw java.io.IOException(tr("huella distinta"))
        }
        java.nio.file.Files.move(tmp.toPath(), out.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    /** Cierra y vuelve a abrir: al arrancar, el lanzador pone la versión descargada. */
    fun restart() {
        val exe = lib?.let { File(it.parentFile, "AgommMusic.exe") } ?: return
        runCatching { ProcessBuilder(exe.path, "--wait", ProcessHandle.current().pid().toString()).directory(exe.parentFile).start() }.onSuccess {
            LinkServer.stop()
            Runtime.getRuntime().halt(0)
        }
    }
}

/** "Este dispositivo está usando AgommMusic": un código al azar, el tipo y la versión. Nada más. */
object Presence {
    private val prefs = java.util.prefs.Preferences.userRoot().node("agommmusic")
    private val id: String get() = prefs.get("presence_id", null) ?: java.util.UUID.randomUUID().toString().also { prefs.put("presence_id", it) }

    /** El nombre del PC en Windows. */
    val deviceName: String by lazy { (System.getenv("COMPUTERNAME") ?: "").ifBlank { "PC" }.take(40) }

    fun start() {
        if (System.getenv("AGOMM_TEST") != null && System.getenv("AGOMM_RELEASE_URL") == null) return
        Thread({
            Thread.sleep(5_000)
            while (true) {
                // Solo cuenta si de verdad se usa: con música o con la ventana delante
                if (Player.isPlaying || windowFocused) runCatching { send() }
                Thread.sleep(5 * 60_000L)
            }
        }, "presence").apply { isDaemon = true }.start()
    }

    private fun send() {
        if (AppRelease.url.isBlank()) return
        val body = JSONObject().put("id", id).put("kind", "windows").put("ver", AppRelease.plain).put("name", deviceName).toString()
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(AppRelease.key.toByteArray(), "HmacSHA256")) }
        val sig = mac.doFinal((ts + "\n" + body).toByteArray()).joinToString("") { "%02x".format(it) }
        val c = URL(AppRelease.url + "/ping").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        c.setRequestProperty("x-agomm", "$ts.$sig")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode == 200) {
            val r = runCatching { JSONObject(c.inputStream.use { it.readBytes().decodeToString() }) }.getOrNull()
            r?.optJSONArray("msgs")?.let { showNotices(it) }
        }
        // Los que son solo para tu cuenta o para este PC: se piden con tu sesión, no con el código anónimo
        if (Account.email != null && !Account.mustChange) {
            val (code, r) = Account.post("/acc/notices", JSONObject().put("dev", LibraryStore.device), auth = true)
            if (code == 200) r?.optJSONArray("msgs")?.let { showNotices(it) }
        }
    }

    /** Avisos del autor (desde su panel): globo junto al reloj y aviso en la app, una vez cada uno. */
    private fun showNotices(msgs: org.json.JSONArray) {
        val seen = prefs.get("notices_seen", "").split(",").filter { it.isNotBlank() }.toMutableList()
        for (i in 0 until msgs.length()) {
            val m = msgs.optJSONObject(i) ?: continue
            val id = m.optLong("id").takeIf { it > 0 }?.toString() ?: continue
            if (id in seen) continue
            seen += id
            val title = m.optString("title").take(60)
            val text = m.optString("body").take(300)
            javax.swing.SwingUtilities.invokeLater {
                trayIcon?.displayMessage(title, text.ifBlank { " " }, java.awt.TrayIcon.MessageType.INFO)
                com.agomm.music.ui.Nav.toast(title + if (text.isNotBlank()) " · $text" else "")
                if (m.optString("action") == "update") Updater.checkNow()
            }
        }
        prefs.put("notices_seen", seen.takeLast(200).joinToString(","))
    }
}

/** Contador de dispositivos: solo en el PC del autor (el que tiene la clave de administrador). */
object Stats {
    data class Device(val kind: String, val name: String, val ver: String, val ago: Long)
    data class Data(val now: Map<String, Int>, val day: Map<String, Int>, val month: Map<String, Int>, val total: Map<String, Int>, val versions: List<Triple<String, String, Int>>, val devices: List<Device>)

    // Carpeta oficial donde vive la clave de administrador.
    private val officialKey: File? get() = System.getenv("LOCALAPPDATA")?.let { File(it, "AgommMusic-publicar/admin.key") }

    /** La clave guardada (cifrada para tu usuario de Windows). Es lo primero que se mira: es instantáneo. */
    private fun readOfficial(): String? {
        val f = officialKey?.takeIf { it.exists() } ?: return null
        val raw = runCatching { f.readText().trim() }.getOrNull() ?: return null
        // También vale el admin.key en claro de la copia del Drive pegado aquí: se cifra al momento
        if (raw.matches(Regex("[0-9a-fA-F]{64}"))) return raw.lowercase().also { install(it) }
        return WinVault.unprotect(raw)
    }

    /**
     * Busca en tu PC los archivos de claves (p. ej. la copia "AgommMusic - copia de claves" bajada
     * del Drive) en Escritorio, Descargas, Documentos y OneDrive, hasta 3 carpetas de profundidad.
     * Vale un admin.key en claro (64 letras/números) o uno cifrado de este usuario.
     */
    private fun searchKeyFiles(): List<String> {
        val home = System.getProperty("user.home") ?: return emptyList()
        val roots = listOf("Desktop", "Downloads", "Documents", "OneDrive", "OneDrive/Desktop", "OneDrive/Documents", "Escritorio", "Descargas", "Documentos")
            .map { File(home, it) }.filter { it.isDirectory }.distinctBy { it.canonicalPath }
        val found = linkedSetOf<String>()
        fun walk(d: File, depth: Int) {
            val list = runCatching { d.listFiles() }.getOrNull() ?: return
            for (f in list) {
                if (f.isFile && f.name.equals("admin.key", true) && f.length() in 32..4096) {
                    val raw = runCatching { f.readText().trim() }.getOrNull() ?: continue
                    val key = if (raw.matches(Regex("[0-9a-fA-F]{64}"))) raw.lowercase() else WinVault.unprotect(raw)
                    if (key != null) found += key.trim()
                } else if (f.isDirectory && depth < 3 && !f.name.startsWith(".") && f.name != "node_modules") walk(f, depth + 1)
            }
        }
        roots.forEach { walk(it, 0) }
        return found.toList()
    }

    /** ¿El servidor acepta esta clave? (así no se activa el panel con una clave que no es la buena) */
    private fun valid(key: String): Boolean = runCatching {
        val c = URL(AppRelease.url + "/stats").openConnection() as HttpURLConnection
        c.connectTimeout = 8_000; c.readTimeout = 8_000
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("User-Agent", "AgommMusic")
        c.responseCode == 200
    }.getOrDefault(false)

    private fun install(key: String) {
        val off = officialKey ?: return
        val p = WinVault.protect(key) ?: return
        runCatching { off.parentFile?.mkdirs(); off.writeText(p) }
    }

    private var admin: String? by mutableStateOf(runCatching { readOfficial() }.getOrNull())
    val available get() = admin != null && AppRelease.url.isNotBlank()

    /**
     * Vuelve a mirar (al abrir Ajustes): si no está la clave guardada, busca tus archivos de claves en
     * el PC; si encuentra una buena, la guarda cifrada y aparece el panel de dispositivos.
     */
    suspend fun refresh() = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val off = runCatching { readOfficial() }.getOrNull()
        if (off != null) { admin = off; return@withContext }
        if (AppRelease.url.isBlank()) return@withContext
        val key = runCatching { searchKeyFiles() }.getOrDefault(emptyList()).firstOrNull { valid(it) }
        if (key != null) { install(key); admin = key }
    }
    var data by mutableStateOf<Data?>(null)
        private set
    var error by mutableStateOf(false)
        private set

    // iOS no deja leer el nombre que cada uno le pone: llega el modelo, p. ej. «iPhone16,1».
    private val iphones = mapOf(
        "10,1" to "8", "10,4" to "8", "10,2" to "8 Plus", "10,5" to "8 Plus", "10,3" to "X", "10,6" to "X", "11,2" to "XS", "11,4" to "XS Max", "11,6" to "XS Max", "11,8" to "XR",
        "12,1" to "11", "12,3" to "11 Pro", "12,5" to "11 Pro Max", "12,8" to tr("SE (2.ª gen.)"), "13,1" to "12 mini", "13,2" to "12", "13,3" to "12 Pro", "13,4" to "12 Pro Max",
        "14,2" to "13 Pro", "14,3" to "13 Pro Max", "14,4" to "13 mini", "14,5" to "13", "14,6" to tr("SE (3.ª gen.)"), "14,7" to "14", "14,8" to "14 Plus", "15,2" to "14 Pro", "15,3" to "14 Pro Max",
        "15,4" to "15", "15,5" to "15 Plus", "16,1" to "15 Pro", "16,2" to "15 Pro Max", "17,1" to "16 Pro", "17,2" to "16 Pro Max", "17,3" to "16", "17,4" to "16 Plus", "17,5" to "16e",
        "18,1" to "17 Pro", "18,2" to "17 Pro Max", "18,3" to "17", "18,4" to "Air"
    )
    private fun model(n: String) = iphones[n.removePrefix("iPhone")]?.let { "iPhone $it" } ?: n

    fun load() {
        val key = admin ?: return
        runCatching {
            val c = URL(AppRelease.url + "/stats").openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.setRequestProperty("Authorization", "Bearer $key")
            val o = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            fun m(k: String) = o.getJSONObject(k).let { j -> j.keySet().associateWith { j.getInt(it) } }
            val v = o.getJSONArray("versions").let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Triple(it.getString("kind"), it.getString("ver"), it.getInt("n")) } }
            val at = o.optLong("at", System.currentTimeMillis())
            val l = o.optJSONArray("devices")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) }.map { Device(it.getString("kind"), model(it.optString("name")), it.getString("ver"), at - it.getLong("last")) } } ?: emptyList()
            data = Data(m("now"), m("day"), m("month"), m("total"), v, l)
            error = false
        }.onFailure { error = true }
    }
}
