import com.agomm.music.*
import java.io.File
import kotlin.system.exitProcess

/**
 * Lo que comparten dos aparatos de la misma cuenta además de la biblioteca (ver [Extras]). Se lanza dos veces con
 * LOCALAPPDATA distinto (a y b) contra wrangler dev en :8799. args: a|b|a2, correo.
 */
private var bad = 0
private fun ok(c: Boolean, m: String) { println((if (c) "OK   " else "MAL  ") + m); if (!c) bad++ }

fun main(args: Array<String>) {
    val (who, mail) = args
    Player.init()
    val song = Song("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg")
    val show = Podcast("MPSPprueba", "Mi pódcast", "Yo", "https://x/y.jpg", "UCyo")
    fun ep(n: Int) = Episode(Song("episodio00$n", "Episodio $n", show.name, show.cover), 3600, "")
    fun login() { runCatching { Account.register(mail, "prueba-local-1") }.onFailure { Account.login(mail, "prueba-local-1") }; AccountSync.afterLogin(); Thread.sleep(400); while (AccountSync.syncing) Thread.sleep(100); Thread.sleep(800) }
    when (who) {
        "a" -> {
            // Lo de antes de entrar con la cuenta también sube
            Hidden.hide(song); Hidden.hideArtist("Bad Bunny ft. X"); Hidden.rest(Song("descansa", "Cansina", "Alguien", "")); Extras.put(Extras.HIDE, "s:vieja", org.json.JSONObject().put("name", "Vieja").put("until", 1000)); Notes.set(song.id, "  La de la boda de Ana  "); Notes.set("otra", "x"); Notes.set("otra", " ")
            Podcasts.toggle(show); Podcasts.know(listOf(ep(1), ep(2), ep(3)), show)
            Podcasts.tell(ep(1).song.id, 600_000, 3_600_000); Podcasts.tell(ep(2).song.id, 3_590_000, 3_600_000)
            // Dos carpetas: una con una playlist y otra vacía
            val l = LibraryStore.createPlaylist("Pierna"); LibraryStore.addToPlaylist(l, song)
            Folders.put(LibraryStore.cloudId(l)!!, Folders.create("Gym").id); Folders.create("Coche")
            // Una emisora guardada
            val fm = Station("33333333-3333-3333-3333-333333333333", "Radio de prueba", "https://ejemplo.test/emision", "", "Madrid, España", "pop", false); Stations.know(listOf(fm)); Stations.toggle(fm.song.id)
            // Fijada arriba y con la portada de una canción
            Pins.set(LibraryStore.cloudId(l)!!, true); Faces.set(LibraryStore.cloudId(l)!!, song.thumbnailUrl)
            login(); ok(Extras.sync(), "A sube lo suyo")
        }
        "b" -> {
            login(); ok(Extras.sync(), "B se pone al día")
            ok(Notes.of(song.id) == "La de la boda de Ana" && Notes.of("otra") == null, "la nota: ${Notes.of(song.id)}")
            ok(SongList.search(listOf(song, Song("z", "Otra", "Nadie", "")), "boda").single() == song, "y se busca por ella")
            val rested = Hidden.all.single { it.key == "descansa" }; ok(rested.until - System.currentTimeMillis() in 29 * 86_400_000L..30 * 86_400_000L && "Vuelve el" in rested.back()!!, "descansa un mes: ${rested.back()}")
            ok("vieja" !in Hidden.songs && Extras.get(Extras.HIDE, "s:vieja") != null, "la que ya ha descansado, vuelve"); Hidden.tidy(); ok(Extras.get(Extras.HIDE, "s:vieja") == null, "y se quita del todo"); Hidden.show(rested)
            ok(Hidden.songs == setOf(song.id) && Hidden.artists == setOf("badbunny"), "no me interesa: ${Hidden.all.map { it.label }}")
            ok(Hidden.filter(listOf(song, Song("aaaaaaaaaaa", "Otra", "Rosalía, Bad Bunny", ""), Song("bbbbbbbbbbb", "Libre", "Rosalía", ""))).map { it.id } == listOf("bbbbbbbbbbb"), "y se filtra")
            ok(Stations.mine.singleOrNull()?.let { it.name == "Radio de prueba" && it.url == "https://ejemplo.test/emision" && it.place == "Madrid, España" } == true, "la emisora guardada, con su dirección: ${Stations.mine}"); Stations.toggle(Stations.mine[0].song.id)
            ok(Podcasts.followed == listOf(show), "pódcast seguido ${Podcasts.followed}")
            ok(Podcasts.resumeAt(ep(1).song.id) == 597_000L, "episodio a medias ${Podcasts.heard[ep(1).song.id]?.at}")
            ok(Podcasts.heard[ep(2).song.id]?.done == true, "episodio oído"); ok(ep(3).song.id !in Podcasts.heard, "el que no se ha oído no viaja")
            val gym = Folders.all.firstOrNull { it.name == "Gym" }; val leg = LibraryStore.playlists.firstOrNull { it.name == "Pierna" }
            ok(Folders.all.map { it.name } == listOf("Coche", "Gym") && leg != null && Folders.placed() == mapOf(LibraryStore.cloudId(leg.id) to gym?.id), "carpetas ${Folders.all.map { it.name }} ${Folders.placed().size}")
            val uid = leg?.let { LibraryStore.cloudId(it.id) }; ok(Pins.has(uid) && Faces.of(uid) == song.thumbnailUrl, "fijada y con su portada ${Pins.all()} ${Faces.of(uid)}")
            Pins.set(uid!!, false); Faces.set(uid, null)
            Folders.rename(gym!!.id, "Gimnasio"); Folders.remove(Folders.all.first { it.name == "Coche" }.id)
            Podcasts.tell(ep(1).song.id, 1_200_000, 3_600_000); Podcasts.toggle(show); Hidden.show(Hidden.all.first { !it.isArtist })
            ok(Extras.sync(), "B sube sus cambios")
        }
        "a2" -> {
            ok(Hidden.all.map { it.key }.toSet() == setOf("badbunny", song.id, "descansa") && Podcasts.isFollowed(show.id), "al abrir, A tiene lo que tenía: ${Hidden.all.map { it.key }} ${Podcasts.isFollowed(show.id)}")
            ok(Extras.sync(), "A se pone al día")
            ok(Podcasts.resumeAt(ep(1).song.id) == 1_197_000L, "sigue por donde iba en B"); ok(!Podcasts.isFollowed(show.id), "dejado de seguir en B"); ok(Hidden.songs.isEmpty() && Hidden.artists.size == 1, "quitado en B")
            ok(Stations.mine.isEmpty(), "la emisora que B ha quitado"); ok(Pins.all().isEmpty() && LibraryStore.playlists.all { Faces.of(LibraryStore.cloudId(it.id)) == null }, "ya no está fijada ni con esa portada")
            ok(Folders.all.map { it.name } == listOf("Gimnasio") && Folders.placed().size == 1, "carpeta renombrada en B y la otra quitada")
            val err = AccountSync.clearLibraryNow(); ok(err == null, "borrar la biblioteca $err"); Extras.sync()
            ok(Folders.all.isEmpty() && Folders.placed().isEmpty(), "sin carpetas")
            ok(Podcasts.heard.isEmpty() && Hidden.artists.size == 1, "sin pódcasts, pero lo que no le interesa sigue")
        }
        "b2" -> {
            Extras.sync(); ok(Podcasts.heard.isEmpty() && Podcasts.followed.isEmpty(), "borrados también en B ${Podcasts.heard.size}"); ok(Folders.all.isEmpty(), "y las carpetas")
            Hidden.hideArtist("Quevedo"); Account.logout(); ok(Hidden.all.isEmpty(), "al cerrar sesión no queda nada aquí")
            Account.login(mail, "prueba-local-1"); Extras.sync(); ok(Hidden.artists == setOf("badbunny", "quevedo"), "y al volver a entrar, está todo ${Hidden.artists}")
            runCatching { Account.deleteAccount("prueba-local-1") }
        }
    }
    Thread.sleep(1600) // se guarda un segundo después del último cambio
    println(if (bad == 0) "TODO BIEN" else "MAL $bad"); Runtime.getRuntime().halt(0)
}
