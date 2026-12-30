package com.agomm.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agomm.music.AppDirs
import com.agomm.music.Hidden
import com.agomm.music.LibraryStore
import com.agomm.music.Player
import com.agomm.music.Recommender
import com.agomm.music.Tasted
import com.agomm.music.Taste
import com.agomm.music.Tasting
import com.agomm.music.tr
import kotlinx.coroutines.launch
import java.io.File

/** «Descubre deslizando»: con la rueda, con las flechas o con los botones; el espacio para y la L guarda. */
@Composable
fun TastingDialog(onDismiss: () -> Unit) = Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) { TastingView(onDismiss) }

@Composable
internal fun TastingView(onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }; val scope = rememberCoroutineScope()
    var paused by remember { mutableStateOf(false) }
    val sound = rememberYearSound(emptyMap())
    if (sound == null) {
        Text(tr("En un Jam o en otro altavoz esto no se puede: se oiría allí"), color = TextSub, fontSize = 15.sp, modifier = Modifier.width(440.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF181818)).padding(30.dp))
        return
    }
    val t = remember { Tasting(Tasted(File(AppDirs.base, "tasted.txt")), { LibraryStore.isLiked(it.id) }, Taste::trackKey) { liked, turn -> Recommender.fresh(liked, turn) } }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val taste = Recommender.taste()
        t.add(Hidden.filter(Recommender.discovery?.songs.orEmpty()).filter { !taste.known(it) }.shuffled().take(12)); ready = true
    }
    val pager = rememberPagerState { t.songs.size }
    fun hold(p: Boolean) { paused = p; sound.pause(p) }
    // Al elegir playlist se espera, y luego sigue
    var was by remember { mutableStateOf(false) }
    LaunchedEffect(Nav.addToPlaylist) { val covered = Nav.addToPlaylist != null; if (covered || was) { was = covered; hold(covered) } }
    fun like() { t.songs.getOrNull(pager.settledPage)?.let { s -> t.like(s, !LibraryStore.isLiked(s.id)); LibraryStore.toggleLike(s) } }
    fun go(by: Int) { scope.launch { (pager.settledPage + by).takeIf { it in 0 until pager.pageCount }?.let { pager.animateScrollToPage(it) } } }
    LaunchedEffect(ready) { runCatching { focus.requestFocus() } }
    Box(Modifier.width(520.dp).fillMaxHeight(0.92f).heightIn(max = 860.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF0B0B0B)).focusRequester(focus).focusable().onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (e.key) { Key.DirectionDown, Key.PageDown -> go(1); Key.DirectionUp, Key.PageUp -> go(-1); Key.Spacebar -> hold(!paused); Key.L -> like(); else -> return@onPreviewKeyEvent false }
        true
    }) {
        if (ready) TastingStage(
            t, { com.agomm.music.Online.check() }, pager, sound, paused, ::hold, Green, { s, m -> Box(m) { Thumb(s.thumbnailUrl, Modifier.fillMaxSize(), 0.dp); if ("hqdefault" in s.thumbnailUrl) Sharper(s.thumbnailUrl.replace("hqdefault", "sddefault")) } }, { animatedCoverColor(it.thumbnailUrl) },
            TastingActs({ LibraryStore.isLiked(it.id) }, { LibraryStore.toggleLike(it) }, { Nav.addToPlaylist = listOf(it) }, { onDismiss(); Player.play(listOf(it), source = tr("Descubre deslizando")) },
                { Hidden.hide(it); Nav.toast(tr("Vale, no te recomendaremos «{0}»", it.title)) }, onDismiss),
            Modifier.fillMaxSize()
        )
    }
}

/** La entrada, en el inicio. */
@Composable
fun TastingCard(modifier: Modifier = Modifier) = Row(
    modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.06f)).pointerHoverIcon(PointerIcon.Hand).clickable { Nav.tasting = true }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically
) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) { Icon(Ico.Discover, null, tint = TextMain, modifier = Modifier.size(21.dp)) }
    Column(Modifier.padding(start = 14.dp, end = 10.dp)) {
        Text(tr("Descubre deslizando"), color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(tr("Música nueva, por el estribillo"), color = TextSub, fontSize = 13.sp)
    }
}
