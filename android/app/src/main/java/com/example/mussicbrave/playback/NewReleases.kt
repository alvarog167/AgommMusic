package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import com.example.mussicbrave.recommend.YouTubeMusic
import com.example.mussicbrave.ui.FollowedArtists
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Estrenos de los artistas que sigues: dos veces al día se mira (poco a poco, sin saturar a YouTube)
 * si han sacado un disco o sencillo nuevo. Si es así, sus canciones se ponen arriba del todo en la
 * playlist «Estrenos de tus artistas» y llega una notificación.
 * La primera vez que se mira un artista solo se apunta lo que ya tenía (no avisa de lo antiguo).
 */
object NewReleases {
    val PLAYLIST_NAME: String get() = tr("Estrenos de tus artistas")
    private const val CHANNEL = "estrenos"
    private const val NOTIF_ID = 4730
    /** Artistas revisados en cada pasada (por turnos): con 2 pasadas al día, 60 artistas al día. */
    private const val PER_RUN = 30

    private fun prefs(c: Context) = c.getSharedPreferences("new_releases", Context.MODE_PRIVATE)

    suspend fun check(c: Context) {
        val artists = FollowedArtists(c).artists
        if (artists.isEmpty()) return
        YouTubeMusic.init(c)
        val p = prefs(c)
        val start = p.getInt("cursor", 0).let { if (it >= artists.size) 0 else it }
        val batch = (artists.drop(start) + artists.take(start)).take(PER_RUN)
        val thisYear = Calendar.getInstance().get(Calendar.YEAR)
        val found = ArrayList<Pair<String, com.example.mussicbrave.recommend.Release>>() // artista → disco nuevo
        for (artist in batch) {
            val key = "seen_" + artist.channelId
            val releases = runCatching { YouTubeMusic.artistReleases(artist.channelId, maxAgeMs = 6 * 60 * 60 * 1000L) }.getOrNull()
                ?: continue
            val all = releases.singles + releases.albums
            val seen = p.getStringSet(key, null)
            if (seen != null) {
                all.filter { it.browseId !in seen && (it.year == null || it.year >= thisYear - 1) }
                    .forEach { found += artist.name to it }
            }
            p.edit().putStringSet(key, ((seen ?: emptySet()) + all.map { it.browseId }).toSet()).apply()
            delay(1500)
        }
        p.edit().putInt("cursor", (start + batch.size) % artists.size.coerceAtLeast(1)).apply()
        if (found.isEmpty()) return

        // Canciones de los estrenos (las más nuevas arriba)
        val songs = found.flatMap { (_, r) ->
            runCatching { YouTubeMusic.albumTracks(r.browseId) }.getOrDefault(emptyList()).map { it.song }
        }.distinctBy { it.id }
        val added = addToPlaylist(c, songs)
        notify(c, found, added)
    }

    /** Pone las canciones arriba de la playlist de estrenos. Si la borraste, no se vuelve a crear. */
    private fun addToPlaylist(c: Context, songs: List<Song>): Boolean {
        if (songs.isEmpty()) return false
        val p = prefs(c)
        val db = PlaylistDatabaseHelper(c)
        val saved = p.getLong("playlist", -1L)
        val exists = db.getAllPlaylists().any { it.id == saved }
        if (saved > 0 && !exists) return false
        val id = if (exists) saved else db.createPlaylist(PLAYLIST_NAME).also { p.edit().putLong("playlist", it).apply() }
        if (id <= 0) return false
        val current = db.getSongsForPlaylist(id)
        val fresh = songs.filter { s -> current.none { it.id == s.id } }
        if (fresh.isEmpty()) return true
        db.addSongsToPlaylist(id, fresh)
        db.reorderPlaylist(id, fresh + current)
        return true
    }

    private fun notify(c: Context, found: List<Pair<String, com.example.mussicbrave.recommend.Release>>, inPlaylist: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, tr("Estrenos de tus artistas"), android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Cuando un artista que sigues saca un disco o un sencillo nuevo")
            })
        }
        val (artist, release) = found.first()
        val kind = if (release.isSingle) tr("sencillo") else tr("disco")
        val title = if (found.size == 1) tr("Nuevo {0} de {1}", kind, artist) else tr("{0} estrenos de tus artistas", found.size)
        val text = (if (found.size == 1) release.title else found.joinToString(" · ") { "${it.first}: ${it.second.title}" }) +
            if (inPlaylist) tr("\nYa está en tu playlist «{0}»", PLAYLIST_NAME) else ""
        val open = c.packageManager.getLaunchIntentForPackage(c.packageName) ?: return
        val pi = PendingIntent.getActivity(c, NOTIF_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}

