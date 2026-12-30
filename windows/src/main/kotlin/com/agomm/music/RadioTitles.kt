package com.agomm.music

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Qué canción suena en la emisora. El reproductor de JavaFX no lo dice, así que cada poco se escucha un momento la
 * emisora aparte: lo cuenta ella misma cada 16 KB. Las que se emiten a trozos no lo dicen así.
 */
object RadioTitles {
    fun watch(scope: CoroutineScope) = scope.launch {
        snapshotFlow { Player.current?.id?.takeIf { Player.isPlaying && !Player.isLoading } }.collectLatest { id ->
            val s = Stations.known(id)?.takeIf { Stations.isOne(id) }
            if (s == null) { if (!Stations.isOne(Player.current?.id)) Stations.stopped(); return@collectLatest }
            if (s.hls) return@collectLatest
            var dumb = 0
            while (dumb < 3) { // la que no lo dice a la tercera, no lo va a decir
                val t = withContext(Dispatchers.IO) { runCatching { ask(s.url) }.getOrNull() }
                if (t == null) dumb++ else { dumb = 0; if (t.isNotEmpty()) Stations.heard(id, t) }
                delay(if (t == "") 4_000 else 20_000)
            }
        }
    }

    private fun ask(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 6000
        c.setRequestProperty("Icy-MetaData", "1"); c.setRequestProperty("User-Agent", "MusicPlayer/1.0")
        try {
            val every = c.getHeaderField("icy-metaint")?.trim()?.toIntOrNull()?.takeIf { it in 1..200_000 } ?: return null
            return c.inputStream.let { title(it, every) }.orEmpty() // vacío: lo dirá, pero aún no
        } finally { c.disconnect() }
    }

    /** Se salta el sonido y lee el rótulo; si viene vacío (no ha cambiado), el siguiente. */
    internal fun title(input: InputStream, every: Int): String? {
        repeat(6) {
            var left = every.toLong(); val trash = ByteArray(8192)
            while (left > 0) { val n = input.read(trash, 0, minOf(left, trash.size.toLong()).toInt()); if (n < 0) return null; left -= n }
            val size = input.read() * 16; if (size < 0) return null
            if (size == 0) return@repeat
            val b = ByteArray(size); var at = 0
            while (at < size) { val n = input.read(b, at, size - at); if (n < 0) return null; at += n }
            val text = text(b).trimEnd('\u0000')
            return Regex("StreamTitle='(.*?)';", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
        }
        return null
    }

    /** Unas emisoras escriben en UTF-8 y otras en Latin-1. */
    private fun text(b: ByteArray) = runCatching { Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString() }.getOrElse { String(b, Charsets.ISO_8859_1) }
}
