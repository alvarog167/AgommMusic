package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Widget "Próxima alarma": la hora grande, cuándo y qué suena. Al tocarlo se abren las alarmas. */
class AlarmWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = AlarmWidgetUpdater.update(context)
}

object AlarmWidgetUpdater {
    const val EXTRA_OPEN = "open"
    const val OPEN_ALARMS = "alarms"

    fun update(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val ids = manager.getAppWidgetIds(ComponentName(app, AlarmWidget::class.java))
        if (ids.isEmpty()) return
        val next = runCatching { MusicAlarm.next(app) }.getOrNull()
        val views = RemoteViews(app.packageName, R.layout.widget_alarm).apply {
            if (next == null) {
                setTextViewText(R.id.walarm_time, "--:--")
                setTextViewText(R.id.walarm_info, tr("Sin alarmas activadas · toca para crear una"))
            } else {
                val (alarm, at) = next
                setTextViewText(R.id.walarm_time, "%02d:%02d".format(alarm.hour, alarm.minute))
                setTextViewText(R.id.walarm_info, dayLabel(at) + " · " + alarm.label.ifBlank { alarm.title })
            }
            setOnClickPendingIntent(
                R.id.walarm_root,
                PendingIntent.getActivity(
                    app, 40,
                    Intent(app, MainActivity::class.java).putExtra(EXTRA_OPEN, OPEN_ALARMS)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }
        manager.updateAppWidget(ids, views)
    }

    /** "Hoy", "Mañana" o "Mié 19". */
    private fun dayLabel(at: Long): String {
        val target = Calendar.getInstance().apply { timeInMillis = at }
        val today = Calendar.getInstance()
        val days = (target.get(Calendar.DAY_OF_YEAR) - today.get(Calendar.DAY_OF_YEAR) + 366) % 366
        return when (days) {
            0 -> tr("Hoy")
            1 -> tr("Mañana")
            else -> SimpleDateFormat("EEE d", com.example.mussicbrave.Lang.locale).format(Date(at)).replaceFirstChar { it.uppercase() }
        }
    }
}

/** Widget de accesos rápidos: Me gusta, Descargas, Recientes y la radio empiezan a sonar con un toque. */
class QuickPlayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_quick).apply {
            setOnClickPendingIntent(R.id.wquick_liked, playIntent(context, SOURCE_LIKED, 50))
            setOnClickPendingIntent(R.id.wquick_downloads, playIntent(context, SOURCE_DOWNLOADS, 51))
            setOnClickPendingIntent(R.id.wquick_recent, playIntent(context, SOURCE_RECENT, 52))
            setOnClickPendingIntent(R.id.wquick_radio, playIntent(context, SOURCE_RADIO, 53))
        }
        manager.updateAppWidget(ids, views)
    }

    companion object {
        const val SOURCE_LIKED = "liked"
        const val SOURCE_DOWNLOADS = "downloads"
        const val SOURCE_RECENT = "recent"
        const val SOURCE_RADIO = "radio"

        private fun playIntent(context: Context, source: String, code: Int): PendingIntent {
            val intent = Intent(context, PlaybackService::class.java)
                .setAction(PlaybackService.ACTION_QUICK_PLAY)
                .putExtra(PlaybackService.EXTRA_SOURCE, source)
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) PendingIntent.getForegroundService(context, code, intent, flags)
            else PendingIntent.getService(context, code, intent, flags)
        }
    }
}
