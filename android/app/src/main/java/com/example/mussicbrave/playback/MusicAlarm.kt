package com.example.mussicbrave.playback

import com.example.mussicbrave.tr
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.mussicbrave.MainActivity
import com.example.mussicbrave.R
import com.example.mussicbrave.Song
import com.example.mussicbrave.ui.AlarmActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Despertadores con tu música: varias alarmas, cada una con su hora, días, lo que suena, una
 * etiqueta y un grupo ("Trabajo", "Finde"…). Los grupos se activan o desactivan de golpe.
 *
 * Al sonar, el volumen sube poco a poco. Sin internet suenan tus descargas y, si tampoco hay,
 * el tono de alarma del móvil: nunca te quedas sin despertar.
 */
object MusicAlarm {

    /** Qué suena: "liked" (tus me gusta), "playlist" (con [playlistId]) o "songs" (canciones guardadas). */
    data class Alarm(
        val id: Int = 0,
        val enabled: Boolean = true,
        val hour: Int = 8,
        val minute: Int = 0,
        /** Días de la semana (Calendar.MONDAY…). Vacío = solo una vez. */
        val days: Set<Int> = emptySet(),
        val kind: String = "liked",
        val playlistId: Long = 0L,
        val title: String = tr("Tus me gusta"),
        val songs: List<Song> = emptyList(),
        val shuffle: Boolean = true,
        val label: String = "",
        val group: String = "",
        /** Minutos que se pospone. */
        val snoozeMinutes: Int = DEFAULT_SNOOZE_MINUTES,
        /** Veces que se puede posponer seguidas (-1 = sin límite, 0 = no se puede). */
        val maxSnoozes: Int = DEFAULT_MAX_SNOOZES,
        /** Segundos que tarda el volumen en llegar al máximo (0 = suena fuerte desde el principio). */
        val rampSeconds: Int = DEFAULT_RAMP_SECONDS,
        /** Minutos que suena si nadie la para (luego se calla sola). */
        val ringMinutes: Int = DEFAULT_RING_MINUTES,
        /** Vibrar mientras suena. */
        val vibrate: Boolean = true,
        /** Veces que se ha pospuesto en esta ronda (se reinicia cuando vuelve a sonar a su hora). */
        val snoozesUsed: Int = 0,
        /** Volumen de la alarma en % del máximo del móvil (-1 = el que tenga el móvil). */
        val volume: Int = DEFAULT_VOLUME,
        /** Fecha concreta (inicio del día, ms) para una alarma de un solo día; 0 = la próxima vez que llegue la hora. */
        val dateMs: Long = 0L,
        /** No suena antes de este momento (para "saltar la próxima"). */
        val skipUntil: Long = 0L
    ) {
        val canSnooze: Boolean get() = maxSnoozes < 0 || snoozesUsed < maxSnoozes
    }

    const val DEFAULT_SNOOZE_MINUTES = 10
    const val DEFAULT_MAX_SNOOZES = 3
    const val DEFAULT_RAMP_SECONDS = 40
    const val DEFAULT_RING_MINUTES = 20
    /** Por defecto las alarmas usan el volumen de alarma del móvil. */
    const val DEFAULT_VOLUME = -1
    /** Valor inicial de la barra cuando una alarma suelta quiere su propio volumen. */
    const val DEFAULT_OWN_VOLUME = 70

    private const val PREFS = "music_alarms"
    private const val OLD_PREFS = "music_alarm"
    const val CHANNEL = "alarm"
    const val NOTIFICATION_ID = 4711
    const val ACTION_FIRE = "com.example.mussicbrave.ALARM_FIRE"
    const val ACTION_STOP = "com.example.mussicbrave.ALARM_STOP"
    const val ACTION_SNOOZE = "com.example.mussicbrave.ALARM_SNOOZE"
    const val EXTRA_ID = "alarm_id"

    /** La alarma que está sonando ahora (para posponerla y para su pantalla). */
    @Volatile var ringingId: Int = 0

    // ------------------------------------------------------------------ Guardado

