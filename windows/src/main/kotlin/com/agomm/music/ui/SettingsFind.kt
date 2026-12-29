package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.tr

/** Lo que se está buscando en Ajustes y cuántas filas salen. null: no se busca, sale todo. */
internal class SettingsFind(text: String) {
    private val words = plain(text).split(' ').filter { it.isNotEmpty() }
    var shown by mutableIntStateOf(0)
    fun fits(title: String, subtitle: String) = plain("$title $subtitle").let { t -> words.all { it in t } }

    private fun plain(t: String) = java.text.Normalizer.normalize(t.lowercase(), java.text.Normalizer.Form.NFD).filter { it.isLetterOrDigit() || it == ' ' }
}

internal val LocalFind = compositionLocalOf<SettingsFind?> { null }

/** Si esa fila sale: sin buscar, siempre. */
@Composable
internal fun wanted(title: String, subtitle: String): Boolean {
    val find = LocalFind.current ?: return true
    val yes = find.fits(title, subtitle)
    if (yes) DisposableEffect(find) { find.shown++; onDispose { find.shown-- } }
    return yes
}

@Composable
internal fun SettingsFinder(text: String, onText: (String) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp).height(38.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.07f)).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ico.Search, null, tint = TextSub, modifier = Modifier.size(17.dp))
        BasicTextField(
            text, onText, Modifier.weight(1f).padding(horizontal = 10.dp).onFocusChanged { Nav.textFocused = it.isFocused }, singleLine = true,
            textStyle = TextStyle(color = TextMain, fontSize = 14.sp, fontFamily = Figtree), cursorBrush = SolidColor(Green),
            decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { if (text.isEmpty()) Text(tr("Buscar en Ajustes"), color = TextSub, fontSize = 14.sp, maxLines = 1); inner() } }
        )
        if (text.isNotEmpty()) HoverIcon(Ico.Close, tr("Borrar"), size = 15.dp) { onText("") }
    }

/** Los ajustes que coinciden, de todos los apartados, y ya se pueden cambiar aquí mismo. */
@Composable
internal fun FoundSettings(text: String, all: @Composable () -> Unit) {
    val find = remember(text) { SettingsFind(text) }
    CompositionLocalProvider(LocalFind provides find) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.05f))) { all() }
    }
    if (find.shown == 0) Text(tr("No hay ningún ajuste con «{0}»", text.trim()), color = TextSub, fontSize = 14.sp, modifier = Modifier.padding(4.dp))
}
