package com.agomm.music.ui

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Assistant
import com.agomm.music.Settings
import com.agomm.music.tr

/** Lo que oye y lo que contesta el asistente, debajo del buscador mientras se le habla. */
@Composable
fun VoicePanel(modifier: Modifier = Modifier) {
    val state = Assistant.state
    AnimatedVisibility(state != Assistant.State.OFF, modifier, enter = fadeIn() + slideInVertically { -it / 3 }, exit = fadeOut() + slideOutVertically { -it / 3 }) {
        Row(
            Modifier.width(440.dp).clip(RoundedCornerShape(16.dp)).background(Elevated).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val on = state == Assistant.State.LISTENING
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) Green else Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                Icon(Ico.Mic, null, tint = if (on) Color.Black else TextMain, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                val title = when (state) {
                    Assistant.State.STARTING -> tr("Un momento…")
                    Assistant.State.LISTENING -> tr("Te escucho…")
                    Assistant.State.THINKING -> tr("Buscando…")
                    else -> Assistant.answer
                }
                Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val under = Assistant.heard.ifEmpty { tr("Prueba con «pon mis me gusta» o «quién canta esto»").takeIf { state == Assistant.State.LISTENING }.orEmpty() }
                if (under.isNotEmpty()) Text(under, color = TextSub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            HoverIcon(Ico.Close, tr("Cerrar"), tint = TextSub, size = 18.dp) { Assistant.stop() }
        }
    }
}

@Composable
internal fun VoiceSettings() {
    SettingsCard {
        SettingSwitch(Ico.Mic, tr("Asistente por voz"), tr("Un micrófono junto al buscador para pedir música y manejar la app hablando"), Settings.voice) { Settings.changeVoice(it) }
        if (Settings.voice) {
            RowLine()
            SettingSwitch(Ico.VolumeUp, tr("Contestar hablando"), tr("Si no, la respuesta solo se ve escrita"), Settings.voiceTalks) { Settings.changeVoiceTalks(it) }
            RowLine()
            SettingSwitch(Ico.Radio, tr("Que empiece al decir «Oye Melodía»"), tr("Sin tocar nada, con la app abierta y aunque suene música. Si está muy alta puede no oírte: usa el micrófono o Ctrl + J"), Settings.voiceCall) { Settings.changeVoiceCall(it) }
            RowLine()
            SettingRow(Ico.Keyboard, tr("Pulsa el micrófono o Ctrl + J y habla"), tr("Desde cualquier programa, Ctrl + Alt + J. «Pon música de…», «siguiente», «sube el volumen», «añádela a…»")) { SmallButton(tr("Probar"), filled = true) { Assistant.press() } }
        }
    }
    if (LocalFind.current == null) Text(
        if (Settings.voice && Settings.voiceCall) tr("Te entiende el propio Windows, sin internet: tu voz no sale de este PC y no se guarda. Para oír «Oye Melodía» el micrófono está abierto mientras la app lo esté, y Windows lo enseña junto al reloj.")
        else tr("Te entiende el propio Windows, sin internet: tu voz no sale de este PC y no se guarda. El micrófono solo se abre cuando lo pulsas y se cierra al terminar la frase."),
        color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp, end = 4.dp)
    )
}
