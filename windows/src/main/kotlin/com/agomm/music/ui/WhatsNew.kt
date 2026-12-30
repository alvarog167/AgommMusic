package com.agomm.music.ui

import com.agomm.music.tr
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

private const val VERSION = 39
/** Cuántas, desde la primera, son de esta versión. Las demás salen al pedirlas. */
private const val FRESH = 8

private val news: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>> get() = listOf(
    Ico.Mic to tr("El asistente del PC entiende mucho mejor lo que dices, sobre todo los nombres de artistas. Descarga el «Oído mejorado» en Ajustes → Asistente: funciona sin mandar tu voz a nadie"),
    Ico.Album to tr("Guarda álbumes enteros en Tu biblioteca con el corazón de su página, o dile al asistente «guarda este álbum». Los tienes también en el móvil"),
    Ico.AutoAwesome to tr("Playlists inteligentes: elige las reglas y se llenan solas. Lo que más pones este mes, lo que tienes olvidado, o justo una hora de música para salir a correr. Tu biblioteca → +"),
    Ico.MusicNote to tr("Escucha en la app la música que ya tienes en el PC, como los MP3: elige su carpeta en Ajustes → Música de este PC"),
    Ico.Insights to tr("Trae tu historial de Spotify: pídeles tus datos, elige el archivo y «Tu resumen» cuenta también esos años"),
    Ico.Search to tr("Ctrl + K te lleva a cualquier sitio: álbumes, emisoras, pódcasts, playlists o una sección de la app"),
    Ico.List to tr("Al volver atrás, cada lista sigue por donde la dejaste. Y puedes hacer una copia de una playlist desde su menú"),
    Ico.CheckCircle to tr("Arreglado: a veces la app se cerraba nada más abrirla, y los álbumes que buscas ya dicen su año"),
    Ico.Radio to tr("Radio en directo: miles de emisoras. Si dicen qué canción suena, guárdala con un clic, o dile al asistente «me gusta esta canción»"),
    Ico.List to tr("Capítulos en los pódcasts y las sesiones largas: mira de qué va cada parte y salta a la que quieras"),
    Ico.Home to tr("Inicio, a tu gusto: tus emisoras y los episodios a medias, y elige qué filas salen. Y en cada pódcast, salta la intro o empieza por el primero"),
    Ico.Discover to tr("Descubre deslizando: suena el estribillo de una canción nueva detrás de otra y te quedas con las que te gusten. Está en Inicio"),
    Ico.Quiz to tr("Juega a «Adivina la canción» con tu música o con una de tus playlists, y reta a un amigo a superarte"),
    Ico.Chorus to tr("Solo los estribillos: repasa una playlist entera en unos minutos. Está en el menú de la playlist"),
    Ico.Speed to tr("Practicar una canción: más lenta o más rápida, repitiendo un trozo. Y recórtala para que suene siempre solo lo que quieres"),
    Ico.Bookmark to tr("Guarda tus momentos favoritos de una canción, y comparte un enlace que empiece justo en ese segundo"),
    Ico.Insights to tr("Tu historia con cada canción: cuántas veces, desde cuándo y tu mejor mes con ella. Y apunta una nota: dónde la oíste, a quién te recuerda…"),
    Ico.Lyrics to tr("La letra, a tu gusto: más grande o más pequeña, ajústala si va adelantada, lee cómo se pronuncia y ponla en el escritorio con Ctrl + D"),
    Ico.Search to tr("¿No te acuerdas del título? Escribe un trozo de la letra y encuentra tu canción"),
    Ico.LibraryMusic to tr("En el menú de cada canción: otras versiones, quién la hizo, su disco y descansar de ella un mes"),
    Ico.Group to tr("Blend llega al PC: mezcla tus gustos con los de un amigo y mirad cuánto coincidís"),
    Ico.Album to tr("Te avisamos cuando los artistas que sigues sacan algo nuevo"),
    Ico.Bedtime to tr("El temporizador también para a una hora o al acabar unas canciones, y puede suspender el PC. Y el aleatorio ya no repite artista ni lo que acabas de oír"),
    Ico.Delete to tr("¿Has borrado una playlist sin querer? Está un mes en «Eliminadas hace poco». Y si pones otra cosa, puedes volver a lo que sonaba por donde iba"),
    Ico.Backup to tr("Guarda una copia de tu biblioteca en un archivo. Vale también para el móvil"),
    Ico.Person to tr("Elige tu @usuario y tu nombre visible: así te ven en las Jam, las mezclas y las playlists que compartes. Está en Ajustes → Tu cuenta"),
    Ico.Lock to tr("Entra en tu cuenta con el correo o con tu @usuario. El correo no lo ve nadie"),
    Ico.Group to tr("Llega Amigos: encuéntralos por su @usuario, mándales canciones y playlists, e invítalos a una Jam. Y si queréis, veis lo que escucha cada uno"),
    Ico.Mic to tr("«Oye Melodía» te oye mucho mejor en el PC, también de lejos y con ruido. Y puedes pedirlo todo seguido: «Oye Melodía, siguiente canción»"),
    Ico.Mic to tr("Enséñale tu voz al asistente del PC: di su nombre cuatro veces en Ajustes → Asistente y te reconocerá mejor"),
    Ico.Insights to tr("«Tu resumen» toma los colores de tus portadas, los menús van en negro y la lista tiene más sitio cuando la ventana es estrecha"),
    Ico.Lock to tr("Política de privacidad al día: explica qué ven los demás de tu cuenta, qué se guarda de tus amigos y cuánto dura un @usuario que dejas"),
    Ico.Mic to tr("El asistente llega al PC: pulsa el micrófono (o Ctrl + Alt + J desde cualquier programa) y pide música hablando. Te entiende el propio Windows, sin internet. Se activa en Ajustes → Asistente"),
    Ico.Mic to tr("También puede empezar al decir «Oye Melodía», sin tocar nada y con música puesta. Actívalo en el mismo sitio"),
    Ico.Link to tr("Importa playlists y discos de Deezer y Apple Music: pega su enlace en el buscador, o en Tu biblioteca → +"),
    Ico.Autorenew to tr("Importa otra vez una lista y se le añade lo nuevo, sin hacer otra copia. También en su menú: «Traer lo nuevo de su enlace»"),
    Ico.PushPin to tr("Tus playlists, a tu gusto: fíjalas arriba, usa la portada de una de sus canciones y arrastra canciones y playlists con el ratón"),
    Ico.MusicNote to tr("Las canciones se enlazan sin hueco entre una y otra"),
    Ico.Lyrics to tr("Comparte un trozo de la letra como imagen. Y las canciones descargadas guardan también su letra, para verla sin conexión"),
    Ico.QueueMusic to tr("Si tocas otra lista teniendo canciones puestas en la cola, la app te deja recuperarlas"),
    Ico.Search to tr("Busca cualquier ajuste por su nombre, arriba en Ajustes"),
    Ico.LibraryMusic to tr("Desvincula tu cuenta de YouTube Music cuando quieras, en Ajustes. Lo que ya importaste se queda"),
    Ico.Lock to tr("Política de privacidad al día: explica cómo funciona el micrófono en el PC y qué datos salen de la app al importar listas de Deezer y Apple Music"),
    Ico.GridView to tr("Cada género y cada momento abre su propia página, con una lista hecha para eso. Están en Buscar → Explorar todo"),
    Ico.AutoAwesome to tr("Más canciones con el vídeo oficial de su portada en movimiento"),
    Ico.MusicNote to tr("Títulos más limpios: sin «Official Video» y sin repetir el artista"),
    Ico.CheckCircle to tr("Arreglado: las sesiones muy largas de SoundCloud ya no llenan la memoria, y si te equivocas de contraseña la app te lo dice"),
    Ico.Insights to tr("«Tu año» ahora suena: cada pantalla lleva su canción, por el estribillo. Y trae mucho más: adivina tu canción del año, tu racha, tu descubrimiento, tu artista de cada mes…"),
    Ico.Search to tr("SoundCloud en el buscador: remixes, maquetas y artistas que no están en otros sitios. Y si una canción falla, la app busca la misma en otro sitio para que siga sonando"),
    Ico.Mic to tr("Pódcasts: búscalos en Tu biblioteca → Pódcasts, sigue los tuyos y continúa cada episodio justo donde lo dejaste"),
    Ico.Download to tr("Te avisamos cuando sale un episodio de los pódcasts que sigues, y puedes descargarlos para oírlos sin conexión. Además van con tu cuenta: empiezas en el móvil y sigues en el PC por donde ibas"),
    Ico.Folder to tr("Carpetas para tus playlists: Gym, Coche, lo que quieras. En Tu biblioteca, pulsa + → Nueva carpeta, y con el botón derecho mueves cada playlist"),
    Ico.Block to tr("«No me interesa»: pide que no te recomendemos más una canción o a su artista. Está en las opciones de la canción y vale para todos tus aparatos"),
    Ico.Schedule to tr("Las descargas que llevas meses sin escuchar se pueden quitar solas. Tú eliges cada cuánto en Ajustes → Descargas y espacio"),
    Ico.Person to tr("Quien solo hace pódcasts tiene su propio perfil, con todos sus pódcasts y todos sus episodios. Y si un músico tiene pódcast, lo verás en el suyo"),
    Ico.AutoAwesome to tr("Las portadas se mueven en el reproductor: la animación oficial del disco o, si no tiene, el dibujo cobra vida. Se cambia en Ajustes → Apariencia"),
    Ico.Lock to tr("Política de privacidad al día: los pódcasts que sigues, tus carpetas y lo que no te interesa se guardan ahora con tu cuenta"),
    Ico.Settings to tr("Ajustes nuevos: por apartados y más fáciles de encontrar"),
    Ico.QueueMusic to tr("La cola, a tu gusto: repite la cola entera o solo esta canción, guárdala en una playlist o vacíala. Y en aleatorio suenan todas, en el orden que ves"),
    Ico.CheckCircle to tr("Elige varias canciones de una lista y añádelas a la cola, a una playlist o a Descargas de una vez. Con Ctrl o Mayús y clic, o con clic derecho → Elegir varias"),
    Ico.CloudOff to tr("Si te quedas sin conexión, la música espera y sigue sola al volver. Y si tienes canciones descargadas, suenan mientras tanto"),
    Ico.Keyboard to tr("Más atajos de teclado: pulsa F1 para verlos. Y la rueda del ratón sobre el volumen lo sube y lo baja"),
    Ico.SwapVert to tr("Cada lista recuerda el orden que le pones, y al buscar en ella ya no hace falta poner las tildes"),
    Ico.CheckCircle to tr("Limpiar la biblioteca: encuentra las canciones repetidas y cambia las que ya no suenan por otra versión. Ajustes → Biblioteca"),
    Ico.Delete to tr("Si quitas una canción de una playlist sin querer, pulsa Deshacer. Y en Ajustes puedes borrar la biblioteca entera"),
    Ico.Group to tr("Carga una playlist tuya en el Jam: entra de fondo, y lo que alguien añada o vote suena antes. Y ahora el Jam también está en el iPhone"),
    Ico.Insights to tr("«Tu resumen» y «Tu año» estrenan diseño, y puedes volver a ver los años anteriores"),
    Ico.LibraryMusic to tr("Arreglado: importar tus playlists de YouTube Music. Además, tu sesión se guarda cifrada en el aparato para no tener que entrar cada vez"),
    Ico.Group to tr("Jam: una cola entre todos. Crea uno en Biblioteca → Jam, tus amigos entran con el QR, el código o el enlace, añaden canciones y votan cuál suena después"),
    Ico.LibraryMusic to tr("Trae tus playlists y tus Me gusta de YouTube Music con tu cuenta de Google. Ajustes → YouTube Music"),
    Ico.PhoneAndroid to tr("Chromecast: manda la música a la tele o al altavoz desde el botón de aparatos del reproductor"),
    Ico.AutoAwesome to tr("Diez mixes diarios según tus gustos. Con «Mixes sin conexión», en Ajustes, los 5 primeros se bajan solos cada día con Wi-Fi"),
    Ico.Search to tr("Al poner una canción desde la búsqueda, lo que sigue es su radio: el mismo artista y otros del estilo"),
    Ico.Person to tr("AgommMusic en inglés: se pone sola en el idioma de tu aparato, y puedes cambiarlo en Ajustes"),
    Ico.Link to tr("Los enlaces y las imágenes que compartes llevan ahora la portada de la playlist y el logo de AgommMusic"),
    Ico.Lock to tr("Si la app falla, nos llega un aviso anónimo para arreglarlo. Lo contamos en la política de privacidad, que hemos puesto al día"),
    Ico.Lyrics to tr("Las letras van mucho más a la par de la voz: la app escucha la canción, elige la letra que mejor encaja y la cuadra, también si el vídeo trae una intro"),
    Ico.MusicNote to tr("La letra se mueve suave, sin tirones"),
    Ico.AutoAwesome to tr("Iconos nuevos en toda la app: más limpios, finos y redondeados"),
    Ico.OndemandVideo to tr("Arreglado: a veces salían franjas verdes a los lados del videoclip"),
    Ico.Person to tr("Arreglado: pulsar el nombre de un artista lleva siempre a su perfil, también desde la barra de abajo, la cola y la búsqueda"),
    Ico.Lyrics to tr("Letra nueva: más grande, con cada palabra encendiéndose justo cuando se canta, también con el videoclip puesto"),
    Ico.MusicNote to tr("La canción ampliada estrena diseño: portada grande y la letra al lado"),
    Ico.AutoAwesome to tr("Las sugerencias aciertan mucho más: tienen en cuenta a qué hora escuchas cada cosa, lo que repites, lo que saltas y lo que has dejado de poner"),
    Ico.Bedtime to tr("«Para esta tarde», «Para esta noche»…: una lista en Inicio con lo que sueles poner a esa hora y canciones nuevas del estilo"),
    Ico.OndemandVideo to tr("Videoclips en Windows con mejor calidad, sin el borde feo y sin quedarse colgados"),
    Ico.OndemandVideo to tr("Los videoclips cargan casi al momento y aparecen en más canciones. Si el videoclip dura distinto que la canción, al pulsar «Vídeo» suena con su propio audio"),
    Ico.Insights to tr("AgommMusic gasta mucho menos procesador en Windows, sobre todo en pausa"),
    Ico.CheckCircle to tr("Menos canciones «no disponibles»: si YouTube corta el audio, la app lo intenta por otro camino"),
    Ico.LibraryMusic to tr("Spotify en Ajustes: vincula tu cuenta, importa cuando quieras o desvincúlala"),
    Ico.CheckCircle to tr("Arreglado: las actualizaciones a veces se repetían una y otra vez"),
    Ico.Autorenew to tr("El modo vídeo empieza en un par de segundos y el de la siguiente canción ya está preparado"),
    Ico.Lyrics to tr("Las letras salen mucho antes y se guardan; si no hay letra sincronizada, se muestra la de YouTube Music"),
    Ico.Insights to tr("AgommMusic usa la mitad de memoria en Windows"),
    Ico.PictureInPictureAlt to tr("El reproductor flotante ya no lleva la barra de Windows: tiene sus propios botones y se mueve arrastrándolo"),
    Ico.Person to tr("Si una canción tiene varios artistas, pulsa el nombre de cualquiera para ir a su perfil"),
    Ico.LibraryMusic to tr("Importa desde tu cuenta de Spotify: entra con tu cuenta y elige qué traer: tus Me gusta y todas tus listas, también las privadas. Botón + → Importar de Spotify / YouTube"),
    Ico.Favorite to tr("Tus Me gusta de Spotify pueden ir directos a tus Me gusta de AgommMusic, sin repetir las que ya tienes"),
    Ico.Mic to tr("Letras en modo karaoke: la línea se ilumina palabra a palabra mientras suena"),
    Ico.OndemandVideo to tr("Modo vídeo: en la pantalla completa del reproductor, pulsa el botón de vídeo y ves el videoclip de la canción sin que se corte la música"),
    Ico.AutoAwesome to tr("Aleatorio inteligente: pulsa aleatorio dos veces y se mezclan en la cola canciones recomendadas parecidas (salen con un destello)"),
    Ico.Favorite to tr("Dar me gusta tiene animación: el corazón salta y suelta un anillo de puntitos, como en el móvil"),
    Ico.Wifi to tr("Nueva web: music.gomezcloud.es, para descargar AgommMusic en Android, Windows y iPhone"),
    Ico.Gavel to tr("AgommMusic es software libre (GPLv3). En Ajustes tienes la privacidad, las condiciones de uso y las licencias"),
    Ico.Delete to tr("Puedes borrar tu cuenta también desde la web: music.gomezcloud.es/ayuda/borrar-cuenta"),
    Ico.ContentPaste to tr("Importar de Spotify: además del enlace (listas enteras, sin límite), ahora puedes importar el archivo .csv que descargas en exportify.app"),
    Ico.Link to tr("Comparte tus playlists con un enlace: quien lo abra la ve en AgommMusic (o en una web si no tiene la app) y puede guardarla. Botón de compartir en la cabecera de la playlist"),
    Ico.GroupAdd to tr("Playlists colaborativas: con «Invitar a colaborar», tus amigos pueden añadir y quitar canciones; lo que cambia uno lo veis todos en segundos"),
    Ico.LibraryAdd to tr("Mete una playlist entera en otra: iconos «Añadir a otra playlist» y «Añadir canciones de otra playlist» en la cabecera"),
    Ico.Album to tr("Llega «Tu 2026»: tu artista y tu canción del año, tus minutos, tu mes más musical y más. Entra en Tu resumen"),
    Ico.SwapVert to tr("El scroll ahora es suave: la rueda desliza con inercia y las filas aparecen con una animación"),
    Ico.VolumeUp to tr("Igualar volumen: todas las canciones suenan parecido, sin saltos de una a otra (Ajustes)"),
    Ico.MusicNote to tr("Tus mixes de «Hecho para ti» cambian cada día: otras canciones de tus artistas y nuevas recomendaciones, sin repetir lo de ayer"),
    Ico.Insights to tr("«Tu resumen» ya no cuenta dos veces las escuchas que llegan del móvil y de tu cuenta"),
    Ico.Person to tr("Ahora entras con tu cuenta: tus playlists, me gusta, artistas y estadísticas son los mismos en el PC, el móvil y el iPhone"),
    Ico.PhoneAndroid to tr("El móvil y el iPhone se vinculan solos con el PC al entrar con tu cuenta: ya no hace falta escanear el QR"),
    Ico.Autorenew to tr("Tu biblioteca se sincroniza sola una vez al día, y cuando quieras desde Ajustes → Tu cuenta → «Sincronizar ahora»"),
    Ico.SystemUpdate to tr("Cada vez que abres la app te avisa si hay versión nueva: pulsas «Actualizar» y se pone sola (si la app está en segundo plano, sale un aviso junto al reloj)"),
    Ico.PictureInPictureAlt to tr("En el Administrador de tareas ahora sale «AgommMusic» con su icono, en vez de Java"),
    Ico.Wifi to tr("AgommMusic tiene dirección propia: las actualizaciones llegan ahora desde music.gomezcloud.es"),
    Ico.FolderOpen to tr("Elige dónde guardar las descargas: Ajustes → Carpeta de descargas (las que ya tenías se mueven solas)"),
    Ico.Autorenew to tr("Se actualiza sola: descarga la versión nueva y la pone al volver a abrir"),
    Ico.Folder to tr("Las descargas están en Música\\AgommMusic con el nombre de la canción, y puedes abrir la carpeta desde la app"),
    Ico.Insights to tr("Tu resumen cuenta lo que escuchas en el PC y en el móvil"),
    Ico.Search to tr("Busca dentro de tu biblioteca (también por las canciones de cada playlist), flechas en las estanterías y barras de desplazamiento"),
    Ico.AutoAwesome to tr("Aspecto nuevo: la letra del móvil, luz del color de la portada, paneles redondeados y más sitio para la música"),
    Ico.Lock to tr("Vincular es más seguro: código de un solo uso y claves protegidas"),
    Ico.PictureInPictureAlt to tr("Nueva barra de la ventana integrada en la app, con inicio y buscador arriba como en Spotify"),
    Ico.PlayArrow to tr("Los mismos botones que en el móvil: play redondo animado, rebote al pulsar y el aleatorio del móvil"),
    Ico.Cloud to tr("El móvil se conecta también fuera de casa, sin instalar nada, y ahora todo va cifrado (también en casa)"),
    Ico.Tune to tr("Pantalla completa con visualizador, letra, cola y artista (pulsa la portada o Ctrl+F)"),
    Ico.Keyboard to tr("Ctrl+K para ir rápido a cualquier playlist, canción o artista · F1 para ver todos los atajos"),
    Ico.MusicNote to tr("Las teclas multimedia del teclado funcionan aunque la ventana no esté delante"),
    Ico.PhoneAndroid to tr("Desde el móvil: mando del PC, «Escuchar en el PC» en el mismo segundo y temporizador"),
    Ico.SwapVert to tr("Ordena tus playlists y la cola arrastrando (se aplica también en el móvil)"),
    Ico.Palette to tr("Elige el color de la app y pliega la barra lateral para tener más espacio"),
    Ico.Search to tr("Búsqueda con artistas, álbumes, sugerencias y portadas en «Explorar todo»"),
    Ico.Download to tr("Importa de Spotify o YouTube, descarga para escuchar sin conexión y comparte")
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
        containerColor = MenuColor,
        title = { Text(tr("Novedades de AgommMusic"), color = TextMain, fontWeight = FontWeight.Black, fontSize = 24.sp) },
        text = {
            Column(Modifier.width(560.dp).heightIn(max = 480.dp).smoothVerticalScroll(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                var all by remember { mutableStateOf(false) }
                (if (all) news else news.take(FRESH)).forEach { (icon, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(Green.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                            androidx.compose.material3.Icon(icon, null, tint = Green, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(text, color = TextMain, fontSize = 15.sp)
                    }
                }
                if (!all) TextButton(onClick = { all = true }) { Text(tr("Ver las de versiones anteriores"), color = Green, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(tr("¡A escuchar!"), color = Green, fontWeight = FontWeight.Bold) } }
    )
}

/** «Novedades» está abierto (el aviso de versión nueva espera a que se cierre). */
internal var whatsNewOpen by mutableStateOf(false)

/** Aviso de versión nueva: sale al abrir la app (o cuando se encuentra) y con «Actualizar» se pone sola. */
@Composable
fun UpdateDialog() {
    val up = com.agomm.music.Updater
    val name = up.available ?: return
    if (up.dismissed || !up.canInstall || whatsNewOpen || com.agomm.music.Names.open || Nav.showSpotifyAccount || Nav.showYtAccount) return
    val p = up.progress
    AlertDialog(
        onDismissRequest = { if (!up.installing) up.dismissed = true },
        containerColor = MenuColor,
        title = { Text(tr("AgommMusic {0} ya está aquí", name), color = TextMain, fontWeight = FontWeight.Black, fontSize = 22.sp) },
        text = {
            Column(Modifier.width(480.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(up.notes.ifBlank { tr("Mejoras y arreglos.") }, color = TextMain, fontSize = 15.sp)
                when {
                    up.installing && up.ready != null -> Text(tr("Reiniciando para ponerla…"), color = Green, fontSize = 14.sp)
                    up.installing -> {
                        Text(tr("Descargando… ") + ((p ?: 0f) * 100).toInt() + " %", color = Green, fontSize = 14.sp)
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { p ?: 0f }, modifier = Modifier.width(480.dp), color = Green, trackColor = TextMain.copy(alpha = 0.12f)
                        )
                    }
                    else -> Text(tr("La app se cerrará un momento y se volverá a abrir. No se pierde nada."), color = TextSub, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { up.updateNow() }, enabled = !up.installing) {
                Text(if (up.installing) tr("Actualizando…") else tr("Actualizar"), color = Green, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            if (!up.installing) TextButton(onClick = { up.dismissed = true }) { Text(tr("Luego"), color = TextMain) }
        }
    )
}

@Suppress("unused") private val keepPadding = Modifier.padding(0.dp)
