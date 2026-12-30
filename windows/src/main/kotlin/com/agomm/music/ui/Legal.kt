package com.agomm.music.ui

import com.agomm.music.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Páginas legales (las sirve el servidor) y licencias de código abierto. */
object Legal {
    private const val BASE = "https://music.gomezcloud.es/ayuda/"
    const val PRIVACY = BASE + "privacidad.html"
    const val TERMS = BASE + "condiciones.html"
    const val NOTICE = BASE + "aviso-legal.html"

    /** Dónde está el código fuente (obligatorio por la GPL). Vacío hasta que se publique el repositorio. */
    const val SOURCE = "https://github.com/alvarog167/AgommMusic"

    var showLicenses by mutableStateOf(false)

    fun open(url: String) {
        runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) }
    }

    /** Librerías que van dentro de la app y su licencia. */
    val libraries = listOf(
        "NewPipe Extractor" to "GNU GPL v3",
        "whisper.cpp, Whisper (OpenAI)" to "MIT",
        "Mozilla Rhino" to "Mozilla Public License 2.0",
        "jsoup" to "MIT",
        "nanojson" to "MIT / Apache 2.0",
        "Protocol Buffers" to "BSD 3-Clause",
        tr("Compose Multiplatform y Material Icons") to "Apache 2.0",
        tr("Kotlin y kotlinx.coroutines") to "Apache 2.0",
        tr("OkHttp y Okio") to "Apache 2.0",
        "Coil" to "Apache 2.0",
        "Reorderable (Calvin Liang)" to "Apache 2.0",
        "JSON-java (org.json)" to "Public Domain",
        "JNA" to "Apache 2.0 / LGPL 2.1",
        "OpenJFX (JavaFX)" to tr("GPL v2 con Classpath Exception"),
        "JetBrains Runtime" to tr("GPL v2 con Classpath Exception"),
    )
}

@Composable
fun LicensesDialog() {
    if (!Legal.showLicenses) return
    val close = { Legal.showLicenses = false }
    AlertDialog(
        onDismissRequest = close,
        containerColor = PanelHover,
        title = { Text(tr("Licencias"), color = TextMain, fontWeight = FontWeight.Black, fontSize = 24.sp) },
        text = {
            Column(Modifier.width(460.dp).heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                Text(
                    tr("AgommMusic es software libre: puedes usarlo, estudiarlo, compartirlo y modificarlo según la licencia GNU GPL versión 3. Se ofrece sin ninguna garantía."),
                    color = TextMain, fontSize = 14.sp
                )
                LegalLink(tr("Leer la licencia GPL v3")) { Legal.open("https://www.gnu.org/licenses/gpl-3.0.html") }
                if (Legal.SOURCE.isNotBlank()) LegalLink(tr("Código fuente")) { Legal.open(Legal.SOURCE) }
                Text(tr("Incluye estas librerías de código abierto:"), color = TextMain, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
                Legal.libraries.forEach { (name, license) ->
                    Text(name, color = TextMain, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(license, color = TextSub, fontSize = 13.sp)
                }
                Text(
                    tr("Letras: LyricsPlus y LRCLIB. La música y las letras pertenecen a sus autores. AgommMusic no está afiliada a YouTube, Google ni Spotify."),
                    color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp)
                )
                LegalLink(tr("Aviso legal")) { Legal.open(Legal.NOTICE) }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(tr("Cerrar"), color = Green, fontWeight = FontWeight.Bold) } },
    )
}

@Composable
fun LegalLink(text: String, onClick: () -> Unit) {
    Text(text, color = Green, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 8.dp))
}
