package com.example.mussicbrave

import android.net.Uri
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Compartir playlists con un enlace, sin servidor propio.
 *
 * El enlace es uno de YouTube ("watch_videos?video_ids=…") con las canciones de la playlist y su
 * nombre al final (#agomm=Nombre). Así:
 *  - quien no tenga la app lo abre y lo escucha en YouTube,
 *  - y AgommMusic lo reconoce (compartido a la app, copiado o tocado) y abre la playlist completa.
 */
object SharedPlaylist {

    /** Hasta 200 canciones (el enlace sigue siendo manejable: ~2,5 KB). */
    private const val MAX_SONGS = 200

    /** [shareId]: enlace de AgommMusic (music.gomezcloud.es/p/<id>); [key]: clave para colaborar. */
    data class Parsed(val name: String, val ids: List<String>, val shareId: String? = null, val key: String? = null)

    private val serverHost: String = runCatching { Uri.parse(BuildConfig.REL_URL).authority }.getOrNull() ?: "music.gomezcloud.es"
    private val shareLink = Regex("""(?:https?://([A-Za-z0-9.:-]+)|agomm:/)/p/([0-9A-Za-z]{10})(?:/?\?c=([0-9A-Za-z]{16}))?""")

    /** Enlace nuevo de AgommMusic (https://music.gomezcloud.es/p/<id>[?c=clave] o agomm://p/<id>). */
    fun parseShareLink(text: String?): Parsed? {
        if (text.isNullOrBlank()) return null
        val m = shareLink.find(text) ?: return null
        val host = m.groupValues[1]
        if (host.isNotEmpty() && host != "music.gomezcloud.es" && host != serverHost) return null
        return Parsed(tr("Playlist compartida"), emptyList(), m.groupValues[2], m.groupValues[3].ifBlank { null })
    }

    fun buildLink(name: String, songs: List<Song>): String {
        val ids = songs.map { it.id }.distinct().take(MAX_SONGS).joinToString(",")
        return "https://www.youtube.com/watch_videos?video_ids=$ids#agomm=" + URLEncoder.encode(name, "UTF-8")
    }

    /** Mensaje que se envía: qué es, cómo abrirlo y el enlace. */
    fun shareText(name: String, songs: List<Song>): String {
        val count = songs.distinctBy { it.id }.size.coerceAtMost(MAX_SONGS)
        return tr("🎵 Te comparto mi playlist «{0}» ({1})\n\n", name, songsLabel(count)) +
            tr("👉 Copia el enlace y abre la aplicación AgommMusic: te saldrá «Playlist copiada · Abrir».\n") +
            tr("(Sin la app, toca el enlace y se abre en YouTube.)\n\n") +
            buildLink(name, songs)
    }

    /** Busca un enlace de playlist compartida dentro de un texto (puede venir con más cosas alrededor). */
    fun parse(text: String?): Parsed? {
        parseShareLink(text)?.let { return it }
        if (text.isNullOrBlank() || !text.contains("watch_videos")) return null
        val url = Regex("""https?://\S*watch_videos\S*""").find(text)?.value ?: return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val ids = uri.getQueryParameter("video_ids")?.split(",")
            ?.map { it.trim() }?.filter { it.matches(Regex("[A-Za-z0-9_-]{11}")) }
            .orEmpty()
        if (ids.isEmpty()) return null
        val name = uri.encodedFragment?.substringAfter("agomm=", "")?.takeIf { it.isNotBlank() }
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            ?: tr("Playlist compartida")
        return Parsed(name, ids)
    }
}
