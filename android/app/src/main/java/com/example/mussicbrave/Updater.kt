package com.example.mussicbrave

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Actualizaciones de la app: se buscan y descargan solas. Solo se acepta lo firmado con la clave del
 * autor, y además Android exige que el APK lleve la misma firma que la app instalada.
 */
object Updater {
    var status by mutableStateOf("")
        private set
    /** Versión descargada y lista para instalar. */
    var ready by mutableStateOf<String?>(null)
        private set
    var notes by mutableStateOf("")
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    /** El aviso de versión nueva se ha cerrado con «Luego» en esta sesión. */
    var dismissed by mutableStateOf(false)
    /** Versión nueva encontrada en el servidor (aunque aún no esté descargada). */
    var available by mutableStateOf<String?>(null)
        private set
    /** Has pulsado «Actualizar»: se descarga (si hace falta) y se instala. */
    var installing by mutableStateOf(false)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Número de la versión de prueba («3.17 prueba 2»); 0, la de todos. Las hace AgommRelease/release.js. */
    val trialNumber: Int = BuildConfig.VERSION_NAME.substringAfter(" prueba ", "").toIntOrNull() ?: 0
    /** Para comparar: la prueba 2 de la 3.17 es más nueva que la 1, y la 3.17 definitiva, más que todas sus pruebas. */
    internal fun rank(code: Int, trial: Int) = code * 1000 + (if (trial in 1..998) trial else 999)
    private val own = rank(BuildConfig.VERSION_CODE, trialNumber)
    /** «3.17», sin decir si es una prueba: para el servidor. */
    val plainVersion: String = BuildConfig.VERSION_NAME.substringBefore(' ')

    private val mutex = Mutex()
    private fun prefs(c: Context) = c.getSharedPreferences("updater", Context.MODE_PRIVATE)
    private fun apk(c: Context) = File(File(c.filesDir, "update").apply { mkdirs() }, "update.apk")

    fun init(c: Context) {
        val app = c.applicationContext
        val p = prefs(app)
        if (p.getInt("rank", 0) > own && apk(app).exists()) {
            ready = p.getString("name", "")
            available = ready
            notes = p.getString("notes", "").orEmpty()
        } else if (apk(app).exists()) apk(app).delete()
        UpdateJob.schedule(app)
        NoticeJob.schedule(app)
    }

    /** Botón «Buscar» de Ajustes: busca y, si hay, la baja ya (aunque sea con datos). */
    fun check(c: Context) { scope.launch { runCatching { checkNow(c.applicationContext, force = true) } } }

    /** Al abrir la app: busca siempre; si hay versión nueva sale el aviso (con Wi-Fi ya se va bajando). */
    fun checkOnOpen(c: Context) { scope.launch { runCatching { checkNow(c.applicationContext, force = false) } } }

    /** Botón «Actualizar» del aviso: si ya está bajada se instala; si no, se baja y se instala. */
    fun updateNow(c: Context) {
        val app = c.applicationContext
        installing = true
        if (ready != null) { install(app, quiet = false); return }
        scope.launch {
            runCatching { checkNow(app, force = true) }
            if (ready != null) install(app, quiet = false) else installing = false
        }
    }

    // ------------------------------------------------------------------ Notificación (app en segundo plano)
    private const val CHANNEL = "actualizaciones"
    private const val NOTIF_ID = 4720

