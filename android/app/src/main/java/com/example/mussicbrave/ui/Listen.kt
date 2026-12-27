package com.example.mussicbrave.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.example.mussicbrave.Lang
import com.example.mussicbrave.tr
import java.util.Locale

/** El idioma en el que se habla: el de la app, con el acento del móvil si es el mismo («es-MX»). */
fun spokenLanguage(): String = Locale.getDefault().let { phone -> if (phone.language == Lang.locale.language && phone.country.isNotEmpty()) phone.toLanguageTag() else if (Lang.en) "en-US" else "es-ES" }

/** El cuadro del móvil para dictar. La app solo recibe el texto: no usa el micrófono ni pide permiso. */
@Composable
fun rememberListener(onMissing: () -> Unit, onText: (List<String>) -> Unit): () -> Unit {
    val missing by rememberUpdatedState(onMissing)
    val got by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }?.let { got(it) }
    }
    return remember(launcher) {
        {
            try {
                launcher.launch(
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, spokenLanguage())
                        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                        .putExtra(RecognizerIntent.EXTRA_PROMPT, tr("¿Qué quieres escuchar?"))
                )
            } catch (e: ActivityNotFoundException) { missing() }
        }
    }
}
