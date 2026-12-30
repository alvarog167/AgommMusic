package com.agomm.music.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.agomm.music.Notes
import com.agomm.music.tr

/** La descripción de una playlist: se escribe y se guarda sola, como la nota de una canción. */
@Composable
fun AboutListDialog(list: String, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, containerColor = MenuColor,
    title = { Text(tr("Descripción"), color = Color.White, fontWeight = FontWeight.Bold) },
    text = { NoteField(Notes.key(list), Figtree, Green, Modifier.width(420.dp).typing(), tr("Descripción"), tr("De qué va esta playlist…")) },
    confirmButton = { TextButton(onDismiss) { Text(tr("Hecho"), color = Green, fontWeight = FontWeight.Bold) } }
)
