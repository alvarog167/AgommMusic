import com.agomm.music.*
import kotlinx.coroutines.runBlocking
import java.util.prefs.Preferences

/** Importar por enlace de Deezer y Apple Music, con listas públicas de verdad. */
fun main() {
    check("MemoryPrefs" in Preferences.userRoot().javaClass.name) { "faltan los ajustes de prueba" }
    var bad = 0
    fun ok(name: String, yes: Boolean, extra: Any = "") { println((if (yes) "ok   " else "MAL  ") + name + " " + extra); if (!yes) bad++ }
    YouTubeMusic.init(AppDirs.base)
    ok("reconoce los enlaces", listOf("https://www.deezer.com/es/playlist/3155776842?utm_source=x", "mira https://www.deezer.com/album/302127", "https://link.deezer.com/s/30abCDe", "https://music.apple.com/es/playlist/éxitos-de-hoy/pl.f4d106fed2bd41149aaacabb233eb5eb", "https://music.apple.com/es/album/motomami/1600000000").all { Importer.canImport(it) })
    ok("y no los demás", listOf("https://www.deezer.com/es/artist/27", "https://apple.com/es/music", "hola", "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M").none { LinkImport.isLink(it) })
    fun show(f: LinkImport.Found?) = f?.let { "${it.name}: ${it.tracks.size} de ${it.total}, ${it.tracks.first()}" } ?: "nada"
    fun full(f: LinkImport.Found?) = f != null && f.tracks.size >= f.total && f.tracks.all { it.title.isNotBlank() && it.artist.isNotBlank() && it.durationSec > 0 }
    LinkImport.read("https://www.deezer.com/es/playlist/3155776842").let { ok("playlist de Deezer", full(it) && it!!.total >= 50, show(it)) }
    LinkImport.read("https://www.deezer.com/album/302127").let { ok("disco de Deezer", full(it), show(it)) }
    LinkImport.read("https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb").let { ok("playlist de Apple Music", full(it), show(it)) }
    LinkImport.read("https://music.apple.com/es/album/all-i-want-for-christmas-is-you/585972750").let { ok("disco de Apple Music", full(it), show(it)) }
    LinkImport.read("https://deezer.page.link/QFrmJ2UzBNdybEbN7").let { ok("enlace corto de una playlist de Deezer", full(it), show(it)) }
    LinkImport.read("https://deezer.page.link/9RuVGNERuAbUzVTz8").let { ok("enlace corto de un disco de Deezer", full(it), show(it)) }
    LinkImport.read("https://www.deezer.com/playlist/15982197683").let { ok("playlist de un usuario de Deezer, larga", full(it) && it!!.total > 300, show(it)) }
    LinkImport.read("https://music.apple.com/dk/playlist/ode-an-die-freude-writing-list/pl.u-GLbRF8VkGA1?l=da").let { ok("playlist de un usuario de Apple Music", full(it), show(it)) }
    ok("una que no existe", runCatching { LinkImport.read("https://www.deezer.com/playlist/1") }.getOrNull() == null)
    val r = runBlocking { Importer.import("https://www.deezer.com/album/302127") { _, _ -> } }
    ok("y encuentra sus canciones", r is PlaylistImportResult.Success && r.songs.size >= 10, (r as? PlaylistImportResult.Success)?.let { "${it.title}: ${it.songs.size} ${it.note ?: ""} ${it.songs.take(3).map { s -> s.title }}" } ?: r)
    // Una sola canción
    fun one(name: String, link: String, title: String, artist: String) {
        val s = runBlocking { LinkImport.song(link, AppLinks::song) }
        ok(name, LinkImport.maybeSong(link) && s != null && s.title.contains(title, true) && s.artist.contains(artist, true), s?.let { it.title + " · " + it.artist } ?: "nada")
    }
    one("canción de Deezer", "https://www.deezer.com/es/track/936899?utm_source=x", "Where Is My Mind", "Pixies")
    one("canción de Deezer, enlace corto", "https://deezer.page.link/7CZUhdkkYrNYkxLYA", "Where Is My Mind", "Pixies")
    one("canción de Apple Music", "https://music.apple.com/es/album/all-i-want-for-christmas-is-you/585972750?i=585972803", "All I Want", "Mariah")
    one("canción de Spotify", "https://open.spotify.com/intl-es/track/0bYg9bo50gSsH3LtXe2SQn?si=x", "All I Want", "Mariah")
    one("canción de YouTube", "https://youtu.be/yXQViqx6GMY?si=abc", "All I Want", "Mariah")
    one("canción de YouTube Music", "https://music.youtube.com/watch?v=yXQViqx6GMY&si=abc", "All I Want", "Mariah")
    ok("una playlist no es una canción", listOf("https://www.deezer.com/es/playlist/3155776842", "https://music.apple.com/es/album/x/585972750", "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M", "https://www.youtube.com/playlist?list=PLabcdefghijk").none { LinkImport.maybeSong(it) })
    ok("ni un enlace corto de playlist", runBlocking { LinkImport.song("https://deezer.page.link/QFrmJ2UzBNdybEbN7", AppLinks::song) } == null)
    println(if (bad == 0) "TODO BIEN" else "$bad MAL")
    Runtime.getRuntime().halt(if (bad == 0) 0 else 1)
}
