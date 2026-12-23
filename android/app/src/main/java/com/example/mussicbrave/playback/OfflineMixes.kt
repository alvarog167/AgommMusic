package com.example.mussicbrave.playback

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import com.example.mussicbrave.PlaylistDatabaseHelper
import com.example.mussicbrave.recommend.HomeRecs
import com.example.mussicbrave.recommend.TasteEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * «Mixes sin conexión»: con Wi-Fi, los primeros mixes del día se bajan solos y los de ayer se borran. No salen en
 * Descargas ni en Música/AgommMusic: son de usar y tirar (ver OfflineDownloads.keepAuto).
 */
object OfflineMixes {
    private const val MIXES = 5
    private const val SONGS = 25
    private fun prefs(c: Context) = c.getSharedPreferences("offline_mixes", Context.MODE_PRIVATE)
    fun enabled(c: Context) = prefs(c).getBoolean("on", false)

    fun change(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).putInt("day", -1).apply()
        MixJob.schedule(c, on)
        if (on) TasteEngine.loadCached(c)?.let { refresh(c, it) } else { OfflineDownloads.init(c); OfflineDownloads.keepAuto(emptyList()) }
    }

    /** Hay mixes nuevos (una vez al día). */
    fun refresh(c: Context, home: HomeRecs) {
        if (!enabled(c) || home.dailyMixes.isEmpty() || prefs(c).getInt("day", -1) == home.dayKey) return
        OfflineDownloads.init(c)
        OfflineDownloads.keepAuto(home.dailyMixes.take(MIXES).flatMap { it.songs.take(SONGS) }.distinctBy { it.id })
        prefs(c).edit().putInt("day", home.dayKey).apply()
    }
}

/** Prepara los mixes del día aunque no abras la app: con Wi-Fi y sitio en el móvil. */
class MixJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching {
                if (OfflineMixes.enabled(this@MixJob)) {
                    val old = TasteEngine.loadCached(this@MixJob)
                    val now = System.currentTimeMillis()
                    val today = ((now + java.util.TimeZone.getDefault().getOffset(now)) / (24 * 60 * 60 * 1000L)).toInt()
                    if (old == null || old.dayKey != today) TasteEngine.compute(this@MixJob, PlaylistDatabaseHelper(this@MixJob), old)
                    else OfflineMixes.refresh(this@MixJob, old)
                }
            }
            jobFinished(params, false) // las descargas las lleva DownloadJob
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 7330
        fun schedule(c: Context, on: Boolean) {
            val js = c.getSystemService(JobScheduler::class.java) ?: return
            if (!on) { js.cancel(ID); return }
            js.schedule(JobInfo.Builder(ID, ComponentName(c, MixJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                .setPeriodic(6 * 60 * 60_000L).setPersisted(true).apply { if (android.os.Build.VERSION.SDK_INT >= 26) setRequiresStorageNotLow(true) }.build())
        }
    }
}
