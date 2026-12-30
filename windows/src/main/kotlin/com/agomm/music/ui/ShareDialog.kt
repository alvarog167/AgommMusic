package com.agomm.music.ui

import androidx.compose.foundation.selection.toggleable
import com.agomm.music.formatTime
import com.agomm.music.tr
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.agomm.music.Account
import com.agomm.music.PlaylistShare
import com.agomm.music.SharedPlaylist
import com.agomm.music.Song
import com.agomm.music.SongLink
import com.agomm.music.YearRecap
import com.agomm.music.http
import com.agomm.music.songsLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage

/** Lo que se va a compartir: una canción ([song]) o una lista ([playlistId] si es una playlist tuya). */
class ToShare(val title: String, val songs: List<Song>, val playlistId: Long? = null, val song: Song? = null)

/** Prepara las imágenes que se comparten (ShareArt). */
object ShareImages {
    suspend fun song(s: Song) = make { art(s.thumbnailUrl).poster(s.title, s.artist, null, covers(listOf(s.thumbnailUrl))) }
    suspend fun playlist(name: String, songs: List<Song>) = make { val u = urls(songs); art(u.firstOrNull()).poster(name, songsLabel(songs.size), whoIsIn(songs), covers(u)) }
    suspend fun lyrics(s: Song, lines: List<String>) = make { art(s.thumbnailUrl).lyrics(s.title, s.artist, lines, covers(listOf(s.thumbnailUrl))) }
    /** La vista previa que sale al mandar el enlace de la playlist (JPEG apaisado). */
    suspend fun preview(name: String, songs: List<Song>) = make { val u = urls(songs); jpeg(art(u.firstOrNull()).wide(name, songsLabel(songs.size), covers(u))) }
    suspend fun year(r: YearRecap) = make {
        val a = r.topArtists.take(5); val s = r.topSongs.take(5)
        val pics = pictures(a.map { it.third } + s.map { it.first.thumbnailUrl })
        art(s.firstOrNull()?.first?.thumbnailUrl).year(tr("Mi {0}", r.year), "%,d".format(com.agomm.music.Lang.locale, r.minutes), tr("minutos de música"),
            a.mapIndexed { i, x -> ShareArt.Row(x.first, pics[i]) }, s.mapIndexed { i, x -> ShareArt.Row(x.first.title, pics[a.size + i]) }, tr("Mis artistas") to tr("Mis canciones"))
    }

    fun jpeg(i: ImageBitmap): ByteArray = org.jetbrains.skia.Image.makeFromBitmap(i.asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 86)!!.bytes
    fun png(i: ImageBitmap): ByteArray = org.jetbrains.skia.Image.makeFromBitmap(i.asSkiaBitmap()).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes

    fun copy(i: ImageBitmap) {
        val from = i.toAwtImage()
        val rgb = BufferedImage(from.width, from.height, BufferedImage.TYPE_INT_RGB).also { it.createGraphics().apply { drawImage(from, 0, 0, null); dispose() } }
        java.awt.Toolkit.getDefaultToolkit().systemClipboard.setContents(object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(f: DataFlavor) = f == DataFlavor.imageFlavor
            override fun getTransferData(f: DataFlavor): Any = rgb
        }, null)
    }

    internal suspend fun art(url: String?) = ShareArt(TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, 0), logo, softCover(url))
    private val logo by lazy { decode(ShareImages::class.java.getResourceAsStream("/icon.png")!!.use { it.readBytes() }) }
    private fun decode(b: ByteArray) = org.jetbrains.skia.Image.makeFromEncoded(b).toComposeImageBitmap()
    private fun urls(songs: List<Song>) = songs.map { it.thumbnailUrl }.distinct().take(4)
    internal suspend fun covers(urls: List<String>) = pictures(urls).filterNotNull()
    private suspend fun pictures(urls: List<String>): List<ImageBitmap?> = coroutineScope { urls.map { u -> async(Dispatchers.IO) { picture(u.replace("hqdefault", "sddefault")) ?: picture(u) } }.awaitAll() }
    private fun picture(url: String) = runCatching { http.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { if (it.isSuccessful) decode(it.body!!.bytes()) else null } }.getOrNull()
    private suspend fun <T> make(block: suspend () -> T): T? = withContext(Dispatchers.Default) { runCatching { block() }.getOrNull() }
}

