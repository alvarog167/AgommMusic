package com.example.mussicbrave.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.mussicbrave.Notes
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.theme.AppFont
import com.example.mussicbrave.ui.theme.DialogColor
import com.example.mussicbrave.ui.theme.SpotifyGreen

/** La descripción de una playlist: se escribe y se guarda sola, como la nota de una canción. */
@Composable
fun AboutListDialog(list: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, containerColor = DialogColor,
    title = { Text(tr("Descripción"), color = Color.White, fontWeight = FontWeight.Bold) },
    text = { NoteField(Notes.key(list), AppFont, SpotifyGreen, Modifier, tr("Descripción"), tr("De qué va esta playlist…")) },
    confirmButton = { TextButton(onDismiss) { Text(tr("Hecho"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } }
)
