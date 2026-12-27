package com.example.mussicbrave.playback

import com.example.mussicbrave.Ask
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Voice
import com.example.mussicbrave.tr
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Quien maneja la música cuando se pide algo hablando: la pantalla de la app o, si no está abierta, el servicio. */
interface VoiceHands {
    fun pause()
    fun resume()
    fun next()
    fun previous()
    fun play(found: VoiceFinder.Found)
    fun tell(text: String)
    /** No se ha encontrado nada con [what]. */
    fun lost(what: String)
}

/** Cumple lo que se pide hablando. */
class VoiceOrders(private val finder: VoiceFinder, private val scope: CoroutineScope, private val hands: VoiceHands) {
    private var job: Job? = null

    /** [said]: lo que el móvil cree haber oído, lo más probable primero. [done]: si se ha hecho. */
    fun obey(said: List<String>, done: (Boolean) -> Unit = {}) {
        val first = said.firstOrNull()?.trim()?.ifEmpty { null } ?: return done(false)
        val ask = Voice.parse(first, Lang.en)
        when (ask.kind) {
            Ask.Kind.PAUSE -> hands.pause()
            Ask.Kind.RESUME -> hands.resume()
            Ask.Kind.NEXT -> hands.next()
            Ask.Kind.PREVIOUS -> hands.previous()
            else -> {
                job?.cancel()
                job = scope.launch {
                    hands.tell(tr("Buscando «{0}»", first))
                    val found = try { finder.find(said) } catch (e: java.io.IOException) { null }
                    if (found == null) { hands.tell(tr("No he encontrado «{0}»", first)); hands.lost(ask.what.ifEmpty { first }) }
                    else { hands.play(found); hands.tell(tr("Suena «{0}»", found.name)) }
                    done(found != null)
                }
                return
            }
        }
        done(true)
    }
}
