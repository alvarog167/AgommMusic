package com.agomm.music

import com.agomm.music.ui.*

/**
 * Lo que guarda algo que se ve en pantalla. Kotlin crea cada uno la primera vez que se usa, y si eso lo hace otro hilo
 * justo mientras se dibuja, Compose no puede leerlo y la app se cierra («Reading a state that was created after the
 * snapshot was taken»). Por eso se crean todos al arrancar, antes que la ventana y que los demás hilos. Si falta alguno,
 * lo dice ArranqueCheck.
 */
internal object States {
    val all: List<Any> get() = listOf(
        Settings, Account, AccountSync, Assistant, BetterEar, Casting, DeskLyrics, Discord, Downloads, Equalizer, Extras, Friends, HistoryTrip, HomeRows, Jam, KeepNew,
        Lang, Legal, LibraryStore, LinkServer, LocalMusic, LyricsSize, LyricsSound, LyricsTranslator, Accent, Names, Nav, NewDiscs, OfflineMixes, PlayLog, Player,
        Podcasts, Recommender, Relay, SearchHelp, SleepPc, SleepTimer, SongDrag, Stations, Stats, Trash, Updater
    )

    /** Desde el hilo principal, antes de abrir la ventana. */
    fun create() { runCatching { all.size }.onFailure { it.printStackTrace() } }
}
