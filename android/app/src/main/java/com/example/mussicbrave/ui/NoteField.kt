package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Notes
import com.example.mussicbrave.tr
import kotlinx.coroutines.delay

/** Tu nota de una canción: se escribe y ya está, se guarda sola. ESTE ARCHIVO ES EL MISMO en el PC y en Android: cambia los dos. */
@Composable
fun NoteField(songId: String, font: FontFamily, accent: Color, modifier: Modifier = Modifier, name: String = tr("Tu nota"), hint: String = tr("Añade una nota: dónde la oíste, a quién te recuerda…")) {
    var text by remember(songId) { mutableStateOf(Notes.of(songId).orEmpty()) }
    LaunchedEffect(songId, text) { delay(900); Notes.set(songId, text) }
    val last by rememberUpdatedState(text)
    DisposableEffect(songId) { onDispose { Notes.set(songId, last) } }
    BasicTextField(
        text, { text = it.take(Notes.MAX) }, modifier.fillMaxWidth().semantics { contentDescription = name },
        textStyle = TextStyle(color = Color.White, fontSize = 15.sp, lineHeight = 21.sp, fontFamily = font), cursorBrush = SolidColor(accent), maxLines = 5,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    ) { field ->
        Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).padding(horizontal = 14.dp, vertical = 12.dp)) {
            if (text.isEmpty()) Text(hint, color = Color.White.copy(alpha = 0.5f), fontSize = 15.sp, lineHeight = 21.sp)
            field()
        }
    }
}
