package com.example.mussicbrave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.Smart
import com.example.mussicbrave.tr

private val Soft = Color(0xFFB3B3B3)

/**
 * Las reglas de una playlist inteligente, dentro de su hoja o de su ventana. [lists]: tus playlists (nombre en la cuenta y
 * nombre). [typing]: lo que cada app le pone a un campo de texto. El mismo archivo en el PC y en el móvil.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartForm(rule: Smart.Rule, isNew: Boolean, lists: List<Pair<String, String>>, accent: Color, typing: Modifier, onChange: (Smart.Rule) -> Unit) = Column(Modifier.fillMaxWidth()) {
    @Composable fun Chips(content: @Composable FlowRowScope.() -> Unit) = FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    if (isNew) {
        Head(tr("Empieza con una idea"))
        val ideas = remember { Smart.ideas() }
        Chips { ideas.forEach { i -> val same = rule.copy(id = i.id) == i; Chip(i.name, same, accent) { onChange(i.copy(id = rule.id)) } } }
    }
    Head(tr("Nombre"))
    Field(rule.name, tr("Ponle nombre"), accent, typing) { onChange(rule.copy(name = it)) }
    Head(tr("De dónde salen"))
    Chips {
        listOf(Smart.ALL, Smart.LIKED, Smart.LISTS, Smart.HEARD).forEach { f -> Chip(Smart.from(f) { null }, rule.from == f, accent) { onChange(rule.copy(from = f)) } }
        if (lists.isNotEmpty()) Box {
            var open by remember { mutableStateOf(false) }
            val one = lists.firstOrNull { it.first == rule.from }
            Chip(one?.second ?: tr("Una playlist…"), one != null, accent) { open = true }
            DropdownMenu(open, { open = false }, Modifier.heightIn(max = 320.dp), containerColor = Color(0xFF242424)) {
                lists.forEach { (id, name) -> DropdownMenuItem({ Text(name, color = if (id == rule.from) accent else Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { open = false; onChange(rule.copy(from = id)) }) }
            }
        }
    }
    Head(tr("Solo de estos artistas"))
    Field(rule.artist, tr("Cualquiera. Si pones varios, con comas"), accent, typing) { onChange(rule.copy(artist = it)) }
    Head(tr("Cuándo han sonado"))
    Chips { Smart.Time.entries.forEach { t -> Chip(Smart.label(t), rule.time == t, accent) { onChange(rule.copy(time = t)) } } }
    Head(tr("Cuáles van primero"))
    Chips { Smart.By.entries.forEach { b -> Chip(Smart.label(b), rule.by == b, accent) { onChange(rule.copy(by = b)) } } }
    Head(tr("Cuántas canciones, como mucho"))
    Chips { Smart.sizes.forEach { n -> Chip("$n", rule.minutes == 0 && rule.most == n, accent) { onChange(rule.copy(most = n, minutes = 0)) } } }
    Head(tr("O que dure"))
    Chips { Smart.spans.forEach { m -> Chip(Smart.span(m), rule.minutes == m, accent) { onChange(rule.copy(minutes = if (rule.minutes == m) 0 else m)) } } }
}

@Composable
private fun Head(text: String) = Text(text, color = Soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp).semantics { heading() })

@Composable
private fun Chip(text: String, on: Boolean, accent: Color, onClick: () -> Unit) = Text(
    text, color = if (on) Color.Black else Color.White, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) accent else Color.White.copy(alpha = 0.09f)).selectable(on, role = Role.RadioButton, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp)
)

@Composable
private fun Field(text: String, hint: String, accent: Color, typing: Modifier, onChange: (String) -> Unit) = BasicTextField(
    text, onChange, Modifier.fillMaxWidth().then(typing), singleLine = true, textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(accent),
    decorationBox = { inner ->
        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.09f)).padding(horizontal = 14.dp, vertical = 12.dp)) { if (text.isEmpty()) Text(hint, color = Soft, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis); inner() }
    }
)
