package com.example.mussicbrave.ui

import com.example.mussicbrave.tr
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.mussicbrave.playback.Assistant
import com.example.mussicbrave.ui.components.Ico
import com.example.mussicbrave.ui.theme.SpotifyGreen
import com.example.mussicbrave.ui.theme.SpotifyTextSecondary

/** "Novedades": se enseña sola una vez después de cada actualización y se puede volver a ver en Ajustes. */
object WhatsNew {
    const val VERSION = 40
    /** Cuántas de [items], desde la primera, son de esta versión. Las demás salen al pedirlas. */
    const val FRESH = 7

    /** Para volver a verlas desde Ajustes. */
    var reopen by androidx.compose.runtime.mutableStateOf(false)

    val items: List<Pair<androidx.compose.ui.graphics.vector.ImageVector, String>> get() = listOf(
        Ico.Album to tr("Busca un álbum por su nombre y guárdalo entero en Tu biblioteca con el corazón de su página, o di «guarda este álbum». Los tienes en todos tus aparatos y en el coche"),
        Ico.AutoAwesome to tr("Playlists inteligentes: elige las reglas y se llenan solas. Lo que más pones este mes, lo que tienes olvidado, o justo una hora de música para salir a correr. Tu biblioteca → +"),
        Ico.Radio to tr("En Android Auto: la radio por temas y tus emisoras a mano, tus álbumes, y el asistente enseña su burbuja en la pantalla del coche mientras te escucha"),
        Ico.MusicNote to tr("Escucha en la app la música que ya tienes en el móvil, como los MP3. Está en Ajustes → Trae tu música"),
        Ico.Insights to tr("Trae tu historial de Spotify: pídeles tus datos, elige el archivo y «Tu resumen» cuenta también esos años"),
        Ico.List to tr("Al volver atrás, cada lista sigue por donde la dejaste. Y puedes hacer una copia de una playlist desde su menú"),
        Ico.CheckCircle to tr("Arreglado: los logos de las emisoras ya no salen cortados en la notificación, y los álbumes enseñan su portada de verdad"),
        Ico.Radio to tr("Radio en directo: miles de emisoras. Si dicen qué canción suena, guárdala con un toque. También en el coche, por voz y como despertador"),
        Ico.List to tr("Capítulos en los pódcasts y las sesiones largas: mira de qué va cada parte y salta a la que quieras"),
        Ico.Home to tr("Inicio, a tu gusto: tus emisoras y los episodios a medias, y elige qué filas salen. Y en cada pódcast, salta la intro o empieza por el primero"),
        Ico.Discover to tr("Descubre deslizando: suena el estribillo de una canción nueva detrás de otra y te quedas con las que te gusten. Está en Inicio"),
        Ico.Quiz to tr("Juega a «Adivina la canción» con tu música o con una de tus playlists, y reta a un amigo a superarte"),
        Ico.Chorus to tr("Solo los estribillos: repasa una playlist entera en unos minutos. Está en el menú de la playlist"),
        Ico.Speed to tr("Practicar una canción: más lenta o más rápida, repitiendo un trozo, con la voz bajada o en otro tono para cantarla tú. Y recórtala para que suene siempre solo lo que quieres"),
        Ico.Bookmark to tr("Guarda tus momentos favoritos de una canción, y comparte un enlace que empiece justo en ese segundo"),
        Ico.Insights to tr("Tu historia con cada canción: cuántas veces, desde cuándo y tu mejor mes con ella. Y apunta una nota: dónde la oíste, a quién te recuerda…"),
        Ico.Lyrics to tr("La letra, a tu gusto: más grande o más pequeña, ajústala si va adelantada, lee cómo se pronuncia y tenla flotando fuera de la app o en la notificación"),
        Ico.Search to tr("¿No te acuerdas del título? Escribe un trozo de la letra y encuentra tu canción"),
        Ico.LibraryMusic to tr("En el menú de cada canción: otras versiones, quién la hizo, su disco y descansar de ella un mes"),
        Ico.PhoneAndroid to tr("Pon el estribillo de una canción, o el trozo que tú elijas, de tono de llamada"),
        Ico.Headphones to tr("Con un solo auricular, activa el sonido en mono. Y si se desconectan los cascos o el coche, la música puede seguir sola al volver"),
        Ico.Bedtime to tr("El temporizador también para a una hora o al acabar unas canciones, y el aleatorio ya no repite artista ni lo que acabas de oír"),
        Ico.Delete to tr("¿Has borrado una playlist sin querer? Está un mes en «Eliminadas hace poco». Y si pones otra cosa, puedes volver a lo que sonaba por donde iba"),
        Ico.Person to tr("Elige tu @usuario y tu nombre visible: así te ven en las Jam, las mezclas y las playlists que compartes. Está en Ajustes → Tu cuenta"),
        Ico.Lock to tr("Entra en tu cuenta con el correo o con tu @usuario. El correo no lo ve nadie"),
        Ico.Group to tr("Llega Amigos: encuéntralos por su @usuario, mándales canciones y playlists, e invítalos a una Jam. Y si queréis, veis lo que escucha cada uno"),
        Ico.Insights to tr("«Tu resumen» se llena de color con tus portadas. Toca a un artista para ir a su página"),
        Ico.CheckCircle to tr("Menús y Ajustes en negro, el menú de las playlists como el de las canciones y los temas de pódcasts a todo color"),
        Ico.Lock to tr("Política de privacidad al día: explica qué ven los demás de tu cuenta, qué se guarda de tus amigos y cuánto dura un @usuario que dejas"),
        Ico.Mic to tr("El asistente puede escuchar solo con Android Auto conectado: el resto del tiempo ni usa el micrófono ni gasta batería. Ajustes → Asistente por voz"),
        Ico.Link to tr("Importa playlists y discos de Deezer y Apple Music: copia su enlace y pégalo en el buscador, o en Tu biblioteca → +"),
        Ico.Autorenew to tr("Importa otra vez una lista y se le añade lo nuevo, sin hacer otra copia. También en su menú: «Traer lo nuevo de su enlace»"),
        Ico.PushPin to tr("Tus playlists, a tu gusto: fíjalas arriba, usa la portada de una de sus canciones y haz que lo que añadas se descargue solo"),
        Ico.Lyrics to tr("Comparte un trozo de la letra como imagen. Y las canciones descargadas guardan también su letra, para verla sin conexión"),
        Ico.QueueMusic to tr("Si tocas otra lista teniendo canciones puestas en la cola, la app te deja recuperarlas"),
        Ico.Tune to tr("Elige otra calidad para cuando usas datos móviles, y busca cualquier ajuste por su nombre arriba en Ajustes"),
        Ico.LibraryMusic to tr("Desvincula tu cuenta de YouTube Music cuando quieras, en Ajustes. Lo que ya importaste se queda"),
        Ico.CheckCircle to tr("La app se ve mejor en tablets y con la letra del móvil muy grande"),
        Ico.Lock to tr("Política de privacidad al día: explica qué datos salen de la app al importar listas de Deezer y Apple Music"),
        Ico.Mic to tr("El asistente entiende muchas más formas de pedir las cosas, te oye mejor con música puesta y te contesta. Pídele «música para entrenar», «algo parecido a Estopa» o «la música de Titanic»"),
        Ico.Widgets to tr("Al llamarlo sale una burbuja abajo y, si le das permiso, también encima de otras apps. Para hablarle sin decir su nombre tienes un botón en Inicio, en Buscar y en los ajustes rápidos del móvil"),
        Ico.Album to tr("Android Auto renovado: portadas, secciones, pódcasts, un buscador mejor y un botón para hablarle al asistente"),
        Ico.PlayArrow to tr("Las canciones empiezan antes, y un pódcast a medias tarda mucho menos en seguir por donde ibas"),
        Ico.Download to tr("Arreglado: algunas descargas se quedaban en el primer minuto. Las que estaban mal se reparan solas al abrir la app con Wi-Fi"),
        Ico.CheckCircle to tr("La app trabaja mucho menos con la pantalla encendida, para gastar menos batería"),
        Ico.AutoAwesome to tr("Más canciones con el vídeo oficial de su portada en movimiento, y a pantalla completa el dibujo se ve más entero"),
        Ico.PictureInPictureAlt to tr("Con la pantalla partida o el móvil tumbado, el reproductor se ve entero y se lee bien"),
        Ico.MusicNote to tr("Títulos más limpios: sin «Official Video» y sin repetir el artista"),
        Ico.Lock to tr("Política de privacidad al día: cuando llamas al asistente, la app pasa lo que dices al reconocimiento de voz de tu móvil. No guarda el sonido ni lo manda a ningún otro sitio"),
        Ico.Insights to tr("«Tu año» ahora suena: cada pantalla lleva su canción, por el estribillo. Y trae mucho más: adivina tu canción del año, tu racha, tu descubrimiento, tu artista de cada mes…"),
        Ico.Mic to tr("Con Gemini también: di «Abre AgommMusic» y la app te escucha para que pidas una canción, un artista o una playlist. Se cambia en Ajustes → Asistente por voz"),
        Ico.Search to tr("SoundCloud en el buscador: remixes, maquetas y artistas que no están en otros sitios. Y si una canción falla, la app busca la misma en otro sitio para que siga sonando"),
        Ico.Mic to tr("Pódcasts: búscalos en Buscar → Pódcasts, sigue los tuyos y continúa cada episodio justo donde lo dejaste, con velocidad y saltos de 15 y 30 segundos"),
        Ico.Download to tr("Te avisamos cuando sale un episodio de los pódcasts que sigues, y puedes descargarlos para oírlos sin conexión. Además van con tu cuenta: empiezas en el móvil y sigues en el PC por donde ibas"),
        Ico.Folder to tr("Carpetas para tus playlists: Gym, Coche, lo que quieras. En Tu biblioteca, pulsa + y elige Carpeta"),
        Ico.MoreHoriz to tr("Las opciones de cada canción estrenan diseño, con lo que más usas arriba. Y en tus playlists, desliza una canción hacia la izquierda para quitarla"),
        Ico.Block to tr("«No me interesa»: pide que no te recomendemos más una canción o a su artista. Está en las opciones de la canción y vale para todos tus aparatos"),
        Ico.Schedule to tr("Las descargas que llevas meses sin escuchar se pueden quitar solas. Tú eliges cada cuánto en Ajustes → Descargas y espacio"),
        Ico.Person to tr("Quien solo hace pódcasts tiene su propio perfil, con todos sus pódcasts y todos sus episodios. Y si un músico tiene pódcast, lo verás en el suyo"),
        Ico.AutoAwesome to tr("Elige cómo se mueve la portada: Canvas, a pantalla completa, animación o quieta. Ajustes → Apariencia"),
        Ico.Lock to tr("Política de privacidad al día: los pódcasts que sigues, tus carpetas y lo que no te interesa se guardan ahora con tu cuenta"),
        Ico.Settings to tr("Ajustes nuevos: por apartados y más fáciles de encontrar"),
        Ico.QueueMusic to tr("La cola, a tu gusto: repite la cola entera o solo esta canción, guárdala en una playlist o vacíala. Y en aleatorio suenan todas, en el orden que ves"),
        Ico.CheckCircle to tr("Elige varias canciones de una lista y añádelas a la cola, a una playlist o a Descargas de una vez. En los tres puntos → Elegir varias"),
        Ico.CloudOff to tr("Si te quedas sin conexión, la música espera y sigue sola al volver. Y si tienes canciones descargadas, suenan mientras tanto"),
        Ico.Search to tr("Buscar enseña también lo que ya tienes en tu biblioteca, aunque no haya conexión"),
        Ico.SwapVert to tr("Cada lista recuerda el orden que le pones, y al buscar en ella ya no hace falta poner las tildes"),
        Ico.CheckCircle to tr("Limpiar la biblioteca: encuentra las canciones repetidas y cambia las que ya no suenan por otra versión. Ajustes → Biblioteca y copia"),
        Ico.Equalizer to tr("Un ecualizador para cada aparato: tus cascos, el coche y el altavoz recuerdan cada uno el suyo"),
        Ico.PlayArrow to tr("Mantén pulsado el icono de la app para ir directo a Tus me gusta, buscar, Jam o alarmas. Y hay un botón para los ajustes rápidos"),
        Ico.MusicNote to tr("Saltar silencios: quita el silencio del principio y del final de las canciones. Ajustes → Reproducción y sonido"),
        Ico.Delete to tr("Si quitas una canción de una playlist sin querer, pulsa Deshacer. Y en Ajustes puedes borrar la biblioteca entera"),
        Ico.AutoAwesome to tr("Las portadas se mueven: en el reproductor, el dibujo de cada canción cobra vida. Y si el disco tiene animación oficial, sale esa. Se quita en Ajustes → Apariencia"),
        Ico.Group to tr("Arreglado: la app ya no se cierra al abrir un Blend con muchas canciones"),
        Ico.Group to tr("Carga una playlist tuya en el Jam: entra de fondo, y lo que alguien añada o vote suena antes. Y ahora el Jam también está en el iPhone"),
        Ico.Insights to tr("«Tu resumen» y «Tu año» estrenan diseño, y puedes volver a ver los años anteriores"),
        Ico.LibraryMusic to tr("Arreglado: importar tus playlists de YouTube Music. Además, tu sesión se guarda cifrada en el aparato para no tener que entrar cada vez"),
        Ico.Group to tr("Jam: una cola entre todos. Crea uno en Inicio → Jam, tus amigos entran con el QR, el código o el enlace, añaden canciones y votan cuál suena después"),
        Ico.LibraryMusic to tr("Trae tus playlists y tus Me gusta de YouTube Music con tu cuenta de Google. Ajustes → Importar desde YouTube Music"),
        Ico.Computer to tr("Chromecast: manda la música a la tele o al altavoz desde el botón de aparatos del reproductor"),
        Ico.AutoAwesome to tr("Diez mixes diarios según tus gustos. Con «Mixes sin conexión», en Ajustes, los 5 primeros se bajan solos cada día con Wi-Fi"),
        Ico.Search to tr("Al poner una canción desde la búsqueda, lo que sigue es su radio: el mismo artista y otros del estilo"),
        Ico.Person to tr("AgommMusic en inglés: se pone sola en el idioma de tu aparato, y puedes cambiarlo en Ajustes"),
        Ico.Shuffle to tr("Blend estrena diseño, con las portadas de la mezcla, y ahora se invita también con un QR"),
        Ico.Share to tr("Los enlaces y las imágenes que compartes llevan ahora la portada de la playlist y el logo de AgommMusic"),
        Ico.Delete to tr("Antes de borrar una playlist, la app te pregunta"),
        Ico.Lock to tr("Si la app falla, nos llega un aviso anónimo para arreglarlo. Lo contamos en la política de privacidad, que hemos puesto al día"),
        Ico.Mic to tr("Pantalla para los de atrás: portada, letra, videoclip y cola a lo grande en un móvil o tablet, para ir cantando. Ajustes → Pantalla para los de atrás"),
        Ico.QueueMusic to tr("La cola en Android Auto: en Para ti → Cola, toca una canción para ponerla la siguiente, dejarla para el final o quitarla. Y las portadas se ven más nítidas"),
        Ico.MusicNote to tr("Guía nueva para activar AgommMusic en Android Auto: Ajustes → AgommMusic en el coche"),
        Ico.Lyrics to tr("Las letras van mucho más a la par de la voz: la app escucha la canción, elige la letra que mejor encaja y la cuadra, también si el vídeo trae una intro"),
        Ico.MusicNote to tr("La letra se mueve suave, sin tirones"),
        Ico.AutoAwesome to tr("Iconos nuevos en toda la app: más limpios, finos y redondeados"),
        Ico.OndemandVideo to tr("Arreglado: a veces salían franjas verdes a los lados del videoclip"),
        Ico.Lyrics to tr("Letra nueva: más grande, con cada palabra encendiéndose justo cuando se canta, también con el videoclip puesto"),
        Ico.MusicNote to tr("La canción ampliada estrena diseño: portada grande y la letra a un toque"),
        Ico.AutoAwesome to tr("Las sugerencias aciertan mucho más: tienen en cuenta a qué hora escuchas cada cosa, lo que repites, lo que saltas y lo que has dejado de poner"),
        Ico.Bedtime to tr("«Para esta tarde», «Para esta noche»…: una lista en Inicio con lo que sueles poner a esa hora y canciones nuevas del estilo"),
        Ico.Shuffle to tr("Arreglado: con el aleatorio puesto, la música se paraba al acabar la cola"),
        Ico.OndemandVideo to tr("Los videoclips cargan casi al momento y aparecen en más canciones. Si el videoclip dura distinto que la canción, al pulsar «Vídeo» suena con su propio audio"),
        Ico.CheckCircle to tr("Menos canciones «no disponibles»: si YouTube corta el audio, la app lo intenta por otro camino"),
        Ico.LibraryMusic to tr("Spotify en Ajustes: vincula tu cuenta, importa cuando quieras o desvincúlala"),
        Ico.Autorenew to tr("El modo vídeo empieza antes y el de la siguiente canción ya está preparado"),
        Ico.Lyrics to tr("Las letras salen mucho antes y se guardan en el móvil; si no hay letra sincronizada, se muestra la de YouTube Music"),
        Ico.Person to tr("Si una canción tiene varios artistas, toca el nombre de cualquiera para ir a su perfil"),
        Ico.LibraryMusic to tr("Importa desde tu cuenta de Spotify: entra con tu cuenta y elige qué traer: tus Me gusta y todas tus listas, también las privadas. Biblioteca → + → Importar playlist"),
        Ico.Favorite to tr("Tus Me gusta de Spotify pueden ir directos a tus Me gusta de AgommMusic, sin repetir las que ya tienes"),
        Ico.Mic to tr("Letras en modo karaoke: la línea se ilumina palabra a palabra mientras suena"),

        Ico.Wifi to tr("Nueva web: music.gomezcloud.es, para descargar AgommMusic en Android, Windows y iPhone"),
        Ico.Gavel to tr("AgommMusic es software libre (GPLv3). En Ajustes → Acerca de tienes la privacidad, las condiciones de uso y las licencias"),
        Ico.Delete to tr("Puedes borrar tu cuenta también desde la web, sin la app: music.gomezcloud.es/ayuda/borrar-cuenta"),
        Ico.ContentPaste to tr("Importar de Spotify: además del enlace (listas enteras, sin límite), ahora puedes importar el archivo .csv que descargas en exportify.app"),

        Ico.OndemandVideo to tr("Modo vídeo: toca el botón de arriba del reproductor y ves el videoclip de la canción sin que se corte la música"),
        Ico.MusicNote to tr("Blend: invita a un amigo y tendréis una playlist con los gustos de los dos que cambia cada día, con vuestro % de coincidencia. Inicio → Blend"),
        Ico.SystemUpdate to tr("Estrenos: cuando un artista que sigues saca un disco o un sencillo, te avisa y lo pone en tu playlist «Estrenos de tus artistas»"),
        Ico.Search to tr("Al poner una canción desde la búsqueda, después siguen canciones del mismo artista y estilo"),

        Ico.AutoAwesome to tr("Nuevo diseño, igual que el del PC: fondo negro que toma el color de la canción, el contenido en un panel redondeado y el reproductor en su propia barra"),
        Ico.Palette to tr("Elige el color de la app: verde, morado, azul, rosa, naranja o rojo. Ajustes → Apariencia"),
        Ico.MusicNote to tr("Listas más claras: canciones numeradas, portadas redondeadas, el corazón a la derecha y el botón de reproducir delante, como en el PC"),
        Ico.Search to tr("Buscar, Biblioteca y las páginas de artista estrenan el aspecto del PC, con tus búsquedas recientes en un toque"),

        Ico.Link to tr("Comparte tus playlists con un enlace: quien lo toque la abre en AgommMusic (o en una web si no tiene la app) y puede guardarla. Opciones de la playlist → Compartir"),
        Ico.GroupAdd to tr("Playlists colaborativas: con «Invitar a colaborar», tus amigos pueden añadir y quitar canciones; lo que cambia uno lo veis todos en segundos"),
        Ico.LibraryAdd to tr("Mete una playlist entera en otra: Opciones de la playlist → «Añadir canciones de otra playlist» o «Añadir a otra playlist»"),

        Ico.Album to tr("Llega «Tu 2026»: tu artista y tu canción del año, tus minutos, tu mes más musical y si eres de noches o de mañanas. Entra en Tu resumen"),
        Ico.Share to tr("Comparte tu año con una tarjeta para tus historias y escucha «Tus canciones de 2026»"),

        Ico.MusicNote to tr("Tus mixes de «Hecho para ti» cambian cada día: otras canciones de tus artistas y nuevas recomendaciones, sin repetir lo de ayer"),
        Ico.Insights to tr("«Tu resumen» ya no cuenta dos veces las escuchas que llegan del PC y de tu cuenta"),

        Ico.Person to tr("Ahora entras con tu cuenta: tus playlists, me gusta, artistas y estadísticas son los mismos en el móvil, el PC y el iPhone"),
        Ico.PhoneAndroid to tr("Se vincula solo con tu PC al entrar con tu cuenta: ya no hace falta escanear el QR"),
        Ico.Autorenew to tr("Tu biblioteca se sincroniza sola una vez al día, y cuando quieras desde Ajustes → Tu cuenta → «Sincronizar ahora»"),
        Ico.Alarm to tr("Cada vez que abres la app comprueba si hay versión nueva y te avisa"),

        Ico.SystemUpdate to tr("Al abrir la app te avisa si hay versión nueva: pulsas «Actualizar» y se baja e instala sola. Si la app está cerrada, te llega una notificación"),
        Ico.DownloadForOffline to tr("Las descargas siguen solas: si cierras la app o reinicias el móvil a mitad de una playlist, se reanudan en segundo plano, con aviso del progreso"),
        Ico.Repeat to tr("Si alguna canción no se puede descargar, te avisa y puedes reintentarla desde la notificación"),
        Ico.Storage to tr("Las descargas ya no ocupan el doble: cada canción es un solo archivo en Música/AgommMusic, que es el mismo que suena"),
        Ico.Autorenew to tr("La app se actualiza sola: descarga la versión nueva y te avisa"),
        Ico.Folder to tr("Las descargas quedan en Música/AgommMusic con el nombre de la canción (ábrela desde Descargas o Ajustes)"),
        Ico.Insights to tr("Tu resumen cuenta lo que escuchas en el móvil y en el PC, igual en los dos"),
        Ico.Autorenew to tr("Lo que cambias en el PC llega al móvil al momento, también fuera de casa (con la app abierta o con música sonando)"),
        Ico.Wifi to tr("En el mando del PC, fuera de casa, ves de cuándo son los datos y puedes refrescarlos"),
        Ico.Computer to tr("AgommMusic para Windows: se vincula solo con tu cuenta (o con su QR en Ajustes → Ordenador)"),
        Ico.Cloud to tr("Funciona también fuera de casa, con datos, sin instalar nada más"),
        Ico.Lock to tr("Vincular es más seguro: el código del PC es de un solo uso y la clave se guarda protegida en cada aparato"),
        Ico.Tune to tr("Mando del PC: mira qué suena en el PC, cámbialo, sube el volumen o pon el temporizador"),
        Ico.SendToPc to tr("Toca el ordenador en el reproductor para seguir escuchando en el PC en el mismo segundo (y al revés desde el PC)"),
        Ico.Autorenew to tr("Tus playlists, me gusta y artistas se sincronizan solos, también con la app cerrada"),
        Ico.Autorenew to tr("La app arranca y se mueve más fluida")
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

/** Lo más nuevo, lo primero: el asistente, con el botón para activarlo sin buscarlo en Ajustes. */
@Composable
private fun AssistantNews(onStart: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SpotifyGreen.copy(alpha = 0.15f)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(SpotifyGreen), contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(Ico.Mic, null, tint = Color.Black, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(12.dp))
            Text(tr("Pide música hablando"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Text(tr("Di «{0}» y pide una canción, un artista, un disco o una playlist, sin tocar el móvil.", Assistant.name), color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        // A quien se lo enseñó con la 3.14 le oye mejor si se lo vuelve a enseñar
        val again = Assistant.on && Assistant.stale
        if (Assistant.on) Text(if (again) tr("Ahora oye mejor con música, pero necesita oírte otra vez") else tr("Ya lo tienes activado"), color = SpotifyGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
        if (!Assistant.on || again) Button(onStart, Modifier.padding(top = 12.dp).fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = SpotifyGreen, contentColor = Color.Black)) { Text(if (again) tr("Volver a enseñarle el nombre") else tr("Activar el asistente"), fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun WhatsNewDialog(onAssistant: () -> Unit, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = com.example.mussicbrave.ui.theme.DialogColor,
        title = { Text(tr("Novedades de AgommMusic"), color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AssistantNews(onAssistant)
                var all by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                (if (all) WhatsNew.items else WhatsNew.items.take(WhatsNew.FRESH)).forEach { (icon, text) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(SpotifyGreen.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) { androidx.compose.material3.Icon(icon, null, tint = SpotifyGreen, modifier = Modifier.size(20.dp)) }
                        Spacer(Modifier.width(12.dp))
                        Text(text, color = SpotifyTextSecondary, fontSize = 14.sp)
                    }
                }
                if (!all) TextButton(onClick = { all = true }) { Text(tr("Ver las de versiones anteriores"), color = SpotifyGreen, fontWeight = FontWeight.Bold) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(tr("¡A escuchar!"), color = SpotifyGreen, fontWeight = FontWeight.Bold) } }
    )
}
