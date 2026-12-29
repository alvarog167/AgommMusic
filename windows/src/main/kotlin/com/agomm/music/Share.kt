package com.agomm.music

import com.agomm.music.ui.Nav
import com.agomm.music.ui.Screen
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Playlists compartidas por enlace (las mismas que en el móvil):
 *  - https://music.gomezcloud.es/p/<id> → verla y guardarla,
 *  - …/p/<id>?c=<clave> → unirse para colaborar (todos pueden añadir y quitar canciones).
 * La web tiene un botón «Abrir en AgommMusic» (agomm://p/…), que Windows manda a la app.
 * Servidor: AgommRelease/worker.js (sharePublic, shareCreate, shareJoin).
 */
object PlaylistShare {
    data class Link(val id: String, val key: String?)
    data class Links(val url: String, val collab: String?)

    private val re = Regex("""(?:https?://([A-Za-z0-9.:-]+)|agomm:/)/p/([0-9A-Za-z]{10})(?:/?\?c=([0-9A-Za-z]{16}))?""")
    private val serverHost = runCatching { URL(AppRelease.url).authority }.getOrNull() ?: "music.gomezcloud.es"

    fun parse(text: String?): Link? {
        val m = re.find(text ?: return null) ?: return null
        val host = m.groupValues[1]
        if (host.isNotEmpty() && host != "music.gomezcloud.es" && host != serverHost) return null
        return Link(m.groupValues[2], m.groupValues[3].ifBlank { null })
    }

    /** Abre la playlist de un enlace. False si el texto no es un enlace de AgommMusic. */
    fun open(text: String?): Boolean {
        val l = parse(text) ?: return false
        Nav.go(Screen.SharedView(l.id, l.key))
        return true
    }

    class Shared(val name: String, val songs: List<Song>, val by: String)
    /** Una playlist compartida: nombre, canciones y de quién es (null si ya no existe o no hay conexión). */
    fun fetch(id: String): Shared? = runCatching {
        val c = URL(AppRelease.url.trimEnd('/') + "/p/$id.json").openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "AgommMusic-PC")
        if (c.responseCode != 200) return null
        val o = JSONObject(c.inputStream.use { it.readBytes().decodeToString() })
        Shared(o.optString("name").ifBlank { tr("Playlist compartida") }, o.optJSONArray("songs").songs(), o.optString("by"))
    }.getOrNull()

    /** Enlaces de una playlist tuya (la primera vez pasa a ser compartida). Tarda: llamar fuera de la pantalla. */
    fun links(playlistId: Long): Links? {
        if (Account.email == null) return null
        val uid = LibraryStore.cloudId(playlistId) ?: return null
        // La playlist tiene que estar ya en la cuenta
        if (AccountSync.syncNow(full = false) != AccountSync.OK) return null
        val (code, r) = runCatching { Account.post("/acc/share", JSONObject().put("pl", uid), auth = true) }.getOrNull() ?: return null
        if (code != 200 || r == null) return null
        if (LibraryStore.shareInfo(playlistId) == null) AccountSync.syncNow(full = true) // ahora sale como compartida
        return Links(r.optString("url"), r.optString("curl").takeIf { it.startsWith("http") })
    }

    /** Enlace de una lista que no es una playlist tuya (un mix, un álbum…): queda como una foto fija. */
    fun list(name: String, songs: List<Song>): Links? {
        if (Account.email == null || songs.isEmpty()) return null
        val list = org.json.JSONArray().apply { songs.distinctBy { it.id }.take(500).forEach { put(it.toJson()) } }
        val (code, r) = runCatching { Account.post("/acc/share/list", JSONObject().put("name", name).put("songs", list), auth = true) }.getOrNull() ?: return null
        return if (code == 200 && r != null) Links(r.optString("url"), null) else null
    }

    /** La imagen que enseña WhatsApp al mandar el enlace. */
    fun preview(url: String, jpeg: ByteArray) {
        val id = parse(url)?.id ?: return
        runCatching { Account.post("/acc/share/img", JSONObject().put("id", id).put("jpg", java.util.Base64.getEncoder().encodeToString(jpeg)), auth = true) }
    }

    /** Unirse para colaborar. Devuelve el id de la playlist en tu biblioteca, o lanza el problema. */
    fun join(id: String, key: String): Long {
        if (Account.email == null) throw Account.Problem(tr("Inicia sesión para colaborar"))
        val (code, r) = runCatching { Account.post("/acc/share/join", JSONObject().put("id", id).put("c", key), auth = true) }
            .getOrElse { throw Account.Problem(tr("No se ha podido conectar con el servidor")) }
        when (code) {
            200 -> {}
            403 -> throw Account.Problem(tr("Ese enlace para colaborar ya no vale: pide uno nuevo"))
            404 -> throw Account.Problem(tr("Esta playlist ya no está compartida"))
            409 -> throw Account.Problem(tr("Esta playlist ya tiene el máximo de personas"))
            401 -> throw Account.Problem(tr("La sesión ha caducado: vuelve a iniciar sesión"))
            else -> throw Account.Problem(tr("No se ha podido unir ({0})", code))
        }
        val pl = r?.optString("pl").orEmpty()
        AccountSync.syncNow(full = true)
        return LibraryStore.localIdOf(pl) ?: throw Account.Problem(tr("No se ha podido unir"))
    }

    fun listenText(name: String, count: Int, url: String) = tr("🎵 Escucha mi playlist «{0}» en AgommMusic ({1}):\n{2}", name, songsLabel(count), url)
    fun collabText(name: String, url: String) = tr("🤝 Te invito a mi playlist «{0}» en AgommMusic: añade las canciones que quieras.\n{1}", name, url)
}
