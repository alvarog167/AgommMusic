package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Feats
import com.example.mussicbrave.SongStory
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.components.Ico
import java.time.LocalDate

private val Soft = Color(0xFFB3B3B3)

private fun icon(k: Feats.Kind) = when (k) {
    Feats.Kind.SONGS -> Ico.MusicNote
    Feats.Kind.ARTISTS -> Ico.Group
    Feats.Kind.HOURS -> Ico.Schedule
    Feats.Kind.STREAK -> Ico.CheckCircle
    Feats.Kind.FAN -> Ico.Favorite
    Feats.Kind.LOOP -> Ico.RepeatOne
    Feats.Kind.MARATHON -> Ico.Speed
    Feats.Kind.FRESH -> Ico.AutoAwesome
    Feats.Kind.NIGHT -> Ico.Bedtime
    Feats.Kind.EARLY -> Ico.Alarm
}

/** «Tus logros», en [columns] columnas. El mismo archivo en el PC y en el móvil. */
@Composable
internal fun FeatsView(feats: List<Feats.Feat>, accent: Color, columns: Int, modifier: Modifier = Modifier, today: LocalDate = LocalDate.now()) = Column(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
    feats.chunked(columns).forEach { row ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            row.forEach { One(it, accent, today, Modifier.weight(1f).fillMaxHeight()) }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun One(f: Feats.Feat, accent: Color, today: LocalDate, modifier: Modifier) = Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f)).padding(14.dp)) {
    val got = f.level > 0
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(if (got) accent else Color.White.copy(alpha = 0.08f)), Alignment.Center) { Icon(icon(f.kind), null, tint = if (got) Color.Black else Soft, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.weight(1f))
        if (f.isNew(today)) Text(tr("Nuevo"), color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp))
        else if (got) Text(tr("Nivel {0}", f.level), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Text(Feats.title(f.kind), color = if (got) Color.White else Color.White.copy(alpha = 0.75f), fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
    Text(Feats.line(f), color = Soft, fontSize = 12.5.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
    if (got && f.who.isNotBlank()) Text(f.who, color = Color.White.copy(alpha = 0.85f), fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.weight(1f))
    // Un trocito por nivel; el que está en marcha, a medio llenar
    Row(Modifier.padding(top = 12.dp).fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        repeat(f.levels) { i ->
            Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color.White.copy(alpha = 0.12f))) {
                val part = if (i < f.level) 1f else if (i == f.level) f.progress else 0f
                if (part > 0f) Box(Modifier.fillMaxWidth(part).fillMaxHeight().background(if (i < f.level) accent else accent.copy(alpha = 0.45f)))
            }
        }
    }
    f.reached.lastOrNull()?.let { Text(SongStory.date(it, today), color = Soft.copy(alpha = 0.8f), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)) }
}
