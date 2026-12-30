package com.example.mussicbrave.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Bio
import com.example.mussicbrave.Credits
import com.example.mussicbrave.tr

private val Soft = Color(0xFFB3B3B3)

/** Quién la canta, la escribe y la produce. [d] sin filas: no se sabe, y [why] dice por qué. El mismo archivo en el PC y en el móvil. */
@Composable
internal fun CreditsView(d: Credits.Sheet, why: String?) = Column(Modifier.fillMaxWidth()) {
    if (d.rows.isEmpty()) Text(why ?: tr("De esta canción no se sabe quién la hizo."), color = Soft, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 22.dp))
    d.rows.forEach { r ->
        Text(r.title, color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 18.dp))
        Text(r.names.joinToString("\n"), color = Color.White, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
    }
    if (d.source.isNotEmpty() && d.rows.isNotEmpty()) Text(tr("Datos de {0}", d.source), color = Soft.copy(alpha = 0.7f), fontSize = 12.sp, modifier = Modifier.padding(top = 20.dp))
}

/** «Sobre el artista»: las primeras líneas y, al tocarlas, todo. */
@Composable
internal fun BioView(b: Bio, accent: Color, onOpen: (String) -> Unit) {
    var open by remember(b) { mutableStateOf(false) }; var more by remember(b) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Text(
            b.text, color = Color(0xFFDADADA), fontSize = 15.sp, lineHeight = 22.sp, maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis, onTextLayout = { if (!open) more = it.hasVisualOverflow },
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = more || open, role = Role.Button) { open = !open }
        )
        Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(18.dp)) {
            if (more || open) Text(if (open) tr("Leer menos") else tr("Leer más"), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { open = !open }.padding(vertical = 6.dp))
            if (b.url.isNotEmpty()) Text("Wikipedia · CC BY-SA", color = accent, fontSize = 14.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(role = Role.Button) { onOpen(b.url) }.padding(vertical = 6.dp))
        }
    }
}
