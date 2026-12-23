package com.example.mussicbrave.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** "Novedades": se enseña sola una vez después de cada actualización y se puede volver a ver en Ajustes. */
object WhatsNew {
    const val VERSION = 31

    /** Para volver a verlas desde Ajustes. */
    var reopen by androidx.compose.runtime.mutableStateOf(false)

    val items = listOf(
        Ico.Mic to "Pantalla para los de atrás: portada, letra, videoclip y cola a lo grande en un móvil o tablet, para ir cantando. Ajustes → Pantalla para los de atrás",
        Ico.QueueMusic to "La cola en Android Auto: en Para ti → Cola, toca una canción para ponerla la siguiente, dejarla para el final o quitarla. Y las portadas se ven más nítidas",
        Ico.MusicNote to "Guía nueva para activar AgommMusic en Android Auto: Ajustes → AgommMusic en el coche",
        Ico.Lyrics to "Las letras van mucho más a la par de la voz: la app escucha la canción, elige la letra que mejor encaja y la cuadra, también si el vídeo trae una intro",
        Ico.MusicNote to "La letra se mueve suave, sin tirones",
        Ico.AutoAwesome to "Iconos nuevos en toda la app: más limpios, finos y redondeados",
        Ico.OndemandVideo to "Arreglado: a veces salían franjas verdes a los lados del videoclip",
        Ico.Lyrics to "Letra nueva: más grande, con cada palabra encendiéndose justo cuando se canta, también con el videoclip puesto",
        Ico.MusicNote to "La canción ampliada estrena diseño: portada grande y la letra a un toque",
        Ico.AutoAwesome to "Las sugerencias aciertan mucho más: tienen en cuenta a qué hora escuchas cada cosa, lo que repites, lo que saltas y lo que has dejado de poner",
        Ico.Bedtime to "«Para esta tarde», «Para esta noche»…: una lista en Inicio con lo que sueles poner a esa hora y canciones nuevas del estilo",
        Ico.Shuffle to "Arreglado: con el aleatorio puesto, la música se paraba al acabar la cola",
        Ico.OndemandVideo to "Los videoclips cargan casi al momento y aparecen en más canciones. Si el videoclip dura distinto que la canción, al pulsar «Vídeo» suena con su propio audio",
        Ico.CheckCircle to "Menos canciones «no disponibles»: si YouTube corta el audio, la app lo intenta por otro camino",
        Ico.LibraryMusic to "Spotify en Ajustes: vincula tu cuenta, importa cuando quieras o desvincúlala",
        Ico.Autorenew to "El modo vídeo empieza antes y el de la siguiente canción ya está preparado",
        Ico.Lyrics to "Las letras salen mucho antes y se guardan en el móvil; si no hay letra sincronizada, se muestra la de YouTube Music",
        Ico.Person to "Si una canción tiene varios artistas, toca el nombre de cualquiera para ir a su perfil",
        Ico.LibraryMusic to "Importa desde tu cuenta de Spotify: entra con tu cuenta y elige qué traer: tus Me gusta y todas tus listas, también las privadas. Biblioteca → + → Importar playlist",
        Ico.Favorite to "Tus Me gusta de Spotify pueden ir directos a tus Me gusta de AgommMusic, sin repetir las que ya tienes",
        Ico.Mic to "Letras en modo karaoke: la línea se ilumina palabra a palabra mientras suena",

        Ico.Wifi to "Nueva web: music.gomezcloud.es, para descargar AgommMusic en Android, Windows y iPhone",
        Ico.Gavel to "AgommMusic es software libre (GPLv3). En Ajustes → Acerca de tienes la privacidad, las condiciones de uso y las licencias",
        Ico.Delete to "Puedes borrar tu cuenta también desde la web, sin la app: music.gomezcloud.es/ayuda/borrar-cuenta",
        Ico.ContentPaste to "Importar de Spotify: además del enlace (listas enteras, sin límite), ahora puedes importar el archivo .csv que descargas en exportify.app",

        Ico.OndemandVideo to "Modo vídeo: toca el botón de arriba del reproductor y ves el videoclip de la canción sin que se corte la música",
        Ico.MusicNote to "Blend: invita a un amigo y tendréis una playlist con los gustos de los dos que cambia cada día, con vuestro % de coincidencia. Inicio → Blend",
        Ico.SystemUpdate to "Estrenos: cuando un artista que sigues saca un disco o un sencillo, te avisa y lo pone en tu playlist «Estrenos de tus artistas»",
        Ico.Search to "Al poner una canción desde la búsqueda, después siguen canciones del mismo artista y estilo",

        Ico.AutoAwesome to "Nuevo diseño, igual que el del PC: fondo negro que toma el color de la canción, el contenido en un panel redondeado y el reproductor en su propia barra",
        Ico.Palette to "Elige el color de la app: verde, morado, azul, rosa, naranja o rojo. Ajustes → Apariencia",
        Ico.MusicNote to "Listas más claras: canciones numeradas, portadas redondeadas, el corazón a la derecha y el botón de reproducir delante, como en el PC",
        Ico.Search to "Buscar, Biblioteca y las páginas de artista estrenan el aspecto del PC, con tus búsquedas recientes en un toque",

        Ico.Link to "Comparte tus playlists con un enlace: quien lo toque la abre en AgommMusic (o en una web si no tiene la app) y puede guardarla. Opciones de la playlist → Compartir",
        Ico.GroupAdd to "Playlists colaborativas: con «Invitar a colaborar», tus amigos pueden añadir y quitar canciones; lo que cambia uno lo veis todos en segundos",
        Ico.LibraryAdd to "Mete una playlist entera en otra: Opciones de la playlist → «Añadir canciones de otra playlist» o «Añadir a otra playlist»",

        Ico.Album to "Llega «Tu 2026»: tu artista y tu canción del año, tus minutos, tu mes más musical y si eres de noches o de mañanas. Entra en Tu resumen",
        Ico.Share to "Comparte tu año con una tarjeta para tus historias y escucha «Tus canciones de 2026»",

        Ico.MusicNote to "Tus mixes de «Hecho para ti» cambian cada día: otras canciones de tus artistas y nuevas recomendaciones, sin repetir lo de ayer",
        Ico.Insights to "«Tu resumen» ya no cuenta dos veces las escuchas que llegan del PC y de tu cuenta",

        Ico.Person to "Ahora entras con tu cuenta: tus playlists, me gusta, artistas y estadísticas son los mismos en el móvil, el PC y el iPhone",
        Ico.PhoneAndroid to "Se vincula solo con tu PC al entrar con tu cuenta: ya no hace falta escanear el QR",
        Ico.Autorenew to "Tu biblioteca se sincroniza sola una vez al día, y cuando quieras desde Ajustes → Tu cuenta → «Sincronizar ahora»",
        Ico.Alarm to "Cada vez que abres la app comprueba si hay versión nueva y te avisa",

        Ico.SystemUpdate to "Al abrir la app te avisa si hay versión nueva: pulsas «Actualizar» y se baja e instala sola. Si la app está cerrada, te llega una notificación",
        Ico.DownloadForOffline to "Las descargas siguen solas: si cierras la app o reinicias el móvil a mitad de una playlist, se reanudan en segundo plano, con aviso del progreso",
        Ico.Repeat to "Si alguna canción no se puede descargar, te avisa y puedes reintentarla desde la notificación",
        Ico.Storage to "Las descargas ya no ocupan el doble: cada canción es un solo archivo en Música/AgommMusic, que es el mismo que suena",
        Ico.Autorenew to "La app se actualiza sola: descarga la versión nueva y te avisa",
        Ico.Folder to "Las descargas quedan en Música/AgommMusic con el nombre de la canción (ábrela desde Descargas o Ajustes)",
        Ico.Insights to "Tu resumen cuenta lo que escuchas en el móvil y en el PC, igual en los dos",
        Ico.Autorenew to "Lo que cambias en el PC llega al móvil al momento, también fuera de casa (con la app abierta o con música sonando)",
        Ico.Wifi to "En el mando del PC, fuera de casa, ves de cuándo son los datos y puedes refrescarlos",
        Ico.Computer to "AgommMusic para Windows: se vincula solo con tu cuenta (o con su QR en Ajustes → Ordenador)",
        Ico.Cloud to "Funciona también fuera de casa, con datos, sin instalar nada más",
        Ico.Lock to "Vincular es más seguro: el código del PC es de un solo uso y la clave se guarda protegida en cada aparato",
        Ico.Tune to "Mando del PC: mira qué suena en el PC, cámbialo, sube el volumen o pon el temporizador",
        Ico.SendToPc to "Toca el ordenador en el reproductor para seguir escuchando en el PC en el mismo segundo (y al revés desde el PC)",
        Ico.Autorenew to "Tus playlists, me gusta y artistas se sincronizan solos, también con la app cerrada",
        Ico.Autorenew to "La app arranca y se mueve más fluida"
    )

    fun shouldShow(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getInt("whats_new", 0) < VERSION

    /** Tras las novedades se abre una vez «Importar desde tu cuenta de Spotify» (también a los nuevos). */
    fun shouldOfferSpotify(context: Context) =
        !context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("spotify_offer_shown", false) &&
            !com.example.mussicbrave.SpotifyAccount.isSignedIn(context)

    fun markSpotifyOffered(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putBoolean("spotify_offer_shown", true).apply()

    fun markSeen(context: Context) =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("whats_new", VERSION).apply()
}

@Composable
fun WhatsNewDialog(onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Color(0xFF282828),
        title = { Text("Novedades de AgommMusic", color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                WhatsNew.items.forEach { (icon, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(SpotifyGreen.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) { androidx.compose.material3.Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Text(text, color = SpotifyTextSecondary, fontSize = 14.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("¡A escuchar!", color = SpotifyGreen, fontWeight = FontWeight.Bold) } }
    )
}
