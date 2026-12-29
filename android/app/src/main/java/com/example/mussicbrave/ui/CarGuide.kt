package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** La guía para que AgommMusic salga en Android Auto, y la pregunta que se hace una sola vez. */
object CarGuide {
    const val URL = "https://music.gomezcloud.es/ayuda/android-auto"
    private const val ASKED = "car_guide_asked"

    private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun shouldAsk(context: Context) = !prefs(context).getBoolean(ASKED, false)
    fun markAsked(context: Context) = prefs(context).edit().putBoolean(ASKED, true).apply()
    fun open(context: Context) = Legal.open(context, URL)
}

@Composable
fun CarGuideDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        icon = { Icon(Ico.MusicNote, null, tint = SpotifyGreen) },
        title = { Text(tr("¿Escuchas música con AgommMusic en el coche?"), color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) },
        text = {
            Text(
                tr("Para que salga en Android Auto hay que activar una opción en el móvil, una sola vez. Te enseñamos cómo, paso a paso."),
                color = SpotifyTextSecondary
            )
        },
        confirmButton = {
            TextButton(onClick = { onClose(); CarGuide.open(context) }) { Text(tr("Sí, enséñame"), color = SpotifyGreen, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("No"), color = Color.White) } }
    )
}
