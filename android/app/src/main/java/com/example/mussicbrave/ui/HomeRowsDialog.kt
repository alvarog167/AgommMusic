package com.example.mussicbrave.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.HomeRows
import com.example.mussicbrave.tr
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** Para quitar de Inicio las filas que no se usan, y volver a ponerlas. */
@Composable
fun HomeRowsDialog(onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, containerColor = Color(0xFF121212),
    title = { Text(tr("Qué sale en Inicio"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(tr("Cada fila sale cuando tiene algo que enseñar."), color = SpotifyTextSecondary, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
            HomeRows.phone.forEach { (row, name) ->
                val on = HomeRows.shows(row)
                Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { HomeRows.show(row, it) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = if (on) Color.White else SpotifyTextSecondary, fontSize = 16.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
                    Switch(on, null, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SpotifyGreen, uncheckedThumbColor = Color(0xFFDADADA), uncheckedTrackColor = Color(0xFF565656), uncheckedBorderColor = Color.Transparent))
                }
            }
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(tr("Hecho"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } },
    dismissButton = { if (HomeRows.count(HomeRows.phone) > 0) TextButton({ HomeRows.showAll() }) { Text(tr("Poner todas"), color = Color.White) } }
)