/** Compartir: se ve la imagen, y se copia ella o su enlace. */
@Composable
fun ShareDialog(what: ToShare, onDismiss: () -> Unit) = Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
    val image by produceState<ImageBitmap?>(null, what) { value = what.song?.let { ShareImages.song(it) } ?: ShareImages.playlist(what.title, what.songs) }
    // La que suena se puede mandar desde donde va
    val at = remember { if (what.song != null && what.song.id == com.agomm.music.Player.current?.id && !com.agomm.music.SoundCloud.isOne(what.song.id)) com.agomm.music.Player.positionMs.takeIf { it >= 5_000 } else null }
    var fromHere by remember { mutableStateOf(false) }
    var links by remember { mutableStateOf(what.song?.let { PlaylistShare.Links(SongLink.of(it), null) }) }
    var loading by remember { mutableStateOf(what.song == null && Account.email != null) }
    LaunchedEffect(what) {
        if (!loading) return@LaunchedEffect
        links = withContext(Dispatchers.IO) { what.playlistId?.let { PlaylistShare.links(it) } ?: PlaylistShare.list(what.title, what.songs) }
        loading = false
        // La imagen que saldrá en WhatsApp al mandar el enlace
        links?.let { l -> ShareImages.preview(what.title, what.songs)?.let { withContext(Dispatchers.IO) { PlaylistShare.preview(l.url, it) } } }
    }
    ShareView(what.title, what.song?.artist ?: songsLabel(what.songs.size), image, loading, links?.collab != null,
        onLink = {
            val l = links
            SharedPlaylist.copyToClipboard(when { what.song != null -> "${what.title} · ${what.song.artist}\n${SongLink.of(what.song, if (fromHere) at ?: 0 else 0)}"; l != null -> PlaylistShare.listenText(what.title, what.songs.size, l.url); else -> SharedPlaylist.buildLink(what.title, what.songs) })
            Nav.toast(tr("Enlace copiado: pégalo en WhatsApp o donde quieras")); onDismiss()
        },
        onImage = { image?.let { ShareImages.copy(it); Nav.toast(tr("Imagen copiada: pégala en el chat")); onDismiss() } },
        onCollab = { links?.collab?.let { SharedPlaylist.copyToClipboard(PlaylistShare.collabText(what.title, it)); Nav.toast(tr("Invitación copiada: quien la abra podrá añadir y quitar canciones")); onDismiss() } },
        onSend = if (loading || links == null) null else ({ f -> if (what.song != null) com.agomm.music.Friends.sendSong(listOf(f), what.song) else com.agomm.music.Friends.sendList(listOf(f), what.title, what.songs.size, links!!.url) }), at?.let(::formatTime), fromHere, { fromHere = !fromHere })
}

@Composable
internal fun ShareView(title: String, subtitle: String, image: ImageBitmap?, loading: Boolean, collab: Boolean, onLink: () -> Unit, onImage: () -> Unit, onCollab: () -> Unit, onSend: ((com.agomm.music.Friends.Friend) -> String?)? = null, /** «1:23», si se puede mandar desde ahí. */ from: String? = null, fromOn: Boolean = false, onFrom: () -> Unit = {}) =
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(234.dp, 416.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.06f))) { Crossfade(image) { i -> if (i != null) Image(i, null, Modifier.fillMaxSize()) } }
        Column(Modifier.width(250.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = Color.White, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = TextSub, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 14.dp))
            ShareButton(Ico.Link, if (loading) tr("Preparando…") else tr("Copiar enlace"), true) { if (!loading) onLink() }
            if (from != null) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).toggleable(fromOn, role = androidx.compose.ui.semantics.Role.Checkbox) { onFrom() }.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterVertically) {
                Icon(Ico.CheckCircle, null, tint = if (fromOn) Green else TextSub, modifier = Modifier.size(18.dp))
                Text(tr("Que empiece en {0}", from), color = if (fromOn) Color.White else TextSub, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            }
            ShareButton(Ico.Image, tr("Copiar imagen"), false, onImage)
            if (collab) ShareButton(Ico.GroupAdd, tr("Invitar a colaborar"), false, onCollab)
            onSend?.let { SendRow(tr("Mandar a un amigo"), Modifier.padding(top = 10.dp), it) }
        }
    }

@Composable
internal fun ShareButton(icon: ImageVector, text: String, main: Boolean, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (main) Green else Color.White.copy(alpha = 0.1f)).clickable(onClick = onClick).padding(vertical = 14.dp), Arrangement.Center, Alignment.CenterVertically) {
        Icon(icon, null, tint = if (main) Color.Black else Color.White, modifier = Modifier.size(19.dp))
        Text(text, color = if (main) Color.Black else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 9.dp))
    }