    fun all(context: Context): List<Alarm> {
        migrate(context)
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", null) ?: return emptyList()
        return runCatching {
            val a = JSONArray(raw)
            (0 until a.length()).map { decode(a.getJSONObject(it)) }
        }.getOrDefault(emptyList()).sortedWith(compareBy({ it.hour }, { it.minute }))
    }

    fun get(context: Context, id: Int): Alarm? = all(context).firstOrNull { it.id == id }

    /** Guarda (crea si [Alarm.id] es 0) y la programa. Devuelve la alarma con su id. */
    fun upsert(context: Context, alarm: Alarm): Alarm {
        val list = all(context).toMutableList()
        val saved = if (alarm.id == 0) alarm.copy(id = (list.maxOfOrNull { it.id } ?: 0) + 1) else alarm
        val i = list.indexOfFirst { it.id == saved.id }
        if (i >= 0) list[i] = saved else list += saved
        write(context, list)
        schedule(context, saved)
        return saved
    }

    fun delete(context: Context, id: Int) {
        get(context, id)?.let { cancel(context, it) }
        write(context, all(context).filter { it.id != id })
    }

    fun setEnabled(context: Context, id: Int, enabled: Boolean) {
        get(context, id)?.let { upsert(context, it.copy(enabled = enabled)) }
    }

    /** Activa o desactiva todas las alarmas de un grupo a la vez. */
    fun setGroupEnabled(context: Context, group: String, enabled: Boolean) {
        val list = all(context).map { if (it.group == group) it.copy(enabled = enabled) else it }
        write(context, list)
        list.filter { it.group == group }.forEach { schedule(context, it) }
    }

    /**
     * Crea o edita un grupo: las alarmas [ids] pasan al grupo [newName] (renombrándolo si venía de
     * [oldName]); las que estaban y ya no se marcan salen del grupo. [newName] vacío = deshacer el grupo.
     */
    fun setGroup(context: Context, oldName: String?, newName: String, ids: Set<Int>) {
        val name = newName.trim()
        // El volumen del grupo viaja con él (o desaparece si se deshace)
        if (oldName != null && oldName != name) {
            val vol = groupVolume(context, oldName)
            setGroupVolume(context, oldName, -1)
            if (name.isNotBlank() && vol >= 0) setGroupVolume(context, name, vol)
        }
        write(context, all(context).map { a ->
            when {
                a.id in ids -> a.copy(group = name)
                oldName != null && a.group == oldName -> a.copy(group = "")
                else -> a
            }
        })
    }

    // ------------------------------------------------------------------ Volumen de grupo

    /** Volumen fijado para todo un grupo (% del máximo), o -1 si cada alarma usa el suyo. */
    fun groupVolume(context: Context, group: String): Int {
        if (group.isBlank()) return -1
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("groupVolumes", null) ?: return -1
        return runCatching { JSONObject(raw).optInt(group, -1) }.getOrDefault(-1)
    }

