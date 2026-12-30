package com.example.mussicbrave

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.os.Process
import java.time.LocalDate
import java.time.ZoneId

/** Los datos móviles que gasta la app. La cuenta la lleva Android: aquí solo se le pregunta, sin permisos ni nada de fondo. */
object DataUse {
    class Spent(val today: Long, val month: Long, val before: Long)

    /** Desde cuándo cuenta cada cosa: hoy, este mes y el anterior. */
    internal fun since(day: LocalDate) = Triple(day, day.withDayOfMonth(1), day.withDayOfMonth(1).minusMonths(1))

    /** null: este móvil no lo dice. */
    fun read(context: Context, day: LocalDate = LocalDate.now()): Spent? {
        val (today, month, before) = since(day)
        return try { Spent(sum(context, today, day.plusDays(1)), sum(context, month, day.plusDays(1)), sum(context, before, month)) } catch (_: Exception) { null }
    }

    private fun sum(context: Context, from: LocalDate, to: LocalDate): Long {
        fun ms(d: LocalDate) = d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val all = context.getSystemService(NetworkStatsManager::class.java).queryDetailsForUid(ConnectivityManager.TYPE_MOBILE, null, ms(from), ms(to), Process.myUid())
        var n = 0L; val b = NetworkStats.Bucket()
        all.use { while (it.hasNextBucket()) { it.getNextBucket(b); n += b.rxBytes + b.txBytes } }
        return n
    }
}
