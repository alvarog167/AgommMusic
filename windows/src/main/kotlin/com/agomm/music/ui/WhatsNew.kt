package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val VERSION = 30

private val news = listOf(
    Ico.Lyrics to "Las letras van mucho más a la par de la voz: la app escucha la canción, elige la letra que mejor encaja y la cuadra, también si el vídeo trae una intro",
    Ico.MusicNote to "La letra se mueve suave, sin tirones",
    Ico.AutoAwesome to "Iconos nuevos en toda la app: más limpios, finos y redondeados",
    Ico.OndemandVideo to "Arreglado: a veces salían franjas verdes a los lados del videoclip",
    Ico.Person to "Arreglado: pulsar el nombre de un artista lleva siempre a su perfil, también desde la barra de abajo, la cola y la búsqueda",
    Ico.Lyrics to "Letra nueva: más grande, con cada palabra encendiéndose justo cuando se canta, también con el videoclip puesto",
    Ico.MusicNote to "La canción ampliada estrena diseño: portada grande y la letra al lado",
    Ico.AutoAwesome to "Las sugerencias aciertan mucho más: tienen en cuenta a qué hora escuchas cada cosa, lo que repites, lo que saltas y lo que has dejado de poner",
    Ico.Bedtime to "«Para esta tarde», «Para esta noche»…: una lista en Inicio con lo que sueles poner a esa hora y canciones nuevas del estilo",
    Ico.OndemandVideo to "Videoclips en Windows con mejor calidad, sin el borde feo y sin quedarse colgados",
    Ico.OndemandVideo to "Los videoclips cargan casi al momento y aparecen en más canciones. Si el videoclip dura distinto que la canción, al pulsar «Vídeo» suena con su propio audio",
    Ico.Insights to "AgommMusic gasta mucho menos procesador en Windows, sobre todo en pausa",
    Ico.CheckCircle to "Menos canciones «no disponibles»: si YouTube corta el audio, la app lo intenta por otro camino",
    Ico.LibraryMusic to "Spotify en Ajustes: vincula tu cuenta, importa cuando quieras o desvincúlala",
    Ico.CheckCircle to "Arreglado: las actualizaciones a veces se repetían una y otra vez",
    Ico.Autorenew to "El modo vídeo empieza en un par de segundos y el de la siguiente canción ya está preparado",
    Ico.Lyrics to "Las letras salen mucho antes y se guardan; si no hay letra sincronizada, se muestra la de YouTube Music",
    Ico.Insights to "AgommMusic usa la mitad de memoria en Windows",
    Ico.PictureInPictureAlt to "El reproductor flotante ya no lleva la barra de Windows: tiene sus propios botones y se mueve arrastrándolo",
    Ico.Person to "Si una canción tiene varios artistas, pulsa el nombre de cualquiera para ir a su perfil",
    Ico.LibraryMusic to "Importa desde tu cuenta de Spotify: entra con tu cuenta y elige qué traer: tus Me gusta y todas tus listas, también las privadas. Botón + → Importar de Spotify / YouTube",
    Ico.Favorite to "Tus Me gusta de Spotify pueden ir directos a tus Me gusta de AgommMusic, sin repetir las que ya tienes",
    Ico.Mic to "Letras en modo karaoke: la línea se ilumina palabra a palabra mientras suena",
    Ico.OndemandVideo to "Modo vídeo: en la pantalla completa del reproductor, pulsa el botón de vídeo y ves el videoclip de la canción sin que se corte la música",
    Ico.AutoAwesome to "Aleatorio inteligente: pulsa aleatorio dos veces y se mezclan en la cola canciones recomendadas parecidas (salen con un destello)",
    Ico.Favorite to "Dar me gusta tiene animación: el corazón salta y suelta un anillo de puntitos, como en el móvil",
    Ico.Wifi to "Nueva web: music.gomezcloud.es, para descargar AgommMusic en Android, Windows y iPhone",
    Ico.Gavel to "AgommMusic es software libre (GPLv3). En Ajustes tienes la privacidad, las condiciones de uso y las licencias",
    Ico.Delete to "Puedes borrar tu cuenta también desde la web: music.gomezcloud.es/ayuda/borrar-cuenta",
    Ico.ContentPaste to "Importar de Spotify: además del enlace (listas enteras, sin límite), ahora puedes importar el archivo .csv que descargas en exportify.app",
    Ico.Link to "Comparte tus playlists con un enlace: quien lo abra la ve en AgommMusic (o en una web si no tiene la app) y puede guardarla. Botón de compartir en la cabecera de la playlist",
    Ico.GroupAdd to "Playlists colaborativas: con «Invitar a colaborar», tus amigos pueden añadir y quitar canciones; lo que cambia uno lo veis todos en segundos",
    Ico.LibraryAdd to "Mete una playlist entera en otra: iconos «Añadir a otra playlist» y «Añadir canciones de otra playlist» en la cabecera",
    Ico.Album to "Llega «Tu 2026»: tu artista y tu canción del año, tus minutos, tu mes más musical y más. Entra en Tu resumen",
    Ico.SwapVert to "El scroll ahora es suave: la rueda desliza con inercia y las filas aparecen con una animación",
    Ico.VolumeUp to "Igualar volumen: todas las canciones suenan parecido, sin saltos de una a otra (Ajustes)",
    Ico.MusicNote to "Tus mixes de «Hecho para ti» cambian cada día: otras canciones de tus artistas y nuevas recomendaciones, sin repetir lo de ayer",
    Ico.Insights to "«Tu resumen» ya no cuenta dos veces las escuchas que llegan del móvil y de tu cuenta",
    Ico.Person to "Ahora entras con tu cuenta: tus playlists, me gusta, artistas y estadísticas son los mismos en el PC, el móvil y el iPhone",
    Ico.PhoneAndroid to "El móvil y el iPhone se vinculan solos con el PC al entrar con tu cuenta: ya no hace falta escanear el QR",
    Ico.Autorenew to "Tu biblioteca se sincroniza sola una vez al día, y cuando quieras desde Ajustes → Tu cuenta → «Sincronizar ahora»",
    Ico.SystemUpdate to "Cada vez que abres la app te avisa si hay versión nueva: pulsas «Actualizar» y se pone sola (si la app está en segundo plano, sale un aviso junto al reloj)",
    Ico.PictureInPictureAlt to "En el Administrador de tareas ahora sale «AgommMusic» con su icono, en vez de Java",
    Ico.Wifi to "AgommMusic tiene dirección propia: las actualizaciones llegan ahora desde music.gomezcloud.es",
    Ico.FolderOpen to "Elige dónde guardar las descargas: Ajustes → Carpeta de descargas (las que ya tenías se mueven solas)",
    Ico.Autorenew to "Se actualiza sola: descarga la versión nueva y la pone al volver a abrir",
    Ico.Folder to "Las descargas están en Música\\AgommMusic con el nombre de la canción, y puedes abrir la carpeta desde la app",
    Ico.Insights to "Tu resumen cuenta lo que escuchas en el PC y en el móvil",
    Ico.Search to "Busca dentro de tu biblioteca (también por las canciones de cada playlist), flechas en las estanterías y barras de desplazamiento",
    Ico.AutoAwesome to "Aspecto nuevo: la letra del móvil, luz del color de la portada, paneles redondeados y más sitio para la música",
    Ico.Lock to "Vincular es más seguro: código de un solo uso y claves protegidas",
    Ico.PictureInPictureAlt to "Nueva barra de la ventana integrada en la app, con inicio y buscador arriba como en Spotify",
    Ico.PlayArrow to "Los mismos botones que en el móvil: play redondo animado, rebote al pulsar y el aleatorio del móvil",
    Ico.Cloud to "El móvil se conecta también fuera de casa, sin instalar nada, y ahora todo va cifrado (también en casa)",
    Ico.Tune to "Pantalla completa con visualizador, letra, cola y artista (pulsa la portada o Ctrl+F)",
    Ico.Keyboard to "Ctrl+K para ir rápido a cualquier playlist, canción o artista · F1 para ver todos los atajos",
    Ico.MusicNote to "Las teclas multimedia del teclado funcionan aunque la ventana no esté delante",
    Ico.PhoneAndroid to "Desde el móvil: mando del PC, «Escuchar en el PC» en el mismo segundo y temporizador",
    Ico.SwapVert to "Ordena tus playlists y la cola arrastrando (se aplica también en el móvil)",
    Ico.Palette to "Elige el color de la app y pliega la barra lateral para tener más espacio",
    Ico.Search to "Búsqueda con artistas, álbumes, sugerencias y portadas en «Explorar todo»",
    Ico.Download to "Importa de Spotify o YouTube, descarga para escuchar sin conexión y comparte"
)

