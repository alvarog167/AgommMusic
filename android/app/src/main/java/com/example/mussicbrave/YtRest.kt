package com.example.mussicbrave

/**
 * Cuando YouTube Music pide un respiro (demasiadas peticiones desde la misma conexión), se le da: primero un minuto y,
 * si sigue igual, cada vez más, hasta media hora. Insistir solo lo alarga. Igual en Android y en el PC.
 */
object YtRest {
    private val waits = longArrayOf(60_000, 3 * 60_000, 10 * 60_000, 30 * 60_000)
    private var times = 0
    @Volatile private var until = 0L

    fun resting(t: Long = System.currentTimeMillis()) = t < until
    /** Espera a que se acabe el respiro. */
    suspend fun pass() { while (resting()) kotlinx.coroutines.delay((until - System.currentTimeMillis()).coerceIn(200, 5_000)) }
    @Synchronized fun refused(t: Long = System.currentTimeMillis()) {
        if (t < until) return // las que iban a la vez cuentan como una
        until = t + waits[times.coerceAtMost(waits.lastIndex)]; times++
    }
    @Synchronized fun fine() { times = 0; until = 0L }
    /** Lo que se le dice a quien busca, o null si no es eso. */
    fun why(t: Long = System.currentTimeMillis()): String? {
        if (!resting(t)) return null
        val m = ((until - t + 59_999) / 60_000).toInt()
        return if (m <= 1) tr("YouTube ha frenado las búsquedas de esta conexión. Prueba en un minuto") else tr("YouTube ha frenado las búsquedas de esta conexión. Prueba en {0} minutos", m)
    }
}
