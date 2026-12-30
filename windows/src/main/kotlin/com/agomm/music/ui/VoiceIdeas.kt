package com.agomm.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agomm.music.tr

/** Lo que se le puede pedir al asistente. Cada frase entre «» se entiende tal cual: lo comprueba IdeasCheck. */
fun assistantIdeas() = listOf(
    Ico.MusicNote to tr("«Pon Columbia de Quevedo y sube el volumen»"), Ico.QueueMusic to tr("«Pon mi playlist del gimnasio en aleatorio»"), Ico.Album to tr("«Pon el último disco de Rosalía»"),
    Ico.Autorenew to tr("«Pon algo alegre» y, si no te gusta, «pon otra lista»"), Ico.History to tr("«¿Qué ha sonado antes?»"), Ico.RemoveCircleOutline to tr("«Quita Columbia de Verano» o «de la cola»"),
    Ico.VolumeUp to tr("«Volumen al 40» o «no se oye nada»"), Ico.SkipNext to tr("«Siguiente», «para», «sigue» o «desde el principio»"), Ico.Favorite to tr("«Me gusta» o «pon mis me gusta»"),
    Ico.PlaylistAdd to tr("«Añádela a la playlist Verano» o «pon Columbia después»"), Ico.Shuffle to tr("«Pon el aleatorio» o «repite esta canción»"), Ico.Radio to tr("«Pon algo parecido» o «más de este artista»"),
    Ico.PushPin to tr("«Fija la playlist Verano» o «10 minutos más»"), Ico.Bedtime to tr("«Apágate en media hora» o «al acabar la canción»"),
    Ico.Search to tr("«¿Qué suena?», «¿de qué disco es?» o «¿cuánto le queda?»"), Ico.Insights to tr("«¿Cuál es mi canción más escuchada?»"), Ico.Lyrics to tr("«Enséñame la letra» o «abre la cola»"),
    Ico.Person to tr("«¿Quién es este artista?» o «sigue a este artista»"), Ico.PlaylistPlay to tr("«¿Cuáles son las próximas canciones?»"), Ico.LibraryMusic to tr("«¿En qué playlist está esta canción?»"),
    Ico.Radio to tr("«Pon la radio Los 40» o «guarda esta emisora»"),
    Ico.Album to tr("«Ponla en directo» o «otras versiones de esta canción»"),
    Ico.Bookmark to tr("«Guarda este momento» o «enséñame mis momentos»"), Ico.Speed to tr("«Más lenta» o «repite los últimos 20 segundos»"),
    Ico.Chorus to tr("«Solo los estribillos» o «ve al estribillo»"), Ico.Discover to tr("«Quiero descubrir música nueva» o «sorpréndeme»"),
    Ico.Edit to tr("«Apunta que me recuerda a Ana» o «lee mi nota»"), Ico.Snooze to tr("«Dame un descanso de esta canción»"), Ico.History to tr("«Pon lo que escuchaba hace un año»"),
    Ico.Person to tr("«¿Quién la ha escrito?» o «¿quién la ha producido?»"), Ico.Mic to tr("«Sigue con el pódcast»"), Ico.Download to tr("«Descarga esta canción»"), Ico.Palette to tr("«Pon la app en azul»"), Ico.Tune to tr("«Quita el fundido» o «activa la sesión privada»"), Ico.Restore to tr("«Deshaz eso»"), Ico.AutoAwesome to tr("«Cuéntame un chiste»")
)

@Composable
internal fun IdeasDialog(onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss, containerColor = MenuColor,
    title = { Text(tr("Qué puedes pedir"), color = TextMain, fontWeight = FontWeight.Bold) },
    text = {
        LazyColumn(Modifier.width(460.dp).heightIn(max = 420.dp)) {
            items(assistantIdeas()) { (icon, text) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = TextSub, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(14.dp))
                    Text(text, color = TextMain, fontSize = 14.sp)
                }
            }
        }
    },
    confirmButton = { TextButton(onDismiss) { Text(tr("Cerrar"), color = Green, fontWeight = FontWeight.Bold) } }
)