/** "Novedades": se enseña una vez después de cada actualización grande. */
@Composable
fun WhatsNewDialog() {
    val prefs = remember { java.util.prefs.Preferences.userRoot().node("agommmusic") }
    var show by remember { mutableStateOf(prefs.getInt("whats_new", 0) < VERSION) }
    androidx.compose.runtime.SideEffect { whatsNewOpen = show }
    // Después de las novedades (o al abrir, si ya se vieron): una sola vez, importar desde Spotify
    androidx.compose.runtime.LaunchedEffect(show) {
        if (!show && !prefs.getBoolean("spotify_offer_shown", false) && !com.agomm.music.SpotifyAccount.isSignedIn()) {
            prefs.putBoolean("spotify_offer_shown", true)
            kotlinx.coroutines.delay(400)
            Nav.showSpotifyAccount = true
        }
    }
    if (!show) return
    val close = { show = false; prefs.putInt("whats_new", VERSION) }
    AlertDialog(
        onDismissRequest = close,
        containerColor = Elevated,
        title = { Text("Novedades de AgommMusic", color = TextMain, fontWeight = FontWeight.Black, fontSize = 24.sp) },
        text = {
            Column(Modifier.width(560.dp).heightIn(max = 480.dp).smoothVerticalScroll(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                news.forEach { (icon, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Green.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(icon, null, tint = Green, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(text, color = TextMain, fontSize = 15.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("¡A escuchar!", color = Green, fontWeight = FontWeight.Bold) } }
    )
}

/** «Novedades» está abierto (el aviso de versión nueva espera a que se cierre). */
private var whatsNewOpen by mutableStateOf(false)

/** Aviso de versión nueva: sale al abrir la app (o cuando se encuentra) y con «Actualizar» se pone sola. */
@Composable
fun UpdateDialog() {
    val up = com.agomm.music.Updater
    val name = up.available ?: return
    if (up.dismissed || !up.canInstall || whatsNewOpen || Nav.showSpotifyAccount) return
    val p = up.progress
    AlertDialog(
        onDismissRequest = { if (!up.installing) up.dismissed = true },
        containerColor = Elevated,
        title = { Text("AgommMusic $name ya está aquí", color = TextMain, fontWeight = FontWeight.Black, fontSize = 22.sp) },
        text = {
            Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(up.notes.ifBlank { "Mejoras y arreglos." }, color = TextMain, fontSize = 15.sp)
                when {
                    up.installing && up.ready != null -> Text("Reiniciando para ponerla…", color = Green, fontSize = 14.sp)
                    up.installing -> {
                        Text("Descargando… " + ((p ?: 0f) * 100).toInt() + " %", color = Green, fontSize = 14.sp)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { p ?: 0f }, modifier = Modifier.width(480.dp), color = Green, trackColor = TextMain.copy(alpha = 0.12f)
                        )
                    }
                    else -> Text("La app se cerrará un momento y se volverá a abrir. No se pierde nada.", color = TextSub, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { up.updateNow() }, enabled = !up.installing) {
                Text(if (up.installing) "Actualizando…" else "Actualizar", color = Green, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            if (!up.installing) TextButton(onClick = { up.dismissed = true }) { Text("Luego", color = TextMain) }
        }
    )
}

@Suppress("unused") private val keepPadding = Modifier.padding(0.dp)
