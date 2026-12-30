package com.example.mussicbrave

import android.content.Context
import android.net.wifi.WifiManager
import com.example.mussicbrave.recommend.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Lo que el Jam (Jam.kt) necesita de Android: la sesión, la Wi-Fi y la cola del reproductor. */
object JamAndroid {
    /** La pone el servicio de música mientras está en marcha. */
    @Volatile var queue: ((List<Song>?) -> Unit)? = null
    private var wifi: WifiManager.MulticastLock? = null

    fun init(c: Context) {
        val app = c.applicationContext
        Jam.platform = object : Jam.Platform {
            override val relay = BuildConfig.REL_URL
            override fun headers(path: String) = CloudAccount.socketHeaders(path)
            override fun seal(token: String, json: JSONObject) = PcRelay.seal(token, json)
            override fun open(token: String, text: String) = PcRelay.open(token, text)
            override fun queue(songs: List<Song>?) { queue?.invoke(songs) }
            override fun listenWifi(on: Boolean) {
                runCatching {
                    if (on && wifi == null) wifi = (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("jam").apply { setReferenceCounted(false); acquire() }
                    else if (!on) { wifi?.release(); wifi = null }
                }
            }
        }
    }
}

/** Una canción compartida: https://music.gomezcloud.es/s/<id> (con la app instalada se abre en ella). */
object SongLink {
    private val re = Regex("""(?:https?://[A-Za-z0-9.:-]+|agomm:/)/s/([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    /** [ms]: por dónde tiene que empezar a sonar. */
    fun of(song: Song, ms: Long = 0) = if (SoundCloud.isOne(song.id)) SoundCloud.link(song.id) else "https://music.gomezcloud.es/s/${song.id}" + if (ms >= 1000) "?t=${ms / 1000}" else ""
    fun parse(text: String?): String? = text?.let { re.find(it)?.groupValues?.get(1) }

    suspend fun fetch(c: Context, id: String): Song? = withContext(Dispatchers.IO) {
        YouTubeMusic.init(c)
        // La radio de una canción empieza por ella misma, con su título y portada buenos
        runCatching { YouTubeMusic.radio(id).firstOrNull()?.song?.takeIf { it.id == id } }.getOrNull()
            ?: runCatching { YouTubeRepository.songsForIds(listOf(id)).firstOrNull() }.getOrNull()
    }
}
