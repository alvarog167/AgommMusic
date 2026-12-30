package com.agomm.music.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.Assistant
import com.agomm.music.Lang
import com.agomm.music.Settings
import com.agomm.music.tr

/** Lo que oye y lo que contesta el asistente, debajo del buscador mientras se le habla. */
@Composable
fun VoicePanel(modifier: Modifier = Modifier) {
    val state = Assistant.state
    AnimatedVisibility(state != Assistant.State.OFF, modifier, enter = fadeIn() + slideInVertically { -it / 3 }, exit = fadeOut() + slideOutVertically { -it / 3 }) {
        Row(
            Modifier.width(440.dp).clip(RoundedCornerShape(16.dp)).background(MenuColor).border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(16.dp)).padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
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
                val ear = com.agomm.music.BetterEar
                if (state == Assistant.State.ANSWER && Assistant.missed && !ear.ready) {
                    Spacer(Modifier.height(10.dp))
                    if (ear.progress != null) Text(tr("Descargando… {0} %", (ear.progress!! * 100).toInt()), color = TextSub, fontSize = 13.sp)
                    else SmallButton(tr("Oír mejor los nombres ({0} MB)", ear.MEGAS), filled = true) { ear.get() }
                }
            }
            HoverIcon(Ico.Close, tr("Cerrar"), tint = TextSub, size = 18.dp) { Assistant.stop() }
        }
    }
}

/** Enseñarle a reconocer «Oye Melodía» con la voz de quien le va a llamar, como en el móvil. */
@Composable
fun LessonHost() {
    val l = Assistant.lesson ?: return
    val name = if (Lang.en) "Hey Melody" else "Oye Melodía"
    val size by animateDpAsState(if (l.hearing) 96.dp else 80.dp, tween(220))
    AlertDialog(
        onDismissRequest = {}, containerColor = MenuColor,
        text = {
            Column(Modifier.width(380.dp).padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(104.dp), Alignment.Center) {
                    Box(Modifier.size(size).clip(CircleShape).background(if (l.hearing || l.done) Green else Color.White.copy(alpha = 0.1f)), Alignment.Center) {
                        Icon(if (l.done) Ico.Check else Ico.Mic, null, tint = if (l.hearing || l.done) Color.Black else TextMain, modifier = Modifier.size(34.dp))
                    }
                }
                Text(if (l.done) tr("Ya conoce tu voz") else if (l.broken) tr("No te oigo") else tr("Di «{0}»", name), color = TextMain, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
                Text(
                    when {
                        l.done -> tr("Di «{0}» y, seguido, lo que quieras.", name)
                        l.broken -> tr("No encuentro ningún micrófono. Conecta uno o dale permiso en Configuración → Privacidad → Micrófono")
                        l.again -> tr("Esa ha sonado distinta. Dilo otra vez, igual que las demás.")
                        else -> tr("Cuatro veces, con una pausa entre una y otra. Desde donde le vayas a hablar.")
                    },
                    color = TextSub, fontSize = 14.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).heightIn(min = 40.dp)
                )
                if (!l.broken) Row(Modifier.padding(top = 18.dp, bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(Assistant.TIMES) { i ->
                        val got = i < l.count
                        Box(Modifier.size(32.dp).clip(CircleShape).background(if (got) Green else Color.White.copy(alpha = 0.12f)), Alignment.Center) {
                            if (got) Icon(Ico.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) else Text("${i + 1}", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                if (!l.done && !l.broken) Text(tr("Solo guarda cómo suena, no la grabación, y no sale de este PC."), color = TextSub, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        },
        confirmButton = { if (l.done || l.broken) TextButton({ if (l.done) Assistant.lessonOver() else Assistant.learn() }) { Text(if (l.done) tr("Hecho") else tr("Probar otra vez"), color = Green, fontWeight = FontWeight.Bold) } },
        dismissButton = { if (!l.done) TextButton({ Assistant.lessonOver() }) { Text(tr("Ahora no"), color = TextMain) } }
    )
}

@Composable
internal fun VoiceSettings() {
    LaunchedEffect(Unit) { Assistant.look() }
    var ideas by remember { mutableStateOf(false) }
    if (ideas) IdeasDialog { ideas = false }
    SettingsCard {
        SettingSwitch(Ico.Mic, tr("Asistente por voz"), tr("Un micrófono junto al buscador para pedir música y manejar la app hablando"), Settings.voice) { Settings.changeVoice(it) }
        if (Settings.voice) {
            RowLine()
            SettingSwitch(Ico.VolumeUp, tr("Contestar hablando"), tr("Si no, la respuesta solo se ve escrita"), Settings.voiceTalks) { Settings.changeVoiceTalks(it) }
            RowLine()
            val ear = com.agomm.music.BetterEar
            SettingRow(Ico.AutoAwesome, tr("Oído mejorado"), when {
                ear.progress != null -> tr("Descargando… {0} %", (ear.progress!! * 100).toInt())
                ear.failed -> tr("No se ha podido descargar. Mira si tienes internet y prueba otra vez")
                ear.ready -> tr("Activado. Entiende tu voz dentro de este PC, sin mandarla a nadie")
                else -> tr("Entiende mucho mejor los nombres. Se descarga una vez ({0} MB) y tu voz no sale de este PC", ear.MEGAS)
            }) {
                if (ear.progress != null) SmallButton(tr("Cancelar")) { ear.cancel() } else if (ear.ready) SmallButton(tr("Quitar")) { ear.remove() } else SmallButton(tr("Descargar"), filled = true) { ear.get() }
            }
            RowLine()
            SettingSwitch(Ico.Radio, tr("Que empiece al decir «Oye Melodía»"), tr("Sin tocar nada, con la app abierta y aunque suene música. Si está muy alta puede no oírte: usa el micrófono o Ctrl + J"), Settings.voiceCall) { Settings.changeVoiceCall(it); if (it && !Assistant.knows) Assistant.learn() }
            if (Settings.voiceCall) {
                RowLine()
                SettingRow(Ico.Person, tr("Tu voz"), if (Assistant.knows) tr("Ya la conoce. Si te oye mal, enséñasela otra vez en el sitio donde le hablas") else tr("Si no te oye a la primera, enséñasela y te reconocerá mejor")) {
                    if (Assistant.knows) SmallButton(tr("Olvidarla")) { Assistant.forget() }
                    Spacer(Modifier.width(8.dp)); SmallButton(if (Assistant.knows) tr("Otra vez") else tr("Enseñar"), filled = !Assistant.knows) { Assistant.learn() }
                }
            }
            RowLine()
            SettingRow(Ico.AutoAwesome, tr("Qué puedes pedir"), tr("Ejemplos de todo lo que entiende")) { SmallButton(tr("Ver")) { ideas = true } }
            RowLine()
            SettingRow(Ico.Keyboard, tr("Pulsa el micrófono o Ctrl + J y habla"), tr("Desde cualquier programa, Ctrl + Alt + J. «Pon música de…», «siguiente», «sube el volumen», «añádela a…»")) { SmallButton(tr("Probar"), filled = true) { Assistant.press() } }
        }
    }
    if (LocalFind.current == null) Text(
        if (Settings.voice && Settings.voiceCall) tr("Te entiende este PC, sin internet: tu voz no sale de aquí y no se guarda. Para oír «Oye Melodía» el micrófono está abierto mientras la app lo esté, y Windows lo enseña junto al reloj.")
        else tr("Te entiende este PC, sin internet: tu voz no sale de aquí y no se guarda. El micrófono solo se abre cuando lo pulsas y se cierra al terminar la frase."),
        color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 12.dp, end = 4.dp)
    )
}
