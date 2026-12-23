package com.agomm.music

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Inicio de sesión en Spotify desde el PC: se abre una ventana de Microsoft Edge (o Chrome) con un
 * perfil propio de AgommMusic y la web de Spotify. Es un navegador de verdad, así que funcionan el
 * reCAPTCHA y «Continuar con Google». La app lee la cookie de sesión (`sp_dc`) de esa ventana por el
 * protocolo de depuración del navegador (solo en este PC) y la cierra.
 */
object SpotifyBrowserLogin {

    private const val LOGIN_URL = "https://accounts.spotify.com/login?continue=https%3A%2F%2Fopen.spotify.com%2F"
    private val profileDir = File(System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home"), "AgommMusic/spotify-login")
    private val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()

    /** Edge (viene con Windows) o, si no, Chrome. */
    fun browser(): File? = listOfNotNull(
        System.getenv("ProgramFiles(x86)")?.let { "$it\\Microsoft\\Edge\\Application\\msedge.exe" },
        System.getenv("ProgramFiles")?.let { "$it\\Microsoft\\Edge\\Application\\msedge.exe" },
        System.getenv("LOCALAPPDATA")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
        System.getenv("ProgramFiles")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" },
        System.getenv("ProgramFiles(x86)")?.let { "$it\\Google\\Chrome\\Application\\chrome.exe" }
    ).map(::File).firstOrNull { it.isFile }

    /**
     * Abre la ventana y espera a que el usuario entre. Devuelve la cookie `sp_dc`, o null si cierra
     * la ventana sin entrar (o pasan 15 minutos).
     */
    suspend fun signIn(): String? = open(LOGIN_URL, profileDir) { spDc(it) }

    /**
     * Lo mismo con la entrada de Google, para importar de YouTube Music: devuelve las cookies de music.youtube.com.
     * Es la sesión de toda la cuenta, así que la ventana usa un perfil de usar y tirar que se borra al terminar.
     */
    suspend fun youtube(): String? {
        val dir = File(profileDir.parentFile, "google-" + System.nanoTime())
        try {
            return open(YtMusicAccount.LOGIN_URL, dir) { ws ->
                // Hasta que la ventana no ha vuelto a YouTube Music no están todas
                val pages = cdp(ws, "Target.getTargets")?.optJSONArray("targetInfos")
                val back = pages != null && (0 until pages.length()).any { pages.optJSONObject(it)?.optString("url").orEmpty().startsWith("https://music.youtube.com") }
                if (!back) return@open null
                val all = cdp(ws, "Storage.getCookies")?.optJSONArray("cookies") ?: return@open null
                (0 until all.length()).mapNotNull { all.optJSONObject(it) }.filter { it.optString("domain") in setOf(".youtube.com", "music.youtube.com", ".music.youtube.com") }
                    .joinToString("; ") { it.optString("name") + "=" + it.optString("value") }.takeIf { "SAPISID=" in it }
            }
        } finally {
            withContext(Dispatchers.IO) { for (i in 0 until 10) { if (dir.deleteRecursively() || !dir.exists()) break; Thread.sleep(300) } }
        }
    }

    private suspend fun open(url: String, profileDir: File, read: suspend (String) -> String?): String? = withContext(Dispatchers.IO) {
        val exe = browser() ?: throw Exception(tr("Para entrar hace falta Microsoft Edge o Google Chrome"))
        profileDir.mkdirs()
        val portFile = File(profileDir, "DevToolsActivePort")
        portFile.delete()
        val process = ProcessBuilder(
            exe.path,
            "--user-data-dir=${profileDir.path}",
            "--remote-debugging-port=0",
            "--no-first-run",
            "--no-default-browser-check",
            "--disable-features=msEdgeSidebarV2,EdgeCollections",
            "--window-size=520,780",
            "--app=$url"
        ).redirectErrorStream(true).start()
        try {
            // El navegador escribe aquí el puerto en el que escucha
            val port = withTimeoutOrNull(20_000) {
                while (true) {
                    portFile.takeIf { it.isFile }?.readLines()?.firstOrNull()?.trim()?.toIntOrNull()?.let { return@withTimeoutOrNull it }
                    delay(200)
                }
                @Suppress("UNREACHABLE_CODE") null
            } ?: throw Exception(tr("No se ha podido abrir la ventana de inicio de sesión"))
            val ws = webSocketUrl(port) ?: throw Exception(tr("No se ha podido conectar con la ventana de inicio de sesión"))
            withTimeoutOrNull(15 * 60_000L) {
                while (process.isAlive) {
                    read(ws)?.let { return@withTimeoutOrNull it }
                    delay(1_500)
                }
                null
            }.also { if (it != null) runCatching { cdp(ws, "Browser.close") } }
        } finally {
            delay(300)
            if (process.isAlive) process.destroy()
        }
    }

    /** Olvida la sesión de la ventana (al cerrar sesión en Spotify desde la app). */
    fun forget() {
        runCatching { profileDir.deleteRecursively() }
    }

    private fun webSocketUrl(port: Int): String? = repeat10 {
        runCatching {
            http.newCall(Request.Builder().url("http://127.0.0.1:$port/json/version").build()).execute().use { r ->
                JSONObject(r.body!!.string()).optString("webSocketDebuggerUrl").takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    private inline fun <T> repeat10(block: () -> T?): T? {
        repeat(10) { block()?.let { return it }; Thread.sleep(300) }
        return null
    }

    private suspend fun spDc(ws: String): String? {
        val result = cdp(ws, "Storage.getCookies") ?: return null
        val cookies = result.optJSONArray("cookies") ?: return null
        for (i in 0 until cookies.length()) {
            val c = cookies.optJSONObject(i) ?: continue
            if (c.optString("name") == "sp_dc" && c.optString("domain").endsWith("spotify.com")) {
                return c.optString("value").takeIf { it.isNotBlank() }
            }
        }
        return null
    }

    /** Una orden al navegador por su protocolo de depuración; devuelve su «result». */
    private suspend fun cdp(ws: String, method: String): JSONObject? {
        val answer = CompletableDeferred<JSONObject?>()
        val socket = http.newWebSocket(Request.Builder().url(ws).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(JSONObject().put("id", 1).put("method", method).toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = runCatching { JSONObject(text) }.getOrNull() ?: return
                if (json.optInt("id") == 1) answer.complete(json.optJSONObject("result") ?: JSONObject())
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { answer.complete(null) }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { answer.complete(null) }
        })
        return try {
            withTimeoutOrNull(5_000) { answer.await() }
        } finally {
            socket.close(1000, null)
        }
    }
}
