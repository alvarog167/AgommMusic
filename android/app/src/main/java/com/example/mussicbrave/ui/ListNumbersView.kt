package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Lang
import com.example.mussicbrave.Lengths
import com.example.mussicbrave.ListNumbers
import com.example.mussicbrave.Song
import com.example.mussicbrave.songsLabel
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico

private val Soft = Color(0xFFB3B3B3)
private fun inDots(n: Int) = "%,d".format(Lang.locale, n)

/** «Esta lista en números», dentro de su ventana o de su hoja. [art]: cómo pinta cada app una portada. El mismo archivo en el PC y en el móvil. */
@Composable
internal fun ListNumbersView(name: String, songs: List<Song>, d: ListNumbers.Data, accent: Color, art: @Composable (String?, Modifier) -> Unit, onPlay: (List<Song>, String) -> Unit) = Column(Modifier.fillMaxWidth()) {
    Text(tr("En números"), color = Soft, fontSize = 13.sp)
    Text(name, color = Color.White, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(Lengths.label(songs), color = Soft, fontSize = 13.sp)
    Row(Modifier.padding(top = 14.dp)) {
        Text(inDots(d.plays), color = Color.White, fontSize = 60.sp, lineHeight = 64.sp, letterSpacing = (-2).sp, fontWeight = FontWeight.Black, maxLines = 1, modifier = Modifier.alignByBaseline())
        Text(if (d.plays == 1) tr("escucha") else tr("escuchas"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp).alignByBaseline())
    }
    if (d.minutes > 0) Text(if (d.minutes < 120) tr("{0} minutos con sus canciones", d.minutes) else tr("{0} horas con sus canciones", d.minutes / 60), color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

    if (d.artists.size > 1 && d.artists[0].second > 1) {
        Title(tr("De quién es"))
        val most = d.artists.first().second
        d.artists.forEach { (a, n) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(a, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(132.dp).padding(end = 12.dp))
                Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth((n.toFloat() / most).coerceAtLeast(0.04f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(if (n == most) accent else accent.copy(alpha = 0.45f))) }
                Text(inDots(n), color = Soft, fontSize = 13.sp, modifier = Modifier.padding(start = 12.dp))
            }
        }
        if (d.allArtists > d.artists.size) Text(tr("y {0} artistas más", inDots(d.allArtists - d.artists.size)), color = Soft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }

    if (d.top.isNotEmpty()) {
        Title(tr("Las que más pones"))
        d.top.forEach { (s, n) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                art(s.thumbnailUrl, Modifier.size(42.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(s.title, color = Color.White, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, color = Soft, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (n == 1) tr("1 vez") else tr("{0} veces", inDots(n)), color = Soft, fontSize = 13.sp)
            }
        }
    }

    // Todas sin estrenar no es un dato: es una lista nueva
    if (d.never.isNotEmpty() && d.plays > 0) {
        val title = tr("Sin estrenar de {0}", name)
        Row(
            Modifier.padding(top = 18.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.07f)).clickable(role = Role.Button) { onPlay(d.never, title) }.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (d.never.size == 1) tr("Hay 1 que no has puesto nunca") else tr("Hay {0} que no has puesto nunca", inDots(d.never.size)), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(tr("Escúchalas ahora"), color = Soft, fontSize = 13.sp)
            }
            Icon(Ico.PlayArrow, null, tint = accent, modifier = Modifier.size(28.dp))
        }
    } else if (d.never.isEmpty()) Text(tr("Las has puesto todas alguna vez"), color = Soft, fontSize = 14.sp, modifier = Modifier.padding(top = 16.dp))
}

@Composable
private fun Title(text: String) = Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 6.dp))