    fun setGroupVolume(context: Context, group: String, volume: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString("groupVolumes", "{}")!!) }.getOrDefault(JSONObject())
        if (volume < 0) obj.remove(group) else obj.put(group, volume)
        prefs.edit().putString("groupVolumes", obj.toString()).apply()
    }

    /**
     * El volumen con el que sonará: las alarmas de un grupo usan siempre el volumen de alarma del
     * móvil (el que se ajusta en el grupo); las sueltas, el suyo propio si lo tienen (o el del móvil).
     */
    fun effectiveVolume(context: Context, alarm: Alarm): Int =
        if (alarm.group.isNotBlank()) -1 else alarm.volume

    /** Volumen de alarma del sistema, en % del máximo. */
    fun systemAlarmVolume(context: Context): Int {
        val am = context.getSystemService(android.media.AudioManager::class.java)
        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM).coerceAtLeast(1)
        return am.getStreamVolume(android.media.AudioManager.STREAM_ALARM) * 100 / max
    }

    /** Cambia el volumen de alarma del sistema (el mismo que en los ajustes de sonido del móvil). */
    fun setSystemAlarmVolume(context: Context, percent: Int) {
        runCatching {
            val am = context.getSystemService(android.media.AudioManager::class.java)
            val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM)
            am.setStreamVolume(android.media.AudioManager.STREAM_ALARM, Math.round(max * percent / 100f).coerceIn(0, max), 0)
        }
    }

    fun renameGroup(context: Context, old: String, new: String) {
        write(context, all(context).map { if (it.group == old) it.copy(group = new.trim()) else it })
    }

    fun groups(context: Context): List<String> = all(context).map { it.group }.filter { it.isNotBlank() }.distinct().sorted()

    private fun write(context: Context, list: List<Alarm>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("list", JSONArray().apply { list.forEach { put(encode(it)) } }.toString())
            .apply()
        runCatching { AlarmWidgetUpdater.update(context) }
    }

    /** La alarma única de la versión anterior pasa a ser la primera de la lista. */
    private fun migrate(context: Context) {
        val old = context.getSharedPreferences(OLD_PREFS, Context.MODE_PRIVATE)
        if (!old.contains("hour")) return
        val alarm = Alarm(
            id = 1,
            enabled = old.getBoolean("enabled", false),
            hour = old.getInt("hour", 8),
            minute = old.getInt("minute", 0),
            days = old.getStringSet("days", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet(),
            kind = old.getString("kind", "liked")!!,
            playlistId = old.getLong("playlist", 0L),
            title = old.getString("title", tr("Tus me gusta"))!!,
            songs = decodeSongs(old.getString("songs", null)),
            shuffle = old.getBoolean("shuffle", true)
        )
        old.edit().clear().apply()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString("list", null) == null) {
            prefs.edit().putString("list", JSONArray().put(encode(alarm)).toString()).apply()
        }
    }

    // ------------------------------------------------------------------ Programación

    /** Próxima vez que sonará (ms), o null si está desactivada. */
    fun nextTrigger(alarm: Alarm, now0: Long = System.currentTimeMillis()): Long? {
        if (!alarm.enabled) return null
        // "Saltar la próxima": buscamos a partir de ese momento
        val now = maxOf(now0, alarm.skipUntil)
        if (alarm.days.isEmpty() && alarm.dateMs > 0) {
            val at = Calendar.getInstance().apply {
                timeInMillis = alarm.dateMs
                set(Calendar.HOUR_OF_DAY, alarm.hour)
                set(Calendar.MINUTE, alarm.minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            return at.takeIf { it > now }
        }
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= now) cal.add(Calendar.DAY_OF_YEAR, 1)
        if (alarm.days.isNotEmpty()) {
            repeat(7) {
                if (cal.get(Calendar.DAY_OF_WEEK) in alarm.days) return cal.timeInMillis
                cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    /** La próxima alarma de todas y cuándo suena. */
    fun next(context: Context): Pair<Alarm, Long>? =
        all(context).mapNotNull { a -> nextTrigger(a)?.let { a to it } }.minByOrNull { it.second }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun scheduleAll(context: Context) = all(context).forEach { schedule(context, it) }

    private fun schedule(context: Context, alarm: Alarm) {
        cancel(context, alarm)
        val at = nextTrigger(alarm) ?: return
        scheduleAt(context, at, fireIntent(context, alarm.id, snooze = false))
    }

    private fun cancel(context: Context, alarm: Alarm) {
        context.getSystemService(AlarmManager::class.java).cancel(fireIntent(context, alarm.id, snooze = false))
    }

    private fun scheduleAt(context: Context, at: Long, operation: PendingIntent) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val show = PendingIntent.getActivity(
            context, 1, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        if (canScheduleExact(context)) {
            manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), operation)
        } else {
            // Sin permiso de alarmas exactas: lo más preciso que se nos permite
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
    }

    /** Pospone la que está sonando lo que diga su ajuste (sin tocar sus próximos días). */
    fun snooze(context: Context, id: Int = ringingId) {
        val alarm = get(context, id) ?: return
        if (!alarm.canSnooze) return
        // Guardamos cuántas veces va pospuesta (sin reprogramar su hora normal)
        write(context, all(context).map { if (it.id == id) it.copy(snoozesUsed = it.snoozesUsed + 1) else it })
        scheduleAt(context, System.currentTimeMillis() + alarm.snoozeMinutes * 60_000L, fireIntent(context, id, snooze = true))
    }

    /** Para probarla: suena dentro de unos segundos. */
    fun testIn(context: Context, id: Int, seconds: Int) {
        scheduleAt(context, System.currentTimeMillis() + seconds * 1000L, fireIntent(context, id, snooze = true))
    }

    private fun fireIntent(context: Context, id: Int, snooze: Boolean): PendingIntent = PendingIntent.getBroadcast(
        context, id * 2 + if (snooze) 1 else 0,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_FIRE)
            .putExtra(EXTRA_ID, id).putExtra("snooze", snooze),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** Salta la próxima vez que iba a sonar (sigue activada para las siguientes). */
    fun skipNext(context: Context, id: Int) {
        val a = get(context, id) ?: return
        val next = nextTrigger(a) ?: return
        upsert(context, a.copy(skipUntil = next + 60_000L))
    }

    fun unskip(context: Context, id: Int) {
        get(context, id)?.let { upsert(context, it.copy(skipUntil = 0L)) }
    }

    // ------------------------------------------------------------------ Texto

    fun daysSummary(days: Set<Int>): String = when {
        days.isEmpty() -> tr("Una vez")
        days.size == 7 -> tr("Todos los días")
        days == setOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY) -> tr("Entre semana")
        days == setOf(Calendar.SATURDAY, Calendar.SUNDAY) -> tr("Fin de semana")
        else -> listOf(
            Calendar.MONDAY to "L", Calendar.TUESDAY to "M", Calendar.WEDNESDAY to "X", Calendar.THURSDAY to "J",
            Calendar.FRIDAY to "V", Calendar.SATURDAY to "S", Calendar.SUNDAY to "D"
        ).filter { it.first in days }.joinToString(" ") { com.example.mussicbrave.Lang.day(it.second) }
    }

    // ------------------------------------------------------------------ Aviso al sonar

    /** Aviso a pantalla completa (sobre la pantalla de bloqueo) con Posponer y Detener. */
    fun showRingingNotification(context: Context, alarm: Alarm) {
        val title = alarm.label.ifBlank { alarm.title }
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("Despertador"), NotificationManager.IMPORTANCE_HIGH).apply {
                    description = tr("La alarma con tu música")
                    setSound(null, null) // ya suena la música
                    enableVibration(false) // la vibración la decide cada alarma
                }
            )
        }
        val full = PendingIntent.getActivity(
            context, 2,
            Intent(context, AlarmActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun action(act: String, code: Int) = PendingIntent.getBroadcast(
            context, code, Intent(context, AlarmReceiver::class.java).setAction(act),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notif_logo)
            .setContentTitle(tr("Despertador"))
            .setContentText(title)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
            .apply { if (alarm.canSnooze) addAction(0, tr("Posponer {0} min", alarm.snoozeMinutes), action(ACTION_SNOOZE, 3)) }
            .addAction(0, tr("Detener"), action(ACTION_STOP, 4))
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, notification) }
    }

    fun cancelRingingNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
    }

    // ------------------------------------------------------------------ JSON

    private fun encode(a: Alarm) = JSONObject()
        .put("id", a.id).put("on", a.enabled).put("h", a.hour).put("m", a.minute)
        .put("days", JSONArray(a.days.toList())).put("kind", a.kind).put("pl", a.playlistId)
        .put("title", a.title).put("songs", encodeSongs(a.songs)).put("shuffle", a.shuffle)
        .put("label", a.label).put("group", a.group)
        .put("snz", a.snoozeMinutes).put("maxSnz", a.maxSnoozes).put("ramp", a.rampSeconds)
        .put("ring", a.ringMinutes).put("vib", a.vibrate).put("used", a.snoozesUsed)
        .put("vol", a.volume).put("date", a.dateMs).put("skip", a.skipUntil)

    private fun decode(o: JSONObject) = Alarm(
        id = o.getInt("id"),
        enabled = o.optBoolean("on", true),
        hour = o.optInt("h", 8),
        minute = o.optInt("m", 0),
        days = o.optJSONArray("days")?.let { d -> (0 until d.length()).map { d.getInt(it) }.toSet() }.orEmpty(),
        kind = o.optString("kind", "liked"),
        playlistId = o.optLong("pl", 0L),
        title = o.optString("title", tr("Tus me gusta")),
        songs = decodeSongs(o.optString("songs", "")),
        shuffle = o.optBoolean("shuffle", true),
        label = o.optString("label", ""),
        group = o.optString("group", ""),
        snoozeMinutes = o.optInt("snz", DEFAULT_SNOOZE_MINUTES),
        maxSnoozes = o.optInt("maxSnz", DEFAULT_MAX_SNOOZES),
        rampSeconds = o.optInt("ramp", DEFAULT_RAMP_SECONDS),
        ringMinutes = o.optInt("ring", DEFAULT_RING_MINUTES),
        vibrate = o.optBoolean("vib", true),
        snoozesUsed = o.optInt("used", 0),
        volume = o.optInt("vol", DEFAULT_VOLUME),
        dateMs = o.optLong("date", 0L),
        skipUntil = o.optLong("skip", 0L)
    )

    private fun encodeSongs(songs: List<Song>): String = JSONArray().apply {
        songs.take(200).forEach { put(JSONObject().put("id", it.id).put("t", it.title).put("a", it.artist).put("th", it.thumbnailUrl)) }
    }.toString()

    private fun decodeSongs(raw: String?): List<Song> = runCatching {
        if (raw.isNullOrBlank()) return emptyList()
        val a = JSONArray(raw)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Song(o.getString("id"), o.getString("t"), o.getString("a"), o.getString("th"))
        }
    }.getOrDefault(emptyList())
}

