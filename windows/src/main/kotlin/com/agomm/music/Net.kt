package com.agomm.music

import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .build()

/** Conexión HTTP que usa NewPipeExtractor para hablar con YouTube (igual que en el móvil). */
class NewPipeDownloader private constructor() : Downloader() {
    override fun execute(request: Request): Response {
        val body = request.dataToSend()?.toRequestBody()
        val builder = okhttp3.Request.Builder()
            .url(request.url())
            .method(request.httpMethod(), body)
            .header("User-Agent", USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        http.newCall(builder.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("reCaptcha", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body?.string(), r.request.url.toString())
        }
    }

    companion object {
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0"
        val instance by lazy { NewPipeDownloader() }
    }
}

/** Descarga el audio por trozos de 1 MB (YouTube frena las descargas enteras). */
object AudioFetcher {
    private const val CHUNK = 1L shl 20

    /**
     * Como [download] pero con [threads] trozos a la vez: YouTube da cada conexión a poco ritmo,
     * así que un vídeo de 20 MB baja varias veces más rápido.
     */
    fun downloadParallel(url: String, out: File, threads: Int = 6) {
        val tmp = File(out.path + ".part")
        fun get(from: Long, to: Long): Pair<ByteArray, Long> {
            val req = okhttp3.Request.Builder().url(url)
                .header("User-Agent", NewPipeDownloader.USER_AGENT)
                .header("Range", "bytes=$from-$to").build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP " + r.code)
                val total = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1L
                return r.body!!.bytes() to total
            }
        }
        val (first, total) = get(0, CHUNK - 1)
        java.io.RandomAccessFile(tmp, "rw").use { raf ->
            raf.write(first)
            if (total > first.size) {
                raf.setLength(total)
                val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
                try {
                    val jobs = (first.size.toLong() until total step CHUNK).map { from ->
                        pool.submit {
                            val to = minOf(from + CHUNK - 1, total - 1)
                            var tries = 0
                            while (true) {
                                try {
                                    val bytes = get(from, to).first
                                    synchronized(raf) { raf.seek(from); raf.write(bytes) }
                                    break
                                } catch (e: IOException) { if (++tries >= 3) throw e }
                            }
                        }
                    }
                    // El fallo de un trozo sale tal cual: quien llama espera un IOException para probar otro camino
                    try { jobs.forEach { it.get() } } catch (e: java.util.concurrent.ExecutionException) { throw e.cause as? IOException ?: IOException(e.cause) }
                } finally { pool.shutdownNow() }
            }
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IOException(tr("No se pudo guardar el archivo"))
    }

    fun download(url: String, out: File, onProgress: (Float) -> Unit) {
        val tmp = File(out.path + ".part")
        tmp.outputStream().use { os ->
            var pos = 0L
            var total = -1L
            while (total < 0 || pos < total) {
                val end = pos + CHUNK - 1
                val req = okhttp3.Request.Builder().url(url)
                    .header("User-Agent", NewPipeDownloader.USER_AGENT)
                    .header("Range", "bytes=$pos-$end").build()
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP " + r.code)
                    val range = r.header("Content-Range")
                    total = range?.substringAfter('/')?.toLongOrNull() ?: r.body!!.contentLength()
                    val bytes = r.body!!.bytes()
                    os.write(bytes)
                    pos += bytes.size
                    if (bytes.isEmpty()) total = pos
                }
                if (total > 0) onProgress(pos.toFloat() / total)
            }
        }
        out.delete()
        if (!tmp.renameTo(out)) throw IOException(tr("No se pudo guardar el audio"))
    }
}