    /** "AgommMusic X disponible · Toca para actualizar": abre la app, donde sale el aviso con el botón. */
    internal fun notifyAvailable(c: Context) {
        val name = available ?: ready ?: return
        if (prefs(c).getString("notified_name", "") == name) return // de esta versión ya se avisó
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, tr("Actualizaciones"), android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Aviso cuando hay una versión nueva de AgommMusic")
            })
        }
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
        val pi = PendingIntent.getActivity(c, NOTIF_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo)
            .setContentTitle(tr("AgommMusic {0} disponible", name))
            .setContentText(tr("Toca para actualizar"))
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(notes.ifBlank { tr("Toca para actualizar") }))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
        prefs(c).edit().putString("notified_name", name).apply()
    }

    internal fun clearNotification(c: Context) {
        c.getSystemService(android.app.NotificationManager::class.java)?.let { runCatching { it.cancel(NOTIF_ID) } }
    }

    suspend fun checkNow(c: Context, force: Boolean) = mutex.withLock {
        if (BuildConfig.REL_URL.isBlank()) { status = tr("Las actualizaciones aún no están activadas"); return@withLock }
        try {
            status = tr("Buscando…")
            val all = verify(String(connect(BuildConfig.REL_URL + "/" + BuildConfig.REL_PATH + "/version.json").inputStream.use { it.readBytes() })) ?: run { status = tr("No se ha podido comprobar"); return@withLock }
            prefs(c).edit().putLong("checked", System.currentTimeMillis()).apply()
            // A quien el autor ha apuntado para probar, además, la versión de prueba. Gana la más nueva de las dos
            val test = trial()
            fun rankOf(o: JSONObject?) = o?.optJSONObject("android")?.let { rank(it.optInt("code"), it.optInt("beta")) } ?: 0
            val isTest = rankOf(test?.second) > rankOf(all)
            val m = if (isTest) test!!.second else all
            val folder = if (isTest) test!!.first else BuildConfig.REL_PATH
            val a = m.optJSONObject("android")
            val code = rankOf(m)
            if (a == null || code <= own) { status = tr("Tienes la última versión (") + BuildConfig.VERSION_NAME + ")"; return@withLock }
            val name = a.optString("name")
            if (available != name) dismissed = false // versión distinta: que vuelva a salir el aviso
            available = name
            notes = (m.optString("notes_en").takeIf { Lang.en && it.isNotBlank() } ?: m.optString("notes"))
            if (ready != null && prefs(c).getInt("rank", 0) >= code) { status = tr("La versión {0} está lista", name); return@withLock }
            if (!force && !unmetered(c)) { status = tr("Hay versión nueva ({0})", name); return@withLock }
            download(c, a, name, folder)
            if (!sameSigner(c)) { apk(c).delete(); status = tr("La descarga no es válida"); return@withLock }
            prefs(c).edit().putInt("rank", code).putString("name", name).putString("notes", (m.optString("notes_en").takeIf { Lang.en && it.isNotBlank() } ?: m.optString("notes"))).apply()
            ready = name
            status = tr("La versión {0} está lista", name)
        } catch (e: Exception) {
            status = tr("No se ha podido comprobar")
        } finally {
            progress = null
        }
    }

    /** Los datos para entrar en YouTube que haya puesto el autor (ver [YtSetup]); null si no hay. */
    internal fun youtube(): String? = if (BuildConfig.REL_URL.isBlank()) null else connect(BuildConfig.REL_URL + "/" + BuildConfig.REL_PATH + "/youtube.json").run { if (responseCode == 200) inputStream.use { it.readBytes().decodeToString() } else null }

    fun verify(text: String): JSONObject? = runCatching {
        val o = JSONObject(text)
        val raw = Base64.decode(o.getString("m"), Base64.DEFAULT)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.decode(BuildConfig.REL_PUB, Base64.DEFAULT)))
        val ok = Signature.getInstance("SHA256withECDSA").run { initVerify(key); update(raw); verify(Base64.decode(o.getString("s"), Base64.DEFAULT)) }
        if (ok) JSONObject(String(raw)) else null
    }.getOrNull()

    private fun connect(u: String) = (URL(u).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 30_000
        setRequestProperty("User-Agent", "AgommMusic")
    }

    /** La carpeta de las pruebas y lo que hay en ella, o null si a esta cuenta no le tocan. */
    private fun trial(): Pair<String, JSONObject>? = runCatching {
        val path = CloudAccount.trialPath()?.takeIf { Regex("p[0-9a-f]{48}").matches(it) } ?: return null
        val m = verify(String(connect(BuildConfig.REL_URL + "/" + path + "/version.json").inputStream.use { it.readBytes() }))
        m?.takeIf { it.optString("kind") == "beta" }?.let { path to it }
    }.getOrNull()

    private fun download(c: Context, a: JSONObject, name: String, folder: String) {
        val size = a.getLong("size")
        require(size in 1..200_000_000)
        val tmp = File(apk(c).path + ".part")
        val md = MessageDigest.getInstance("SHA-256")
        var done = 0L
        tmp.outputStream().use { o ->
            val parts = a.getJSONArray("parts")
            for (i in 0 until parts.length()) {
                val n = parts.getString(i)
                require(Regex("[a-z0-9.]+").matches(n))
                connect(BuildConfig.REL_URL + "/" + folder + "/" + n).inputStream.use { s ->
                    val b = ByteArray(64 * 1024)
                    while (true) {
                        val r = s.read(b)
                        if (r < 0) break
                        done += r
                        require(done <= size)
                        o.write(b, 0, r)
                        md.update(b, 0, r)
                        progress = done.toFloat() / size
                        status = tr("Descargando {0}… {1} %", name, done * 100 / size)
                    }
                }
            }
        }
        val sum = md.digest().joinToString("") { "%02x".format(it) }
        if (done != size || sum != a.getString("sha256")) { tmp.delete(); throw java.io.IOException(tr("huella distinta")) }
        apk(c).delete()
        if (!tmp.renameTo(apk(c))) throw java.io.IOException(tr("no se pudo guardar"))
    }

    /** Misma app y misma firma que la instalada (Android también lo comprueba al instalar). */
    @Suppress("DEPRECATION")
    private fun sameSigner(c: Context): Boolean = runCatching {
        val pm = c.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val a = pm.getPackageArchiveInfo(apk(c).path, flag) ?: return false
        val b = pm.getPackageInfo(c.packageName, flag)
        fun sig(i: android.content.pm.PackageInfo) = (if (Build.VERSION.SDK_INT >= 28) i.signingInfo?.apkContentsSigners else i.signatures)?.map { it.toCharsString() }?.toSet()
        a.packageName == c.packageName && sig(a) != null && sig(a) == sig(b)
    }.getOrDefault(false)

    private fun unmetered(c: Context): Boolean {
        val cm = c.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }

    /** Falta el permiso "instalar apps" para AgommMusic (Android lo pide una vez). */
    fun needsPermission(c: Context) = Build.VERSION.SDK_INT >= 26 && !c.packageManager.canRequestPackageInstalls()

    fun askPermission(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) runCatching {
            c.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + c.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Instala lo descargado. [quiet]: sin preguntar (Android 12+ lo permite si la versión actual la puso la propia app). */
    fun install(c: Context, quiet: Boolean) {
        val file = apk(c)
        if (!file.exists()) return
        scope.launch {
            runCatching {
                val pi = c.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(c.packageName)
                params.setSize(file.length())
                if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                val id = pi.createSession(params)
                pi.openSession(id).use { s ->
                    s.openWrite("app", 0, file.length()).use { o ->
                        file.inputStream().use { it.copyTo(o) }
                        s.fsync(o)
                    }
                    val i = Intent(c, UpdateReceiver::class.java).putExtra("quiet", quiet)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    s.commit(PendingIntent.getBroadcast(c, id, i, flags).intentSender)
                }
                if (!quiet) status = tr("Instalando…")
            }.onFailure { status = tr("No se ha podido instalar") }
        }
    }

    internal fun result(text: String) { status = text; if (text != tr("Instalando…")) installing = false }

    /** Solo si la app no está a la vista ni sonando. Devuelve true si se ha puesto a instalar sola. */
    internal fun installWhenIdle(c: Context): Boolean {
        if (ready == null || Build.VERSION.SDK_INT < 31 || needsPermission(c) || PcLink.inUse || prefs(c).getBoolean("no_quiet", false)) return false
        install(c, quiet = true)
        return true
    }

    internal fun noQuiet(c: Context) = prefs(c).edit().putBoolean("no_quiet", true).apply()
    internal fun allowQuiet(c: Context) = prefs(c).edit().remove("no_quiet").apply()
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val quiet = i.getBooleanExtra("quiet", false)
        when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Android quiere que lo confirmes: en segundo plano no molestamos, se hará desde la app
                if (quiet) { Updater.noQuiet(c); return }
                @Suppress("DEPRECATION")
                val ask = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else i.getParcelableExtra(Intent.EXTRA_INTENT)
                ask?.let { runCatching { c.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.result(tr("Actualizada"))
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.result(tr("Instalación cancelada"))
            else -> Updater.result(tr("No se ha podido instalar") + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)?.let { ": $it" } ?: ""))
        }
    }
}

