package com.agomm.music

import androidx.compose.runtime.snapshotFlow
import com.agomm.music.ui.Nav
import com.agomm.music.ui.Screen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.prefs.Preferences

/** Lo que el Jam (Jam.kt) necesita del PC: la sesión y la cola del reproductor. */
object JamPc {
    private val prefs = Preferences.userRoot().node("agommmusic")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)

    var name: String
        get() = Names.shown.ifBlank { prefs.get("jam_name", "") } // el de tu cuenta; si no hay, el que escribiste aquí
        set(v) = prefs.put("jam_name", v.trim().take(40))

    fun init() {
        Jam.platform = object : Jam.Platform {
            override val relay = AppRelease.url
            override fun headers(path: String) = Account.socketHeaders(path)
            override fun seal(token: String, json: JSONObject) = Relay.seal(token, json)
            override fun open(token: String, text: String) = Relay.open(token, text)
            override fun queue(songs: List<Song>?) { scope.launch { Player.jam(songs) } }
        }
        scope.launch { snapshotFlow { Player.current to Player.isPlaying }.collect { (s, on) -> Jam.playing(s?.takeIf { !Stations.isOne(it.id) && !LocalMusic.isOne(it.id) }, on); if (on) Friends.playing(s?.takeIf { !Settings.privateSession && !Podcasts.isEpisode(it.id) && !LocalMusic.isOne(it.id) }) } }
    }
}

/** Una canción compartida: https://music.gomezcloud.es/s/<id>. */
object SongLink {
    private val re = Regex("""(?:https?://[A-Za-z0-9.:-]+|agomm:/)/s/([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])""")
    /** [ms]: por dónde tiene que empezar a sonar. */
    fun of(song: Song, ms: Long = 0) = if (SoundCloud.isOne(song.id)) SoundCloud.link(song.id) else "https://music.gomezcloud.es/s/${song.id}" + if (ms >= 1000) "?t=${ms / 1000}" else ""
    fun parse(text: String?): String? = text?.let { re.find(it)?.groupValues?.get(1) }
}

/** Enlaces de AgommMusic que abre la app: playlists (/p), Jam (/j), Blend (/b), canciones (/s) y amigos (/u). */
object AppLinks {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Swing)
    fun ours(text: String?) = PlaylistShare.parse(text) != null || Jam.codeFrom(text) != null || Blend.codeFromLink(text) != null || SongLink.parse(text) != null || Friends.codeFrom(text) != null

    /** La canción con ese id: la radio de una canción empieza por ella misma, con su título y portada buenos. */
    suspend fun song(id: String): Song? = withContext(Dispatchers.IO) { runCatching { YouTubeMusic.radio(id).firstOrNull()?.song?.takeIf { it.id == id } }.getOrNull() }

    fun open(text: String?): Boolean {
        if (PlaylistShare.open(text)) return true
        Jam.codeFrom(text)?.let { Nav.jamCode = it; Nav.go(Screen.Jam); return true }
        Blend.codeFromLink(text)?.let { Nav.blendCode = it; Nav.go(Screen.Blend); return true }
        Friends.codeFrom(text)?.let { Nav.friendLink = it; Nav.go(Screen.Friends); return true }
        val id = SongLink.parse(text) ?: return false
        scope.launch {
            val s = song(id)
            if (s != null) Player.play(listOf(s), source = tr("Compartida contigo"), startMs = Moments.at(text)) else Nav.toast(tr("No se ha podido abrir la canción"))
        }
        return true
    }
}
