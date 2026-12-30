package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.HomeRows
import com.agomm.music.tr

/** Para quitar de Inicio las filas que no se usan, y volver a ponerlas. */
@Composable
fun HomeRowsDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
    Column(Modifier.width(440.dp).heightIn(max = 660.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(24.dp)) {
        Text(tr("Qué sale en Inicio"), color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(tr("Cada fila sale cuando tiene algo que enseñar."), color = TextSub, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
        Column(Modifier.weight(1f, fill = false).smoothVerticalScroll()) {
            HomeRows.desktop.forEach { (row, name) ->
                val on = HomeRows.shows(row)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).pointerHoverIcon(PointerIcon.Hand).toggleable(on, role = Role.Switch) { HomeRows.show(row, it) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = if (on) TextMain else TextSub, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    Switch(on, null, Modifier.padding(vertical = 5.dp), colors = SwitchDefaults.colors(checkedTrackColor = Green, checkedThumbColor = Color.White, uncheckedThumbColor = Color(0xFFDADADA), uncheckedTrackColor = Color(0xFF565656), uncheckedBorderColor = Color.Transparent))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), Arrangement.spacedBy(10.dp, Alignment.End)) {
            if (HomeRows.count(HomeRows.desktop) > 0) SmallButton(tr("Poner todas")) { HomeRows.showAll() }
            SmallButton(tr("Hecho"), filled = true, onClick = onDismiss)
        }
    }
}