/** Recibe la hora de la alarma, Posponer/Detener y el reinicio del móvil (para volver a programarlas). */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            MusicAlarm.ACTION_FIRE -> {
                val id = intent.getIntExtra(MusicAlarm.EXTRA_ID, 0)
                val alarm = MusicAlarm.get(context, id) ?: return
                val snoozed = intent.getBooleanExtra("snooze", false)
                // Una sola vez: se apaga; con días: se programa la siguiente (posponer no cambia nada)
                val current = if (!snoozed) {
                    // A su hora: empieza una ronda nueva de "posponer"
                    if (alarm.days.isEmpty()) MusicAlarm.upsert(context, alarm.copy(enabled = false, snoozesUsed = 0))
                    else MusicAlarm.upsert(context, alarm.copy(snoozesUsed = 0))
                } else alarm
                MusicAlarm.ringingId = id
                val start = Intent(context, PlaybackService::class.java)
                    .setAction(PlaybackService.ACTION_ALARM_START).putExtra(MusicAlarm.EXTRA_ID, id)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(start) else context.startService(start)
                }
                MusicAlarm.showRingingNotification(context, current)
            }
            MusicAlarm.ACTION_STOP -> stop(context, snooze = false)
            MusicAlarm.ACTION_SNOOZE -> stop(context, snooze = true)
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.TIME_SET", "android.intent.action.TIMEZONE_CHANGED" -> MusicAlarm.scheduleAll(context)
        }
    }

    companion object {
        fun stop(context: Context, snooze: Boolean, keepPlaying: Boolean = false) {
            MusicAlarm.cancelRingingNotification(context)
            if (snooze) MusicAlarm.snooze(context)
            val direct = PlaybackService.stopAlarmNow
            if (direct != null) direct(keepPlaying)
            else runCatching {
                context.startService(
                    Intent(context, PlaybackService::class.java).setAction(PlaybackService.ACTION_ALARM_STOP)
                        .putExtra(PlaybackService.EXTRA_KEEP_PLAYING, keepPlaying)
                )
            }
            AlarmActivity.finishIfOpen()
        }
    }
}