/** Cada cuatro horas, con la app cerrada: ¿hay un aviso para tu cuenta? */
class NoticeJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        if (CloudAccount.email == null) return false
        scope.launch { runCatching { Notices.mine(applicationContext) }; jobFinished(params, false) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false

    companion object {
        private const val ID = 7311

        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(ID) != null) return
            js.schedule(JobInfo.Builder(ID, ComponentName(c, NoticeJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(4 * 3600_000L).build())
        }
    }
}

/** Dos veces al día con Wi-Fi: busca, descarga y, si no estás usando la app, instala. */
class UpdateJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { Updater.checkNow(applicationContext, force = false) }
            // Si no se puede poner sola, se avisa con una notificación (al tocarla, sale el botón)
            if (!Updater.installWhenIdle(applicationContext)) Updater.notifyAvailable(applicationContext)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val ID = 7310

        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(ID) != null) return
            js.schedule(
                JobInfo.Builder(ID, ComponentName(c, UpdateJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setPersisted(true).setPeriodic(12 * 3600_000L).build()
            )
        }
    }
}

/** "Este dispositivo está usando AgommMusic": un código al azar, el tipo y la versión. Nada más. */
object Presence {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: kotlinx.coroutines.Job? = null
    private var last = 0L
    private fun prefs(c: Context) = c.getSharedPreferences("presence", Context.MODE_PRIVATE)

