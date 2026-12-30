package com.example.mussicbrave

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

/**
 * Cargador de portadas de toda la app (Coil):
 *  - aparecen con un fundido suave en vez de "de golpe" (como en Spotify),
 *  - caché en memoria y en disco grande: al volver a una pantalla, las portadas salen al instante
 *    sin gastar datos (las miniaturas de YouTube no cambian, así que no preguntamos si han cambiado).
 */
class AgommApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        runCatching { CrashReport.install(this) }
        // Lo que guarda algo que se ve y nadie crea más abajo: si lo hiciera otro hilo mientras se dibuja, la app se cerraría
        listOf(LocalMusic, Jam, PcLink, com.example.mussicbrave.playback.DownloadFiles, com.example.mussicbrave.playback.LastQueue, com.example.mussicbrave.ui.HistoryTrip, com.example.mussicbrave.ui.WhatsNew)
        runCatching { com.example.mussicbrave.ui.theme.Accent.init(this) }
        runCatching { Updater.init(this) }
        runCatching { YtSetup.init(java.io.File(filesDir, "youtube.json"), Updater::youtube, Updater::verify, com.example.mussicbrave.playback.StreamResolver::renewed) }
        runCatching { CloudAccount.init(this) }
        runCatching { Lang.init(filesDir) }
        runCatching { getSharedPreferences("lyrics_look", MODE_PRIVATE).let { p -> com.example.mussicbrave.ui.player.LyricsSize.start(p.getFloat("scale", 1f)) { v -> p.edit().putFloat("scale", v).apply() } } }
        runCatching { Names.init(java.io.File(filesDir, "names.json"), { CloudAccount.email != null && !CloudAccount.mustChange }, CloudAccount::authed) }
        runCatching { Friends.init(java.io.File(filesDir, "friends.json"), { CloudAccount.email != null && !CloudAccount.mustChange }, CloudAccount::authed) }
        runCatching { LyricsRepository.init(this) }
        runCatching { LyricsTranslator.init(filesDir); LyricsSound.init(filesDir); Lengths.init(filesDir) }
        runCatching { Trash.init(java.io.File(filesDir, "trash.json")) }
        runCatching { com.example.mussicbrave.ui.FloatLyrics.init(this) }
        com.example.mussicbrave.playback.SongSound.init(this)
        runCatching { KeepNew.init(java.io.File(filesDir, "keep.json")) }
        runCatching { Origins.init(java.io.File(filesDir, "origins.json")) }
        runCatching { LongMixes.init(java.io.File(filesDir, "mixes.json")) }
        runCatching { Chapters.init(java.io.File(filesDir, "chapters.json")); Chapters.describe = com.example.mussicbrave.playback.VideoFinder::about }
        runCatching { Podcasts.init(java.io.File(filesDir, "podcasts.json")) }
        runCatching { HomeRows.init(java.io.File(filesDir, "home.txt")) }
        runCatching { Stations.init(java.io.File(filesDir, "radio.json")) }
        runCatching { AccountSync.init(this) }
        runCatching {
            Extras.init(java.io.File(filesDir, "extras.json"), { CloudAccount.email != null && !CloudAccount.mustChange }) { CloudAccount.authed("/acc/x", it) }
            Podcasts.share()
            Backup.moveHidden(this)
        }
        runCatching { com.example.mussicbrave.playback.Assistant.init(this) }
        JamAndroid.init(this)
        // Tras actualizar la app Android borra sus tareas: volvemos a programar la sincronización con el PC
        if (PcLink.current(this) != null) runCatching { PcSyncJob.schedule(this) }
        // Reanuda las descargas que quedaron a medias y reprograma su tarea de fondo
        runCatching {
            com.example.mussicbrave.playback.OfflineDownloads.init(this)
            com.example.mussicbrave.playback.DownloadJob.schedule(this)
        }
        runCatching { com.example.mussicbrave.playback.NewReleasesJob.schedule(this) }
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .crossfade(220)
        .respectCacheHeaders(false)
        .memoryCache {
            MemoryCache.Builder(this).maxSizePercent(0.22).build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(150L * 1024 * 1024)
                .build()
        }
        .build()
}
