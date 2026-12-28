package com.example.mussicbrave.playback

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.mussicbrave.ui.spokenLanguage
import java.util.Locale

/** La voz con la que contesta: la del móvil, y solo si la tiene bajada, para que lo que dice no salga de él. */
internal class Talker(context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var state = 0 // 0, arrancando; 1, lista; 2, no hay
    private var next: (() -> Unit)? = null
    private var done: ((Boolean) -> Unit)? = null
    private lateinit var voice: TextToSpeech

    init { voice = TextToSpeech(context.applicationContext) { s -> main.post { ready(s == TextToSpeech.SUCCESS) } } }

    private fun ready(ok: Boolean) {
        state = if (ok && runCatching { choose() }.getOrDefault(false)) 1 else 2
        next?.let { next = null; it() }
    }

    private fun choose(): Boolean {
        val want = Locale.forLanguageTag(spokenLanguage())
        if (voice.setLanguage(want) < TextToSpeech.LANG_AVAILABLE) return false
        if (voice.voice?.isNetworkConnectionRequired == true)
            voice.voice = voice.voices.filter { !it.isNetworkConnectionRequired && it.locale.language == want.language && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features }.maxByOrNull { (if (it.locale.country == want.country) 1000 else 0) + it.quality } ?: return false
        voice.setSpeechRate(1.1f)
        voice.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { finished(true) } }
            @Deprecated("") override fun onError(id: String?) { main.post { finished(false) } }
            override fun onError(id: String?, code: Int) { main.post { finished(false) } }
        })
        return true
    }

    private val late = Runnable { finished(state == 1) }
    private fun finished(said: Boolean) { main.removeCallbacks(late); next = null; done?.let { done = null; it(said) } }

    /** Lo dice y, al acabar, hace [then]: con false si no ha podido decirlo. */
    fun say(text: String, then: (Boolean) -> Unit) {
        done = then
        main.postDelayed(late, if (state == 0) 2500 else 3000 + text.length * 100L)
        when (state) {
            0 -> next = { main.removeCallbacks(late); say(text, then) }
            1 -> if (voice.speak(text, TextToSpeech.QUEUE_FLUSH, null, "a") != TextToSpeech.SUCCESS) finished(false)
            else -> finished(false)
        }
    }

    fun hush() { done = null; next = null; main.removeCallbacks(late); runCatching { voice.stop() } }
    fun close() { hush(); runCatching { voice.shutdown() } }
}
