import com.agomm.music.*

/**
 * Prueba de playlists compartidas contra el servidor local (wrangler dev en :8799, clave localtest).
 * Con AGOMM_TEST=1, AGOMM_RELEASE_URL, AGOMM_RELEASE_KEY y otro LOCALAPPDATA.
 * args: <enlace para colaborar de otra cuenta> (lo crea share-owner.mjs)
 */
fun main(args: Array<String>) {
    fun ok(c: Boolean, m: String) = println((if (c) "OK   " else "FAIL ") + m)
    val invite = args[0]
    Account.register("pc" + System.currentTimeMillis().toString(36) + "@prueba.test", "clave-de-prueba-123")
    AccountSync.afterLogin()
    Thread.sleep(4000)
    ok(AccountSync.syncNow() == AccountSync.OK, "PC con cuenta y sincronizado")

    // 1. Compartir una playlist del PC
    val songs = listOf(
        Song("kJQP7kiw5Fk", "Despacito", "Luis Fonsi", "https://i.ytimg.com/vi/kJQP7kiw5Fk/hqdefault.jpg"),
        Song("JGwWNGJdvx8", "Shape of You", "Ed Sheeran", "https://i.ytimg.com/vi/JGwWNGJdvx8/hqdefault.jpg"),
    )
    val mine = LibraryStore.createPlaylist("Del PC")
    LibraryStore.addManyToPlaylist(mine, songs)
    val links = PlaylistShare.links(mine)
    ok(links != null && links.url.contains("/p/") && links.collab?.contains("?c=") == true, "enlaces: ${links?.url} / ${links?.collab}")
    ok(LibraryStore.shareInfo(mine)?.optBoolean("own") == true, "la playlist sale como compartida y tuya")
    val l = PlaylistShare.parse(links?.url)
    ok(l != null && PlaylistShare.fetch(l.id)?.songs?.size == 2, "el enlace se lee (2 canciones)")
    ok(PlaylistShare.parse("agomm://p/AbCdEfGhIj?c=0123456789abcdef")?.key == "0123456789abcdef", "lee agomm://p/…?c=")
    ok(PlaylistShare.parse("https://otra-web.com/p/AbCdEfGhIj") == null, "no abre enlaces de otras webs")

    // 2. Unirse a la de otra persona y añadir una canción
    val inv = PlaylistShare.parse(invite)!!
    val pid = PlaylistShare.join(inv.id, inv.key!!)
    val p = LibraryStore.playlist(pid)
    ok(p != null && p.songs.isNotEmpty(), "unido: «${p?.name}» con ${p?.songs?.size} canciones")
    ok((LibraryStore.shareInfo(pid)?.optInt("n") ?: 0) >= 2, "sale como colaborativa (${LibraryStore.shareInfo(pid)})")
    LibraryStore.addToPlaylist(pid, Song("09R8_2nJtjg", "Sugar", "Maroon 5", "https://i.ytimg.com/vi/09R8_2nJtjg/hqdefault.jpg"))
    Thread.sleep(8000) // se manda sola a los 4 s
    ok(LibraryStore.pendingCount == 0, "la canción añadida se ha mandado sola")

    // 3. Meter una playlist en otra
    val n = LibraryStore.addManyToPlaylist(mine, LibraryStore.playlist(pid)!!.songs)
    Thread.sleep(500) // la lista se refresca en el hilo de la pantalla
    ok(n > 0 && LibraryStore.playlist(mine)!!.songs.size == 2 + n, "añadir una playlist a otra: +$n, quedan ${LibraryStore.playlist(mine)?.songs?.map { it.title }}")
    System.exit(0)
}