/** El aviso de que ha salido algo en los pódcasts que sigues; se mira en la misma tarea que los estrenos. */
object NewEpisodes {
    private const val CHANNEL = "episodios"
    private const val NOTIF_ID = 4731

    suspend fun check(c: Context) {
        YouTubeMusic.init(c)
        val new = com.example.mussicbrave.Podcasts.look(6 * 60 * 60 * 1000L)
        if (new.isNotEmpty()) notify(c, new)
    }

    internal fun notify(c: Context, new: List<com.example.mussicbrave.Podcasts.Fresh>) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, tr("Episodios nuevos"), android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = tr("Cuando sale un episodio de un pódcast que sigues")
            })
        }
        val (title, text) = com.example.mussicbrave.newsLabel(new)
        val open = android.content.Intent(c, com.example.mussicbrave.MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW)
            .setData(android.net.Uri.parse(com.example.mussicbrave.MainActivity.OPEN_PODCASTS_LINK)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, NOTIF_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}

/** «Tu semana», los lunes: sin sonido, y se apaga en los avisos del sistema como los demás. */
object WeekNotice {
    private const val CHANNEL = "semana"
    private const val NOTIF_ID = 4732

    fun check(c: Context, now: Long = System.currentTimeMillis()) {
        val p = c.getSharedPreferences("week_news", Context.MODE_PRIVATE)
        val week = com.example.mussicbrave.WeekNews.due(now, p.getString("told", null)) ?: return
        val plays = PlaylistDatabaseHelper(c).getPlayEvents(com.example.mussicbrave.WeekNews.since(now), 20_000)
            .filter { !it.skipped && !com.example.mussicbrave.Podcasts.isEpisode(it.song.id) }.map { com.example.mussicbrave.SongStory.Play(it.song, it.timestamp, it.listenedMs) }
        p.edit().putString("told", week).apply()
        com.example.mussicbrave.WeekNews.tell(plays, now, com.example.mussicbrave.recommend.Taste::trackKey)?.let { (title, text) -> notify(c, title, text) }
    }

    private fun notify(c: Context, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = c.getSystemService(android.app.NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, tr("Tu semana"), android.app.NotificationManager.IMPORTANCE_LOW).apply {
                description = tr("Los lunes, lo que has escuchado la semana anterior")
            })
        }
        val open = android.content.Intent(c, com.example.mussicbrave.MainActivity::class.java).setAction(android.content.Intent.ACTION_VIEW)
            .setData(android.net.Uri.parse(com.example.mussicbrave.ui.AppShortcuts.OPEN + "week")).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val n = androidx.core.app.NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(c, NOTIF_ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIF_ID, n) }
    }
}

/** Tarea de fondo de [NewReleases]: cada 12 h con internet, aunque la app esté cerrada. */
class NewReleasesJob : android.app.job.JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: android.app.job.JobParameters): Boolean {
        scope.launch {
            runCatching { NewReleases.check(applicationContext) }
            runCatching { NewEpisodes.check(applicationContext) }
            runCatching { WeekNotice.check(applicationContext) }
            runCatching { CleanDownloads.run(applicationContext) }
            runCatching { OfflineDownloads.keepNew(applicationContext) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: android.app.job.JobParameters): Boolean = true

    companion object {
        private const val ID = 7330

        fun schedule(c: Context) {
            val js = c.getSystemService(android.app.job.JobScheduler::class.java) ?: return
            if (js.getPendingJob(ID) != null) return
            js.schedule(
                android.app.job.JobInfo.Builder(ID, android.content.ComponentName(c, NewReleasesJob::class.java))
                    .setRequiredNetworkType(android.app.job.JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(12 * 60 * 60 * 1000L)
                    .setPersisted(true)
                    .build()
            )
        }
    }
}
