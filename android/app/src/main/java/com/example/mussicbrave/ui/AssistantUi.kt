package com.example.mussicbrave.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.playback.Teacher
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** El asistente está escuchando lo que se le pide: qué va entendiendo. */
@Composable
fun AssistantCard(modifier: Modifier = Modifier) {
    val listening = Assistant.state == Assistant.State.LISTENING
    AnimatedVisibility(listening, modifier, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
        Row(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp).fillMaxWidth().shadow(8.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp)).background(Color(0xFF282828)).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(SpotifyGreen), Alignment.Center) { Icon(Ico.Mic, null, tint = Color.Black, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(Assistant.heard.ifEmpty { tr("Te escucho…") }, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (Assistant.heard.isEmpty()) Text(tr("Pide una canción, un artista, un disco o una playlist"), color = SpotifyTextSecondary, fontSize = 13.sp)
            }
        }
    }
}

/** Pide permiso para el micrófono y, con él, hace [then]; si no lo dan, lo dice y hace [without]. */
@Composable
fun rememberMic(without: () -> Unit = {}, then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) then() else { Toast.makeText(context, tr("Sin permiso para usar el micrófono no puede oírte"), Toast.LENGTH_LONG).show(); without() }
    }
    return { if (Assistant.allowed(context)) then() else launcher.launch(Manifest.permission.RECORD_AUDIO) }
}

/** Enseñarle a reconocer su nombre con la voz de quien la va a llamar. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TeachSheet(onDismiss: () -> Unit) = SpotifySheet(onDismiss) { dismiss ->
    val context = LocalContext.current
    val teacher = remember { Teacher(context) }
    val finished = teacher.done
    DisposableEffect(teacher) {
        Assistant.lend(context, true); teacher.start()
        onDispose { teacher.stop(); Assistant.lend(context, false) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.padding(top = 8.dp, bottom = 20.dp).size(76.dp).clip(CircleShape).background(if (finished || teacher.hearing) SpotifyGreen else Color.White.copy(alpha = 0.1f)), Alignment.Center) {
            Icon(if (finished) Ico.Check else Ico.Mic, null, tint = if (finished || teacher.hearing) Color.Black else Color.White, modifier = Modifier.size(36.dp))
        }
        Text(if (finished) tr("Ya reconoce su nombre") else tr("Di «{0}»", Assistant.name), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(
            when {
                finished -> tr("Di «{0}», espera el aviso y pide lo que quieras.", Assistant.name)
                teacher.broken -> tr("Otra app está usando el micrófono. Ciérrala y vuelve a probar.")
                teacher.again -> tr("Esa ha sonado distinta. Dilo otra vez, igual que las demás.")
                else -> tr("Cuatro veces, con una pausa entre una y otra. Mejor en un sitio tranquilo.")
            },
            color = SpotifyTextSecondary, fontSize = 15.sp, lineHeight = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp).heightIn(min = 42.dp)
        )
        Row(Modifier.padding(vertical = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(Teacher.NEEDED) { i ->
                val got = i < teacher.count
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (got) SpotifyGreen else Color.White.copy(alpha = 0.12f)), Alignment.Center) {
                    if (got) Icon(Ico.Check, null, tint = Color.Black, modifier = Modifier.size(18.dp)) else Text("${i + 1}", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (finished) Button({ dismiss {} }, Modifier.fillMaxWidth().height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) { Text(tr("Hecho"), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        else Text(tr("Solo guarda cómo suena, no la grabación, y no sale de tu móvil."), color = SpotifyTextSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}
