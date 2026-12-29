package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.ui.theme.SpotifyGreen

/** Páginas legales (las sirve el servidor) y licencias de código abierto. */
object Legal {
    private const val BASE = "https://music.gomezcloud.es/ayuda/"
    const val PRIVACY = BASE + "privacidad.html"
    const val TERMS = BASE + "condiciones.html"
    const val NOTICE = BASE + "aviso-legal.html"
    const val DELETE = BASE + "borrar-cuenta.html"

    /** Dónde está el código fuente (obligatorio por la GPL). Vacío hasta que se publique el repositorio. */
    const val SOURCE = "https://github.com/alvarog167/AgommMusic"

    fun open(c: Context, url: String) {
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** Librerías que van dentro de la app y su licencia. */
    val libraries = listOf(
        "NewPipe Extractor" to "GNU GPL v3",
        "Mozilla Rhino" to "Mozilla Public License 2.0",
        "jsoup" to "MIT",
        "nanojson" to "MIT / Apache 2.0",
        "Protocol Buffers" to "BSD 3-Clause",
        tr("AndroidX, Jetpack Compose y Media3 (ExoPlayer)") to "Apache 2.0",
        "Material Icons" to "Apache 2.0",
        tr("Kotlin y kotlinx.coroutines") to "Apache 2.0",
        tr("OkHttp y Okio") to "Apache 2.0",
        "Coil" to "Apache 2.0",
        "LiteRT (TensorFlow Lite)" to "Apache 2.0",
        "speech_embedding (Google), openWakeWord" to "Apache 2.0",
        "Reorderable (Calvin Liang)" to "Apache 2.0",
    )
}

@Composable
fun LicensesDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("Licencias"), color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(
                    tr("AgommMusic es software libre: puedes usarlo, estudiarlo, compartirlo y modificarlo según la licencia GNU GPL versión 3. Se ofrece sin ninguna garantía."),
                    color = Color.White, fontSize = 14.sp
                )
                LinkText(tr("Leer la licencia GPL v3")) { Legal.open(context, "https://www.gnu.org/licenses/gpl-3.0.html") }
                if (Legal.SOURCE.isNotBlank()) LinkText(tr("Código fuente")) { Legal.open(context, Legal.SOURCE) }
                Text(tr("Incluye estas librerías de código abierto:"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                Legal.libraries.forEach { (name, license) ->
                    Text(name, color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(license, color = Color(0xFFB3B3B3), fontSize = 13.sp)
                }
                Text(
                    tr("Letras: LyricsPlus y LRCLIB. La música y las letras pertenecen a sus autores. AgommMusic no está afiliada a YouTube, Google ni Spotify."),
                    color = Color(0xFFB3B3B3), fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp)
                )
                LinkText(tr("Aviso legal")) { Legal.open(context, Legal.NOTICE) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("Cerrar"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
    )
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Text(text, color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp))
}
