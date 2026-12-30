package com.agomm.music

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/**
 * "Igualar volumen" (como YouTube y Spotify): YouTube mide cuánto más fuerte suena cada canción que su
 * nivel de referencia (loudnessDb). Las que van por encima se bajan esos dB, así no hay saltos de
 * volumen de una canción a otra. Las más flojas se dejan como están (no se puede pasar del 100 %).
 */
object Loudness {
    private val file = File(AppDirs.data, "loudness.json")
    private val db = ConcurrentHashMap<String, Float>()
    private val failed = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                if (file.exists()) {
                    val o = JSONObject(file.readText())
                    o.keys().forEach { k -> db[k] = o.getDouble(k).toFloat() }
                }
            }
            loaded = true
        }
    }

    /** Multiplicador de volumen para [id] (1 si no se sabe o si está desactivado). */
    fun gain(id: String?): Double {
        if (id == null || !Settings.normalize) return 1.0
        ensureLoaded()
        val d = db[id] ?: return 1.0
        if (d <= 0f) return 1.0
        return 10.0.pow(-d / 20.0).coerceIn(0.25, 1.0)
    }

    fun isKnown(id: String): Boolean { ensureLoaded(); return db.containsKey(id) || id in failed }

    /** Pregunta a YouTube el volumen de la canción (una vez; queda guardado). */
    suspend fun fetch(id: String) {
        if (isKnown(id) || SoundCloud.isOne(id) || LocalMusic.isOne(id)) return
        withContext(Dispatchers.IO) {
            val v = runCatching { request(id) }.getOrNull()
            if (v == null) { failed += id; return@withContext }
            db[id] = v
            save()
        }
    }

    private fun request(id: String): Float? {
        val body = JSONObject()
            .put("videoId", id)
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "IOS").put("clientVersion", "20.03.02")
                .put("deviceMake", "Apple").put("deviceModel", "iPhone16,2")
                .put("osName", "iPhone").put("osVersion", "18.2.1.22C161").put("hl", "es")))
        val req = okhttp3.Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", "com.google.ios.youtube/20.03.02 (iPhone16,2; U; CPU iOS 18_2_1 like Mac OS X;)")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            val o = JSONObject(r.body?.string() ?: return null)
            val cfg = o.optJSONObject("playerConfig")?.optJSONObject("audioConfig")
            // Volumen de la canción menos el objetivo de YouTube (-14 LUFS): lo que habría que bajarla
            if (cfg != null && cfg.has("trackAbsoluteLoudnessLkfs"))
                return (cfg.getDouble("trackAbsoluteLoudnessLkfs") - cfg.optDouble("loudnessTargetLkfs", -14.0)).toFloat()
            if (cfg != null && cfg.has("loudnessDb")) return cfg.getDouble("loudnessDb").toFloat()
            val formats = o.optJSONObject("streamingData")?.optJSONArray("adaptiveFormats") ?: return null
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                if (f.has("loudnessDb")) return f.getDouble("loudnessDb").toFloat()
            }
            return null
        }
    }

    @Synchronized private fun save() {
        runCatching {
            val o = JSONObject()
            // Las 3000 últimas como mucho
            db.entries.toList().takeLast(3000).forEach { (k, v) -> o.put(k, v.toDouble()) }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(o.toString())
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
