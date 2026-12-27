package com.example.mussicbrave

/** Las descargas que llevan mucho sin sonar: se pueden quitar solas (Ajustes). Solo se borra el archivo descargado. */
object OldDownloads {
    /** Cada cuántos meses sin oírla se quita; 0, nunca. */
    val choices = listOf(0, 1, 3, 6, 12)
    private const val MONTH = 30L * 24 * 60 * 60 * 1000

    /** [bytes]: lo que ocupan. */
    class Found(val songs: List<Song>, val bytes: Long)

    /**
     * De [all], las que ni se han oído ni se han descargado en los últimos [months] meses. [heard]: la última vez que
     * sonó cada una, en cualquier aparato; [saved]: cuándo se descargó (0: no se sabe, y entonces no se toca);
     * [busy]: las que están en la cola.
     */
    fun find(all: List<Song>, months: Int, heard: Map<String, Long>, saved: (String) -> Long, size: (String) -> Long, busy: Set<String> = emptySet(), now: Long = System.currentTimeMillis()): Found {
        if (months <= 0) return Found(emptyList(), 0)
        val old = all.filter { s ->
            val since = saved(s.id)
            s.id !in busy && since > 0 && maxOf(since, heard[s.id] ?: 0) < now - months * MONTH
        }
        return Found(old, old.sumOf { size(it.id) })
    }
}

/** «Nunca», «1 mes», «6 meses», «1 año» */
fun monthsLabel(n: Int): String = when (n) { 0 -> tr("Nunca"); 1 -> tr("1 mes"); 12 -> tr("1 año"); else -> tr("{0} meses", n) }

/** «12 descargas · 84 MB» */
fun foundLabel(f: OldDownloads.Found): String = foundLabel(f.songs.size, f.bytes)
fun foundLabel(n: Int, bytes: Long): String = (if (n == 1) tr("1 descarga") else tr("{0} descargas", n)) + " · " + megas(bytes)
fun megas(bytes: Long): String = (bytes / (1024.0 * 1024)).let { mb -> if (mb >= 1000) String.format(Lang.locale, "%.1f GB", mb / 1024) else if (mb in 0.001..1.0) "1 MB" else "${mb.toLong()} MB" }