    /** El nombre que tiene el móvil en Ajustes; si no hay, la marca y el modelo. */
    fun deviceName(c: Context): String = (runCatching { android.provider.Settings.Global.getString(c.contentResolver, "device_name") }.getOrNull()?.trim().orEmpty()
        .ifBlank { android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + android.os.Build.MODEL }).take(40)

    /** Mientras la app está en pantalla o sonando. */
    @Synchronized
    fun active(c: Context, on: Boolean) {
        if (!on) { job?.cancel(); job = null; return }
        if (job?.isActive == true) return
        val app = c.applicationContext
        job = scope.launch {
            delay(4_000)
            while (isActive) {
                if (System.currentTimeMillis() - last > 4 * 60_000L) runCatching { send(app); last = System.currentTimeMillis() }
                delay(60_000)
            }
        }
    }

    private fun send(c: Context) {
        if (BuildConfig.REL_URL.isBlank()) return
        val id = prefs(c).getString("id", null) ?: java.util.UUID.randomUUID().toString().also { prefs(c).edit().putString("id", it).apply() }
        val body = JSONObject().put("id", id).put("kind", "android").put("ver", Updater.plainVersion).put("name", deviceName(c)).toString()
        val ts = System.currentTimeMillis().toString()
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(BuildConfig.REL_KEY.toByteArray(), "HmacSHA256")) }
        val sig = mac.doFinal((ts + "\n" + body).toByteArray()).joinToString("") { "%02x".format(it) }
        val u = URL(BuildConfig.REL_URL + "/ping").openConnection() as HttpURLConnection
        u.requestMethod = "POST"
        u.doOutput = true
        u.connectTimeout = 10_000
        u.readTimeout = 10_000
        u.setRequestProperty("x-agomm", "$ts.$sig")
        u.setRequestProperty("Content-Type", "application/json")
        u.outputStream.use { it.write(body.toByteArray()) }
        if (u.responseCode == 200) {
            val r = runCatching { JSONObject(u.inputStream.use { it.readBytes().decodeToString() }) }.getOrNull()
            r?.optJSONArray("msgs")?.let { Notices.show(c, it) }
        }
        Notices.mine(c)
    }
}

/** Avisos que manda el autor desde su panel (p. ej. «Actualiza la app»): una notificación por aviso, una sola vez. */
object Notices {
    private const val CHANNEL = "avisos"

    /** Los que son solo para tu cuenta o para este móvil: se piden con tu sesión, no con el código anónimo. */
    fun mine(c: Context) {
        if (CloudAccount.email == null || CloudAccount.mustChange) return
        // Sin permiso no se podría enseñar: se deja en el servidor, sin darlo por entregado
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val (code, r) = runCatching { CloudAccount.authed("/acc/notices", JSONObject().put("dev", AccountSync.deviceId(c))) }.getOrNull() ?: return
        if (code == 200) r?.optJSONArray("msgs")?.let { show(c, it) }
    }

    fun show(c: Context, msgs: org.json.JSONArray) {
        val p = c.getSharedPreferences("notices", Context.MODE_PRIVATE)
        val seen = p.getStringSet("seen", emptySet())!!.toMutableSet()
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, tr("Avisos de AgommMusic"), android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Mensajes importantes del autor de AgommMusic")
            })
        }
        for (i in 0 until msgs.length()) {
            val m = msgs.optJSONObject(i) ?: continue
            val id = m.optLong("id").takeIf { it > 0 } ?: continue
            if (!seen.add(id.toString())) continue
            val open = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: continue
            val pi = PendingIntent.getActivity(c, (5000 + id % 1000).toInt(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val title = m.optString("title").take(60)
            val text = m.optString("body").take(300).ifBlank { if (m.optString("action") == "update") tr("Toca para actualizar") else "" }
            val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_notif_logo)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            runCatching { nm.notify((5000 + id % 1000).toInt(), n) }
        }
        p.edit().putStringSet("seen", seen.toList().takeLast(200).toSet()).apply()
    }
}
